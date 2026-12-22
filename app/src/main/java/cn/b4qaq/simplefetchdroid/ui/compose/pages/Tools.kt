package cn.b4qaq.simplefetchdroid.ui.compose.pages

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.b4qaq.simplefetchdroid.canopus.FileDropClient
import cn.b4qaq.simplefetchdroid.canopus.WsBridgeClient
import cn.b4qaq.simplefetchdroid.device.DeviceSession
import cn.b4qaq.simplefetchdroid.install.ResourceInstaller
import cn.b4qaq.simplefetchdroid.proto.Wear
import cn.b4qaq.simplefetchdroid.ui.compose.NextLinkManager
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiTextField
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.mochiListSection
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.Executors

private val pool = Executors.newCachedThreadPool()

private fun toast(context: android.content.Context, s: String) =
    Toast.makeText(context, s, Toast.LENGTH_SHORT).show()

/** 目标设备选择 section（已连接设备列表）。 */
private fun androidx.compose.foundation.lazy.LazyListScope.deviceTargetSection(selectedMac: String, onSelect: (String) -> Unit) {
    val entries = NextLinkManager.entriesList()
    mochiListSection(key = "target") {
        for (e in entries) {
            row("t_" + e.mac) {
                MochiListRow(
                    title = e.name,
                    subtitle = e.mac,
                    trailing = { ui.feice.mochi.basic.Text(if (e.mac == selectedMac) "当前" else "") },
                    onClick = { onSelect(e.mac) },
                )
            }
        }
    
            row("target_note") { MochiListRow(title = "提示", subtitle = (if (entries.isEmpty()) "未连接设备，请先在主页连接手环" else null).toString()) }}
}

private fun sessionFor(mac: String): DeviceSession? = NextLinkManager.entryFor(mac)?.session

// ==================== 文件投送（file_drop v2） ====================

@Composable
fun FileDropPage() {
    val context = LocalContext.current
    var selectedMac by remember { mutableStateOf("") }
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

    MochiLazyLargeTitleScaffold(title = "文件投送") {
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
                        ui.feice.mochi.basic.Text(when (speed) {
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
        
            row("mode_note") { MochiListRow(title = "提示", subtitle = ("可靠模式：断点续传 / NACK 重传 / 完成确认；极速模式：v1 行为").toString()) }}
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
                }) { ui.feice.mochi.basic.Text("删除设备上的文件") }
            }
        }
        mochiListSection(key = "logs") {
            row("loglist") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    for (l in logs.takeLast(30)) {
                        ui.feice.mochi.basic.Text(l, modifier = Modifier.padding(vertical = 1.dp))
                    }
                }
            }
        }
    }
}

// ==================== WS 消息上屏（ws_bridge） ====================

@Composable
fun WsBridgePage() {
    val context = LocalContext.current
    var selectedMac by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("ws://") }
    var busy by remember { mutableStateOf(false) }
    val logs = remember { mutableStateListOf<String>() }

    fun appendLog(l: String) { logs.add(l); while (logs.size > 300) logs.removeAt(0) }

    MochiLazyLargeTitleScaffold(title = "WS 消息上屏") {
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
        
            row("ws_note") { MochiListRow(title = "提示", subtitle = ("手环端需安装 ws_bridge AB 插件；total=0 的消息清空手环显示").toString()) }}
        mochiListSection(key = "logs") {
            row("loglist") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    for (l in logs.takeLast(30)) {
                        ui.feice.mochi.basic.Text(l, modifier = Modifier.padding(vertical = 1.dp))
                    }
                }
            }
        }
    }
}

// ==================== 安装资源（快应用 / 表盘 / Canopus 模块） ====================

