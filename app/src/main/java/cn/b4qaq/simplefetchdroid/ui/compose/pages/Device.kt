package cn.b4qaq.simplefetchdroid.ui.compose.pages

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.ClipData
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import cn.b4qaq.simplefetchdroid.device.DeviceSession
import cn.b4qaq.simplefetchdroid.ui.compose.NextLinkManager
import cn.b4qaq.simplefetchdroid.ui.compose.NextMainActivity
import cn.b4qaq.simplefetchdroid.ui.compose.Screen
import cn.b4qaq.simplefetchdroid.ui.compose.NextNav
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiTextField
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.mochiListSection
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold

// ==================== 设备连接页 ====================

@SuppressLint("MissingPermission")
@Composable
fun DevicesPage(activity: NextMainActivity) {
    val context = LocalContext.current
    val rev = NextLinkManager.rev
    val logRev = NextLinkManager.logRev

    var selectedMac by remember { mutableStateOf("") }
    var keyInput by remember { mutableStateOf("") }
    var scanAll by remember { mutableStateOf(NextLinkManager.isScanAll()) }
    var bondedCount by remember { mutableIntStateOf(-1) }

    LaunchedEffect(Unit) {
        activity.requestLinkPermissions()
        // 已保存 AuthKey / 已配对设备也进入列表
        NextLinkManager.clearFound()
        bondedCount = 0
    }

    fun connectOrAsk(dev: BluetoothDevice, name: String) {
        val p = NextLinkManager.prefs()
        val key = p.getAuthKey(dev.address)
        if (key.isNotEmpty()) {
            NextLinkManager.stopScan()
            NextLinkManager.connect(dev, key)
        } else {
            selectedMac = dev.address
            keyInput = ""
        }
    }

    MochiLazyLargeTitleScaffold(title = "连接设备") {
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
        
            row("scan_note") { MochiListRow(title = "提示", subtitle = (NextLinkManager.scanError.ifEmpty { null }).toString()) }}

        // 已连接条目
        val entries = NextLinkManager.entriesList()
        if (entries.isNotEmpty()) {
            mochiListSection(key = "online") {
                for (e in entries) {
                    row("e_" + e.mac) {
                        MochiListRow(
                            title = e.name,
                            subtitle = e.mac + " · " + e.transportKind,
                            trailing = {
                                ui.feice.mochi.basic.Text(
                                    when {
                                        e.session.isAuthed() -> "已连接"
                                        e.connecting -> "连接中…"
                                        else -> "断开中"
                                    },
                                )
                            },
                            onClick = { NextLinkManager.disconnect(e.mac, true) },
                        )
                    }
                }
            }
        }

        // 已保存 AuthKey 的设备（可能不在广播范围内）
        val p = NextLinkManager.prefs()
        val savedMacs = p.savedDeviceMacs
        if (savedMacs.isNotEmpty()) {
            mochiListSection(key = "saved") {
                for (mac in savedMacs) {
                    if (entries.any { it.mac == mac }) continue
                    val nm = p.getDeviceName(mac).ifEmpty { mac }
                    row("s_$mac") {
                        MochiListRow(
                            title = nm,
                            subtitle = "$mac · 已保存 AuthKey",
                            trailing = { ui.feice.mochi.basic.Text("未连接") },
                            onClick = {
                                val dev = NextLinkManager.getRemoteDevice(mac)
                                if (dev != null) connectOrAsk(dev, nm)
                            },
                        )
                    }
                }
            }
        }

        // 附近广播设备
        val found = NextLinkManager.foundList()
        mochiListSection(key = "nearby") {
            for (f in found) {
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
        
            row("nearby_note") { MochiListRow(title = "提示", subtitle = (if (found.isEmpty() && NextLinkManager.scanning) "正在扫描，请将手环切换到「连接新手机（可被附近设备扫描）」状态…" else null).toString()) }}

        // AuthKey 录入表单
        if (selectedMac.isNotEmpty()) {
            val nm = p.getDeviceName(selectedMac).ifEmpty { selectedMac }
            mochiListSection(key = "authkey") {
                row("auth_name") { MochiListRow(title = "目标设备", trailing = { ui.feice.mochi.basic.Text(nm) }) }
                row("auth_input") {
                    MochiTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        placeholder = "输入 AuthKey",
                    )
                }
                row("auth_btns") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        MochiButton(onClick = {
                            val key = keyInput.trim().replace(Regex("0[xX]"), "")
                            if (!key.matches(Regex("[0-9a-fA-F]{32}"))) {
                                android.widget.Toast.makeText(context, "AuthKey 格式错误（需 32 位十六进制）", android.widget.Toast.LENGTH_SHORT).show()
                                return@MochiButton
                            }
                            p.saveAuthKey(selectedMac, key)
                            val dev = NextLinkManager.getRemoteDevice(selectedMac)
                            NextLinkManager.stopScan()
                            if (dev != null) NextLinkManager.connect(dev, key)
                            selectedMac = ""
                        }) { ui.feice.mochi.basic.Text("保存并连接") }
                        Row(Modifier.padding(top = 8.dp)) {
                            MochiButton(onClick = {
                                NextNav.push(Screen.Web("https://www.yuque.com/xiaozhou-xf0uy/gx8p5n/aatqlffcr3top6x0?#", "AuthKey 教程"))
                            }) { ui.feice.mochi.basic.Text("获取 AuthKey（教程）") }
                        }
                    }
                }
            
            row("authkey_note") { MochiListRow(title = "提示", subtitle = ("AuthKey 为 32 位十六进制字符串（0x 前缀可省略）").toString()) }}
        }
    }
}

