package cn.b4qaq.simplefetchdroid.ui.compose.pages

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.net.Uri
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import cn.b4qaq.simplefetchdroid.R
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.collections.immutable.persistentListOf
import cn.b4qaq.simplefetchdroid.device.DeviceSession
import cn.b4qaq.simplefetchdroid.ui.compose.MochiWideValueRow
import cn.b4qaq.simplefetchdroid.ui.compose.NextBackButton
import cn.b4qaq.simplefetchdroid.ui.compose.NextDialogImeResize
import cn.b4qaq.simplefetchdroid.ui.compose.NextLinkManager
import cn.b4qaq.simplefetchdroid.ui.compose.NextMainActivity
import cn.b4qaq.simplefetchdroid.ui.compose.Screen
import cn.b4qaq.simplefetchdroid.ui.compose.NextNav
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiContextMenu
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiDialogTextField
import ui.feice.mochi.basic.MochiItem
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.mochiListSection
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold
import ui.feice.mochi.theme.darkColorScheme

// ==================== 设备连接页 ====================

@SuppressLint("MissingPermission")
@Composable
fun DevicesPage(activity: NextMainActivity) {
    val context = LocalContext.current
    val rev = NextLinkManager.rev
    val scheme = NextNav.themeController?.currentColorScheme()
        ?: darkColorScheme(Color(0xFF3D7DFE))

    // AuthKey 对话框所在独立窗口的 token：输入框唤起的是 Dialog 窗口的输入法，
    // 若仅对 Activity 窗口收起，关闭 Dialog 后 imeAnimationTarget 会残留，导致后续弹窗整体上移
    var authKeyDialogToken by remember { mutableStateOf<android.os.IBinder?>(null) }
    fun hideIme() = cn.b4qaq.simplefetchdroid.ui.compose.NextIme.hide(context, authKeyDialogToken)

    // 与主线 MainActivity REQ_WEB 一致：直接复用原生 WebActivity（语雀教程 + 本地提取器），
    // 避免 Compose 层背景录制 / 玻璃效果导致 WebView 灰化模糊
    val authKeyTutorialLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == android.app.Activity.RESULT_OK) {
            val key = res.data?.getStringExtra(cn.b4qaq.simplefetchdroid.ui.WebActivity.EXTRA_AUTHKEY)
            if (!key.isNullOrEmpty()) NextNav.pendingAuthKey = key
        }
    }

    var selectedMac by remember { mutableStateOf("") }
    var keyInput by remember { mutableStateOf("") }
    var scanAll by remember { mutableStateOf(NextLinkManager.isScanAll()) }
    var showManualMac by remember { mutableStateOf(false) }
    var macInput by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        activity.requestLinkPermissions()
        // 与主线 openDevicePanel 一致：进入页面立即清空并启动扫描，扫描结果随 rev 实时刷新
        NextLinkManager.clearFound()
        NextLinkManager.startScan()
    }
    DisposableEffect(Unit) {
        onDispose { NextLinkManager.stopScan() }
    }

    // 以 rev 为 key 读取扫描/配对快照，保证新扫描到的设备立刻出现在列表，无需退出重进
    val entries = remember(rev) { NextLinkManager.entriesList() }
    val p = NextLinkManager.prefs()
    val bonded = remember(rev) { NextLinkManager.bondedDevices() }
    val found = remember(rev) { NextLinkManager.foundList() }

    fun connectOrAsk(dev: BluetoothDevice, name: String) {
        val key = p.getAuthKey(dev.address)
        if (key.isNotEmpty()) {
            NextLinkManager.stopScan()
            NextLinkManager.connect(dev, key)
        } else {
            selectedMac = dev.address
            keyInput = ""
        }
    }

    MochiLazyLargeTitleScaffold(
        title = "连接设备",
        listState = NextNav.listStateFor("devices"),
        navigationIcon = { NextBackButton { NextNav.pop() } },
    ) {
        mochiListSection(key = "scan") {
            row("all") {
                MochiListRow(
                    title = "显示全部广播（含非手环设备）",
                    trailing = {
                        ui.feice.mochi.basic.MochiSwitch(checked = scanAll, onCheckedChange = {
                            scanAll = it
                            NextLinkManager.setScanAll(it)
                        })
                    },
                )
            }
            row("toggle") {
                MochiListRow(
                    title = if (NextLinkManager.scanning) "停止扫描" else "扫描附近设备",
                    onClick = {
                        if (NextLinkManager.scanning) NextLinkManager.stopScan()
                        else NextLinkManager.startScan()
                    },
                )
            }
            row("manual") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    ui.feice.mochi.basic.Text(
                        context.getString(R.string.hero_manual_mac_hint),
                        color = scheme.onSurfaceVariant,
                        style = androidx.compose.ui.text.TextStyle(fontSize = 12.sp),
                        modifier = Modifier.clickable { macInput = ""; showManualMac = true },
                    )
                }
            }
        }

        // 低版本扫描诊断（Android 11 及以下 BLE 扫描需要系统「位置信息」开关与定位权限）
        if (android.os.Build.VERSION.SDK_INT < 31) {
            val locationOn = try {
                val lm = context.getSystemService(android.location.LocationManager::class.java)
                lm?.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER) == true ||
                        lm?.isProviderEnabled(android.location.LocationManager.NETWORK_PROVIDER) == true ||
                        lm?.isProviderEnabled(android.location.LocationManager.PASSIVE_PROVIDER) == true
            } catch (_: Exception) { true }
            val fineGranted = androidx.core.content.ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.ACCESS_FINE_LOCATION,
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!locationOn) {
                mochiListSection(key = "diag_location") {
                    row("diag_location") {
                        MochiListRow(
                            title = "位置信息已关闭",
                            subtitle = "Android 11 及以下开启蓝牙扫描需要系统「位置信息」开关，点按前往系统设置开启",
                            onClick = {
                                try {
                                    context.startActivity(android.content.Intent(
                                        android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                                } catch (_: Exception) { }
                            },
                        )
                    }
                }
            }
            if (!fineGranted) {
                mochiListSection(key = "diag_perm") {
                    row("diag_perm") {
                        MochiListRow(
                            title = "缺少定位权限",
                            subtitle = "点按重新申请定位权限（BLE 扫描必需）",
                            onClick = { activity.requestLinkPermissions() },
                        )
                    }
                }
            }
        }
        if (NextLinkManager.scanError.isNotEmpty()) {
            mochiListSection(key = "diag_error") {
                row("diag_error") {
                    MochiListRow(title = "扫描异常", value = NextLinkManager.scanError)
                }
            }
        }

        val bondedMap = LinkedHashMap<String, BluetoothDevice>()
        for (d in bonded) {
            val addr = d.address ?: continue
            bondedMap[addr] = d
        }

        // 已保存 AuthKey 的设备置顶显示（其余分组去重，避免重复条目）
        val keyMacs = p.savedDeviceMacs.toSet()
        if (keyMacs.isNotEmpty()) {
            mochiListSection(key = "saved_key") {
                for (mac in keyMacs.sorted()) {
                    val dev = bondedMap[mac] ?: NextLinkManager.getRemoteDevice(mac)
                    val btName = try { dev?.name } catch (_: Exception) { null }
                    val nm = if (!btName.isNullOrEmpty()) btName
                            else p.getDeviceName(mac).ifEmpty { mac }
                    val entry = entries.firstOrNull { it.mac == mac }
                    row("k_$mac") {
                        MochiContextMenu(
                            items = persistentListOf(
                                MochiItem(label = "更改 AuthKey", onClick = {
                                    hideIme()
                                    selectedMac = mac
                                    keyInput = ""
                                }),
                                MochiItem(label = "移除设备", destructive = true, divider = true, onClick = {
                                    hideIme()
                                    if (entry != null) NextLinkManager.disconnect(mac, true)
                                    p.removeDevice(mac)
                                    NextLinkManager.notifyChanged()
                                }),
                            ),
                            cornerRadius = 18.dp,
                        ) {
                            MochiWideValueRow(
                                title = nm,
                                value = when {
                                    entry?.session?.isAuthed() == true -> "已连接"
                                    entry?.connecting == true -> "连接中…"
                                    else -> "连接"
                                },
                                subtitle = mac + " · 已保存 AuthKey",
                                onClick = {
                                    if (entry != null) {
                                        NextLinkManager.disconnect(mac, true)
                                    } else if (dev != null) {
                                        connectOrAsk(dev, nm)
                                    }
                                },
                            )
                        }
                    }
                }
                row("saved_hint") {
                    ui.feice.mochi.basic.Text(
                        "长按可修改AuthKey或移除设备",
                        color = scheme.onSurfaceVariant,
                        style = androidx.compose.ui.text.TextStyle(fontSize = 12.sp),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                    )
                }
            }
        }

        // 已连接条目
        val otherEntries = entries.filter { !keyMacs.contains(it.mac) }
        if (otherEntries.isNotEmpty()) {
            mochiListSection(key = "online") {
                for (e in otherEntries) {
                    row("e_" + e.mac) {
                        MochiListRow(
                            title = e.name,
                            subtitle = e.mac + " · " + e.transportKind,
                            value = when {
                                e.session.isAuthed() -> "已连接"
                                e.connecting -> "连接中…"
                                else -> "断开中"
                            },
                            onClick = { NextLinkManager.disconnect(e.mac, true) },
                        )
                    }
                }
            }
        }

        // 已配对设备：合并「系统蓝牙已配对」与「应用已保存 AuthKey」，按 MAC 去重（与 SF 1.5.213 一致）
        val merged = LinkedHashSet<String>().apply {
            addAll(bondedMap.keys)
            addAll(p.savedDeviceMacs)
        }
        val sortedMacs = merged.sortedWith(compareBy<String> { !p.getAuthKey(it).isNullOrEmpty() }
            .thenBy { !bondedMap.containsKey(it) }.thenBy { it })
        val pairedVisible = sortedMacs.filter { mac ->
            if (keyMacs.contains(mac)) return@filter false
            val dev = bondedMap[mac] ?: NextLinkManager.getRemoteDevice(mac) ?: return@filter false
            val btName = try { dev.name } catch (_: Exception) { null }
            val nm = if (!btName.isNullOrEmpty()) btName
                    else p.getDeviceName(mac).ifEmpty { mac }
            scanAll || p.getAuthKey(mac).isNotEmpty() ||
                    nm.lowercase().contains("xiaomi") || nm.lowercase().contains("redmi")
        }
        mochiListSection(key = "paired") {
            for (mac in pairedVisible) {
                val dev = bondedMap[mac] ?: NextLinkManager.getRemoteDevice(mac) ?: continue
                val btName = try { dev.name } catch (_: Exception) { null }
                val nm = if (!btName.isNullOrEmpty()) btName
                        else p.getDeviceName(mac).ifEmpty { mac }
                val saved = p.getAuthKey(mac).isNotEmpty()
                val isBonded = bondedMap.containsKey(mac)
                val subs = ArrayList<String>()
                subs.add(mac)
                if (isBonded) subs.add("系统已配对")
                if (saved) subs.add("已保存 AuthKey")
                row("p_$mac") {
                    MochiListRow(
                        title = nm,
                        subtitle = subs.joinToString(" · "),
                        value = if (entries.any { it.mac == mac }) "已连接" else "连接",
                        onClick = { connectOrAsk(dev, nm) },
                    )
                }
            }
        }

        // 附近广播设备：按搜索到设备的先后顺序显示（不按信号强度 /是否有 Key 排序）
        mochiListSection(key = "nearby") {
            for (f in found) {
                if (keyMacs.contains(f.device.address)) continue
                if (!scanAll && !f.hasKey &&
                    !f.name.lowercase().contains("xiaomi") &&
                    !f.name.lowercase().contains("redmi")
                ) continue
                row("f_" + f.device.address) {
                    MochiListRow(
                        title = f.name,
                        subtitle = f.device.address + (if (f.rssi != 0) " · RSSI ${f.rssi}" else "") +
                                (if (f.bonded) " · 系统已配对" else "") +
                                (if (f.hasKey) " · 已保存 AuthKey" else ""),
                        onClick = { connectOrAsk(f.device, f.name) },
                    )
                }
            }
        }
    }

    // AuthKey 录入：点击设备后以官方 MochiDialog 弹出，而不是在页面底部铺开
    if (selectedMac.isNotEmpty()) {
        val nm = p.getDeviceName(selectedMac).ifEmpty { selectedMac }
        val keyValid = keyInput.trim().replace(Regex("0[xX]"), "").matches(Regex("[0-9a-fA-F]{32}"))
        MochiDialog(
            visible = true,
            onDismissRequest = { hideIme(); selectedMac = "" },
            title = "输入 AuthKey",
            message = "目标设备：$nm",
            actions = persistentListOf(
                MochiDialogAction(context.getString(R.string.cancel), MochiDialogActionRole.Cancel) {
                    hideIme(); selectedMac = ""
                },
                MochiDialogAction("获取 AuthKey（教程）", MochiDialogActionRole.Default) {
                    hideIme()
                    NextNav.pendingAuthKeyMac = selectedMac
                    NextNav.pendingAuthKeyName = nm
                    selectedMac = ""
                    val tut = android.content.Intent(context, cn.b4qaq.simplefetchdroid.ui.WebActivity::class.java).apply {
                        putExtra(cn.b4qaq.simplefetchdroid.ui.WebActivity.EXTRA_URL,
                            "https://www.yuque.com/xiaozhou-xf0uy/gx8p5n/aatqlffcr3top6x0?#")
                        putExtra(cn.b4qaq.simplefetchdroid.ui.WebActivity.EXTRA_TITLE,
                            context.getString(R.string.authkey_tutorial_option))
                        putExtra(cn.b4qaq.simplefetchdroid.ui.WebActivity.EXTRA_SHOW_DONE, true)
                        putExtra(cn.b4qaq.simplefetchdroid.ui.WebActivity.EXTRA_DONE_ASSET, "authkey_extractor.html")
                    }
                    // 先等输入法收起动画与 insets 重发完成再跳转：若立即 startActivity，
                    // Activity 在输入法隐藏前就被暂停，Activity 窗口的 insets 状态会残留键盘高度，
                    // 返回后所有 MochiDialog 均整体上移
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ authKeyTutorialLauncher.launch(tut) }, 160)
                },
                MochiDialogAction("保存并连接", MochiDialogActionRole.Primary, enabled = keyValid) {
                    hideIme()
                    val key = keyInput.trim().replace(Regex("0[xX]"), "")
                    p.saveAuthKey(selectedMac, key)
                    val dev = NextLinkManager.getRemoteDevice(selectedMac)
                    NextLinkManager.stopScan()
                    if (dev != null) NextLinkManager.connect(dev, key)
                    selectedMac = ""
                },
            ),
            content = {
                // 记录 Dialog 窗口 token，关闭前针对该窗口收起输入法，避免 imeAnimationTarget 残留
                val dialogToken = LocalView.current.windowToken
                androidx.compose.runtime.SideEffect { authKeyDialogToken = dialogToken }
                // 低版本（Android 10 及以下）对话框窗口强制随输入法缩放，使弹窗随键盘上移
                NextDialogImeResize()
                MochiDialogTextField(
                    value = keyInput,
                    onValueChange = { keyInput = it },
                    placeholder = "输入 AuthKey",
                )
            },
        )
    }

    // 手动输入 MAC 对话框（与主线 showManualMacDialog 一致，校验通过后直连）
    if (showManualMac) {
        val macValid = macInput.trim().matches(Regex("^([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$"))
        MochiDialog(
            visible = true,
            onDismissRequest = { hideIme(); showManualMac = false },
            title = "手动输入 MAC",
            actions = persistentListOf(
                MochiDialogAction(context.getString(R.string.cancel), MochiDialogActionRole.Cancel) {
                    hideIme(); showManualMac = false
                },
                MochiDialogAction("连接", MochiDialogActionRole.Primary, enabled = macValid) {
                    hideIme()
                    val mac = macInput.trim()
                    val dev = NextLinkManager.getRemoteDevice(mac)
                    if (dev == null) {
                        android.widget.Toast.makeText(context, "无法获取设备: $mac", android.widget.Toast.LENGTH_SHORT).show()
                    } else {
                        showManualMac = false
                        p.saveDeviceName(mac, mac)
                        connectOrAsk(dev, mac)
                    }
                },
            ),
            content = {
                NextDialogImeResize()
                MochiDialogTextField(
                    value = macInput,
                    onValueChange = { macInput = it },
                    placeholder = "AA:BB:CC:DD:EE:FF",
                )
            },
        )
    }

    // 与主线 showUseClipboardKeyDialog 一致：提取器回传剪贴板 AuthKey 后询问是否连接
    if (NextNav.pendingAuthKey.isNotEmpty()) {
        val key = NextNav.pendingAuthKey
        val mac = NextNav.pendingAuthKeyMac
        val nm = NextNav.pendingAuthKeyName.ifEmpty { mac }
        MochiDialog(
            visible = true,
            onDismissRequest = { NextNav.pendingAuthKey = "" },
            title = context.getString(R.string.authkey_clipboard_title),
            message = context.getString(R.string.authkey_clipboard_msg, key, nm),
            actions = persistentListOf(
                MochiDialogAction(context.getString(R.string.cancel), MochiDialogActionRole.Cancel) {
                    NextNav.pendingAuthKey = ""
                },
                MochiDialogAction(context.getString(R.string.authkey_connect), MochiDialogActionRole.Primary) {
                    val dev = NextLinkManager.getRemoteDevice(mac)
                    if (dev != null) {
                        val sp = NextLinkManager.prefs()
                        sp.saveAuthKey(mac, key)
                        NextNav.pendingAuthKey = ""
                        NextLinkManager.stopScan()
                        NextLinkManager.connect(dev, key)
                    }
                },
            ),
        )
    }
}

