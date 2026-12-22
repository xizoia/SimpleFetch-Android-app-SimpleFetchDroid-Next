package cn.b4qaq.simplefetchdroid.ui.compose.pages

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.b4qaq.simplefetchdroid.eclipse.EclipseClient
import cn.b4qaq.simplefetchdroid.eclipse.EternalClient
import cn.b4qaq.simplefetchdroid.ui.compose.NextLinkManager
import ui.feice.mochi.basic.Text
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.mochiListSection
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold

/**
 * Eclipse / Eternal 同步器（Next 精简面板）。
 *
 * 两个同步器的重交互界面（AI 会话浏览 / 天气城市管理）仍在迭代；
 * 面板提供：连接 → 状态 → 核心数据拉取 → 缓存概览 → 清缓存，
 * 底层协议与主线 EclipseClient / EternalClient 完全一致。
 */

private fun stateText(state: Int): String = when (state) {
    2 -> "已就绪"
    1 -> "连接中…"
    else -> "未连接"
}

private fun dumpLogs(logs: List<String>): String = logs.takeLast(20).joinToString("\n")

// ==================== Eclipse 同步器 ====================

@Composable
fun EclipsePage() {
    val context = LocalContext.current
    var mac by remember { mutableStateOf(NextLinkManager.activeMac) }
    var client by remember { mutableStateOf<EclipseClient?>(null) }
    var state by remember { mutableIntStateOf(0) }
    var overview by remember { mutableStateOf("") }
    var sessionsInfo by remember { mutableStateOf("") }
    val logs = remember { mutableStateListOf<String>() }

    fun appendLog(l: String) { logs.add(l); while (logs.size > 200) logs.removeAt(0) }

    fun ensureClient(): EclipseClient? {
        val entry = NextLinkManager.entryFor(mac)
        val s = entry?.session
        if (s == null || !s.isAuthed()) {
            Toast.makeText(context, "未连接设备", Toast.LENGTH_SHORT).show()
            return null
        }
        if (client == null || mac.isEmpty()) {
            EclipseClient.setDebugSink { line -> appendLog(line) }
            client = EclipseClient.forDevice(mac)
        }
        client!!.setStateListener { st -> state = st }
        return client
    }

    fun pullCore() {
        val c = ensureClient() ?: return
        val T = 12000L
        c.getApiKey(T) { ok, st, _ -> appendLog("ApiKey: $ok $st") }
        c.getDeviceInfo(T) { ok, st, _ -> appendLog("DeviceInfo: $ok $st") }
        c.getSettings(T) { ok, st, _ -> appendLog("Settings: $ok $st") }
        c.getFetchAva(T) { ok, st, _ -> appendLog("FetchAva: $ok $st") }
    }

    fun pullSessions() {
        val c = ensureClient() ?: return
        c.getSessionList(20000L) { ok, st, d ->
            if (ok && d is org.json.JSONArray) {
                c.putCacheSessions(d)
                val names = ArrayList<String>()
                for (i in 0 until d.length()) {
                    val o = d.optJSONObject(i) ?: continue
                    names.add(o.optString("name").ifEmpty { o.optString("id") })
                }
                sessionsInfo = "共 ${names.size} 个会话：\n" + names.take(20).joinToString("\n") { "· $it" }
            } else {
                sessionsInfo = "获取会话列表失败: $st"
            }
        }
    }

    MochiLazyLargeTitleScaffold(title = "Eclipse 同步器") {
        mochiListSection(key = "conn") {
            row("state") {
                MochiListRow(
                    title = "代理状态",
                    trailing = { Text(stateText(state)) },
                    onClick = {
                        val c = ensureClient() ?: return@MochiListRow
                        if (state == 2) { c.shutdown(); state = 0; appendLog("代理已关闭") }
                        else { c.connect(); appendLog("代理启动中…") }
                    },
                )
            }
            row("core") { MochiListRow(title = "拉取核心数据（Key / 设备 / 设置）", onClick = { pullCore() }) }
            row("sessions") { MochiListRow(title = "拉取会话列表", onClick = { pullSessions() }) }
            row("overview") {
                MochiListRow(
                    title = "缓存概览",
                    trailing = { Text(if (client?.hasCache() == true) "有缓存" else "无") },
                    onClick = {
                        val c = client ?: return@MochiListRow
                        overview = c.cacheOverview ?: "（空）"
                    },
                )
            }
            row("clear") {
                MochiListRow(title = "清除缓存并关闭代理", onClick = {
                    client?.clearCache()
                    client?.shutdown()
                    client = null
                    state = 0
                    overview = ""
                    sessionsInfo = ""
                    appendLog("已清除缓存并关闭代理")
                })
            }
        
            row("conn_note") { MochiListRow(title = "提示", subtitle = ("Eclipse AI 助手代理：手机端接管 HTTP，模型请求经手环转发").toString()) }}
        if (sessionsInfo.isNotEmpty()) {
            mochiListSection(key = "sessions_list") {
                row("si") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        Text(sessionsInfo)
                    }
                }
            }
        }
        if (overview.isNotEmpty()) {
            mochiListSection(key = "overview_text") {
                row("ov") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                        Text(overview.take(1500))
                    }
                }
            }
        }
        mochiListSection(key = "logs") {
            row("lg") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    val d = dumpLogs(logs)
                    Text(d.ifEmpty { "暂无日志" })
                }
            }
        }
    }
}

