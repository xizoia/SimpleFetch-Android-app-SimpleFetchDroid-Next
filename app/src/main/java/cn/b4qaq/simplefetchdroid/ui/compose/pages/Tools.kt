package cn.b4qaq.simplefetchdroid.ui.compose.pages

import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.b4qaq.simplefetchdroid.R
import cn.b4qaq.simplefetchdroid.canopus.CanopusClient
import cn.b4qaq.simplefetchdroid.canopus.CoronaPackage
import cn.b4qaq.simplefetchdroid.canopus.FileDropClient
import cn.b4qaq.simplefetchdroid.canopus.WsBridgeClient
import cn.b4qaq.simplefetchdroid.device.DeviceSession
import cn.b4qaq.simplefetchdroid.install.ResourceInstaller
import cn.b4qaq.simplefetchdroid.proto.Wear
import cn.b4qaq.simplefetchdroid.sf.SfBridge
import cn.b4qaq.simplefetchdroid.ui.compose.NextBackButton
import cn.b4qaq.simplefetchdroid.ui.compose.NextLinkManager
import cn.b4qaq.simplefetchdroid.ui.compose.NextNav
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiSegmentedControl
import ui.feice.mochi.basic.MochiDownloadButton
import ui.feice.mochi.basic.MochiDownloadState
import ui.feice.mochi.basic.MochiLogView
import ui.feice.mochi.basic.MochiLogViewColors
import ui.feice.mochi.basic.MochiTextField
import ui.feice.mochi.basic.Text
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.mochiListSection
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold
import ui.feice.mochi.theme.darkColorScheme
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.Executors

private val pool = Executors.newCachedThreadPool()

private fun toast(context: android.content.Context, s: String) =
    Toast.makeText(context, s, Toast.LENGTH_SHORT).show()

/** 二级页面左上角返回键。 */
@Composable
private fun NextBackIcon() { NextBackButton { NextNav.pop() } }

/** 与 SF DeviceManageActivity.pill 一致的操作按钮。 */
@Composable
private fun ActionButton(label: String, danger: Boolean = false, onClick: () -> Unit) {
    val scheme = NextNav.themeController?.currentColorScheme() ?: darkColorScheme(Color(0xFF3D7DFE))
    val bg = if (danger) Color(0xFFC62828) else scheme.primaryContainer
    val fg = if (danger) Color.White else scheme.onPrimaryContainer
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(label, color = fg, style = TextStyle(fontSize = 11.sp))
    }
}

/** 自动选中当前已连接的设备；设备列表变化时（掉线 / 切换）自动纠正。 */
@Composable
private fun autoSelectTarget(state: MutableState<String>) {
    val rev = NextLinkManager.rev
    LaunchedEffect(rev) {
        val online = NextLinkManager.entriesList().filter { it.session.isAuthed() }
        when {
            online.isEmpty() -> if (state.value.isNotEmpty()) state.value = ""
            state.value.isEmpty() || online.none { it.mac == state.value } -> {
                state.value = when {
                    online.any { it.mac == NextLinkManager.activeMac } -> NextLinkManager.activeMac
                    else -> online[0].mac
                }
            }
        }
    }
}

/** 目标设备选择 section（单选，自动选中当前已连接设备）。 */
private fun androidx.compose.foundation.lazy.LazyListScope.deviceTargetSection(selectedMac: String, onSelect: (String) -> Unit) {
    val entries = NextLinkManager.entriesList().filter { it.session.isAuthed() }
    mochiListSection(key = "target") {
        for (e in entries) {
            row("t_" + e.mac) {
                MochiListRow(
                    title = e.name,
                    subtitle = e.mac,
                    trailing = { Text(if (e.mac == selectedMac) "✓" else "") },
                    onClick = { onSelect(e.mac) },
                )
            }
        }
    }
}

private fun sessionFor(mac: String): DeviceSession? = NextLinkManager.entryFor(mac)?.session

// ==================== 文件投送（file_drop v2） ====================