// ==================== 设备信息页 ====================

@Composable
fun DeviceInfoPage() {
    val context = LocalContext.current
    val entry = NextLinkManager.entryFor(NextLinkManager.activeMac)
    var info by remember { mutableStateOf<cn.b4qaq.simplefetchdroid.proto.Wear.DeviceInfo?>(null) }
    var battery by remember { mutableIntStateOf(entry?.batteryValue ?: -1) }
    var storage by remember { mutableStateOf<cn.b4qaq.simplefetchdroid.proto.Wear.StorageInfo?>(null) }
    var revealed by remember { mutableStateOf(setOf<String>()) }
    val scheme = NextNav.themeController?.currentColorScheme()
        ?: darkColorScheme(Color(0xFF3D7DFE))
    val session: DeviceSession? = entry?.session

    LaunchedEffect(Unit) {
        val s = session ?: return@LaunchedEffect
        Thread {
            try {
                val i = s.queryDeviceInfo(8000)
                val b = s.queryBatteryInfo(8000)
                val st = try { s.queryStorageInfo(8000) } catch (_: Exception) { null }
                info = i; battery = b; storage = st
            } catch (_: Exception) { }
        }.start()
    }

    fun mask(raw: String): String =
        if (raw.isEmpty()) context.getString(R.string.devinfo_unknown)
        else "*".repeat(minOf(raw.length, 24))
    fun copyIfAny(text: String) {
        if (text.isEmpty() || text == context.getString(R.string.devinfo_unknown)) return
        val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
            as? android.content.ClipboardManager ?: return
        cm.setPrimaryClip(android.content.ClipData.newPlainText("SimpleFetchDroid", text))
        android.widget.Toast.makeText(context, R.string.devinfo_copied, android.widget.Toast.LENGTH_SHORT).show()
    }
    fun display(key: String, raw: String, sensitive: Boolean): String =
        if (raw.isEmpty()) context.getString(R.string.devinfo_unknown)
        else if (sensitive && !revealed.contains(key)) mask(raw) else raw

    val nameRaw = NextLinkManager.activeName().ifEmpty { entry?.name.orEmpty() }
    val macRaw = entry?.mac.orEmpty()
    val transportRaw = entry?.transportKind.orEmpty()
    val modelRaw = info?.model.orEmpty()
    val fwRaw = info?.firmwareVersion.orEmpty()
    val serialRaw = info?.serialNumber?.trim().orEmpty()
    val authRaw = session?.authKeyHex.orEmpty()
    val batteryRaw = if (battery >= 0) "$battery%" else ""
    val storageRaw = if (storage != null)
        "${storage!!.used / 1024 / 1024} MB / ${storage!!.total / 1024 / 1024} MB" else ""

    /** 与主线 DeviceInfoActivity.addField 一致：敏感项点击切换明文，长按任意项复制完整值；全宽显示不截断。 */
    fun ui.feice.mochi.list.MochiListSectionScope.infoRow(
        key: String, label: String, raw: String, sensitive: Boolean = false,
    ) {
        row(key) {
            MochiWideValueRow(
                title = label,
                value = display(key, raw, sensitive),
                onClick = {
                    if (sensitive) {
                        revealed = if (revealed.contains(key)) revealed - key else revealed + key
                    } else {
                        copyIfAny(raw)
                    }
                },
                onLongClick = { copyIfAny(raw) },
            )
        }
    }

    MochiLazyLargeTitleScaffold(
        title = context.getString(R.string.devinfo_title),
        listState = NextNav.listStateFor("deviceinfo"),
        navigationIcon = { NextBackButton { NextNav.pop() } },
    ) {
        mochiListSection(key = "device") {
            infoRow("name", context.getString(R.string.devinfo_name), nameRaw)
            infoRow("model", context.getString(R.string.devinfo_model), modelRaw)
            infoRow("fw", context.getString(R.string.devinfo_firmware), fwRaw)
            infoRow("battery", context.getString(R.string.devinfo_battery), batteryRaw)
            if (storageRaw.isNotEmpty()) infoRow("storage", context.getString(R.string.devinfo_storage), storageRaw)
        }
        mochiListSection(key = "identity") {
            infoRow("serial", context.getString(R.string.devinfo_serial), serialRaw, sensitive = true)
            infoRow("mac", context.getString(R.string.devinfo_address), macRaw)
            infoRow("transport", "传输方式", transportRaw)
            infoRow("auth", context.getString(R.string.devinfo_authkey), authRaw, sensitive = true)
        }
        mochiListSection(key = "hint") {
            row("hint") {
                ui.feice.mochi.basic.Text(
                    context.getString(R.string.devinfo_hint),
                    color = scheme.onSurfaceVariant,
                    style = androidx.compose.ui.text.TextStyle(fontSize = 12.sp),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
        }
    }
}

// ==================== 应用内 WebView 页（教程 / 提取器，与主线 WebActivity 同逻辑） ====================

/** 内置文件选择器默认定位目录（与主线 WebActivity.WEARABLELOG_DIR 一致）。 */
private val WEARABLELOG_DIR =
    android.os.Environment.getExternalStorageDirectory().absolutePath + "/Download/wearablelog"

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebShellPage(title: String, url: String) {
    val context = LocalContext.current
    var current by remember { mutableStateOf(url) }
    var onLocalExtractor by remember { mutableStateOf(false) }
    var doneReadEnabled by remember { mutableStateOf(false) }
    var filePicker by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    var webRef by remember { mutableStateOf<WebView?>(null) }

    // 与主线 WebActivity.REQ_BUILTIN_PICKER 一致：打开自带文件选择器并定位 /Download/wearablelog
    val builtinPick = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val uriStr = if (res.resultCode == android.app.Activity.RESULT_OK)
            res.data?.getStringExtra(cn.b4qaq.simplefetchdroid.ui.FilePickerActivity.EXTRA_RESULT_URI)
        else null
        val results = if (uriStr.isNullOrEmpty()) null else arrayOf(Uri.parse(uriStr))
        filePicker?.onReceiveValue(results)
        filePicker = null
    }
    val systemPick = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        filePicker?.onReceiveValue(if (uri != null) arrayOf(uri) else null)
        filePicker = null
    }
    val isAuthKeyTutorial = title.contains("AuthKey") || url.contains("AuthKey")

    LaunchedEffect(onLocalExtractor) {
        if (onLocalExtractor) {
            doneReadEnabled = false
            kotlinx.coroutines.delay(5000)
            doneReadEnabled = true
            android.widget.Toast.makeText(context, R.string.web_done_read_hint, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    fun openLocalExtractor() {
        onLocalExtractor = true
        current = "file:///android_asset/authkey_extractor.html"
        webRef?.loadUrl(current)
    }

    fun readClipboardKeyAndReturn() {
        val cb = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
            as? android.content.ClipboardManager
        val raw = cb?.primaryClip?.getItemAt(0)?.text?.toString()
        if (raw == null) {
            android.widget.Toast.makeText(context, R.string.web_clipboard_empty, android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        val key = raw.trim().replace(Regex("0[xX]"), "")
        if (key.matches(Regex("[0-9a-fA-F]{32}"))) {
            NextNav.pendingAuthKey = key
            NextNav.pop()
        } else {
            android.widget.Toast.makeText(context, R.string.authkey_clipboard_error, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    // 与主线 WebActivity 一致：AuthKey 教程 / 提取器全屏显示，操作按钮固定在底部
    val scheme = NextNav.themeController?.currentColorScheme()
        ?: darkColorScheme(Color(0xFF3D7DFE))
    val bottomInset = with(LocalDensity.current) { WindowInsets.systemBars.getBottom(this).toDp() }
    Box(Modifier.fillMaxSize().background(scheme.surface)) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                NextBackButton { NextNav.pop() }
                ui.feice.mochi.basic.Text(
                    title,
                    color = scheme.onSurface,
                    modifier = Modifier.padding(horizontal = 10.dp),
                )
            }
            AndroidView(
                factory = {
                    WebView(it).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.allowFileAccess = true
                        settings.allowContentAccess = true
                        // 允许 file:// 提取器页读取外部存储选中的文件
                        settings.allowFileAccessFromFileURLs = true
                        settings.allowUniversalAccessFromFileURLs = true
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        settings.setSupportZoom(true)
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false
                        settings.cacheMode = WebSettings.LOAD_DEFAULT
                        // 伪装为 Chrome 移动端 UA，避免语雀等站点对 WebView 的拦截（与主线 WebActivity 一致）
                        settings.userAgentString =
                            "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                            "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                        webViewClient = WebViewClient()
                        webChromeClient = object : WebChromeClient() {
                            override fun onShowFileChooser(
                                wv: WebView,
                                callback: ValueCallback<Array<Uri>>,
                                params: WebChromeClient.FileChooserParams,
                            ): Boolean {
                                filePicker?.onReceiveValue(null)
                                filePicker = callback
                                if (onLocalExtractor) {
                                    // 提取器页：转内置文件选择器，直接定位到 /Download/wearablelog
                                    val fp = android.content.Intent(
                                        context,
                                        cn.b4qaq.simplefetchdroid.ui.FilePickerActivity::class.java,
                                    )
                                    fp.putExtra(
                                        cn.b4qaq.simplefetchdroid.ui.FilePickerActivity.EXTRA_ROOT,
                                        WEARABLELOG_DIR,
                                    )
                                    builtinPick.launch(fp)
                                } else {
                                    systemPick.launch("*/*")
                                }
                                return true
                            }
                        }
                        loadUrl(current)
                    }.also { webRef = it }
                },
                update = { if (it.url != current) it.loadUrl(current) },
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
            if (isAuthKeyTutorial) {
                Column(
                    Modifier.fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .padding(bottom = bottomInset),
                ) {
                    if (!onLocalExtractor) {
                        MochiButton(onClick = { openLocalExtractor() }, modifier = Modifier.fillMaxWidth()) {
                            ui.feice.mochi.basic.Text(context.getString(R.string.web_done_button))
                        }
                    } else {
                        MochiButton(
                            onClick = { readClipboardKeyAndReturn() },
                            enabled = doneReadEnabled,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            ui.feice.mochi.basic.Text(context.getString(R.string.web_done_read_button))
                        }
                    }
                }
            }
        }
    }
}