@Composable
fun InstallPage() {
    val context = LocalContext.current
    var selectedMac by remember { mutableStateOf("") }
    var progress by remember { mutableIntStateOf(-1) }
    var busy by remember { mutableStateOf(false) }
    val logs = remember { mutableStateListOf<String>() }
    val abort = remember { AtomicBoolean(false) }

    fun appendLog(l: String) { logs.add(l); while (logs.size > 300) logs.removeAt(0) }

    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || selectedMac.isEmpty()) return@rememberLauncherForActivityResult
        val s = sessionFor(selectedMac)
        if (s == null || !s.isAuthed()) { toast(context, "未连接设备"); return@rememberLauncherForActivityResult }
        try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
            val name = uri.lastPathSegment ?: "res.bin"
            busy = true; abort.set(false); progress = 0
            val delay = NextLinkManager.prefs().installSendDelayMs.toLong()
            appendLog("安装 $name（${bytes.size} 字节）")
            pool.execute {
                try {
                    val lower = name.lowercase()
                    if (lower.endsWith(".rpk") && s.canopusAvailable()) {
                        // Canopus 模块安装（带进度回调）
                        s.installCanopusModule(bytes, object : cn.b4qaq.simplefetchdroid.canopus.CanopusClient.Progress {
                            override fun onProgress(value: Double) {
                                progress = (value * 100).toInt()
                                appendLog("模块安装进度: ${"%.0f".format(value * 100)}%")
                            }
                        })
                        appendLog("✓ Canopus 模块安装完成")
                        busy = false
                    } else {
                        ResourceInstaller.install(s, name, bytes,
                            object : ResourceInstaller.Callback {
                                override fun log(line: String?) { appendLog(line ?: "") }
                                override fun progress(percent: Int) { progress = percent }
                                override fun done(success: Boolean, message: String?) {
                                    appendLog(if (success) "✓ 安装完成: $message" else "✗ 安装失败: $message")
                                    busy = false
                                }
                            }, abort, delay)
                    }
                } catch (e: Exception) {
                    appendLog("✗ 异常: ${e.message}")
                    busy = false
                }
            }
        } catch (e: Exception) {
            toast(context, "读取文件失败: ${e.message}")
        }
    }

    MochiLazyLargeTitleScaffold(title = "安装资源") {
        deviceTargetSection(selectedMac) { selectedMac = it }
        mochiListSection(key = "install") {
            row("pick") {
                MochiListRow(
                    title = when {
                        busy && progress >= 0 -> "安装中 $progress%"
                        busy -> "安装中…"
                        else -> "选择文件并安装"
                    },
                    onClick = {
                        if (busy) { abort.set(true); appendLog("已请求中止") }
                        else if (selectedMac.isEmpty()) toast(context, "请先选择设备")
                        else pickFile.launch(arrayOf("*/*"))
                    },
                )
            }
        
            row("install_note") { MochiListRow(title = "提示", subtitle = ("支持 .rpk（快应用 / Canopus 模块）、.face / .zip（表盘）；发送延迟在设置页调整").toString()) }}
        mochiListSection(key = "logs") {
            row("loglist") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    for (l in logs.takeLast(30)) {
                        ui.feice.mochi.basic.Text(l, modifier = Modifier.padding(vertical = 1.dp))
                    }
                }
            }
        }
    }
}

// ==================== 应用与表盘管理 ====================

