package cn.b4qaq.simplefetchdroid.ui.compose.pages

import android.annotation.SuppressLint
import android.content.Intent
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import cn.b4qaq.simplefetchdroid.R
import cn.b4qaq.simplefetchdroid.sf.SfBridge
import cn.b4qaq.simplefetchdroid.ui.AccountPage
import cn.b4qaq.simplefetchdroid.ui.EclipseSyncActivity
import cn.b4qaq.simplefetchdroid.ui.EternalSyncActivity
import cn.b4qaq.simplefetchdroid.ui.compose.NextBackButton
import cn.b4qaq.simplefetchdroid.ui.compose.NextLinkManager
import cn.b4qaq.simplefetchdroid.ui.compose.NextNav
import cn.b4qaq.simplefetchdroid.ui.compose.Screen
import kotlinx.collections.immutable.toImmutableList
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiLogView
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.basic.Text
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.mochiListSection
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold
import ui.feice.mochi.theme.darkColorScheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ==================== Tab 1：请求 & 日志 ====================

@Composable
fun RequestsLogsPage(rev: Int, logRev: Int) {
    val context = LocalContext.current
    var mode by remember { mutableIntStateOf(0) } // 0=请求 1=日志
    var reqFilter by remember { mutableIntStateOf(0) } // 0=全部 1=成功 2=失败
    var showFile by remember { mutableStateOf(false) }
    // 以 rev/logRev 为 key 生成快照并作为内容参数传入，保证新请求 / 新日志立即重组刷新
    val requests = remember(rev) { NextLinkManager.activeBridge()?.getRequests() ?: emptyList() }
    val logLines = remember(logRev) { NextLinkManager.logsSnapshot() }
    val bottomInset = with(androidx.compose.ui.platform.LocalDensity.current) {
        WindowInsets.systemBars.getBottom(this).toDp()
    }

    MochiLazyLargeTitleScaffold(title = "请求&日志", listState = NextNav.listStateFor("requests")) {
        mochiListSection(key = "switch") {
            row("mode_req") {
                MochiListRow(
                    title = "请求",
                    trailing = { Text(if (mode == 0) "✓" else "") },
                    onClick = { mode = 0 },
                )
            }
            row("mode_log") {
                MochiListRow(
                    title = "日志",
                    trailing = { Text(if (mode == 1) "✓" else "") },
                    onClick = { mode = 1 },
                )
            }
        }
        if (mode == 0) {
            RequestsContent(requests = requests, filter = reqFilter, onFilter = { reqFilter = it }, context = context)
        } else {
            LogsContent(lines = logLines, showFile = showFile, onShowFile = { showFile = it }, context = context)
        }
        item(key = "bottom_pad") { Spacer(Modifier.height(96.dp + bottomInset)) }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.RequestsContent(
    requests: List<SfBridge.RequestEntry>,
    filter: Int,
    onFilter: (Int) -> Unit,
    context: android.content.Context,
) {
    val entries = requests
    val filtered = entries.filter {
        when (filter) {
            1 -> it.state == SfBridge.RequestEntry.State.SUCCESS
            2 -> it.state == SfBridge.RequestEntry.State.FAILURE
            else -> true
        }
    }
    mochiListSection(key = "req_filter") {
        for ((idx, label) in listOf("全部", "成功", "失败").withIndex()) {
            row("filter_$idx") {
                MochiListRow(
                    title = label,
                    trailing = { Text(if (filter == idx) "✓" else "") },
                    onClick = { onFilter(idx) },
                )
            }
        }
        row("clear") {
            MochiListRow(
                title = "清空请求记录",
                onClick = {
                    NextLinkManager.activeBridge()?.clearRequests()
                    NextLinkManager.notifyChanged()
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
    lines: List<String>,
    showFile: Boolean,
    onShowFile: (Boolean) -> Unit,
    context: android.content.Context,
) {
    mochiListSection(key = "live") {
        row("live") {
            MochiLogView(
                lines = (if (lines.isEmpty()) listOf("暂无日志") else lines.takeLast(200)).toImmutableList(),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                followTail = true,
            )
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
                val content = cn.b4qaq.simplefetchdroid.util.BandLogger.read(context)
                MochiLogView(
                    lines = content.lines().takeLast(300).map { it.ifEmpty { " " } }.toImmutableList(),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    followTail = true,
                )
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

// ==================== Tab 2：账号（全屏内置浏览器，WebView 实例常驻不随切页刷新） ====================

/** 账号页 WebView 全局保活：切 Tab / 进二级页只重新挂载原视图，不重建、不重新 loadUrl。 */
object AccountWebHost {
    var web: WebView? = null
    var currentUrl by mutableStateOf(AccountPage.ACCOUNT_URL)
    var loading by mutableStateOf(false)
    var progress by mutableIntStateOf(0)

    @SuppressLint("SetJavaScriptEnabled")
    fun ensure(context: android.content.Context, initialUrl: String): WebView {
        web?.let { return it }
        return WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            webViewClient = object : WebViewClient() {
                @Deprecated("Deprecated in Java")
                override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean = false
                override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                    AccountWebHost.currentUrl = url
                    AccountWebHost.loading = true
                    AccountWebHost.progress = 0
                }
                override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                    currentUrl = url
                }
                override fun onPageFinished(view: WebView, url: String) {
                    currentUrl = url
                    loading = false
                }
                override fun onReceivedError(
                    view: WebView, errorCode: Int, description: String?, failingUrl: String
                ) {
                    loading = false
                    Toast.makeText(context, "网页加载失败", Toast.LENGTH_SHORT).show()
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView, newProgress: Int) {
                    AccountWebHost.progress = newProgress
                }
            }
            loadUrl(initialUrl)
        }.also { web = it }
    }

    fun target(url: String) { web?.loadUrl(url) }
    fun refresh() { web?.reload() }

    /** 仅在 Activity 真正退出时释放，切 Tab / 配置变化不销毁 WebView。 */
    fun releaseOnFinish() {
        try { web?.destroy() } catch (_: Exception) { }
        web = null
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AccountTabPage() {
    val context = LocalContext.current
    // 快速绑定「一键绑定 / 前往用户中心」的目标 URL 在账号页首次组合时作为初始地址加载
    val initialUrl = remember {
        val pending = NextNav.accountTargetUrl
        NextNav.accountTargetUrl = ""
        if (pending.isNotEmpty()) pending else AccountWebHost.currentUrl.ifEmpty { AccountPage.ACCOUNT_URL }
    }
    val currentUrl = AccountWebHost.currentUrl
    val loading = AccountWebHost.loading
    val progress = AccountWebHost.progress
    var webRef by remember { mutableStateOf<WebView?>(null) }
    val scheme = NextNav.themeController?.currentColorScheme()
        ?: darkColorScheme(Color(0xFF3D7DFE))

    // 账号页已挂载时收到新的绑定跳转目标，仅此时主动加载一次
    LaunchedEffect(NextNav.accountTargetUrl) {
        val url = NextNav.accountTargetUrl
        if (url.isNotEmpty()) {
            NextNav.accountTargetUrl = ""
            AccountWebHost.target(url)
        }
    }

    BackHandler {
        if (webRef?.canGoBack() == true) webRef?.goBack()
        else NextNav.select(0)
    }

    Box(Modifier.fillMaxSize().background(scheme.surface)) {
        Column(Modifier.fillMaxSize()) {
            // 顶栏：主页 / 实时网址 / 隐藏底栏 / 刷新（对应 SF 账号页顶栏）
            // windowInsetsPadding 防止状态栏遮挡顶栏
            Row(
                Modifier.fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NextBackButton(onClick = { NextNav.select(0) })
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text("账号", color = scheme.onSurface)
                    Text(currentUrl, color = scheme.onSurfaceVariant, maxLines = 1)
                }
                if (NextNav.bindFlowActive) {
                    MochiButton(
                        onClick = {
                            NextNav.bindFlowActive = false
                            AccountWebHost.target(AccountPage.ACCOUNT_URL)
                        },
                    ) { Text(context.getString(R.string.bind_web_done)) }
                    Spacer(Modifier.width(6.dp))
                }
                MochiSwitch(
                    checked = NextNav.hideBottomBar,
                    onCheckedChange = { NextNav.hideBottomBar = it },
                )
                Spacer(Modifier.width(6.dp))
                MochiButton(onClick = { AccountWebHost.refresh() }) { Text("刷新") }
            }
            if (loading) {
                Box(Modifier.fillMaxWidth().height(2.dp).background(scheme.surfaceContainer)) {
                    Box(Modifier.fillMaxWidth(progress / 100f).height(2.dp).background(scheme.primary))
                }
            }
            AndroidView(
                factory = { AccountWebHost.ensure(it, initialUrl).also { w -> webRef = w } },
                update = { webRef = it },
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
        }
    }
}

// ==================== 设备上应用同步器选择页（与 SF 1.5.213 同步器弹窗一致） ====================

@Composable
fun SyncerPickerPage() {
    val context = LocalContext.current
    val dev = NextLinkManager.prefs().isDeveloperModeEnabled

    MochiLazyLargeTitleScaffold(
        title = "设备上应用同步器",
        listState = NextNav.listStateFor("syncerpicker"),
        navigationIcon = { NextBackButton { NextNav.pop() } },
    ) {
        mochiListSection(key = "syncers") {
            row("eclipse") {
                MochiListRow(
                    title = "Eclipse 同步器",
                    subtitle = cn.b4qaq.simplefetchdroid.eclipse.EclipseClient.PKG,
                    chevron = true,
                    onClick = { context.startActivity(Intent(context, EclipseSyncActivity::class.java)) },
                )
            }
            row("eternal") {
                MochiListRow(
                    title = "Eternal 天气同步器",
                    subtitle = cn.b4qaq.simplefetchdroid.eclipse.EternalClient.PKG,
                    chevron = true,
                    onClick = { context.startActivity(Intent(context, EternalSyncActivity::class.java)) },
                )
            }
            if (dev) {
                row("filedrop") {
                    MochiListRow(
                        title = "文件投送（file_drop）",
                        subtitle = cn.b4qaq.simplefetchdroid.canopus.FileDropClient.MODULE_ID,
                        chevron = true,
                        onClick = { NextNav.push(Screen.FileDrop) },
                    )
                }
                row("wsbridge") {
                    MochiListRow(
                        title = "WS 消息上屏（ws_bridge）",
                        subtitle = cn.b4qaq.simplefetchdroid.canopus.WsBridgeClient.MODULE_ID,
                        chevron = true,
                        onClick = { NextNav.push(Screen.WsBridge) },
                    )
                }
            }
        }
    }
}