// ==================== Eternal 天气同步器 ====================

@Composable
fun EternalPage() {
    val context = LocalContext.current
    var mac by remember { mutableStateOf(NextLinkManager.activeMac) }
    var client by remember { mutableStateOf<EternalClient?>(null) }
    var state by remember { mutableIntStateOf(0) }
    var citiesInfo by remember { mutableStateOf("") }
    val logs = remember { mutableStateListOf<String>() }

    fun appendLog(l: String) { logs.add(l); while (logs.size > 200) logs.removeAt(0) }

    fun ensureClient(): EternalClient? {
        val entry = NextLinkManager.entryFor(mac)
        val s = entry?.session
        if (s == null || !s.isAuthed()) {
            Toast.makeText(context, "未连接设备", Toast.LENGTH_SHORT).show()
            return null
        }
        if (client == null || mac.isEmpty()) {
            EternalClient.setDebugSink { line -> appendLog(line) }
            client = EternalClient.forDevice(mac)
        }
        client!!.setStateListener { st -> state = st }
        return client
    }

    MochiLazyLargeTitleScaffold(title = "Eternal 天气同步器") {
        mochiListSection(key = "conn") {
            row("state") {
                MochiListRow(
                    title = "代理状态",
                    trailing = { Text(stateText(state)) },
                    onClick = {
                        val c = ensureClient() ?: return@MochiListRow
                        if (state == 2) { c.shutdown(); state = 0; appendLog("代理已关闭") }
                        else { c.connect(); appendLog("代理启动中…") }
                    },
                )
            }
            row("cities") {
                MochiListRow(
                    title = "城市缓存",
                    trailing = { Text(if (client?.hasCache() == true) "有缓存" else "无") },
                    onClick = {
                        val c = client ?: return@MochiListRow
                        val arr = c.cacheCities
                        citiesInfo = if (arr != null && arr.length() > 0) {
                            "已缓存 ${arr.length()} 个城市"
                        } else "（无城市缓存，等待手环请求）"
                    },
                )
            }
            row("clear") {
                MochiListRow(title = "清除缓存并关闭代理", onClick = {
                    client?.clearCache()
                    client?.shutdown()
                    client = null
                    state = 0
                    citiesInfo = ""
                    appendLog("已清除缓存并关闭代理")
                })
            }
        
            row("conn_note") { MochiListRow(title = "提示", subtitle = ("Eternal 天气表盘代理：连接后手机端为手环提供天气数据源").toString()) }}
        if (citiesInfo.isNotEmpty()) {
            mochiListSection(key = "cities_text") {
                row("ci") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { Text(citiesInfo) }
                }
            }
        }
        mochiListSection(key = "logs") {
            row("lg") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Text(dumpLogs(logs).ifEmpty { "暂无日志" })
                }
            }
        }
    }
}