@Composable
fun ManagePage() {
    val context = LocalContext.current
    var watchfaces by remember { mutableStateOf(listOf<Wear.WatchfaceItem>()) }
    var apps by remember { mutableStateOf(listOf<Wear.AppItem>()) }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val entry = NextLinkManager.entryFor(NextLinkManager.activeMac)
    LaunchedEffect(Unit) {
        val s = entry?.session ?: return@LaunchedEffect
        busy = true
        Thread {
            try {
                val w = s.queryWatchfaceList(8000)
                val a = s.queryAppList(8000)
                watchfaces = w; apps = a
            } catch (e: Exception) {
                error = e.message ?: "查询失败"
            } finally {
                busy = false
            }
        }.start()
    }

    fun doAction(work: () -> String) {
        busy = true
        pool.execute {
            try { error = work() } catch (e: Exception) { error = e.message ?: "操作失败" }
            busy = false
        }
    }

    MochiLazyLargeTitleScaffold(title = "应用与表盘") {
        mochiListSection(key = "wfs") {
            row("refresh") {
                MochiListRow(title = if (busy) "处理中…" else "刷新列表", onClick = {
                    val s = entry?.session ?: return@MochiListRow
                    busy = true
                    Thread {
                        try {
                            watchfaces = s.queryWatchfaceList(8000)
                            apps = s.queryAppList(8000)
                            error = ""
                        } catch (e: Exception) {
                            error = e.message ?: "查询失败"
                        }
                        busy = false
                    }.start()
                })
            }
            for (w in watchfaces) {
                row("wf_" + w.id) {
                    MochiListRow(
                        title = (if (w.current) "● " else "") + w.name,
                        subtitle = "表盘 · v${w.versionCode}",
                        trailing = { ui.feice.mochi.basic.Text(if (w.current) "使用中" else "切换 / 删除") },
                        onClick = {
                            val s = entry?.session ?: return@MochiListRow
                            if (w.current) {
                                doAction {
                                    val ok = s.removeWatchface(w.id, 8000)
                                    if (ok) "已删除表盘 ${w.name}" else "删除失败"
                                }
                            } else {
                                doAction {
                                    val ok = s.setWatchface(w.id)
                                    if (ok) "已切换到 ${w.name}" else "切换失败"
                                }
                            }
                        },
                    )
                }
            }
        
            row("wfs_note") { MochiListRow(title = "提示", subtitle = (error.ifEmpty { null }).toString()) }}
        mochiListSection(key = "apps") {
            for (a in apps) {
                row("app_" + a.packageName) {
                    MochiListRow(
                        title = a.appName.ifEmpty { a.packageName },
                        subtitle = "${a.packageName} · v${a.versionCode}",
                        trailing = { ui.feice.mochi.basic.Text(if (a.canRemove) "卸载" else "") },
                        onClick = {
                            val s = entry?.session ?: return@MochiListRow
                            if (!a.canRemove) return@MochiListRow
                            doAction {
                                val ok = s.uninstallQuickApp(a.packageName)
                                if (ok) "已卸载 ${a.appName.ifEmpty { a.packageName }}" else "卸载失败"
                            }
                        },
                    )
                }
            }
        }
    }
}

// ==================== 运行日志 ====================

@Composable
fun LogsPage() {
    val context = LocalContext.current
    val logRev = NextLinkManager.logRev
    var showFile by remember { mutableStateOf(false) }

    MochiLazyLargeTitleScaffold(title = "运行日志") {
        mochiListSection(key = "live") {
            row("live") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    val lines = NextLinkManager.logsSnapshot()
                    for (l in lines.takeLast(60)) {
                        ui.feice.mochi.basic.Text(l, modifier = Modifier.padding(vertical = 1.dp))
                    }
                    if (lines.isEmpty()) ui.feice.mochi.basic.Text("暂无日志")
                }
            }
        
            row("live_note") { MochiListRow(title = "提示", subtitle = (cn.b4qaq.simplefetchdroid.util.BandLogger.file(context).absolutePath).toString()) }}
        mochiListSection(key = "file") {
            row("load") {
                MochiListRow(
                    title = if (showFile) "隐藏日志文件内容" else "加载日志文件内容",
                    onClick = { showFile = !showFile },
                )
            }
            if (showFile) {
                row("content") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        val content = cn.b4qaq.simplefetchdroid.util.BandLogger.read(context)
                        for (l in content.lines().takeLast(200)) {
                            ui.feice.mochi.basic.Text(l.ifEmpty { " " }, modifier = Modifier.padding(vertical = 1.dp))
                        }
                    }
                }
            }
            row("clear") {
                MochiListRow(title = "清空全部日志", onClick = {
                    cn.b4qaq.simplefetchdroid.util.BandLogger.clear(context)
                    cn.b4qaq.simplefetchdroid.util.CrashReporter.clearAll(context)
                    toast(context, "已清空")
                })
            }
        }
    }
}