@Composable
fun FileDropPage() {
    val context = LocalContext.current
    val targetState = remember { mutableStateOf("") }
    autoSelectTarget(targetState)
    var selectedMac by targetState
    var reliable by remember { mutableStateOf(false) }
    var speed by remember { mutableIntStateOf(FileDropClient.SPEED_FAST) }
    var deleteName by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val logs = remember { mutableStateListOf<String>() }
    val abort = remember { AtomicBoolean(false) }

    fun appendLog(l: String) { logs.add(l); while (logs.size > 300) logs.removeAt(0) }

    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || selectedMac.isEmpty()) return@rememberLauncherForActivityResult
        val s = sessionFor(selectedMac)
        if (s == null || !s.isAuthed() || !s.canopusAvailable()) {
            toast(context, "Canopus 未就绪"); return@rememberLauncherForActivityResult
        }
        try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
            val name = FileDropClient.sanitizeName(uri.lastPathSegment ?: "file.bin")
            busy = true; abort.set(false)
            appendLog("开始发送: $name（${bytes.size} 字节，${if (reliable) "可靠" else "极速"}模式）")
            val rel = reliable; val spd = speed
            pool.execute {
                try {
                    FileDropClient.send(s, name, bytes, 20000, abort, rel, spd,
                        object : FileDropClient.Progress {
                            override fun onProgress(phase: String?, sentBytes: Int, totalBytes: Int, sentFrames: Int, totalFrames: Int, detail: String?) {
                                appendLog("[$phase] $sentBytes/$totalBytes" + (if (detail.isNullOrEmpty()) "" else " · $detail"))
                            }
                        })
                } catch (e: Exception) {
                    appendLog("✗ 异常: ${e.message}")
                } finally {
                    busy = false
                }
            }
        } catch (e: Exception) {
            toast(context, "读取文件失败: ${e.message}")
        }
    }

    MochiLazyLargeTitleScaffold(title = "文件投送", listState = NextNav.listStateFor("filedrop"), navigationIcon = { NextBackIcon() }) {
        deviceTargetSection(selectedMac) { selectedMac = it }
        mochiListSection(key = "mode") {
            row("reliable") {
                MochiListRow(
                    title = "可靠模式",
                    trailing = { ui.feice.mochi.basic.MochiSwitch(checked = reliable, onCheckedChange = { reliable = it }) },
                )
            }
            row("speed") {
                MochiListRow(
                    title = "速度档位",
                    trailing = {
                        Text(when (speed) {
                            FileDropClient.SPEED_SLOW -> "慢"
                            FileDropClient.SPEED_MEDIUM -> "中"
                            else -> "快"
                        })
                    },
                    onClick = {
                        speed = when (speed) {
                            FileDropClient.SPEED_SLOW -> FileDropClient.SPEED_MEDIUM
                            FileDropClient.SPEED_MEDIUM -> FileDropClient.SPEED_FAST
                            else -> FileDropClient.SPEED_SLOW
                        }
                    },
                )
            }
            row("pick") {
                MochiListRow(
                    title = if (busy) "发送中…（点此中止）" else "选择文件并发送",
                    onClick = {
                        if (busy) { abort.set(true); appendLog("已请求中止") }
                        else if (selectedMac.isEmpty()) toast(context, "请先选择设备")
                        else pickFile.launch(arrayOf("*/*"))
                    },
                )
            }
        }
        mochiListSection(key = "delete") {
            row("del_name") {
                MochiTextField(
                    value = deleteName,
                    onValueChange = { deleteName = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    placeholder = "设备上的文件名",
                )
            }
            row("del_btn") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                MochiButton(onClick = {
                    val fn = deleteName.trim()
                    if (fn.isEmpty()) { toast(context, "请输入文件名"); return@MochiButton }
                    val s = sessionFor(selectedMac)
                    if (s == null || !s.isAuthed() || !s.canopusAvailable()) { toast(context, "Canopus 未就绪"); return@MochiButton }
                    pool.execute {
                        try {
                            val r = FileDropClient.delete(s, fn, 20000, reliable)
                            appendLog("删除 $fn: $r")
                        } catch (e: Exception) {
                            appendLog("✗ 删除异常: ${e.message}")
                        }
                    }
                }) { Text("删除设备上的文件") }
                }
            }
        }
        mochiListSection(key = "logs") {
            row("loglist") {
                MochiLogView(
                    lines = logs.takeLast(200).toImmutableList(),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    followTail = true,
                )
            }
        }
    }
}

// ==================== WS 消息上屏（ws_bridge） ====================

