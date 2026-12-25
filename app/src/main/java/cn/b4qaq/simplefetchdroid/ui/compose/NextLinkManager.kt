package cn.b4qaq.simplefetchdroid.ui.compose

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import cn.b4qaq.simplefetchdroid.ble.BleClient
import cn.b4qaq.simplefetchdroid.ble.SppClient
import cn.b4qaq.simplefetchdroid.ble.Transport
import cn.b4qaq.simplefetchdroid.device.DeviceSession
import cn.b4qaq.simplefetchdroid.eclipse.EclipseClient
import cn.b4qaq.simplefetchdroid.eclipse.EternalClient
import cn.b4qaq.simplefetchdroid.proto.Wear
import cn.b4qaq.simplefetchdroid.sf.SfBridge
import cn.b4qaq.simplefetchdroid.service.KeepAliveService
import cn.b4qaq.simplefetchdroid.store.Prefs
import cn.b4qaq.simplefetchdroid.ui.MainActivity

/**
 * SF Next 连接管理器：把主线 MainActivity 里的扫描 / 连接 / 自动重连业务
 * 抽成与 UI 无关的单例，供纯 Compose 页面驱动。
 *
 * 业务规则与主线一致：
 *  - 传输选择：已系统配对优先 SPP（auto 模式），可强制 SPP 或仅 BLE；
 *  - auto 模式下 BLE 失败自动回退 SPP（每轮一次，防循环）；
 *  - 认证成功后武装自动重连（延迟 / 次数来自 Prefs），用户主动断开不重连。
 */
object NextLinkManager {

    /** 一台设备的完整会话条目（结构与主线 MainActivity.DeviceEntry 对应）。 */
    class Entry(
        val mac: String,
        val transport: Transport,
        val session: DeviceSession,
        val bridge: SfBridge,
        var name: String,
    ) {
        var transportKind: String = transport.kind()
        var connecting: Boolean = true
        var sppFallbackTried: Boolean = false
        var userDisconnecting: Boolean = false
        var autoReconnectArmed: Boolean = false
        var autoReconnectActive: Boolean = false
        var autoReconnectTries: Int = 0
        var reconnectGen: Int = 0
        var batteryValue: Int = -1
        var batteryResolved: Boolean = false
        var batteryQueryBusy: Boolean = false
        var batteryQueryGen: Int = 0
        var appListCount: Int = 0
        val apps = LinkedHashMap<String, Wear.AppItem>()
        /** 本次会话已桥接过的应用（用于「自动桥接最近应用」）。 */
        val autoBridgePkgs = LinkedHashSet<String>()
    }

    /** 扫描结果条目。 */
    class FoundDevice(
        val device: BluetoothDevice,
        val name: String,
        val rssi: Int,
        val bonded: Boolean,
        val hasKey: Boolean,
    )

    /** 自动重连倒计时提示（主页显示，与主页卡片状态互斥）。 */
    data class ReconnectNotice(
        val name: String,
        val mac: String,
        val secondsLeft: Int,
        val attempt: Int,
        val max: Int,
    )

    /** 当前正在桥接的快应用（按桥接成功先后，最新优先）。 */
    data class BridgingApp(val mac: String, val pkg: String)

    private lateinit var appContext: Context
    private val main = Handler(Looper.getMainLooper())

    // ---- Compose 可观察状态 ----
    /** 通用刷新版本号：注册表 / 行状态变化时自增。 */
    var rev by mutableIntStateOf(0)
        private set
    /** 日志版本号。 */
    var logRev by mutableIntStateOf(0)
        private set
    /** 扫描中标志。 */
    var scanning by mutableStateOf(false)
        private set
    /** 扫描错误提示（为空表示无）。 */
    var scanError by mutableStateOf("")
    /** 活动设备 MAC（当前 UI 正在查看的那台）。 */
    var activeMac by mutableStateOf("")
        private set
    /** 快速绑定流程的互联消息接收者（mac, pkg, text）。 */
    var onBindMessage: ((String, String?, String?) -> Unit)? = null
    /** 意外断开后自动重连倒计时提示（主页显示）。 */
    var reconnectNotice by mutableStateOf<ReconnectNotice?>(null)
        private set

