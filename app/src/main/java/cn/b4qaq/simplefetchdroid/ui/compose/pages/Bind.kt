package cn.b4qaq.simplefetchdroid.ui.compose.pages

import android.content.ClipData
import android.content.ClipboardManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import cn.b4qaq.simplefetchdroid.R
import cn.b4qaq.simplefetchdroid.sf.SfBridge
import cn.b4qaq.simplefetchdroid.ui.AccountPage
import cn.b4qaq.simplefetchdroid.ui.compose.NextLinkManager
import cn.b4qaq.simplefetchdroid.ui.compose.NextNav
import cn.b4qaq.simplefetchdroid.ui.compose.NextTab
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.Text
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.theme.darkColorScheme
import java.util.Locale

/**
 * 快速绑定到 MingChengAPI 账号：与主线 showBindReadyDialog / startBindFlow 逻辑一致。
 * 先向全部已桥接快应用发送 GET_DEVICEINFO，2 秒后发送 GET_APIKEY，
 * 解析 product / deviceId / serial / APIKEY，四项齐全或 12 秒超时后显示可复制的结果。
 */
@Composable
fun BindDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scheme = NextNav.themeController?.currentColorScheme()
        ?: darkColorScheme(Color(0xFF3D7DFE))
    val main = remember { Handler(Looper.getMainLooper()) }
    var phase by remember { mutableStateOf(0) } // 0=准备 1=进度 2=结果 3=前置条件不满足
    var progressOp by remember { mutableStateOf("") }
    var progressPercent by remember { mutableIntStateOf(0) }
    var blockedReason by remember { mutableStateOf("") }
    var product by remember { mutableStateOf<String?>(null) }
    var deviceId by remember { mutableStateOf<String?>(null) }
    var serial by remember { mutableStateOf<String?>(null) }
    var apiKey by remember { mutableStateOf<String?>(null) }
    var sourceDesc by remember {
        mutableStateOf(context.getString(R.string.bind_source_unknown))
    }
    var secondTask by remember { mutableStateOf<Runnable?>(null) }
    var timeoutTask by remember { mutableStateOf<Runnable?>(null) }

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
        val connected = bridge.getConnectedPackages()
        val desc = StringBuilder()
        val apps = NextLinkManager.entryFor(NextLinkManager.activeMac)?.apps
        for (pkg in connected) {
            if (desc.isNotEmpty()) desc.append('、')
            val app = apps?.get(pkg)
            val nm = if (app != null && !app.appName.isNullOrEmpty()) app.appName else pkg
            desc.append(if (nm == pkg) pkg else "$nm（$pkg）")
        }
        sourceDesc = desc.toString().ifEmpty { context.getString(R.string.bind_source_unknown) }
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
        NextNav.accountTargetUrl = url
        NextNav.bindFlowActive = true
        NextNav.select(NextTab.ACCOUNT.ordinal)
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

    Dialog(onDismissRequest = { stopTasks(); onDismiss() }) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(scheme.surfaceContainer)
                .padding(16.dp),
        ) {
            Text(
                when (phase) {
                    2 -> context.getString(R.string.bind_dialog_title)
                    else -> context.getString(R.string.bind_ready_title)
                },
                color = scheme.onSurface,
                style = androidx.compose.ui.text.TextStyle(
                    fontSize = 18.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                ),
            )
            when (phase) {
                0 -> {
                    Text(
                        context.getString(R.string.bind_ready_msg),
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Text(
                        context.getString(R.string.bind_source_from, sourceDesc),
                        color = scheme.primary,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Row(Modifier.padding(top = 14.dp)) {
                        MochiButton(onClick = { stopTasks(); onDismiss() }) {
                            Text(context.getString(android.R.string.cancel))
                        }
                        Spacer(Modifier.width(8.dp))
                        MochiButton(onClick = { startFlow() }) {
                            Text(context.getString(R.string.bind_ready_ok))
                        }
                    }
                }
                1 -> {
                    Text(
                        context.getString(R.string.bind_source_from, sourceDesc),
                        color = scheme.primary,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Text(
                        progressOp,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    Text(
                        context.getString(R.string.bind_progress_count, gotCount()),
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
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
                    MochiButton(
                        onClick = { stopTasks(); onDismiss() },
                        modifier = Modifier.padding(top = 14.dp),
                    ) { Text(context.getString(R.string.bind_progress_cancel)) }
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
                    for ((label, value) in fields) {
                        MochiListRow(
                            title = label,
                            subtitle = value ?: context.getString(R.string.bind_not_found),
                            onClick = { copyValue(label, value) },
                        )
                    }
                    Text(
                        context.getString(R.string.bind_source_from, sourceDesc),
                        color = scheme.primary,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    Column(Modifier.padding(top = 12.dp)) {
                        MochiButton(
                            onClick = { openBindOneKey() },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(context.getString(R.string.bind_onekey)) }
                        MochiButton(
                            onClick = {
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
                            },
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        ) { Text(context.getString(R.string.bind_copy_all)) }
                        MochiButton(
                            onClick = {
                                stopTasks()
                                NextLinkManager.appendLocalLog(context.getString(R.string.bind_log_open_user))
                                NextNav.accountTargetUrl = AccountPage.DEVICES_URL
                                NextNav.bindFlowActive = true
                                NextNav.select(NextTab.ACCOUNT.ordinal)
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        ) { Text(context.getString(R.string.bind_goto_user)) }
                    }
                }
                else -> {
                    Text(
                        blockedReason,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    MochiButton(
                        onClick = { stopTasks(); onDismiss() },
                        modifier = Modifier.padding(top = 14.dp),
                    ) { Text(context.getString(R.string.bind_got_it)) }
                }
            }
        }
    }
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
