package cn.b4qaq.simplefetchdroid.ui.compose.pages

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.MochiDialogScrollContent
import ui.feice.mochi.basic.MochiLogView
import ui.feice.mochi.basic.Text
import ui.feice.mochi.list.MochiListCard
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
    var detail by remember { mutableStateOf<SfBridge.RequestEntry?>(null) }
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
            RequestsContent(
                requests = requests,
                filter = reqFilter,
                onFilter = { reqFilter = it },
                context = context,
                onDetail = { detail = it },
            )
        } else {
            LogsContent(lines = logLines, showFile = showFile, onShowFile = { showFile = it }, context = context)
        }
        item(key = "bottom_pad") { Spacer(Modifier.height(112.dp + bottomInset)) }
    }
    val selected = detail
    if (selected != null) {
        RequestDetailDialog(entry = selected) { detail = null }
    }
}

private val ReqGreen = Color(0xFF34C759)
private val ReqRed = Color(0xFFFF3B30)

private fun androidx.compose.foundation.lazy.LazyListScope.RequestsContent(
    requests: List<SfBridge.RequestEntry>,
    filter: Int,
    onFilter: (Int) -> Unit,
    context: android.content.Context,
    onDetail: (SfBridge.RequestEntry) -> Unit,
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
                    RequestRow(e, onClick = { onDetail(e) })
                }
            }
        }
    }
}

/** 与主线 buildRequestRow 一致：绿色 [成功] / 红色 [失败] 徽标 + 方法 + 时间 + URL，点击查看详情。 */
@Composable
private fun RequestRow(e: SfBridge.RequestEntry, onClick: () -> Unit) {
    val scheme = NextNav.themeController?.currentColorScheme()
        ?: darkColorScheme(Color(0xFF3D7DFE))
    val (badge, badgeColor) = when (e.state) {
        SfBridge.RequestEntry.State.SUCCESS -> "[${e.statusCode}] [成功]" to ReqGreen
        SfBridge.RequestEntry.State.FAILURE -> "[失败]" to ReqRed
        else -> "[请求中]" to scheme.primary
    }
    val time = try {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(e.time))
    } catch (_: Exception) { "" }
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                badge,
                color = badgeColor,
                style = TextStyle(fontSize = 12.sp, fontFamily = FontFamily.Monospace),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                (if (e.sse) "SSE " else "") + e.method.uppercase(Locale.getDefault()),
                color = scheme.onSurface,
                style = TextStyle(fontSize = 13.sp, fontFamily = FontFamily.Monospace),
                modifier = Modifier.weight(1f),
            )
            Text(time, color = scheme.onSurfaceVariant, style = TextStyle(fontSize = 11.sp))
        }
        Spacer(Modifier.height(4.dp))
        Text(
            e.url,
            color = scheme.onSurfaceVariant,
            style = TextStyle(fontSize = 12.sp, fontFamily = FontFamily.Monospace),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val detail = when (e.state) {
            SfBridge.RequestEntry.State.SUCCESS -> "HTTP ${e.statusCode}"
            SfBridge.RequestEntry.State.FAILURE -> e.detail.ifEmpty { "请求失败" }
            else -> ""
        }
        if (detail.isNotEmpty()) {
            Spacer(Modifier.height(2.dp))
            Text(
                detail,
                color = if (e.state == SfBridge.RequestEntry.State.FAILURE) ReqRed else scheme.onSurfaceVariant,
                style = TextStyle(fontSize = 11.sp),
            )
        }
    }
}