@Composable
fun WsBridgePage() {
    val context = LocalContext.current
    val targetState = remember { mutableStateOf("") }
    autoSelectTarget(targetState)
    var selectedMac by targetState
    var url by remember { mutableStateOf("ws://") }
    var busy by remember { mutableStateOf(false) }
    val logs = remember { mutableStateListOf<String>() }

    fun appendLog(l: String) { logs.add(l); while (logs.size > 300) logs.removeAt(0) }

    MochiLazyLargeTitleScaffold(title = "WS 消息上屏", listState = NextNav.listStateFor("wsbridge"), navigationIcon = { NextBackIcon() }) {
        deviceTargetSection(selectedMac) { selectedMac = it }
        mochiListSection(key = "ws") {
            row("url") {
                MochiTextField(
                    value = url,
                    onValueChange = { url = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    placeholder = "ws:// 服务器地址",
                )
            }
            row("connect") {
                MochiListRow(
                    title = if (busy) "连接中…" else "连接并转发消息",
                    onClick = {
                        if (busy) return@MochiListRow
                        val s = sessionFor(selectedMac)
                        if (s == null || !s.isAuthed()) { toast(context, "未连接设备"); return@MochiListRow }
                        if (url.trim().isEmpty()) { toast(context, "请输入 ws:// 地址"); return@MochiListRow }
                        busy = true
                        appendLog("连接 $url …")
                        pool.execute {
                            try {
                                val c = WsBridgeClient(s)
                                val r = c.connect(url.trim(), selectedMac, WsBridgeClient.MODULE_ID, 15000)
                                appendLog("连接结果: [${r.phase}] ${r.message}")
                                var n = 0
                                while (n < 300) {
                                    val pr = c.pollOnce(10000)
                                    if (pr != null) appendLog("收到: [${pr.phase}] ${pr.message} (${pr.frames} 帧)")
                                    n++
                                }
                            } catch (e: Exception) {
                                appendLog("✗ 异常: ${e.message}")
                            } finally {
                                busy = false
                            }
                        }
                    },
                )
            }
            row("clear") {
                MochiListRow(
                    title = "清空手环显示",
                    onClick = {
                        val s = sessionFor(selectedMac)
                        if (s == null || !s.isAuthed()) { toast(context, "未连接设备"); return@MochiListRow }
                        pool.execute {
                            try {
                                val c = WsBridgeClient(s)
                                val r = c.clearDisplay(15000)
                                appendLog("清空结果: [${r.phase}] ${r.message}")
                            } catch (e: Exception) {
                                appendLog("✗ 清空异常: ${e.message}")
                            }
                        }
                    },
                )
            }
        }
        mochiListSection(key = "logs") {
            row("loglist") {
                MochiLogView(
                    lines = logs.takeLast(200).toImmutableList(),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    followTail = true,
                )
            }
        }
    }
}

// ==================== 安装资源（快应用 / 表盘 / Canopus 模块，与主线 InstallActivity 队列一致） ====================

private class InstallQueueItem(val name: String, val data: ByteArray) {
    val type: Int = detectType(data)
    companion object {
        const val TYPE_AUTO = 0
        const val TYPE_CANOPUS = 1
        const val TYPE_CORONA = 2
        private fun detectType(d: ByteArray): Int {
            if (d.size >= 262 && "ustar".equals(
                    String(d, 257, 5, java.nio.charset.StandardCharsets.US_ASCII)
                )) return TYPE_CANOPUS
            if (CoronaPackage.inspect(d) != null) return TYPE_CORONA
            return TYPE_AUTO
        }
    }
    fun typeLabel(): String = when (type) {
        TYPE_CANOPUS -> "Canopus模块"
        TYPE_CORONA -> "Corona资源包"
        else -> "快应用/表盘"
    }
}

@Composable
fun InstallPage() {
    val context = LocalContext.current
    val main = remember { Handler(Looper.getMainLooper()) }
    val targetState = remember { mutableStateOf("") }
    autoSelectTarget(targetState)
    val queue = remember { mutableStateListOf<InstallQueueItem>() }
    var installing by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(0) }
    var installIndex by remember { mutableIntStateOf(0) }
    var installTotal by remember { mutableIntStateOf(0) }
    var currentName by remember { mutableStateOf("") }
    var logText by remember { mutableStateOf("") }
    val abort = remember { AtomicBoolean(false) }
    val stopRequested = remember { AtomicBoolean(false) }
    var currentAbort by remember { mutableStateOf<AtomicBoolean?>(null) }

    fun appendLog(line: String?) {
        if (line == null) return
        val run = {
            val sb = StringBuilder(logText).append(line).append('\n')
            if (sb.length > 6000) sb.delete(0, sb.length - 6000)
            logText = sb.toString()
        }
        if (Looper.myLooper() == Looper.getMainLooper()) run() else main.post(run)
    }

    fun toast(s: String) = Toast.makeText(context, s, Toast.LENGTH_SHORT).show()

    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        if (installing) { toast("安装进行中，不能添加文件"); return@rememberLauncherForActivityResult }
        pool.execute {
            var added = 0
            for (uri in uris) {
                try {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    if (bytes == null) {
                        appendLog("读取失败，已跳过：${uri.lastPathSegment}")
                        continue
                    }
                    val name = uri.lastPathSegment ?: "res.bin"
                    main.post { queue.add(InstallQueueItem(name, bytes)) }
                    appendLog("已加入队列：$name（${bytes.size} 字节）")
                    added++
                } catch (e: Exception) {
                    appendLog("读取失败，已跳过：${uri.lastPathSegment}（${e.message}）")
                }
            }
            if (added > 0) main.post { toast("已添加 $added 个文件") }
        }
    }

    fun moveQueue(idx: Int, delta: Int) {
        if (installing) return
        val to = idx + delta
        if (to < 0 || to >= queue.size) return
        val item = queue.removeAt(idx)
        queue.add(to, item)
    }

    fun startInstall() {
        if (installing) return
        if (queue.isEmpty()) { toast(context.getString(R.string.install_no_file)); return }
        val s = sessionFor(targetState.value)
        if (s == null || !s.isAuthed()) { toast(context.getString(R.string.install_not_connected)); return }
        installing = true
        stopRequested.set(false)
        val snapshot = queue.toList()
        val sendDelayMs = NextLinkManager.prefs().installSendDelayMs.toLong()
        pool.execute {
            var okCount = 0
            var failCount = 0
            for ((i, item) in snapshot.withIndex()) {
                if (stopRequested.get()) break
                main.post {
                    progress = 0
                    installIndex = i + 1
                    installTotal = snapshot.size
                    currentName = item.name
                }
                appendLog("==== 安装 ${i + 1}/${snapshot.size}：${item.name} ====")
                val latch = CountDownLatch(1)
                val ok = booleanArrayOf(false)
                val itemAbort = AtomicBoolean(false)
                main.post { currentAbort = itemAbort }
                if (item.type == InstallQueueItem.TYPE_CANOPUS || item.type == InstallQueueItem.TYPE_CORONA) {
                    appendLog("检测到 ${item.typeLabel()}，走 Canopus CPC2 通道")
                    if (!s.canopusAvailable()) {
                        appendLog("✗ 设备不支持 Canopus 或未认证")
                        latch.countDown()
                    } else {
                        try {
                            val cb = object : CanopusClient.Progress {
                                override fun onProgress(value: Double) {
                                    main.post { progress = (value * 100).toInt().coerceIn(0, 100) }
                                }
                            }
                            if (item.type == InstallQueueItem.TYPE_CANOPUS) {
                                val reboot = s.installCanopusModule(item.data, cb)
                                appendLog("✓ 模块安装成功" + (if (reboot) "（设备将重启）" else ""))
                            } else {
                                s.installCoronaPack(item.data, cb)
                                appendLog("✓ Corona 资源包安装成功")
                            }
                            ok[0] = true
                        } catch (e: Throwable) {
                            appendLog("✗ Canopus 安装失败: ${e.message}")
                        }
                        latch.countDown()
                    }
                } else {
                    ResourceInstaller.install(s, item.name, item.data,
                        object : ResourceInstaller.Callback {
                            override fun log(line: String?) { appendLog(line) }
                            override fun progress(percent: Int) { main.post { progress = percent } }
                            override fun done(success: Boolean, message: String?) {
                                ok[0] = success
                                appendLog((if (success) "✓ " else "✗ ") + (message ?: ""))
                                latch.countDown()
                            }
                        }, itemAbort, sendDelayMs)
                }
                try { latch.await() } catch (_: InterruptedException) { itemAbort.set(true); break }
                main.post { currentAbort = null }
                if (ok[0]) okCount++ else failCount++
            }
            main.post {
                installing = false
                appendLog("==== 队列安装结束：成功 $okCount / 失败 $failCount ====")
                toast("队列完成：成功 $okCount，失败 $failCount" +
                    (if (stopRequested.get()) "，已停止" else ""))
            }
        }
    }

    MochiLazyLargeTitleScaffold(title = context.getString(R.string.install_title), listState = NextNav.listStateFor("install"), navigationIcon = { NextBackIcon() }) {
        deviceTargetSection(targetState.value) { targetState.value = it }
        mochiListSection(key = "install_actions") {
            // 四个按钮放进同一个 Column 并留出明确间距，避免列表行高与胶囊按钮高度相撞导致视觉重叠
            row("actions") {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MochiButton(
                        onClick = { pickFiles.launch(arrayOf("*/*")) },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !installing,
                    ) { Text(context.getString(R.string.install_pick_btn)) }
                    MochiButton(
                        onClick = { startInstall() },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !installing && queue.isNotEmpty(),
                    ) { Text(context.getString(R.string.install_start)) }
                    MochiButton(
                        onClick = {
                            stopRequested.set(true)
                            currentAbort?.set(true)
                            appendLog("已请求停止安装，正在中断当前分片发送…")
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = installing,
                    ) { Text(context.getString(R.string.install_stop)) }
                    MochiButton(
                        onClick = { queue.clear(); appendLog("已清空队列") },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !installing && queue.isNotEmpty(),
                    ) { Text(context.getString(R.string.install_queue_clear)) }
                }
            }
        }
        mochiListSection(key = "queue") {
            row("queue_header") {
                MochiListRow(
                    title = context.getString(R.string.install_queue_title),
                    trailing = { Text("${queue.size}") },
                )
            }
            if (queue.isEmpty()) {
                row("queue_empty") { MochiListRow(title = context.getString(R.string.install_queue_empty)) }
            }
            for ((idx, item) in queue.withIndex()) {
                row("q_${idx}_${item.name}") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                        Text("${idx + 1}. ${item.name}  [${item.typeLabel()}, ${item.data.size} B]", style = TextStyle(fontSize = 12.sp))
                        Row(Modifier.padding(top = 4.dp)) {
                            ActionButton("↑ 上移", onClick = { moveQueue(idx, -1) })
                            Spacer(Modifier.width(4.dp))
                            ActionButton("↓ 下移", onClick = { moveQueue(idx, 1) })
                            Spacer(Modifier.width(4.dp))
                            ActionButton("✕ 移除", danger = true, onClick = { if (!installing) queue.removeAt(idx) })
                        }
                    }
                }
            }
        }
        if (installing) {
            mochiListSection(key = "progress") {
                row("progress") {
                    MochiListRow(
                        title = context.getString(R.string.install_queue_progress, installIndex, installTotal, currentName),
                        trailing = { Text("$progress%") },
                    )
                }
            }
        }
        mochiListSection(key = "logs") {
            row("log_header") {
                MochiListRow(
                    title = context.getString(R.string.install_log_title),
                    trailing = {
                        ActionButton(context.getString(R.string.install_clear), onClick = { logText = "" })
                    },
                )
            }
            row("log_window") {
                // 与主线 InstallActivity 同构：240dp 黑底等宽日志窗，使用官方 MochiLogView 跟随末尾
                MochiLogView(
                    lines = (if (logText.isEmpty()) emptyList() else logText.removeSuffix("\n").split('\n'))
                        .toImmutableList(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .height(240.dp),
                    followTail = true,
                    colors = MochiLogViewColors(Color(0xFF000000), Color(0xFFE8EAED)),
                )
            }
        }
    }
}