    /** 快应用上线信号冷却去重（与主线 APP_ONLINE_COOLDOWN_MS 一致）。 */
    private const val APP_ONLINE_COOLDOWN_MS = 8000L
    /** 已桥接应用重新握手前的断开延迟（与主线 REBRIDGE_DELAY_MS 一致）。 */
    private const val REBRIDGE_DELAY_MS = 1500L

    private val entries = LinkedHashMap<String, Entry>()
    /** 意外断开后等待自动重连的条目：已从活动注册表移除，但重连调度仍需访问其认证密钥与传输方式。 */
    private val pendingReconnect = HashMap<String, Entry>()
    private val found = LinkedHashMap<String, FoundDevice>()
    private val bridgingApps = LinkedHashMap<String, BridgingApp>()
    private val logs = ArrayDeque<String>()
    private val lastConnectAt = HashMap<String, Long>()
    private var scannerRef: BleClient? = null
    private var scanAllDevices = false
    private var reconnectTick: Runnable? = null
    private var reconnectMac = ""
    private var reconnectName = ""
    private var reconnectDeadline = 0L
    private var reconnectAttempt = 0
    private var reconnectMax = 0

    fun init(context: Context) {
        if (::appContext.isInitialized) return
        appContext = context.applicationContext
    }

    fun prefs(): Prefs = Prefs(appContext)

    // ==================== 状态读取 ====================

    fun entriesList(): List<Entry> = synchronized(entries) { ArrayList(entries.values) }

    fun entryFor(mac: String): Entry? = synchronized(entries) { entries[mac] }

    /** 供旧版同步器 Activity / 服务按 MAC 查询会话。 */
    @JvmStatic fun sessionFor(mac: String?): DeviceSession? =
        if (mac.isNullOrEmpty()) activeSession() else entryFor(mac)?.session

    @JvmStatic fun bridgeFor(mac: String?): SfBridge? =
        if (mac.isNullOrEmpty()) activeBridge() else entryFor(mac)?.bridge

    @JvmStatic fun nameFor(mac: String?): String =
        if (mac.isNullOrEmpty()) activeName() else (entryFor(mac)?.name ?: "")

    /** 任意已认证会话（按活动设备优先）。 */
    fun activeSession(): DeviceSession? {
        val a = entryFor(activeMac)
        if (a != null && a.session.isAuthed()) return a.session
        synchronized(entries) {
            for (e in entries.values) if (e.session.isAuthed()) return e.session
        }
        return null
    }

    fun activeName(): String {
        val e = entryFor(activeMac) ?: return ""
        return e.name
    }

    fun activeBridge(): SfBridge? = entryFor(activeMac)?.bridge

    /** 活动设备当前正在桥接的应用（最新桥接的那个优先；无则不显示）。 */
    fun activeBridgingApp(): BridgingApp? {
        val mac = activeMac
        if (mac.isEmpty()) return null
        return synchronized(bridgingApps) {
            var last: BridgingApp? = null
            for (app in bridgingApps.values) if (app.mac == mac) last = app
            last
        }
    }

    /** 显示/隐藏桥接应用（按 mac|pkg 去重，重新连接会移到最新）。 */
    private fun setBridgingApp(mac: String, pkg: String, on: Boolean) {
        val key = "$mac|$pkg"
        synchronized(bridgingApps) {
            bridgingApps.remove(key)
            if (on) bridgingApps[key] = BridgingApp(mac, pkg)
        }
        bump()
    }

    private fun clearBridgingApps(mac: String) {
        synchronized(bridgingApps) {
            val keys = bridgingApps.keys.filter { it.startsWith("$mac|") }
            for (k in keys) bridgingApps.remove(k)
        }
    }

    fun hasOnline(): Boolean = synchronized(entries) {
        entries.values.any { it.session.isAuthed() || it.connecting }
    }

    fun logsSnapshot(): List<String> = synchronized(logs) { ArrayList(logs) }

    fun foundList(): List<FoundDevice> = synchronized(found) { ArrayList(found.values) }