/** 与主线 showRequestDetail 一致：请求详情弹窗，支持复制链接。 */
@Composable
private fun RequestDetailDialog(entry: SfBridge.RequestEntry, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scheme = NextNav.themeController?.currentColorScheme()
        ?: darkColorScheme(Color(0xFF3D7DFE))
    val badge = when (entry.state) {
        SfBridge.RequestEntry.State.SUCCESS -> context.getString(R.string.req_success)
        SfBridge.RequestEntry.State.FAILURE -> context.getString(R.string.req_failed)
        else -> context.getString(R.string.req_requesting)
    }
    val time = try {
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(entry.time))
    } catch (_: Exception) { "" }
    MochiDialog(
        visible = true,
        onDismissRequest = onDismiss,
        title = context.getString(R.string.request_detail_title),
        actions = persistentListOf(
            MochiDialogAction(context.getString(R.string.cancel), MochiDialogActionRole.Cancel) {
                onDismiss()
            },
            MochiDialogAction(context.getString(R.string.request_detail_copy), MochiDialogActionRole.Primary) {
                val cb = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                    as android.content.ClipboardManager
                cb.setPrimaryClip(android.content.ClipData.newPlainText("SimpleFetchDroid", entry.url))
                Toast.makeText(context, R.string.request_detail_copied, Toast.LENGTH_SHORT).show()
            },
        ),
        content = {
            MochiDialogScrollContent {
                MochiListCard {
                    MochiListRow(title = context.getString(R.string.request_detail_status), value = badge)
                    MochiListRow(
                        title = context.getString(R.string.request_detail_method),
                        value = (if (entry.sse) "SSE " else "") + entry.method.uppercase(Locale.getDefault()),
                    )
                    MochiListRow(title = context.getString(R.string.request_detail_pkg), value = entry.pkg)
                    MochiListRow(title = context.getString(R.string.request_detail_time), value = time)
                    if (entry.state == SfBridge.RequestEntry.State.SUCCESS) {
                        MochiListRow(
                            title = context.getString(R.string.request_detail_code),
                            value = "HTTP ${entry.statusCode}",
                        )
                    } else if (entry.state == SfBridge.RequestEntry.State.FAILURE) {
                        MochiListRow(
                            title = context.getString(R.string.request_detail_reason),
                            value = entry.detail.ifEmpty { context.getString(R.string.req_failed) },
                        )
                    }
                    if (entry.sse) {
                        MochiListRow(title = context.getString(R.string.request_detail_sse), value = "✓")
                    }
                    MochiListRow(title = context.getString(R.string.request_detail_url), subtitle = entry.url)
                }
            }
        },
    )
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
    var loadedUrl = ""

    @SuppressLint("SetJavaScriptEnabled")
    fun ensure(context: android.content.Context, initialUrl: String): WebView {
        web?.let { return it }
        return WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            // 平板适配：宽视口 + 概览模式，配合网页 meta viewport 全宽渲染；
            // 锁定 textZoom 避免平板系统字体缩放把网页布局撑破
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.textZoom = 100
            // 保活 WebView 在平板旋转 / 窗口尺寸变化后残留 scrollX，会把网页整体平移出视口
            // （表现为网页内容偏移到屏幕一侧、另一侧露出空白）；宽度变化时归零水平滚动
            addOnLayoutChangeListener { _, l, _, r, _, oldL, _, oldR, _ ->
                if (r - l != oldR - oldL) {
                    val y = scrollY
                    post { scrollTo(0, y) }
                }
            }
            webViewClient = object : WebViewClient() {
                @Deprecated("Deprecated in Java")
                override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean = false
                override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                    AccountWebHost.currentUrl = url
                    AccountWebHost.loadedUrl = url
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
            loadUrl(initialUrl).also { loadedUrl = initialUrl }
        }.also { web = it }
    }

    fun target(url: String) {
        val w = web ?: return
        if (loadedUrl == url) return
        loadedUrl = url
        w.loadUrl(url)
    }
    fun refresh() { loadedUrl = web?.url ?: ""; web?.reload() }

    /** 仅在 Activity 真正退出时释放，切 Tab / 配置变化不销毁 WebView。 */
    fun releaseOnFinish() {
        try { web?.destroy() } catch (_: Exception) { }
        web = null
        loadedUrl = ""
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AccountTabPage() {
    val context = LocalContext.current
    // 快速绑定「一键绑定 / 前往用户中心」的目标 URL 在账号页首次组合时作为初始地址加载
    val initialUrl = remember {
        val pending = NextNav.accountTargetUrl
        if (pending.isNotEmpty()) pending else AccountWebHost.currentUrl.ifEmpty { AccountPage.ACCOUNT_URL }
    }
    val currentUrl = AccountWebHost.currentUrl
    val loading = AccountWebHost.loading
    val progress = AccountWebHost.progress
    var webRef by remember { mutableStateOf<WebView?>(null) }
    var showBindDone by remember { mutableStateOf(false) }
    var showMore by remember { mutableStateOf(false) }
    val scheme = NextNav.themeController?.currentColorScheme()
        ?: darkColorScheme(Color(0xFF3D7DFE))

    LaunchedEffect(Unit) { NextNav.accountOpened = true }

    // 账号页已挂载时收到新的绑定跳转目标，仅此时主动加载一次
    LaunchedEffect(NextNav.accountTargetUrl) {
        val url = NextNav.accountTargetUrl
        if (url.isNotEmpty()) {
            NextNav.accountTargetUrl = ""
            AccountWebHost.target(url)
        }
    }

    fun goBackWebOrHome() {
        val w = AccountWebHost.web ?: webRef
        if (w?.canGoBack() == true) w.goBack()
        else NextNav.select(0)
    }

    /** 与主线 AccountPage.goWebHome + showBindDoneDialog 一致：网页回首页并弹出完成确认。 */
    fun completeBindFlow() {
        NextNav.bindFlowActive = false
        val w = AccountWebHost.web
        if (w != null && w.url != AccountPage.ACCOUNT_URL) {
            AccountWebHost.target(AccountPage.ACCOUNT_URL)
        }
        showBindDone = true
    }

    BackHandler { goBackWebOrHome() }

    // 平板适配：屏宽 ≥600dp 时账号页整体限宽 760dp 居中，避免网页在超宽屏上拉伸/错位
    val isTablet = androidx.compose.ui.platform.LocalConfiguration.current.smallestScreenWidthDp >= 600
    Box(
        Modifier.fillMaxSize().background(scheme.surface),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(Modifier.fillMaxSize().then(if (isTablet) Modifier.widthIn(max = 760.dp) else Modifier)) {
            // 顶栏：主页 / 实时网址 / 隐藏底栏 / 刷新（对应 SF 账号页顶栏）
            // windowInsetsPadding 防止状态栏遮挡顶栏
            Row(
                Modifier.fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NextBackButton(onClick = { goBackWebOrHome() })
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text("账号", color = scheme.onSurface)
                    Text(currentUrl, color = scheme.onSurfaceVariant, maxLines = 1)
                }
                if (NextNav.bindFlowActive) {
                    MochiButton(onClick = { completeBindFlow() }) {
                        Text(context.getString(R.string.bind_web_done))
                    }
                    Spacer(Modifier.width(6.dp))
                }
                // 右上角更多选项：刷新 / 在浏览器中打开此页面 / 隐藏(显示)底部栏
                MochiButton(onClick = { showMore = true }) { Text("更多") }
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
    // 「我已完成」确认弹窗：与主线 showBindDoneDialog 一致（已完成 / 未完成并继续 / 忽略）
    if (showBindDone) {
        MochiDialog(
            visible = true,
            onDismissRequest = { showBindDone = false },
            title = context.getString(R.string.bind_done_question),
            message = context.getString(R.string.bind_done_msg),
            actions = persistentListOf(
                MochiDialogAction(context.getString(R.string.bind_done_ignore), MochiDialogActionRole.Cancel) {
                    showBindDone = false
                },
                MochiDialogAction(context.getString(R.string.bind_done_continue), MochiDialogActionRole.Default) {
                    showBindDone = false
                    val url = NextNav.bindFlowUrl.ifEmpty { AccountPage.DEVICES_URL }
                    NextNav.bindFlowActive = true
                    AccountWebHost.target(url)
                    NextLinkManager.appendLocalLog(context.getString(R.string.bind_log_done_no))
                },
                MochiDialogAction(context.getString(R.string.bind_done_yes_short), MochiDialogActionRole.Primary) {
                    showBindDone = false
                    NextNav.hideBindEntry()
                    NextNav.bindFlowActive = false
                    NextLinkManager.appendLocalLog(context.getString(R.string.bind_log_done_yes))
                },
            ),
        )
    }
    // 右上角更多选项：刷新 / 在浏览器中打开此页面 / 隐藏(显示)底部栏
    if (showMore) {
        MochiDialog(
            visible = true,
            onDismissRequest = { showMore = false },
            title = "更多选项",
            actions = persistentListOf(
                MochiDialogAction("刷新", MochiDialogActionRole.Default) {
                    showMore = false
                    AccountWebHost.refresh()
                },
                MochiDialogAction("在浏览器中打开此页面", MochiDialogActionRole.Default) {
                    showMore = false
                    val url = AccountWebHost.currentUrl
                    if (url.startsWith("http")) {
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        } catch (_: Exception) {
                            Toast.makeText(context, "未找到可用的浏览器", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                MochiDialogAction(
                    if (NextNav.hideBottomBar) "显示底部栏" else "隐藏底部栏",
                    MochiDialogActionRole.Default,
                ) {
                    showMore = false
                    NextNav.hideBottomBar = !NextNav.hideBottomBar
                },
            ),
        )
    }
}

// ==================== 设备上应用同步器选择页（与 SF 1.5.213 同步器弹窗一致） ====================

@Composable
fun SyncerPickerPage() {
    val context = LocalContext.current
    val dev = NextLinkManager.prefs().isDeveloperModeEnabled

    /** 按 MochiPageTransition.IosPush 参数启动原生同步器页：新页全幅推入，旧页 30% 视差压暗。 */
    fun openSyncer(cls: Class<*>) {
        context.startActivity(Intent(context, cls))
        (context as? android.app.Activity)?.overridePendingTransition(
            R.anim.mochi_ios_push_enter, R.anim.mochi_ios_push_exit
        )
    }

    MochiLazyLargeTitleScaffold(
        title = "设备上应用同步器",
        listState = NextNav.listStateFor("syncerpicker"),
        navigationIcon = { NextBackButton { NextNav.pop() } },
    ) {
        mochiListSection(key = "syncers") {
            row("eclipse") {
                MochiListRow(
                    title = "Eclipse 同步器",
                    subtitle = cn.b4qaq.simplefetchdroid.eclipse.EclipseClient.PKG + "\n将以兼容模式运行",
                    chevron = true,
                    onClick = { openSyncer(EclipseSyncActivity::class.java) },
                )
            }
            row("eternal") {
                MochiListRow(
                    title = "Eternal 天气同步器",
                    subtitle = cn.b4qaq.simplefetchdroid.eclipse.EternalClient.PKG + "\n将以兼容模式运行",
                    chevron = true,
                    onClick = { openSyncer(EternalSyncActivity::class.java) },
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