// ==================== 设备信息页 ====================

@Composable
fun DeviceInfoPage() {
    var info by remember { mutableStateOf<cn.b4qaq.simplefetchdroid.proto.Wear.DeviceInfo?>(null) }
    var battery by remember { mutableIntStateOf(-1) }
    var storage by remember { mutableStateOf<cn.b4qaq.simplefetchdroid.proto.Wear.StorageInfo?>(null) }
    var error by remember { mutableStateOf("") }
    val entry = NextLinkManager.entryFor(NextLinkManager.activeMac)
    val session: DeviceSession? = entry?.session

    LaunchedEffect(Unit) {
        val s = session ?: return@LaunchedEffect
        Thread {
            try {
                val i = s.queryDeviceInfo(8000)
                val b = s.queryBatteryInfo(8000)
                val st = try { s.queryStorageInfo(8000) } catch (_: Exception) { null }
                info = i; battery = b; storage = st
            } catch (e: Exception) {
                error = e.message ?: "查询失败"
            }
        }.start()
    }

    fun na(s: String?): String = if (s.isNullOrEmpty()) "—" else s

    MochiLazyLargeTitleScaffold(title = "设备信息") {
        mochiListSection(key = "base") {
            row("name") { MochiListRow(title = "名称", trailing = { ui.feice.mochi.basic.Text(NextLinkManager.activeName().ifEmpty { "—" }) }) }
            row("mac") { MochiListRow(title = "地址", trailing = { ui.feice.mochi.basic.Text(entry?.mac ?: "—") }) }
            row("transport") { MochiListRow(title = "传输方式", trailing = { ui.feice.mochi.basic.Text(entry?.transportKind ?: "—") }) }
            row("model") { MochiListRow(title = "型号", trailing = { ui.feice.mochi.basic.Text(na(info?.model)) }) }
            row("product") { MochiListRow(title = "产品", trailing = { ui.feice.mochi.basic.Text(na(info?.productDevice)) }) }
            row("fw") { MochiListRow(title = "固件版本", trailing = { ui.feice.mochi.basic.Text(na(info?.firmwareVersion)) }) }
            row("serial") { MochiListRow(title = "序列号", trailing = { ui.feice.mochi.basic.Text(na(info?.serialNumber)) }) }
            row("imei") { MochiListRow(title = "IMEI", trailing = { ui.feice.mochi.basic.Text(na(info?.imei)) }) }
            row("battery") { MochiListRow(title = "电量", trailing = { ui.feice.mochi.basic.Text(if (battery >= 0) "$battery%" else "—") }) }
            if (storage != null) {
                val usedMb = storage!!.used / 1024 / 1024
                val totalMb = storage!!.total / 1024 / 1024
                row("storage") {
                    MochiListRow(title = "存储空间", trailing = { ui.feice.mochi.basic.Text("$usedMb MB / $totalMb MB") })
                }
            }
        
            row("base_note") { MochiListRow(title = "提示", subtitle = (error.ifEmpty { null }).toString()) }}
    }
}

// ==================== 应用内 WebView 页（教程 / 提取器） ====================

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebShellPage(title: String, url: String) {
    val context = LocalContext.current
    var current by remember { mutableStateOf(url) }
    val isAuthKeyTutorial = title.contains("AuthKey")

    MochiLazyLargeTitleScaffold(title = title) {
        mochiListSection(key = "web") {
            row("content") {
                AndroidView(
                    factory = {
                        WebView(it).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            webViewClient = WebViewClient()
                            loadUrl(current)
                        }
                    },
                    update = { it.loadUrl(current) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
            }
            if (isAuthKeyTutorial) {
                row("tools") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        MochiButton(onClick = { current = "file:///android_asset/authkey_extractor.html" }) {
                            ui.feice.mochi.basic.Text("打开本地 AuthKey 提取器")
                        }
                        Row(Modifier.padding(top = 8.dp)) {
                            MochiButton(onClick = {
                                val cb = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                val text = cb.primaryClip?.getItemAt(0)?.text?.toString() ?: ""
                                val key = text.trim().replace(Regex("0[xX]"), "")
                                if (key.matches(Regex("[0-9a-fA-F]{32}"))) {
                                    android.widget.Toast.makeText(context, "剪贴板中检测到 AuthKey，请返回连接页粘贴", android.widget.Toast.LENGTH_LONG).show()
                                } else {
                                    android.widget.Toast.makeText(context, "剪贴板中未检测到 32 位 AuthKey", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            }) { ui.feice.mochi.basic.Text("检查剪贴板中的 AuthKey") }
                        }
                    }
                }
            }
        }
    }
}
