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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import cn.b4qaq.simplefetchdroid.device.DeviceSession
import cn.b4qaq.simplefetchdroid.ui.compose.NextBackButton
import cn.b4qaq.simplefetchdroid.ui.compose.NextLinkManager
import cn.b4qaq.simplefetchdroid.ui.compose.NextMainActivity
import cn.b4qaq.simplefetchdroid.ui.compose.Screen
import cn.b4qaq.simplefetchdroid.ui.compose.NextNav
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiTextField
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

        // 已连接条目
        if (entries.isNotEmpty()) {
            mochiListSection(key = "online") {
                for (e in entries) {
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
        val bondedMap = LinkedHashMap<String, BluetoothDevice>()
        for (d in bonded) {
            val addr = d.address ?: continue
            bondedMap[addr] = d
        }
        val merged = LinkedHashSet<String>().apply {
            addAll(bondedMap.keys)
            addAll(p.savedDeviceMacs)
        }
        val sortedMacs = merged.sortedWith(compareBy<String> { !p.getAuthKey(it).isNullOrEmpty() }
            .thenBy { !bondedMap.containsKey(it) }.thenBy { it })
        val pairedVisible = sortedMacs.filter { mac ->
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

        // 附近广播设备（与主线一致：默认仅显示 Xiaomi / REDMI 或已保存 AuthKey 的设备）
        mochiListSection(key = "nearby") {
            for (f in found) {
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

    // AuthKey 录入：点击设备后以对话框弹出，而不是在页面底部铺开
    if (selectedMac.isNotEmpty()) {
        val nm = p.getDeviceName(selectedMac).ifEmpty { selectedMac }
        Dialog(onDismissRequest = { selectedMac = "" }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(scheme.surfaceContainer)
                    .padding(16.dp),
            ) {
                ui.feice.mochi.basic.Text(
                    "输入 AuthKey",
                    color = scheme.onSurface,
                    style = androidx.compose.ui.text.TextStyle(
                        fontSize = 18.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    ),
                )
                MochiListRow(title = "目标设备", value = nm)
                MochiTextField(
                    value = keyInput,
                    onValueChange = { keyInput = it },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    placeholder = "输入 AuthKey",
                )
                Row(Modifier.padding(top = 14.dp)) {
                    MochiButton(onClick = { selectedMac = "" }) {
                        ui.feice.mochi.basic.Text("取消")
                    }
                    Spacer(Modifier.width(8.dp))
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
                }
                MochiButton(
                    onClick = {
                        NextNav.pendingAuthKeyMac = selectedMac
                        NextNav.pendingAuthKeyName = nm
                        selectedMac = ""
                        NextNav.push(Screen.Web("https://www.yuque.com/xiaozhou-xf0uy/gx8p5n/aatqlffcr3top6x0?#", "AuthKey 教程"))
                    },
                    modifier = Modifier.padding(top = 8.dp),
                ) { ui.feice.mochi.basic.Text("获取 AuthKey（教程）") }
            }
        }
    }

    // 手动输入 MAC 对话框（与主线 showManualMacDialog 一致，校验通过后直连）
    if (showManualMac) {
        Dialog(onDismissRequest = { showManualMac = false }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(scheme.surfaceContainer)
                    .padding(16.dp),
            ) {
                ui.feice.mochi.basic.Text(
                    "手动输入 MAC",
                    color = scheme.onSurface,
                    style = androidx.compose.ui.text.TextStyle(
                        fontSize = 18.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    ),
                )
                MochiTextField(
                    value = macInput,
                    onValueChange = { macInput = it },
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    placeholder = "AA:BB:CC:DD:EE:FF",
                )
                Row(Modifier.padding(top = 14.dp)) {
                    MochiButton(onClick = { showManualMac = false }) {
                        ui.feice.mochi.basic.Text("取消")
                    }
                    Spacer(Modifier.width(8.dp))
                    MochiButton(onClick = {
                        val mac = macInput.trim()
                        if (!mac.matches(Regex("^([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$"))) {
                            android.widget.Toast.makeText(context, R.string.manual_mac_invalid, android.widget.Toast.LENGTH_LONG).show()
                            return@MochiButton
                        }
                        val dev = NextLinkManager.getRemoteDevice(mac)
                        if (dev == null) {
                            android.widget.Toast.makeText(context, "无法获取设备: $mac", android.widget.Toast.LENGTH_SHORT).show()
                            return@MochiButton
                        }
                        showManualMac = false
                        p.saveDeviceName(mac, mac)
                        connectOrAsk(dev, mac)
                    }) { ui.feice.mochi.basic.Text("连接") }
                }
            }
        }
    }

    // 与主线 showUseClipboardKeyDialog 一致：提取器回传剪贴板 AuthKey 后询问是否连接
    if (NextNav.pendingAuthKey.isNotEmpty()) {
        val key = NextNav.pendingAuthKey
        val mac = NextNav.pendingAuthKeyMac
        val nm = NextNav.pendingAuthKeyName.ifEmpty { mac }
        Dialog(onDismissRequest = { NextNav.pendingAuthKey = "" }) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(scheme.surfaceContainer)
                    .padding(16.dp),
            ) {
                ui.feice.mochi.basic.Text(
                    context.getString(R.string.authkey_clipboard_title),
                    color = scheme.onSurface,
                    style = androidx.compose.ui.text.TextStyle(
                        fontSize = 18.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    ),
                )
                ui.feice.mochi.basic.Text(
                    context.getString(R.string.authkey_clipboard_msg, key, nm),
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Row(Modifier.padding(top = 14.dp)) {
                    MochiButton(onClick = { NextNav.pendingAuthKey = "" }) {
                        ui.feice.mochi.basic.Text(context.getString(R.string.cancel))
                    }
                    Spacer(Modifier.width(8.dp))
                    MochiButton(onClick = {
                        val dev = NextLinkManager.getRemoteDevice(mac)
                        if (dev != null) {
                            val sp = NextLinkManager.prefs()
                            sp.saveAuthKey(mac, key)
                            NextNav.pendingAuthKey = ""
                            NextLinkManager.stopScan()
                            NextLinkManager.connect(dev, key)
                        }
                    }) { ui.feice.mochi.basic.Text(context.getString(R.string.authkey_connect)) }
                }
            }
        }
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

    /** 与主线 DeviceInfoActivity.addField 一致：敏感项点击切换明文，长按任意项复制完整值。 */
    fun ui.feice.mochi.list.MochiListSectionScope.infoRow(
        key: String, label: String, raw: String, sensitive: Boolean = false,
    ) {
        row(key) {
            MochiListRow(
                title = label,
                value = display(key, raw, sensitive),
                modifier = Modifier.combinedClickable(
                    onClick = {
                        if (sensitive) {
                            revealed = if (revealed.contains(key)) revealed - key else revealed + key
                        } else {
                            copyIfAny(raw)
                        }
                    },
                    onLongClick = { copyIfAny(raw) },
                ),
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

    MochiLazyLargeTitleScaffold(
        title = title,
        listState = NextNav.listStateFor("webshell"),
        navigationIcon = { NextBackButton { NextNav.pop() } },
    ) {
        mochiListSection(key = "web") {
            row("content") {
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
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
            }
            if (isAuthKeyTutorial) {
                row("tools") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        if (!onLocalExtractor) {
                            MochiButton(onClick = { openLocalExtractor() }) {
                                ui.feice.mochi.basic.Text(context.getString(R.string.web_done_button))
                            }
                        } else {
                            MochiButton(
                                onClick = { readClipboardKeyAndReturn() },
                                enabled = doneReadEnabled,
                            ) {
                                ui.feice.mochi.basic.Text(context.getString(R.string.web_done_read_button))
                            }
                        }
                    }
                }
            }
        }
    }
}
