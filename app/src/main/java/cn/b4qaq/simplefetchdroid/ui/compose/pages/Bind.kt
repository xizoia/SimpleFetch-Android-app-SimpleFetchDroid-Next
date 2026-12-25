package cn.b4qaq.simplefetchdroid.ui.compose.pages

import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.b4qaq.simplefetchdroid.R
import cn.b4qaq.simplefetchdroid.sf.SfBridge
import cn.b4qaq.simplefetchdroid.ui.AccountPage
import cn.b4qaq.simplefetchdroid.ui.compose.NextLinkManager
import cn.b4qaq.simplefetchdroid.ui.compose.NextNav
import cn.b4qaq.simplefetchdroid.ui.compose.NextTab
import ui.feice.mochi.basic.Text
import ui.feice.mochi.list.MochiListCard
import ui.feice.mochi.list.MochiListRow
import java.util.Locale

/**
 * 快速绑定到 MingChengAPI 账号：与主线 showBindReadyDialog / startBindFlow 逻辑一致。
 * 先向全部已桥接快应用发送 GET_DEVICEINFO，2 秒后发送 GET_APIKEY，
 * 解析 product / deviceId / serial / APIKEY，四项齐全或 12 秒超时后显示可复制的结果。
 */
@Composable
fun BindDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val main = remember { Handler(Looper.getMainLooper()) }
    var phase by remember { mutableStateOf(0) } // 0=准备 1=进度 2=结果 3=前置条件不满足
    var progressOp by remember { mutableStateOf("") }
    var progressPercent by remember { mutableIntStateOf(0) }
    var blockedReason by remember { mutableStateOf("") }
    var product by remember { mutableStateOf<String?>(null) }
    var deviceId by remember { mutableStateOf<String?>(null) }
    var serial by remember { mutableStateOf<String?>(null) }
    var apiKey by remember { mutableStateOf<String?>(null) }
    // 第一页弹窗即按当前已桥接快应用渲染来源，避免明明桥接了应用仍显示「未知」
    var sourceDesc by remember {
        mutableStateOf(resolveBindSource(context))
    }
    var secondTask by remember { mutableStateOf<Runnable?>(null) }
    var timeoutTask by remember { mutableStateOf<Runnable?>(null) }
    // MochiDialogAction 点击后必然回调 onDismissRequest；保留阶段切换时阻止关闭
    var keepOpen by remember { mutableStateOf(false) }

    fun stopTasks() {
        secondTask?.let { main.removeCallbacks(it) }
        timeoutTask?.let { main.removeCallbacks(it) }
        secondTask = null
        timeoutTask = null
        NextLinkManager.onBindMessage = null
    }

    fun gotCount(): Int =
        (if (product != null) 1 else 0) + (if (deviceId != null) 1 else 0) +
            (if (serial != null) 1 else 0) + (if (apiKey != null) 1 else 0)

    fun finishFlow() {
        if (phase != 1) return
        stopTasks()
        if (gotCount() < 4) {
            progressOp = context.getString(R.string.bind_progress_timeout)
            progressPercent = 95
        }
        progressOp = context.getString(R.string.bind_progress_done, gotCount())
        progressPercent = 100
        phase = 2
        NextLinkManager.appendLocalLog(context.getString(R.string.bind_log_show, gotCount()))
    }

    fun handleReply(pkg: String?, text: String?) {
        if (phase != 1 || text == null) return
        try {
            val o = org.json.JSONObject(text.trim())
            val type = o.optString("type", "").uppercase(Locale.ROOT)
            if (type.startsWith("SF_")) return
            val p = jsonFindString(o, "product")
            val d = jsonFindString(o, "deviceId")
            val s = jsonFindString(o, "serial")
            val deviceInfo = type.contains("DEVICEINFO") ||
                (!type.contains("APIKEY") && (p != null || d != null || s != null))
            if (deviceInfo) {
                val got = p != null || d != null || s != null
                if (p != null) product = p
                if (d != null) deviceId = d
                if (s != null) serial = s
                if (got) {
                    val app = NextLinkManager.entryFor(NextLinkManager.activeMac)?.apps?.get(pkg)
                    val nm = if (app != null && !app.appName.isNullOrEmpty()) app.appName else pkg
                    val pk = pkg ?: ""
                    sourceDesc = if (nm.isNullOrEmpty() || nm == pk) pk
                    else "$nm（$pk）"
                    progressOp = context.getString(R.string.bind_progress_device, gotCount())
                    progressPercent = 75
                }
            } else {
                val key = jsonFindApiKey(o)
                if (key != null) {
                    apiKey = key
                    val app = NextLinkManager.entryFor(NextLinkManager.activeMac)?.apps?.get(pkg)
                    val nm = if (app != null && !app.appName.isNullOrEmpty()) app.appName else pkg
                    val pk = pkg ?: ""
                    sourceDesc = if (nm.isNullOrEmpty() || nm == pk) pk
                    else "$nm（$pk）"
                    progressOp = context.getString(R.string.bind_progress_apikey, gotCount())
                    progressPercent = 90
                }
            }
            if (product != null && deviceId != null && serial != null && apiKey != null) {
                finishFlow()
            }
        } catch (_: Exception) {
            NextLinkManager.appendLocalLog(
                context.getString(R.string.bind_log_parse_fail, "JSONException", text.take(160))
            )
        }
    }

    fun sendCommand(type: String, targets: List<String>) {
        val msg = org.json.JSONObject()
        msg.put("type", type)
        msg.put("status", "OK")
        msg.put("data", org.json.JSONObject())
        val bridge = NextLinkManager.activeBridge() ?: return
        for (pkg in targets) {
            bridge.sendJson(pkg, msg)
            NextLinkManager.appendLocalLog(
                context.getString(R.string.bind_log_sent, type, pkg) + "  $msg"
            )
        }
        progressOp = if (type == "GET_DEVICEINFO")
            context.getString(R.string.bind_progress_step1)
        else context.getString(R.string.bind_progress_step3)
        progressPercent = if (type == "GET_DEVICEINFO") 20 else 55
    }

    fun startFlow() {
        val session = NextLinkManager.activeSession()
        val bridge = NextLinkManager.activeBridge()
        if (session == null || !session.isAuthed() || bridge == null) {
            blockedReason = context.getString(R.string.bind_block_no_device)
            phase = 3
            return
        }
        val targets = bridge.getConnectedPackages()
        if (targets.isEmpty()) {
            blockedReason = context.getString(R.string.bind_block_no_app)
            phase = 3
            return
        }
        product = null; deviceId = null; serial = null; apiKey = null
        sourceDesc = resolveBindSource(context)
        NextLinkManager.appendLocalLog(
            context.getString(R.string.bind_log_source, sourceDesc)
        )
        NextLinkManager.appendLocalLog(context.getString(R.string.bind_log_start))
        NextLinkManager.appendLocalLog(
            context.getString(R.string.bind_log_targets, targets.size)
        )
        val activeMac = NextLinkManager.activeMac
        NextLinkManager.onBindMessage = { mac, pkg, text ->
            if (mac == activeMac) main.post { handleReply(pkg, text) }
        }
        phase = 1
        progressOp = context.getString(R.string.bind_progress_step1)
        progressPercent = 10
        sendCommand("GET_DEVICEINFO", targets)
        progressOp = context.getString(R.string.bind_progress_step2)
        progressPercent = 35
        val t2 = Runnable {
            if (phase != 1) return@Runnable
            sendCommand("GET_APIKEY", targets)
        }
        secondTask = t2
        main.postDelayed(t2, 2000)
        val tOut = Runnable { finishFlow() }
        timeoutTask = tOut
        main.postDelayed(tOut, 12000)
    }

    DisposableEffect(Unit) {
        onDispose { stopTasks() }
    }

    /** 与主线 openAccountBindPage 一致：切到账号 Tab 并在常驻 WebView 中加载目标绑定页。 */
    fun openAccountBindPage(url: String) {
        NextNav.bindFlowUrl = url
        NextNav.bindFlowActive = true
        val web = AccountWebHost.web
        if (web != null) {
            // 常驻 WebView 已存在：直接加载目标并取消待打开地址
            NextNav.accountTargetUrl = ""
            AccountWebHost.target(url)
        } else {
            // 账号页尚未组合：由首次组合的 initialUrl 加载目标
            NextNav.accountTargetUrl = url
        }
        NextNav.select(NextTab.ACCOUNT.ordinal)
        // 账号页已挂载但 WebView 尚未完成初始化的兜底
        if (AccountWebHost.web == null) {
            NextNav.accountTargetUrl = url
        }
    }

    /** 一键绑定：与主线 openBindOneKey 一致，拼接 /bind?deviceName=&deviceId=&onlyId= 并在账号 Tab 打开。 */
    fun openBindOneKey() {
        if (product == null || deviceId == null || serial == null) {
            Toast.makeText(context, R.string.bind_onekey_missing, Toast.LENGTH_LONG).show()
            return
        }
        val url = "https://api.b4qaq.cn/bind?deviceName=" + Uri.encode(product) +
                "&deviceId=" + Uri.encode(deviceId) +
                "&onlyId=" + Uri.encode(serial)
        NextLinkManager.appendLocalLog(context.getString(R.string.bind_log_onekey) + url)
        stopTasks()
        openAccountBindPage(url)
        onDismiss()
    }

    fun copyValue(label: String, value: String?) {
        if (value == null) {
            Toast.makeText(context, R.string.bind_copy_empty, Toast.LENGTH_SHORT).show()
            return
        }
        val cb = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as ClipboardManager
        cb.setPrimaryClip(ClipData.newPlainText("MingChengAPI", value))
        Toast.makeText(context, context.getString(R.string.bind_copied, label), Toast.LENGTH_SHORT).show()
    }

    val scheme = NextNav.themeController?.currentColorScheme()
        ?: ui.feice.mochi.theme.darkColorScheme(Color(0xFF3D7DFE))

    // 自绘弹窗（替代 MochiDialog）：MochiDialog 按输入法动画目标值整体上移，输入法在其他
    // 窗口唤起后状态残留时弹窗会永久偏移。本弹窗不读取任何 IME insets，窗口固定
    // ADJUST_NOTHING，无论输入法状态如何都严格居中。
    androidx.compose.ui.window.Dialog(
        onDismissRequest = {
            if (keepOpen) {
                keepOpen = false
            } else {
                stopTasks(); onDismiss()
            }
        },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        val view = androidx.compose.ui.platform.LocalView.current
        androidx.compose.runtime.SideEffect {
            try {
                (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
                    ?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
            } catch (_: Exception) { }
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                ) { if (phase != 1) { stopTasks(); onDismiss() } },
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .padding(horizontal = 28.dp)
                    .widthIn(max = 420.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(scheme.surface)
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null,
                    ) { },
            ) {
                // 标题
                Text(
                    if (phase == 2) context.getString(R.string.bind_dialog_title)
                    else context.getString(R.string.bind_ready_title),
                    style = androidx.compose.ui.text.TextStyle(
                        fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = scheme.onSurface,
                    ),
                    modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 6.dp),
                )
                // 内容区（可滚动，高度上限避免溢出屏幕）
                Column(
                    Modifier
                        .heightIn(max = 440.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 22.dp)
                        .weight(1f, fill = false),
                ) {
                    when (phase) {
                        0 -> {
                            Text(
                                context.getString(R.string.bind_ready_msg),
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                            Text(
                                context.getString(R.string.bind_source_from, sourceDesc),
                                color = scheme.primary,
                                modifier = Modifier.padding(top = 10.dp),
                            )
                        }
                        3 -> Text(
                            blockedReason,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        1 -> {
                            Text(context.getString(R.string.bind_source_from, sourceDesc), color = scheme.primary)
                            Text(progressOp, modifier = Modifier.padding(top = 12.dp))
                            Text(context.getString(R.string.bind_progress_count, gotCount()), modifier = Modifier.padding(top = 4.dp))
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(scheme.surfaceContainerHigh),
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth(progressPercent / 100f)
                                        .height(6.dp)
                                        .background(scheme.primary),
                                )
                            }
                        }
                        2 -> {
                            Text(
                                context.getString(R.string.bind_dialog_hint),
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                            val fields = listOf(
                                context.getString(R.string.bind_label_product) to product,
                                context.getString(R.string.bind_label_device_id) to deviceId,
                                context.getString(R.string.bind_label_serial) to serial,
                                context.getString(R.string.bind_label_apikey) to apiKey,
                            )
                            MochiListCard {
                                for ((label, value) in fields) {
                                    MochiListRow(
                                        title = label,
                                        subtitle = value ?: context.getString(R.string.bind_not_found),
                                        onClick = { copyValue(label, value) },
                                    )
                                }
                            }
                            Text(
                                context.getString(R.string.bind_source_from, sourceDesc),
                                color = scheme.primary,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                }
                // 按钮区
                Column(Modifier.padding(start = 22.dp, end = 22.dp, top = 14.dp, bottom = 16.dp)) {
                    when (phase) {
                        0 -> {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                dialogTextButton(context.getString(R.string.bind_skip), scheme.onSurfaceVariant) {
                                    NextNav.hideBindEntry()
                                    stopTasks(); onDismiss()
                                }
                                Spacer(Modifier.width(20.dp))
                                dialogTextButton(context.getString(android.R.string.cancel), scheme.onSurfaceVariant) {
                                    stopTasks(); onDismiss()
                                }
                                Spacer(Modifier.width(20.dp))
                                dialogTextButton(context.getString(R.string.bind_ready_ok), scheme.primary, bold = true) {
                                    keepOpen = true
                                    startFlow()
                                }
                            }
                        }
                        1 -> {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                dialogTextButton(context.getString(R.string.bind_progress_cancel), scheme.onSurfaceVariant) {
                                    stopTasks(); onDismiss()
                                }
                            }
                        }
                        2 -> {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                dialogTextButton(context.getString(R.string.bind_copy_all), scheme.onSurfaceVariant) {
                                    val all = listOf(
                                        context.getString(R.string.bind_label_product) to product,
                                        context.getString(R.string.bind_label_device_id) to deviceId,
                                        context.getString(R.string.bind_label_serial) to serial,
                                        context.getString(R.string.bind_label_apikey) to apiKey,
                                    ).mapNotNull { it.second }.joinToString("\n")
                                    if (all.isEmpty()) {
                                        Toast.makeText(context, R.string.bind_copy_empty, Toast.LENGTH_SHORT).show()
                                    } else {
                                        val cb = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cb.setPrimaryClip(ClipData.newPlainText("MingChengAPI", all))
                                        Toast.makeText(context, R.string.bind_copied_all, Toast.LENGTH_SHORT).show()
                                    }
                                }
                                Spacer(Modifier.width(20.dp))
                                dialogTextButton(context.getString(R.string.bind_goto_user), scheme.onSurfaceVariant) {
                                    stopTasks()
                                    NextLinkManager.appendLocalLog(context.getString(R.string.bind_log_open_user))
                                    openAccountBindPage(AccountPage.DEVICES_URL)
                                    onDismiss()
                                }
                            }
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                                dialogTextButton(context.getString(R.string.bind_onekey), scheme.primary, bold = true) {
                                    openBindOneKey()
                                }
                            }
                        }
                        else -> {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                dialogTextButton(context.getString(R.string.bind_got_it), scheme.primary, bold = true) {
                                    stopTasks(); onDismiss()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 自绘弹窗的文字按钮（Mochi 风格：无边框、主操作加粗高亮）。 */
@Composable
private fun dialogTextButton(
    label: String,
    color: Color,
    bold: Boolean = false,
    onClick: () -> Unit,
) {
    Text(
        label,
        color = color,
        style = androidx.compose.ui.text.TextStyle(
            fontSize = 15.sp,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        ),
        modifier = Modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(vertical = 8.dp, horizontal = 4.dp),
    )
}

/** 与主线 MainActivity.resolveBindSource 一致：按当前已桥接快应用拼出来源描述。 */
private fun resolveBindSource(context: android.content.Context): String {
    val bridge = NextLinkManager.activeBridge() ?: return context.getString(R.string.bind_source_unknown)
    val targets = bridge.getConnectedPackages()
    if (targets.isEmpty()) return context.getString(R.string.bind_source_unknown)
    val apps = NextLinkManager.entryFor(NextLinkManager.activeMac)?.apps
    val desc = StringBuilder()
    for (pkg in targets) {
        if (desc.isNotEmpty()) desc.append('、')
        val app = apps?.get(pkg)
        val nm = if (app != null && !app.appName.isNullOrEmpty()) app.appName else pkg
        if (nm == pkg) desc.append(pkg) else desc.append(nm).append('（').append(pkg).append('）')
    }
    return desc.toString().ifEmpty { context.getString(R.string.bind_source_unknown) }
}

private fun jsonFindString(node: Any?, key: String): String? {
    val norm = normKey(key)
    when (node) {
        is org.json.JSONObject -> {
            val it = node.keys()
            while (it.hasNext()) {
                val k = it.next()
                val v = node.opt(k)
                if (normKey(k) == norm) {
                    if (v is String && v.isNotEmpty()) return v
                    if (v != null && v !is org.json.JSONObject && v !is org.json.JSONArray) {
                        val s = v.toString()
                        if (s.isNotEmpty() && s != "null") return s
                    }
                }
                jsonFindString(v, key)?.let { return it }
            }
        }
        is org.json.JSONArray -> {
            for (i in 0 until node.length()) {
                jsonFindString(node.opt(i), key)?.let { return it }
            }
        }
    }
    return null
}

private fun normKey(s: String): String =
    s.replace("_", "").replace("-", "").lowercase(Locale.ROOT)

private fun jsonFindApiKey(o: org.json.JSONObject): String? {
    val data = jsonFindString(o, "data")
    if (isPlausibleKey(data)) return data
    for (k in arrayOf("apiKey", "key", "token", "apikey")) {
        val v = jsonFindString(o, k)
        if (isPlausibleKey(v)) return v
    }
    return null
}

private fun isPlausibleKey(s: String?): Boolean =
    s != null && s.length >= 8 && !s.startsWith("{")
