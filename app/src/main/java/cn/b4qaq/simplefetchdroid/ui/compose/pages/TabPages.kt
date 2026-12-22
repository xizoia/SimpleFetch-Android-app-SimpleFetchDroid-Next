package cn.b4qaq.simplefetchdroid.ui.compose.pages

import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import cn.b4qaq.simplefetchdroid.sf.SfBridge
import cn.b4qaq.simplefetchdroid.ui.AccountPage
import cn.b4qaq.simplefetchdroid.ui.compose.NextLinkManager
import cn.b4qaq.simplefetchdroid.ui.compose.NextNav
import cn.b4qaq.simplefetchdroid.ui.compose.Screen
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.Text
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.mochiListSection
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ==================== Tab 1：请求 & 日志 ====================

@Composable
fun RequestsLogsPage() {
    val context = LocalContext.current
    val logRev = NextLinkManager.logRev
    val rev = NextLinkManager.rev
    var mode by remember { mutableIntStateOf(0) } // 0=请求 1=日志
    var reqFilter by remember { mutableIntStateOf(0) } // 0=全部 1=成功 2=失败
    var showFile by remember { mutableStateOf(false) }

    MochiLazyLargeTitleScaffold(title = "请求&日志") {
        mochiListSection(key = "switch") {
            row("mode") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    MochiButton(
                        onClick = { mode = 0 },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = mode != 0,
                    ) { Text("请求") }
                    MochiButton(
                        onClick = { mode = 1 },
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        enabled = mode != 1,
                    ) { Text("日志") }
                }
            }
        }
        if (mode == 0) {
            RequestsContent(filter = reqFilter, onFilter = { reqFilter = it }, context = context)
        } else {
            LogsContent(showFile = showFile, onShowFile = { showFile = it }, context = context)
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.RequestsContent(
    filter: Int,
    onFilter: (Int) -> Unit,
    context: android.content.Context,
) {
    val entries = NextLinkManager.activeBridge()?.getRequests() ?: emptyList()
    val filtered = entries.filter {
        when (filter) {
            1 -> it.state == SfBridge.RequestEntry.State.SUCCESS
            2 -> it.state == SfBridge.RequestEntry.State.FAILURE
            else -> true
        }
    }
    mochiListSection(key = "req_filter") {
        row("filters") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                MochiButton(onClick = { onFilter(0) }, modifier = Modifier.fillMaxWidth(), enabled = filter != 0) { Text("全部") }
                MochiButton(onClick = { onFilter(1) }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp), enabled = filter != 1) { Text("成功") }
                MochiButton(onClick = { onFilter(2) }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp), enabled = filter != 2) { Text("失败") }
            }
        }
        row("clear") {
            MochiListRow(
                title = "清空请求记录",
                onClick = {
                    NextLinkManager.activeBridge()?.clearRequests()
                    Toast.makeText(context, "已清空", Toast.LENGTH_SHORT).show()
                },
            )
        }
    }
    mochiListSection(key = "req_list") {
        if (filtered.isEmpty()) {
            row("empty") { MochiListRow(title = "暂无请求记录") }
        } else {
            for (e in filtered.asReversed()) {
                row("req_" + e.id + "_" + e.time) {
                    val status = when (e.state) {
                        SfBridge.RequestEntry.State.SUCCESS -> "成功 ${e.statusCode}"
                        SfBridge.RequestEntry.State.FAILURE -> "失败 ${e.statusCode}"
                        else -> "请求中"
                    }
                    val time = try {
                        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(e.time))
                    } catch (_: Exception) { "" }
                    MochiListRow(
                        title = "${e.method} ${e.pkg}",
                        subtitle = "$time · $status · ${e.url}" + (if (e.detail.isNotEmpty()) " · ${e.detail}" else ""),
                    )
                }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.LogsContent(
    showFile: Boolean,
    onShowFile: (Boolean) -> Unit,
    context: android.content.Context,
) {
    mochiListSection(key = "live") {
        row("live") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                val lines = NextLinkManager.logsSnapshot()
                for (l in lines.takeLast(80)) {
                    Text(l, modifier = Modifier.padding(vertical = 1.dp))
                }
                if (lines.isEmpty()) Text("暂无日志")
            }
        }
        row("live_note") {
            MochiListRow(title = "日志文件", subtitle = cn.b4qaq.simplefetchdroid.util.BandLogger.file(context).absolutePath)
        }
    }
    mochiListSection(key = "file") {
        row("load") {
            MochiListRow(
                title = if (showFile) "隐藏日志文件内容" else "加载日志文件内容",
                onClick = { onShowFile(!showFile) },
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
                Toast.makeText(context, "已清空", Toast.LENGTH_SHORT).show()
            })
        }
    }
}

// ==================== Tab 2：账号 ====================

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AccountTabPage() {
    val context = LocalContext.current
    var current by remember { mutableStateOf(AccountPage.ACCOUNT_URL) }
    val webHeight = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp - 260.dp

    MochiLazyLargeTitleScaffold(title = "账号") {
        mochiListSection(key = "account") {
            row("home") {
                MochiListRow(
                    title = "返回账号首页",
                    subtitle = AccountPage.ACCOUNT_URL,
                    chevron = true,
                    onClick = { current = AccountPage.ACCOUNT_URL },
                )
            }
        }
        mochiListSection(key = "web") {
            row("content") {
                AndroidView(
                    factory = {
                        WebView(it).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                (webHeight.value * resources.displayMetrics.density).toInt(),
                            )
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            webViewClient = WebViewClient()
                            loadUrl(current)
                        }
                    },
                    update = { if (it.url != current) it.loadUrl(current) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
            }
        }
    }
}

// ==================== 设备上应用同步器选择页（与 SF 同步器弹窗一致） ====================

@Composable
fun SyncerPickerPage() {
    val context = LocalContext.current
    val p = NextLinkManager.prefs()
    val dev = p.isDeveloperModeEnabled

    MochiLazyLargeTitleScaffold(title = "设备上应用同步器") {
        mochiListSection(key = "syncers") {
            row("eclipse") {
                MochiListRow(
                    title = "Eclipse 同步器",
                    subtitle = "连接设备上的 Eclipse 快应用",
                    chevron = true,
                    onClick = { NextNav.push(Screen.Eclipse) },
                )
            }
            row("eternal") {
                MochiListRow(
                    title = "Eternal 天气同步器",
                    subtitle = "连接设备上的 Eternal 天气快应用",
                    chevron = true,
                    onClick = { NextNav.push(Screen.Eternal) },
                )
            }
            if (dev) {
                row("filedrop") {
                    MochiListRow(
                        title = "文件投送（file_drop）",
                        subtitle = "开发者模式 · 向手环发送文件",
                        chevron = true,
                        onClick = { NextNav.push(Screen.FileDrop) },
                    )
                }
                row("wsbridge") {
                    MochiListRow(
                        title = "WS 消息上屏（ws_bridge）",
                        subtitle = "开发者模式 · WebSocket 转发到手环显示",
                        chevron = true,
                        onClick = { NextNav.push(Screen.WsBridge) },
                    )
                }
            }
        }
        mochiListSection(key = "hint") {
            row("hint") {
                MochiListRow(
                    title = "提示",
                    subtitle = "若列表中的同步器无法连接，请先连接手环并打开对应的同步器快应用",
                )
            }
        }
    }
}