    fun clearFound() { synchronized(found) { found.clear() }; bump() }

    fun setScanAll(on: Boolean) { scanAllDevices = on }

    fun isScanAll(): Boolean = scanAllDevices

    private fun bump() { rev++ }
    private fun log(line: String) {
        synchronized(logs) {
            logs.addLast(java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault())
                .format(java.util.Date()) + "  " + line)
            while (logs.size > 400) logs.removeFirst()
        }
        logRev++
        // 与主线 MainActivity.log 一致：同步持久化到「手环日志」文件，供设备日志页读取
        if (::appContext.isInitialized) {
            try { cn.b4qaq.simplefetchdroid.util.BandLogger.record(appContext, line) } catch (_: Exception) { }
        }
    }

    fun appendLocalLog(line: String) = log(line)

    /** 主动通知 UI 刷新（清空请求记录等场景）。 */
    fun notifyChanged() = bump()

    // ==================== 扫描 ====================

    private fun scanner(): BleClient {
        scannerRef?.let { return it }
        val s = BleClient(appContext, object : BleClient.Listener {
            @SuppressLint("MissingPermission")
            override fun onScanResult(device: BluetoothDevice, name: String, rssi: Int) {
                val mac = device.address ?: return
                val nm = if (name.isNullOrEmpty()) mac else name
                val key = prefs().getAuthKey(mac)
                val bonded = device.bondState == BluetoothDevice.BOND_BONDED
                synchronized(found) {
                    // 按首次搜索到的先后顺序保留插入顺序，不因后续广播刷新而重排
                    if (!found.containsKey(mac)) {
                        found[mac] = FoundDevice(device, nm, rssi, bonded, key.isNotEmpty())
                        while (found.size > 60) {
                            val first = found.keys.iterator()
                            first.next(); first.remove()
                        }
                    } else {
                        val old = found[mac]!!
                        found[mac] = FoundDevice(device, nm, rssi, bonded, key.isNotEmpty())
                        if (old.name != nm) bump()
                    }
                }
                bump()
            }

            override fun onConnected(deviceName: String?) { }
            override fun onDisconnected() { }
            override fun onMtu(mtu: Int) { }
            override fun onData(channel: Int, opcode: Int, payload: ByteArray?) { }
            override fun onSessionConfig(opcode: Int) { }
            override fun onError(stage: String?, message: String?) {
                scanError = (stage ?: "") + ": " + (message ?: "")
            }
        })
        scannerRef = s
        return s
    }

    @SuppressLint("MissingPermission")
    fun startScan(): Boolean {
        val s = scanner()
        if (s.isScanning) return true
        scanError = ""
        // 与主线一致：底层始终扫描全部 BLE 广播，UI 层按「显示全部广播」开关过滤
        val ok = s.startScanAll()
        scanning = ok
        if (ok) log("开始扫描…")
        else scanError = "扫描启动失败（检查蓝牙与定位权限）"
        bump()
        return ok
    }

    fun stopScan() {
        scannerRef?.stopScan()
        scanning = false
        bump()
    }

    fun getRemoteDevice(mac: String): BluetoothDevice? = try { scanner().getRemoteDevice(mac) } catch (_: Exception) { null }

    fun bondedDevices(): Set<BluetoothDevice> = try { scanner().getBondedDevices() } catch (_: Exception) { emptySet() }

    // ==================== 连接 ====================

    /** 连接入口：有已保存 AuthKey 直接连，否则由 UI 弹录入表单后回调本方法。 */
    @SuppressLint("MissingPermission")
    @JvmOverloads
    fun connect(device: BluetoothDevice, authKey: String, forceSpp: Boolean = false) {
        initCheck()
        cancelReconnect(device.address)
        val mac = device.address
        var name = device.name
        if (name.isNullOrEmpty()) name = mac

        val p = prefs()
        // 已认证：切为活动设备
        val exist = entryFor(mac)
        if (exist != null && exist.session.isAuthed()) {
            setActive(mac)
            return
        }
        // 串行保底：关闭并发时先断开其它设备
        if (!MainActivity.isConcurrent()) {
            for (e in entriesList()) {
                if (e.mac == mac) continue
                shutdownEntry(e)
            }
        }
        // 重建未认证旧条目
        if (exist != null) shutdownEntry(exist)

        // 传输选择：auto 模式下系统已配对优先 SPP；可强制 SPP / 仅 BLE
        val mode = p.getTransportMode()
        val bonded = device.bondState == BluetoothDevice.BOND_BONDED
        val useSpp = forceSpp || "spp" == mode || ("auto" == mode && bonded)

        val emptyListener = object : BleClient.Listener {
            override fun onScanResult(d: BluetoothDevice?, n: String?, r: Int) {}
            override fun onConnected(n: String?) {}
            override fun onDisconnected() {}
            override fun onMtu(m: Int) {}
            override fun onData(c: Int, o: Int, p2: ByteArray?) {}
            override fun onSessionConfig(o: Int) {}
            override fun onError(s: String?, m: String?) {}
        }
        val transport: Transport = if (useSpp) {
            SppClient(appContext, emptyListener) // setListener(devSession) 随后覆盖
        } else {
            BleClient(appContext, emptyListener)
        }
        val session = DeviceSession(transport, NextSessionListener(mac), authKey)
        transport.setListener(session)
        val bridge = SfBridge(session, NextBridgeListener(mac))
        bridge.setDeviceLabel(name)
        val entry = Entry(mac, transport, session, bridge, name)
        entry.sppFallbackTried = useSpp // 已走 SPP 不再回退
        synchronized(entries) { entries[mac] = entry }

        p.saveLastDevice(mac, name)
        p.saveDeviceName(mac, name)
        setActive(mac)
        log("连接设备: $name ($mac) [${transport.kind()}" + (if (bonded) " · 系统已配对" else "") + "]")
        bump()
        transport.connect(device)
    }

    private fun initCheck() {
        if (!::appContext.isInitialized) throw IllegalStateException("NextLinkManager.init(context) 未调用")
    }

    private fun shutdownEntry(e: Entry) {
        clearBridgingApps(e.mac)
        e.batteryQueryGen++
        e.batteryQueryBusy = false
        e.bridge.shutdown()
        e.session.disconnect()
        e.transport.close()
        synchronized(entries) { entries.remove(e.mac) }
        if (e.mac == activeMac) activeMac = ""
        bump()
    }

    /**
     * 断开指定设备（用户主动或切换保底）：与主线 MainActivity.disconnectDevice 一致，
     * 同步清理注册表、统计与活动别名，避免仅依赖蓝牙断开回调导致界面仍显示「已连接」。
     */
    fun disconnect(mac: String, userInitiated: Boolean) {
        val e = entryFor(mac)
        clearBridgingApps(mac)
        if (userInitiated) cancelReconnect(mac)
        if (e == null) return
        if (userInitiated) e.userDisconnecting = true
        e.autoReconnectActive = false
        e.reconnectGen++
        e.batteryQueryGen++
        e.batteryQueryBusy = false
        val p = prefs()
        p.addStats(e.bridge.totalRequests, e.bridge.okRequests, e.bridge.failedRequests)
        e.bridge.shutdown()
        e.session.disconnect()
        e.transport.close()
        synchronized(entries) { entries.remove(mac) }
        log("断开设备: " + e.name + " (" + mac + ")")
        if (mac == activeMac) {
            activeMac = ""
            synchronized(entries) {
                for (d in entries.values) if (d.session.isAuthed()) { activeMac = d.mac; break }
            }
        }
        if (!hasOnline()) KeepAliveService.stop(appContext)
        bump()
    }

    /** 断开全部设备。 */
    fun disconnectAll() {
        for (e in entriesList()) disconnect(e.mac, true)
    }

    private fun setActive(mac: String) {
        activeMac = mac
        bump()
    }

    // ==================== 会话回调（对应主线 onXxxFor） ====================

    private class NextSessionListener(val mac: String) : DeviceSession.Listener {
        override fun onStateChanged(s: DeviceSession.State) {
            val e = entryFor(mac) ?: return
            if (s == DeviceSession.State.AUTHED) {
                cancelReconnect(mac)
                e.connecting = false
                e.autoReconnectArmed = true
                e.autoReconnectActive = false
                e.autoReconnectTries = 0
                e.autoReconnectActive = false
                log("认证成功: " + e.name)
                if (!MainActivity.isConcurrent() || e.mac == activeMac) e.session.requestAppList()
                // 与主线认证成功后自动读取电量保持一致（结果缓存到条目，切页不丢失）
                refreshBattery()
                KeepAliveService.start(appContext)
            }
            bump()
        }

        override fun onAuthResult(ok: Boolean, message: String?) {
            if (!ok) log("认证失败: $message")
        }

        override fun onAppList(l: MutableList<Wear.AppItem>) {
            val e = entryFor(mac) ?: return
            synchronized(e.apps) {
                e.apps.clear()
                for (it2 in l) e.apps[it2.packageName] = it2
            }
            e.appListCount = l.size
            log("应用列表已更新（" + l.size + " 个）: " + e.name)
            bump()
        }

        override fun onAppOnline(pkg: String) {
            log("快应用上线: $pkg")
            onAppOnlineFor(mac, pkg)
            bump()
        }

        override fun onInterconnectMessage(pkg: String?, text: String?) {
            val e = entryFor(mac) ?: return
            e.bridge.onMessage(pkg, text)
            // 与主线一致：把设备侧消息路由给同步器协议层，否则 Eclipse/Eternal 无法运行
            if (EclipseClient.PKG == pkg) EclipseClient.dispatch(mac, text)
            if (EternalClient.PKG == pkg) EternalClient.dispatch(mac, text)
            val custom = try {
                !org.json.JSONObject(text).optString("type", "").startsWith("SF_")
            } catch (_: Exception) { true }
            if (custom) log("互通消息 [$pkg]: $text")
            onBindMessage?.invoke(mac, pkg, text)
        }

        override fun onLog(line: String?) { line?.let { log(it) } }

        override fun onDisconnected() { onDisconnectedFor(mac) }
    }

    private class NextBridgeListener(val mac: String) : SfBridge.Listener {
        override fun onStatusChanged(pkg: String?, status: SfBridge.Status?) {
            val e = entryFor(mac)
            if (status == SfBridge.Status.CONNECTED && pkg != null) {
                e?.autoBridgePkgs?.add(pkg)
                saveRecentApp(pkg, e?.apps?.get(pkg)?.appName)
                setBridgingApp(mac, pkg, true)
            } else if (pkg != null && (status == SfBridge.Status.DISCONNECTED || status == SfBridge.Status.FAILED)) {
                setBridgingApp(mac, pkg, false)
            }
            if (EclipseClient.PKG == pkg && status != null) EclipseClient.onBridgeStatus(mac, status)
            if (EternalClient.PKG == pkg && status != null) {
                EternalClient.onBridgeStatus(mac, status)
                if (status == SfBridge.Status.CONNECTED) EternalClient.autoSyncOnAppOpened(appContext, mac)
            }
            bump()
        }
        override fun onStatsChanged() { bump() }
        override fun onLog(line: String?) { line?.let { log(it) } }
        override fun onRequestsChanged() { bump() }
    }

    /** 桥接成功时记录最近应用（与主线 addRecentApp 一致：置顶去重、最多 4 条、持久化）。 */
    private fun saveRecentApp(pkg: String, appName: String?) {
        if (pkg.isEmpty()) return
        try {
            val p = prefs()
            val old = p.recentApps
            val name = if (appName.isNullOrEmpty()) pkg else appName
            val keep = ArrayList<org.json.JSONObject>()
            for (i in 0 until old.length()) {
                val o = old.getJSONObject(i)
                if (o.optString("pkg", "") != pkg) keep.add(o)
            }
            val next = org.json.JSONArray()
            val entry = org.json.JSONObject()
            entry.put("pkg", pkg)
            entry.put("name", name)
            next.put(entry)
            for (i in 0 until minOf(3, keep.size)) next.put(keep[i])
            p.saveRecentApps(next)
        } catch (_: Exception) { }
    }

    /** 最近成功桥接的应用（最多 4 条，按最近优先）。 */
    fun recentApps(): List<Pair<String, String>> {
        val arr = try { prefs().recentApps } catch (_: Exception) { return emptyList() }
        val out = ArrayList<Pair<String, String>>()
        for (i in 0 until minOf(4, arr.length())) {
            val o = arr.optJSONObject(i) ?: continue
            val pkg = o.optString("pkg", "")
            if (pkg.isEmpty()) continue
            val nm = o.optString("name", pkg)
            out.add(pkg to (if (nm.isEmpty()) pkg else nm))
        }
        return out
    }

    /** 是否纳入「上线自动桥接」的目标：本设备本次会话已桥接，或持久化「最近应用」列表中的包。 */
    private fun isAutoBridgeTarget(mac: String, pkg: String): Boolean {
        val e = entryFor(mac) ?: return false
        if (e.autoBridgePkgs.contains(pkg)) return true
        return recentApps().any { it.first == pkg }
    }

    /** 统一发起快应用连接：记录发起时间，供「快应用上线」信号冷却去重，避免自触发死循环。 */
    fun connectApp(mac: String, pkg: String) {
        synchronized(lastConnectAt) { lastConnectAt["$mac|$pkg"] = System.currentTimeMillis() }
        entryFor(mac)?.bridge?.connectApp(pkg)
    }

    /** 手动断开某应用的桥接：移出自动重握手集合（与主线 disconnectAppBridge 一致）。 */
    fun disconnectApp(mac: String, pkg: String) {
        entryFor(mac)?.autoBridgePkgs?.remove(pkg)
        entryFor(mac)?.bridge?.disconnectApp(pkg)
    }

    /** 快应用上线处理（与主线 onAppOnlineFor 一致：天气同步器 / 最近应用自动重握手 + 冷却防抖）。 */
    private fun onAppOnlineFor(mac: String, pkg: String) {
        val e = entryFor(mac) ?: return
        if (!e.session.isAuthed()) return
        val p = prefs()
        val now = System.currentTimeMillis()
        val ck = "$mac|$pkg"
        val last = synchronized(lastConnectAt) { lastConnectAt[ck] }

        // 天气同步器（moe.mcns.Eternal）：快应用上线自动桥接并连接同步器
        if (EternalClient.PKG == pkg && p.isEternalAutoSyncOnAppOpen) {
            if (last != null && now - last < APP_ONLINE_COOLDOWN_MS) return
            val st = e.bridge.getStatus(pkg)
            if (st == SfBridge.Status.CONNECTED || st == SfBridge.Status.HANDSHAKING) {
                // 已桥接（多为应用重启）：就势触发一次同步（内部有 8 秒防抖，不会重复）
                EternalClient.autoSyncOnAppOpened(appContext, mac)
            } else {
                log("天气应用「$pkg」上线且自动同步已开启，主动桥接")
                connectApp(mac, pkg)
            }
            return
        }

        // 最近连接过的应用（本次会话已桥接 或 持久化「最近应用」）再次上线时处理
        if (!p.isAutoBridgeRecentEnabled) return
        if (!isAutoBridgeTarget(mac, pkg)) return
        if (last != null && now - last < APP_ONLINE_COOLDOWN_MS) {
            log("检测到「$pkg」上线（本机连接启动后的信号），忽略")
            return
        }
        synchronized(lastConnectAt) { lastConnectAt[ck] = now }
        val st = e.bridge.getStatus(pkg)
        if (st == SfBridge.Status.CONNECTED || st == SfBridge.Status.HANDSHAKING) {
            log("检测到「$pkg」上线，刷新桥接（先断开）")
            e.bridge.disconnectApp(pkg)
            main.postDelayed({
                val cur = entryFor(mac) ?: return@postDelayed
                if (!cur.session.isAuthed()) return@postDelayed
                if (!isAutoBridgeTarget(mac, pkg)) return@postDelayed
                val s = cur.bridge.getStatus(pkg)
                if (s == SfBridge.Status.CONNECTED || s == SfBridge.Status.HANDSHAKING) return@postDelayed
                log("${REBRIDGE_DELAY_MS}ms 后重新握手「$pkg」")
                connectApp(mac, pkg)
            }, REBRIDGE_DELAY_MS)
        } else {
            log("检测到「$pkg」上线且未桥接，自动桥接")
            connectApp(mac, pkg)
        }
    }

    /** 某台设备断开：SPP 回退 → 自动重连决策 → 清理注册表。 */
    private fun onDisconnectedFor(mac: String) {
        val e = entryFor(mac) ?: return
        val p = prefs()
        clearBridgingApps(mac)
        e.connecting = false
        e.batteryQueryGen++
        e.batteryQueryBusy = false
        e.transport.close()
        val wasActive = mac == activeMac

        // auto 模式兜底：BLE 失败自动改走 SPP
        val tmode = p.getTransportMode()
        val key = p.getAuthKey(mac)
        if ("auto" == tmode && !e.sppFallbackTried && "BLE" == e.transportKind
            && !e.userDisconnecting && !e.session.isAuthed() && key.isNotEmpty()) {
            e.sppFallbackTried = true
            val dev = getRemoteDevice(mac)
            if (dev != null) {
                log("BLE 连接失败，自动回退到 SPP 通道: $mac")
                connect(dev, key, true)
                return
            }
        }

        // 自动重连决策
        val armed = e.autoReconnectArmed
        val user = e.userDisconnecting
        e.userDisconnecting = false
        if (user) {
            e.autoReconnectArmed = false
            e.autoReconnectActive = false
        } else if (armed && p.isAutoReconnectEnabled()) {
            e.autoReconnectActive = true
            e.reconnectGen++
            synchronized(pendingReconnect) { pendingReconnect[mac] = e }
            startReconnectNotice(mac, e.name, p.getReconnectDelaySeconds(), 1, p.getReconnectMax())
            scheduleAutoReconnect(mac, e.reconnectGen)
        } else {
            e.autoReconnectArmed = false
            e.autoReconnectActive = false
            if (mac == reconnectMac) clearReconnectNotice()
        }

        // 统计入历史
        if (e.bridge != null) {
            p.addStats(e.bridge.totalRequests, e.bridge.okRequests, e.bridge.failedRequests)
            e.bridge.shutdown()
        }
        log("设备连接已断开: " + e.name + " (" + mac + ")")

        synchronized(entries) { entries.remove(mac) }
        if (wasActive) {
            activeMac = ""
            // 别名切到另一台仍在线设备
            synchronized(entries) {
                for (d in entries.values) if (d.session.isAuthed()) { activeMac = d.mac; break }
            }
        }
        if (hasOnline()) KeepAliveService.start(appContext) else KeepAliveService.stop(appContext)
        bump()
    }

    private fun scheduleAutoReconnect(mac: String, gen: Int) {
        val p = prefs()
        val max = p.getReconnectMax()
        val delayMs = p.getReconnectDelaySeconds() * 1000L
        main.postDelayed({
            val e = entryFor(mac) ?: synchronized(pendingReconnect) { pendingReconnect[mac] }
            if (e == null || gen != e.reconnectGen) return@postDelayed
            if (e.autoReconnectTries >= max) {
                e.autoReconnectActive = false
                e.autoReconnectArmed = false
                cancelReconnect(mac)
                log("自动重连已达上限（$max 次），停止尝试: $mac")
                bump()
                return@postDelayed
            }
            if (e.session.isAuthed()) { e.autoReconnectActive = false; cancelReconnect(mac); return@postDelayed }
            val k = p.getAuthKey(mac)
            if (k.isEmpty()) { e.autoReconnectActive = false; cancelReconnect(mac); return@postDelayed }
            e.autoReconnectTries++
            log("自动重连第 " + e.autoReconnectTries + "/$max 次: $mac")
            startReconnectNotice(mac, e.name, p.getReconnectDelaySeconds(), e.autoReconnectTries + 1, max)
            val dev = getRemoteDevice(mac)
            if (dev != null) connect(dev, k, "spp" == e.transportKind)
            bump()
        }, delayMs)
    }

    /** 主页展示「连接因未知原因而断开，将在 X 秒后尝试第 Y 次重连」，每秒刷新倒计时。 */
    private fun startReconnectNotice(mac: String, name: String, delaySec: Int, attempt: Int, max: Int) {
        clearReconnectNotice()
        reconnectMac = mac
        reconnectName = name
        reconnectAttempt = attempt
        reconnectMax = max
        reconnectDeadline = System.currentTimeMillis() + delaySec * 1000L
        reconnectNotice = ReconnectNotice(name, mac, delaySec.coerceAtLeast(0), attempt, max)
        val tick = object : Runnable {
            override fun run() {
                if (reconnectMac != mac) return
                val left = ((reconnectDeadline - System.currentTimeMillis() + 999) / 1000)
                    .toInt().coerceAtLeast(0)
                reconnectNotice = ReconnectNotice(reconnectName, mac, left, reconnectAttempt, reconnectMax)
                main.postDelayed(this, 1000)
            }
        }
        reconnectTick = tick
        main.postDelayed(tick, 1000)
        bump()
    }

    private fun clearReconnectNotice() {
        reconnectTick?.let { main.removeCallbacks(it) }
        reconnectTick = null
        reconnectMac = ""
        reconnectNotice = null
        bump()
    }

    /** 取消某台设备的待重连调度（用户主动断开、重连成功或重建连接时调用）。 */
    private fun cancelReconnect(mac: String) {
        synchronized(pendingReconnect) {
            pendingReconnect.remove(mac)?.reconnectGen = Int.MAX_VALUE
        }
        if (mac == reconnectMac) clearReconnectNotice()
    }

    // ==================== 电量查询（与设备信息页一致：加密 PB System.GetDeviceStatus） ====================

    /** 后台线程查询活动设备电量并缓存到条目（结果跨页面保持，与主线 requestDeviceInfoFor 一致）。 */
    @JvmOverloads
    fun refreshBattery(timeoutMs: Long = 8000, onDone: ((Int) -> Unit)? = null) {
        val e = entryFor(activeMac) ?: run { onDone?.invoke(-1); return }
        if (e.batteryQueryBusy || !e.session.isAuthed()) return
        e.batteryQueryBusy = true
        val gen = ++e.batteryQueryGen
        val mac = e.mac
        Thread {
            val b = try { e.session.queryBatteryInfo(timeoutMs) } catch (_: Exception) { -1 }
            main.post {
                val cur = entryFor(mac)
                if (cur !== e || gen != e.batteryQueryGen) return@post
                e.batteryQueryBusy = false
                e.batteryValue = b
                e.batteryResolved = true
                onDone?.invoke(b)
                log("设备电量: " + (if (b >= 0) "$b%" else "未知") + " · " + e.name)
                bump()
            }
        }.start()
    }

    // ==================== 服务端兼容访问器 ====================

    /** 供 NotificationForwarder / KeepAliveService 兜底：Next 会话优先，回退主线静态槽位。 */
    @JvmStatic
    fun sessionForServices(): DeviceSession? {
        if (::appContext.isInitialized) {
            activeSession()?.let { return it }
        }
        return MainActivity.getStaticSession()
    }

    /** 供 NotificationForwarder 显示设备名：Next 活动设备优先。 */
    @JvmStatic
    fun macForServices(): String {
        if (::appContext.isInitialized) {
            val n = activeName()
            if (n.isNotEmpty()) return n
        }
        return MainActivity.getStaticMac()
    }

    /** 供 KeepAliveService 统计：[count, totalRequests, okRequests, failedRequests]。 */
    @JvmStatic
    fun statsForServices(): LongArray {
        var count = 0L; var total = 0L; var ok = 0L; var fail = 0L
        for (e in entriesList()) {
            count++
            val b = e.bridge ?: continue
            total += b.totalRequests; ok += b.okRequests; fail += b.failedRequests
        }
        return longArrayOf(count, total, ok, fail)
    }

    /** 供 KeepAliveService 自检：Next 会话是否仍在线。 */
    @JvmStatic
    fun hasOnlineForServices(): Boolean {
        if (!::appContext.isInitialized) return false
        return hasOnline()
    }
}