// ==================== 应用桥接（独立页面，对应 SF 主页 apps_panel） ====================

@Composable
fun AppBridgePage() {
    val context = LocalContext.current
    val rev = NextLinkManager.rev
    var query by remember { mutableStateOf("") }
    var pendingPkg by remember { mutableStateOf("") }
    val entry = NextLinkManager.entryFor(NextLinkManager.activeMac)
    val bridge = NextLinkManager.activeBridge()
    val apps: List<Wear.AppItem> = remember(rev) {
        val map = entry?.apps ?: return@remember emptyList()
        synchronized(map) { map.values.toList() }
    }
    val q = query.trim().lowercase()
    val filtered = apps.filter {
        q.isEmpty() || (it.appName ?: "").lowercase().contains(q) || (it.packageName ?: "").lowercase().contains(q)
    }

    // 握手结束（成功/失败/超时）后结束按钮内转圈
    LaunchedEffect(rev, pendingPkg) {
        if (pendingPkg.isEmpty()) return@LaunchedEffect
        val st = bridge?.getStatus(pendingPkg)
        if (st == SfBridge.Status.CONNECTED || st == SfBridge.Status.FAILED || st == SfBridge.Status.DISCONNECTED) {
            pendingPkg = ""
        }
    }

    MochiLazyLargeTitleScaffold(title = "应用桥接", listState = NextNav.listStateFor("appbridge"), navigationIcon = { NextBackIcon() }) {
        mochiListSection(key = "search") {
            row("search_box") {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MochiTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = "搜索应用",
                    )
                    MochiButton(
                        onClick = { NextLinkManager.activeSession()?.requestAppList() },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("刷新应用列表") }
                }
            }
        }
        mochiListSection(key = "apps") {
            if (filtered.isEmpty()) {
                row("empty") { MochiListRow(title = "暂无快应用") }
            } else {
                for (a in filtered) {
                    val pkg = a.packageName
                    val status = bridge?.getStatus(pkg) ?: SfBridge.Status.DISCONNECTED
                    val spinning = pendingPkg == pkg || status == SfBridge.Status.HANDSHAKING
                    val statusLabel = when {
                        spinning -> context.getString(R.string.handshaking)
                        status == SfBridge.Status.CONNECTED -> "已连接"
                        status == SfBridge.Status.FAILED -> "连接失败"
                        else -> "未连接"
                    }
                    row("app_$pkg") {
                        // 与老版本一致：连接按钮直接显示在快应用名称右侧，不再折叠展开；按钮内加载态保留
                        MochiListRow(
                            title = if (a.appName.isNullOrEmpty()) pkg else a.appName,
                            subtitle = context.getString(R.string.app_meta_line, a.versionCode) + " · " + pkg + " · " + statusLabel,
                            trailing = {
                                MochiDownloadButton(
                                    state = when {
                                        spinning -> MochiDownloadState.Waiting
                                        status == SfBridge.Status.CONNECTED -> MochiDownloadState.Done
                                        else -> MochiDownloadState.Idle
                                    },
                                    label = context.getString(R.string.connect),
                                    doneLabel = context.getString(R.string.disconnect),
                                    onClick = {
                                        if (NextLinkManager.activeBridge() == null) return@MochiDownloadButton
                                        val mac = NextLinkManager.activeMac
                                        when (status) {
                                            SfBridge.Status.CONNECTED -> {
                                                NextLinkManager.disconnectApp(mac, pkg)
                                            }
                                            SfBridge.Status.HANDSHAKING -> { }
                                            else -> {
                                                pendingPkg = pkg
                                                NextLinkManager.entryFor(mac)?.autoBridgePkgs?.add(pkg)
                                                NextLinkManager.connectApp(mac, pkg)
                                            }
                                        }
                                    },
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

// ==================== 应用与表盘管理（与 SF DeviceManageActivity 一致：分类 + 操作按钮） ====================

@Composable
fun ManagePage() {
    val context = LocalContext.current
    var category by remember { mutableIntStateOf(0) } // 0=表盘 1=应用 2=模块
    var watchfaces by remember { mutableStateOf(listOf<Wear.WatchfaceItem>()) }
    var apps by remember { mutableStateOf(listOf<Wear.AppItem>()) }
    var modules by remember { mutableStateOf<List<cn.b4qaq.simplefetchdroid.canopus.CpcProtocol.ModuleInfo>?>(null) }
    var busy by remember { mutableStateOf(false) }

    val entry = NextLinkManager.entryFor(NextLinkManager.activeMac)
    val session = entry?.session

    fun loadAll() {
        val s = session ?: return
        busy = true
        pool.execute {
            try {
                val w = s.queryWatchfaceList(8000)
                val a = s.queryAppList(8000)
                val m = try {
                    if (s.canopusAvailable()) s.queryModules(8000) else null
                } catch (_: Exception) { null }
                watchfaces = w; apps = a; modules = m
            } catch (e: Exception) {
                toast(context, "查询失败: ${e.message}")
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(Unit) { loadAll() }

    fun doAction(work: () -> Boolean) {
        busy = true
        pool.execute {
            try {
                val ok = work()
                toast(context, if (ok) "操作成功" else "操作失败")
                if (ok) loadAll()
            } catch (e: Exception) {
                toast(context, "操作失败: ${e.message}")
            } finally {
                busy = false
            }
        }
    }

    MochiLazyLargeTitleScaffold(title = "应用与表盘", listState = NextNav.listStateFor("manage"), navigationIcon = { NextBackIcon() }) {
        mochiListSection(key = "tabs") {
            row("refresh") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                    MochiButton(onClick = { loadAll() }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (busy) "处理中…" else "刷新列表")
                    }
                }
            }
            row("category") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                    MochiSegmentedControl(
                        selectedIndex = category,
                        onSelect = { category = it },
                        items = persistentListOf("表盘", "应用", "模块"),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        if (category == 0) {
            mochiListSection(key = "wfs") {
                for (w in watchfaces) {
                    row("wf_" + w.id) {
                        MochiListRow(
                            title = if (w.name.isNullOrEmpty()) w.id else w.name,
                            subtitle = "ID: ${w.id} · v${w.versionCode}",
                            trailing = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    ActionButton(
                                        label = if (w.current) "当前" else "切换",
                                        onClick = {
                                            if (w.current) {
                                                toast(context, "已是当前表盘")
                                            } else {
                                                val s = session ?: return@ActionButton
                                                doAction { s.setWatchface(w.id) }
                                            }
                                        },
                                    )
                                    if (w.canRemove) {
                                        androidx.compose.foundation.layout.Spacer(Modifier.padding(horizontal = 3.dp))
                                        ActionButton(
                                            label = "删除", danger = true,
                                            onClick = {
                                                val s = session ?: return@ActionButton
                                                doAction { s.removeWatchface(w.id, 8000) }
                                            },
                                        )
                                    }
                                }
                            },
                        )
                    }
                }
            }
        } else if (category == 1) {
            mochiListSection(key = "apps") {
                for (a in apps) {
                    row("app_" + a.packageName) {
                        MochiListRow(
                            title = if (a.appName.isNullOrEmpty()) a.packageName else a.appName,
                            subtitle = a.packageName,
                            trailing = {
                                if (a.canRemove) {
                                    ActionButton(
                                        label = "卸载", danger = true,
                                        onClick = {
                                            val s = session ?: return@ActionButton
                                            doAction { s.uninstallQuickApp(a.packageName) }
                                        },
                                    )
                                }
                            },
                        )
                    }
                }
            }
        } else {
            mochiListSection(key = "modules") {
                val mods = modules
                if (mods == null) {
                    row("unsupported") { MochiListRow(title = "设备不支持 Canopus 模块") }
                } else {
                    for (m in mods) {
                        row("mod_" + m.moduleId) {
                            val enabled = m.isEnabled()
                            MochiListRow(
                                title = m.moduleId,
                                subtitle = "${m.version} · ${if (enabled) "已启用" else "已停用"}",
                                trailing = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        ActionButton(
                                            label = if (enabled) "停用" else "启用",
                                            onClick = {
                                                val s = session ?: return@ActionButton
                                                doAction { s.setModuleEnabled(m.moduleId, !enabled, 10000); true }
                                            },
                                        )
                                        androidx.compose.foundation.layout.Spacer(Modifier.padding(horizontal = 3.dp))
                                        ActionButton(
                                            label = "卸载", danger = true,
                                            onClick = {
                                                val s = session ?: return@ActionButton
                                                doAction { s.removeModule(m.moduleId, 10000); true }
                                            },
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

// ==================== 设备日志（与主线 LogsActivity 一致：闪退日志 / 本应用日志 / 手环日志） ====================

@Composable
fun LogsPage() {
    val context = LocalContext.current
    var logKind by remember { mutableIntStateOf(0) } // 0=手环日志 1=闪退日志 2=本应用日志
    var logText by remember { mutableStateOf("") }
    var lastSavedUri by remember { mutableStateOf<android.net.Uri?>(null) }

    fun loadBand() {
        logKind = 0
        logText = try { cn.b4qaq.simplefetchdroid.util.BandLogger.read(context) } catch (_: Exception) { "" }
    }

    LaunchedEffect(Unit) { loadBand() }

    /** 读取结果直接替换原有的手环日志栏，不再新增独立日志窗。 */
    fun readAsync(kind: Int) {
        logText = "读取中…"
        pool.execute {
            val text = when (kind) {
                1 -> readCrashLogsText(context)
                2 -> readAppLogsText(context)
                else -> try { cn.b4qaq.simplefetchdroid.util.BandLogger.read(context) } catch (_: Exception) { "" }
            }
            Handler(Looper.getMainLooper()).post {
                logKind = kind
                logText = text
                if (kind != 0) toast(context, context.getString(
                    if (kind == 1) R.string.log_ready_crash else R.string.log_ready_app
                ))
            }
        }
    }

    /** 与主线 LogsActivity.saveLogs 一致：保存到「下载」目录（MediaStore，无需存储权限）。 */
    fun saveLogs(): android.net.Uri? {
        val text = logText
        if (text.isEmpty()) { toast(context, context.getString(R.string.log_empty)); return null }
        val ts = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US).format(java.util.Date())
        val name = "SimpleFetchDroid_log_$ts.txt"
        val uri: android.net.Uri? = if (android.os.Build.VERSION.SDK_INT >= 29) {
            val cv = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Downloads.DISPLAY_NAME, name)
                put(android.provider.MediaStore.Downloads.MIME_TYPE, "text/plain")
                put(android.provider.MediaStore.Downloads.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS)
            }
            try {
                context.contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv)
            } catch (_: Exception) { null }
        } else {
            val dir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
            if (!dir.exists()) dir.mkdirs()
            val f = java.io.File(dir, name)
            try { android.net.Uri.fromFile(f) } catch (_: Exception) { null }
        }
        if (uri == null) { toast(context, "保存失败：无法创建文件"); return null }
        return try {
            context.contentResolver.openOutputStream(uri)?.use { os ->
                os.write(text.toByteArray(Charsets.UTF_8))
            }
            lastSavedUri = uri
            toast(context, context.getString(R.string.log_saved, name))
            uri
        } catch (e: Exception) {
            toast(context, context.getString(R.string.log_read_fail, e.message ?: ""))
            null
        }
    }

    fun shareLogs() {
        val uri = lastSavedUri ?: saveLogs() ?: return
        val share = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_STREAM, uri)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try { context.startActivity(android.content.Intent.createChooser(share, context.getString(R.string.log_share_title))) }
        catch (e: Exception) { toast(context, context.getString(R.string.log_read_fail, e.message ?: "")) }
    }

    MochiLazyLargeTitleScaffold(title = "设备日志", listState = NextNav.listStateFor("logs"), navigationIcon = { NextBackIcon() }) {
        mochiListSection(key = "read") {
            row("read_crash") {
                MochiListRow(title = context.getString(R.string.log_read_crash), trailing = { Text(if (logKind == 1) "✓" else "") }, onClick = { readAsync(1) })
            }
            row("read_app") {
                MochiListRow(title = context.getString(R.string.log_read_app), trailing = { Text(if (logKind == 2) "✓" else "") }, onClick = { readAsync(2) })
            }
            row("read_band") {
                MochiListRow(title = context.getString(R.string.log_read_band), trailing = { Text(if (logKind == 0) "✓" else "") }, onClick = { loadBand() })
            }
        }
        // 仅保留一个日志栏：读取闪退/应用日志时直接替换掉手环日志内容
        mochiListSection(key = "log") {
            row("content") {
                MochiLogView(
                    lines = (if (logText.isEmpty()) listOf(context.getString(R.string.log_band_empty))
                            else logText.lines().takeLast(600).map { it.ifEmpty { " " } }).toImmutableList(),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    followTail = logKind == 0,
                )
            }
        }
        mochiListSection(key = "actions") {
            row("share") {
                MochiListRow(title = context.getString(R.string.log_share), chevron = true, onClick = { shareLogs() })
            }
            row("save") {
                MochiListRow(title = context.getString(R.string.log_save), chevron = true, onClick = { saveLogs() })
            }
            row("clear") {
                MochiListRow(title = context.getString(R.string.log_clear_all), onClick = {
                    cn.b4qaq.simplefetchdroid.util.BandLogger.clear(context)
                    cn.b4qaq.simplefetchdroid.util.CrashReporter.clearAll(context)
                    lastSavedUri = null
                    loadBand()
                    toast(context, "已清空")
                })
            }
        }
    }
}

/** 与 LogsActivity.readCrashLogs 一致：崩溃文件（新→旧）+ 本进程 logcat。 */
private fun readCrashLogsText(context: android.content.Context): String {
    val sb = StringBuilder("========== 闪退日志（Crash）==========\n")
    val dir = cn.b4qaq.simplefetchdroid.util.CrashReporter.crashDir(context)
    val files = dir.listFiles { _, name -> name.startsWith("crash_") && name.endsWith(".log") }
    if (files.isNullOrEmpty()) {
        sb.append("\n").append(context.getString(R.string.log_crash_none)).append('\n')
    } else {
        for (f in files.sortedByDescending { it.name }) {
            sb.append("\n----- ").append(f.name).append(" -----\n")
            sb.append(readTextFile(f))
        }
    }
    sb.append("\n========== 本进程运行日志（logcat）==========\n")
    sb.append(runOwnLogcat())
    return sb.toString()
}

/** 与 LogsActivity.readAppLogs 一致：应用信息 + 本进程 logcat。 */
private fun readAppLogsText(context: android.content.Context): String {
    val sb = StringBuilder("========== 应用日志（App）==========\n")
    sb.append("应用      : ").append(cn.b4qaq.simplefetchdroid.BuildConfig.APPLICATION_ID)
        .append("  v").append(cn.b4qaq.simplefetchdroid.BuildConfig.VERSION_NAME)
        .append(" (").append(cn.b4qaq.simplefetchdroid.BuildConfig.VERSION_CODE).append(")\n")
    sb.append("\n========== 本进程日志（logcat）==========\n")
    sb.append(runOwnLogcat())
    return sb.toString()
}

private fun runOwnLogcat(): String {
    return try {
        val p = Runtime.getRuntime().exec(
            arrayOf("logcat", "-d", "-v", "time", "--pid", android.os.Process.myPid().toString())
        )
        val sw = java.io.StringWriter()
        p.inputStream.use { ins ->
            val buf = ByteArray(4096)
            var n: Int
            while (ins.read(buf).also { n = it } > 0) {
                sw.write(String(buf, 0, n, Charsets.UTF_8))
            }
        }
        p.waitFor()
        val out = sw.toString()
        if (out.isEmpty()) "（无日志，或系统未授权读取本应用日志）\n" else out
    } catch (e: Exception) {
        "执行失败: ${e.message}\n"
    }
}

private fun readTextFile(f: java.io.File): String = try {
    f.bufferedReader(Charsets.UTF_8).use { it.readText() }
} catch (e: Exception) {
    "读取失败: ${e.message}\n"
}
