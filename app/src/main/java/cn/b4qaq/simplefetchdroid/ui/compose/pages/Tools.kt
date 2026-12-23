package cn.b4qaq.simplefetchdroid.ui.compose.pages

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.b4qaq.simplefetchdroid.canopus.FileDropClient
import cn.b4qaq.simplefetchdroid.canopus.WsBridgeClient
import cn.b4qaq.simplefetchdroid.device.DeviceSession
import cn.b4qaq.simplefetchdroid.install.ResourceInstaller
import cn.b4qaq.simplefetchdroid.proto.Wear
import cn.b4qaq.simplefetchdroid.ui.compose.NextBackButton
import cn.b4qaq.simplefetchdroid.ui.compose.NextLinkManager
import cn.b4qaq.simplefetchdroid.ui.compose.NextNav
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiTextField
import ui.feice.mochi.basic.Text
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.mochiListSection
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold
import ui.feice.mochi.theme.darkColorScheme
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

/** 目标设备选择 section（已连接设备列表）。 */
private fun androidx.compose.foundation.lazy.LazyListScope.deviceTargetSection(selectedMac: String, onSelect: (String) -> Unit) {
    val entries = NextLinkManager.entriesList()
    mochiListSection(key = "target") {
        for (e in entries) {
            row("t_" + e.mac) {
                MochiListRow(
                    title = e.name,
                    subtitle = e.mac,
                    trailing = { Text(if (e.mac == selectedMac) "当前" else "") },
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

    MochiLazyLargeTitleScaffold(title = "文件投送", navigationIcon = { NextBackIcon() }) {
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
        mochiListSection(key = "logs") {
            row("loglist") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    for (l in logs.takeLast(30)) {
                        Text(l, modifier = Modifier.padding(vertical = 1.dp))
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

    MochiLazyLargeTitleScaffold(title = "WS 消息上屏", navigationIcon = { NextBackIcon() }) {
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
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    for (l in logs.takeLast(30)) {
                        Text(l, modifier = Modifier.padding(vertical = 1.dp))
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

    MochiLazyLargeTitleScaffold(title = "安装资源", navigationIcon = { NextBackIcon() }) {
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
        }
        mochiListSection(key = "logs") {
            row("loglist") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    for (l in logs.takeLast(30)) {
                        Text(l, modifier = Modifier.padding(vertical = 1.dp))
                    }
                }
            }
        }
    }
}

// ==================== 应用桥接（独立页面，对应 SF 主页 apps_panel） ====================

@Composable
fun AppBridgePage() {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    val entry = NextLinkManager.entryFor(NextLinkManager.activeMac)
    val apps: List<Wear.AppItem> = remember {
        val map = entry?.apps ?: return@remember emptyList()
        synchronized(map) { map.values.toList() }
    }
    val q = query.trim().lowercase()
    val filtered = apps.filter {
        q.isEmpty() || (it.appName ?: "").lowercase().contains(q) || (it.packageName ?: "").lowercase().contains(q)
    }

    MochiLazyLargeTitleScaffold(title = "应用桥接", navigationIcon = { NextBackIcon() }) {
        mochiListSection(key = "search") {
            row("input") {
                MochiTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    placeholder = "搜索应用",
                )
            }
        }
        mochiListSection(key = "apps") {
            if (filtered.isEmpty()) {
                row("empty") { MochiListRow(title = "暂无快应用") }
            } else {
                for (a in filtered) {
                    row("app_" + a.packageName) {
                        MochiListRow(
                            title = if (a.appName.isNullOrEmpty()) a.packageName else a.appName,
                            subtitle = a.packageName + " · v${a.versionCode}",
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

    MochiLazyLargeTitleScaffold(title = "应用与表盘", navigationIcon = { NextBackIcon() }) {
        mochiListSection(key = "tabs") {
            row("refresh") {
                MochiButton(onClick = { loadAll() }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Text(if (busy) "处理中…" else "刷新列表")
                }
            }
            row("cats") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    val labels = listOf("表盘", "应用", "模块")
                    for ((idx, label) in labels.withIndex()) {
                        MochiButton(
                            onClick = { category = idx },
                            modifier = Modifier.fillMaxWidth().padding(top = if (idx == 0) 0.dp else 6.dp),
                            enabled = category != idx,
                        ) { Text(label) }
                    }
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

// ==================== 运行日志 ====================

@Composable
fun LogsPage() {
    val context = LocalContext.current
    val logRev = NextLinkManager.logRev
    var showFile by remember { mutableStateOf(false) }

    MochiLazyLargeTitleScaffold(title = "运行日志", navigationIcon = { NextBackIcon() }) {
        mochiListSection(key = "live") {
            row("live") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    val lines = NextLinkManager.logsSnapshot()
                    for (l in lines.takeLast(60)) {
                        Text(l, modifier = Modifier.padding(vertical = 1.dp))
                    }
                    if (lines.isEmpty()) Text("暂无日志")
                }
            }
        }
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
                            Text(l.ifEmpty { " " }, modifier = Modifier.padding(vertical = 1.dp))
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
