package cn.b4qaq.simplefetchdroid.ui.compose

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import androidx.compose.runtime.CompositionLocalProvider
import cn.b4qaq.simplefetchdroid.BuildConfig
import cn.b4qaq.simplefetchdroid.sf.SfBridge
import cn.b4qaq.simplefetchdroid.ui.compose.pages.AboutPage
import cn.b4qaq.simplefetchdroid.ui.compose.pages.AccountTabPage
import cn.b4qaq.simplefetchdroid.ui.compose.pages.AccountWebHost
import cn.b4qaq.simplefetchdroid.ui.compose.pages.BindDialog
import cn.b4qaq.simplefetchdroid.ui.compose.pages.AppBridgePage
import cn.b4qaq.simplefetchdroid.ui.compose.pages.DevicesPage
import cn.b4qaq.simplefetchdroid.ui.compose.pages.DeviceInfoPage
import cn.b4qaq.simplefetchdroid.ui.compose.pages.FileDropPage
import cn.b4qaq.simplefetchdroid.ui.compose.pages.InstallPage
import cn.b4qaq.simplefetchdroid.ui.compose.pages.LogsPage
import cn.b4qaq.simplefetchdroid.ui.compose.pages.ManagePage
import cn.b4qaq.simplefetchdroid.ui.compose.pages.NotificationSyncPage
import cn.b4qaq.simplefetchdroid.ui.compose.pages.RequestsLogsPage
import cn.b4qaq.simplefetchdroid.ui.compose.pages.SettingsNextPage
import cn.b4qaq.simplefetchdroid.ui.compose.pages.SyncerPickerPage
import cn.b4qaq.simplefetchdroid.ui.compose.pages.WebShellPage
import cn.b4qaq.simplefetchdroid.ui.compose.pages.WsBridgePage
import ui.feice.mochi.anim.MochiSprings
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.effect.glass.LocalMochiBackdrop
import ui.feice.mochi.effect.glass.mochiBackdropSource
import ui.feice.mochi.effect.glass.rememberMochiBackdrop
import ui.feice.mochi.basic.MochiTabBar
import ui.feice.mochi.basic.MochiTabItem
import ui.feice.mochi.basic.Text
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.mochiListSection
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold
import ui.feice.mochi.theme.ColorSchemeMode
import ui.feice.mochi.theme.MochiGlass
import ui.feice.mochi.theme.MochiGlassStyle
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.ThemeController
import ui.feice.mochi.utils.mochiEnableEdgeToEdge

/** SF Next 页面路由。 */
sealed interface Screen {
    // 四个 Tab 的根页面
    data object Home : Screen
    data object RequestsLogs : Screen
    data object Account : Screen
    data object Settings : Screen
    // 子页面（各 Tab 独立栈）
    data object Devices : Screen
    data object DeviceInfo : Screen
    data object Manage : Screen
    data object AppBridge : Screen
    data object Install : Screen
    data object SyncerPicker : Screen
    data object FileDrop : Screen
    data object WsBridge : Screen
    data object NotifSync : Screen
    data object Logs : Screen
    data object About : Screen
    data class Web(val url: String, val title: String) : Screen
}

/** 底部 4 个 Tab，与 SF 主线一致。 */
enum class NextTab(val label: String) {
    HOME("首页"), REQUESTS("请求&日志"), ACCOUNT("账号"), SETTINGS("设置");
}

/** 全局导航状态：每个 Tab 维护独立子页栈，切 Tab 不丢失位置。 */
object NextNav {
    val tabStacks = List(NextTab.entries.size) { mutableStateListOf<Screen>() }
    var tab by mutableIntStateOf(0)
    /** 账号页「隐藏底栏」开关，切出账号 Tab 时自动恢复。 */
    var hideBottomBar by mutableStateOf(false)
    /** 导航方向：1=进入子页，-1=返回，0=切 Tab。 */
    var navOp by mutableIntStateOf(0)
    /** 系统预测性返回手势进度（0..1），用于页面跟手位移与缩放预览。 */
    var backProgress by mutableFloatStateOf(0f)
    /** 手势开始时记录的当前页：退出动画只施加于该页，不影响转场中的新页。 */
    var gestureScreen by mutableStateOf<Screen?>(null)
    /** 提交返回后正在飞出的一页；AnimatedContent 转场期间按 exitAnim 继续飞出，避免闪回原页。 */
    var exitScreen by mutableStateOf<Screen?>(null)
    /** 提交返回的飞出动画：从手势松手位置继续滑出至全幅。 */
    val exitAnim = androidx.compose.animation.core.Animatable(0f)
    /** 预测性返回跟手预览开关（设置页可关，关闭后返回立即退页无预览）。 */
    var predictiveBackEnabled by mutableStateOf(true)

    /** 提交返回：当前页从手势位置继续飞出屏幕，完成后清理状态。 */
    fun beginExit(screen: Screen, from: Float) {
        exitScreen = screen
        kotlinx.coroutines.GlobalScope.launch(kotlinx.coroutines.Dispatchers.Main) {
            try {
                exitAnim.snapTo(from)
                exitAnim.animateTo(1f, androidx.compose.animation.core.tween(200))
            } catch (_: Exception) { }
            exitScreen = null
            try { exitAnim.snapTo(0f) } catch (_: Exception) { }
        }
    }

    /** 从偏好读取预测性返回开关。 */
    fun loadPredictiveBack() {
        predictiveBackEnabled = try { NextLinkManager.prefs().isPredictiveBackEnabled } catch (_: Exception) { true }
    }
    /** 快速绑定结果页请求账号页 WebView 加载的目标 URL（空表示账号主页）。 */
    var accountTargetUrl by mutableStateOf("")
    /** 一键绑定 / 前往用户中心绑定流程中，账号页顶栏显示「我已完成」。 */
    var bindFlowActive by mutableStateOf(false)
    /** 绑定流程当前加载的目标网页，供「我已完成」后选择「未完成并继续」时恢复。 */
    var bindFlowUrl by mutableStateOf("")
    /** 账号页是否曾被打开过（决定一键绑定是否直接留在常驻账号 WebView）。 */
    var accountOpened by mutableStateOf(false)
    /** 主页快速绑定入口是否已隐藏（与 Prefs 同步，跳过 / 已完成绑定后立即重组生效）。 */
    var bindEntryHidden by mutableStateOf(false)
    /** 隐藏主页快速绑定入口并立即刷新主页。 */
    fun hideBindEntry() {
        bindEntryHidden = true
        try { NextLinkManager.prefs().isBindEntryHidden = true } catch (_: Exception) { }
    }
    /** 设置页触发快速绑定弹窗的递增令牌。 */
    var bindDialogRequest by mutableIntStateOf(0)
    /** AuthKey 提取器回传的剪贴板 AuthKey 与目标设备（与主线 pendingAuthKeyDevice 一致）。 */
    var pendingAuthKey by mutableStateOf("")
    var pendingAuthKeyMac by mutableStateOf("")
    var pendingAuthKeyName by mutableStateOf("")

    /** 当前主题控制器（设置页切换外观时替换触发全局换肤）。 */
    var themeController by mutableStateOf<ThemeController?>(null)

    /** 每个页面的列表滚动状态：进入二级页或切 Tab 后返回，保留原滚动位置。 */
    private val listStates = HashMap<String, LazyListState>()
    fun listStateFor(key: String): LazyListState =
        synchronized(listStates) { listStates.getOrPut(key) { LazyListState() } }

    fun applyTheme(mode: ColorSchemeMode) {
        themeController = ThemeController(mode, Color(0xFF3D7DFE))
    }

    fun rootOf(i: Int): Screen = when (i) {
        0 -> Screen.Home
        1 -> Screen.RequestsLogs
        2 -> Screen.Account
        else -> Screen.Settings
    }

    fun select(i: Int) {
        if (i in NextTab.entries.indices) {
            navOp = 0
            tab = i
            if (i != NextTab.ACCOUNT.ordinal) hideBottomBar = false
        }
    }

    fun push(s: Screen) { navOp = 1; tabStacks[tab].add(s) }
    fun pop() { val st = tabStacks[tab]; if (st.isNotEmpty()) { navOp = -1; st.removeAt(st.size - 1) } }
    fun current(): Screen = tabStacks[tab].lastOrNull() ?: rootOf(tab)
    /** 是否处于二级页面（进入二级页后隐藏底部栏）。 */
    fun hasSubPage(): Boolean = tabStacks[tab].isNotEmpty()
    /** 返回键是否由应用处理：先退子页，再退回首页 Tab。 */
    fun canBack(): Boolean = hasSubPage() || tab != 0

    /** 返回键：先退子页，再退回首页 Tab，最后交给系统退出。 */
    fun onBack(): Boolean {
        if (tabStacks[tab].isNotEmpty()) { pop(); return true }
        if (tab != 0) { select(0); return true }
        return false
    }

    fun reset() {
        tab = 0
        hideBottomBar = false
        navOp = 0
        backProgress = 0f
        gestureScreen = null
        exitScreen = null
        loadPredictiveBack()
        accountTargetUrl = ""
        bindFlowActive = false
        bindFlowUrl = ""
        bindEntryHidden = try { NextLinkManager.prefs().isBindEntryHidden } catch (_: Exception) { false }
        bindDialogRequest = 0
        pendingAuthKey = ""
        pendingAuthKeyMac = ""
        pendingAuthKeyName = ""
        synchronized(listStates) { listStates.clear() }
        for (st in tabStacks) st.clear()
    }
}

/** 统一收起输入法：需同时针对当前焦点窗口与 Activity 窗口，否则 Dialog 内输入框残留的 IME insets 会使后续 MochiDialog 整体上移。 */
object NextIme {
    fun hide(context: android.content.Context, dialogToken: android.os.IBinder? = null) {
        try {
            val act = context as? android.app.Activity
            val imm = context.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            val focused = act?.currentFocus
            focused?.clearFocus()
            if (imm != null) {
                // 输入框位于 MochiDialog 独立窗口时，必须针对该窗口 token 收起
                dialogToken?.let { imm.hideSoftInputFromWindow(it, 0) }
                focused?.windowToken?.let { imm.hideSoftInputFromWindow(it, 0) }
                act?.window?.decorView?.windowToken?.let { imm.hideSoftInputFromWindow(it, 0) }
            }
            if (act != null) {
                try {
                    androidx.core.view.WindowCompat.getInsetsController(act.window, act.window.decorView)
                        .hide(androidx.core.view.WindowInsetsCompat.Type.ime())
                } catch (_: Exception) { }
                // MochiDialog 的偏移在调用方组合中按 foundation 的 imeAnimationTarget 计算。
                // 输入法在其他窗口（MochiDialog/子 Activity）唤起后，Activity 窗口客户端缓存的
                // InsetsState 可能停留在键盘展开状态，requestApplyInsets 只会重发这份陈旧状态。
                // 这里强制窗口属性变化触发一次真正的 relayout，让系统重发最新 insets。
                try {
                    val attrs = act.window.attributes
                    val cur = attrs.softInputMode
                    attrs.softInputMode = android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or
                            (cur and android.view.WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST)
                    act.window.attributes = attrs
                    attrs.softInputMode = cur
                    act.window.attributes = attrs
                } catch (_: Exception) { }
                act.window.decorView.requestApplyInsets()
                act.window.decorView.post { act.window.decorView.requestApplyInsets() }
                // 兜底：直接把 Compose 记录的 imeAnimationTarget 归零（R8 混淆后反射失败则静默跳过）
                try {
                    val root = findComposeView(act.window.decorView)
                    if (root != null) {
                        val comp = Class.forName("androidx.compose.foundation.layout.WindowInsetsHolder\$Companion")
                        val inst = comp.getDeclaredField("Companion").get(null)
                        val getFor = comp.methods.firstOrNull { it.name == "getOrCreateFor" }
                        val holder = getFor?.invoke(inst, root)
                        val upd = holder?.javaClass?.methods?.firstOrNull { it.name == "updateImeAnimationTarget" }
                        val zero = androidx.core.view.WindowInsetsCompat.Builder()
                            .setInsets(
                                androidx.core.view.WindowInsetsCompat.Type.ime(),
                                androidx.core.graphics.Insets.of(0, 0, 0, 0),
                            ).build()
                        upd?.invoke(holder, zero)
                    }
                } catch (_: Throwable) { }
            }
        } catch (_: Exception) { }
    }

    /** 递归查找组合根视图（AndroidComposeView），其 LocalView 对应 Activity 组合的 WindowInsetsHolder。 */
    private fun findComposeView(v: android.view.View): android.view.View? {
        if (v.javaClass.name == "androidx.compose.ui.platform.AndroidComposeView") return v
        if (v is android.view.ViewGroup) {
            for (i in 0 until v.childCount) {
                findComposeView(v.getChildAt(i))?.let { return it }
            }
        }
        return null
    }
}

class NextMainActivity : ComponentActivity() {

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        mochiEnableEdgeToEdge()
        super.onCreate(savedInstanceState)
        NextLinkManager.init(applicationContext)
        // 仅在首次创建时复位导航；权限弹窗/系统设置返回导致的重建不丢失二级页位置
        if (savedInstanceState == null) NextNav.reset()
        // 窗口底色跟随深浅模式，避免切换页面/底栏时露出浅色窗口背景
        syncWindowBackground()
        // 预测性返回：跟手预览当前页，松手提交后当前页从手势位置继续飞出再退页；
        // 开关关闭或无二级页时不做预览，返回立即退页。
        // MochiDialog / MochiContextMenu 的返回回调后注册，会优先接管浮层关闭
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackStarted(backEvent: androidx.activity.BackEventCompat) {
                NextNav.backProgress = 0f
                NextNav.gestureScreen = if (NextNav.predictiveBackEnabled && NextNav.canBack()) NextNav.current() else null
            }
            override fun handleOnBackProgressed(backEvent: androidx.activity.BackEventCompat) {
                NextNav.backProgress = if (NextNav.predictiveBackEnabled && NextNav.canBack())
                    backEvent.progress.coerceIn(0f, 1f) else 0f
            }
            override fun handleOnBackCancelled() {
                NextNav.backProgress = 0f
                NextNav.gestureScreen = null
            }
            override fun handleOnBackPressed() {
                val gp = NextNav.backProgress
                val gs = NextNav.gestureScreen
                NextNav.backProgress = 0f
                NextNav.gestureScreen = null
                val committed = NextNav.onBack()
                // 提交后让旧页从手势位置继续飞出屏幕（200ms），避免转场开始时闪回原页画面
                if (committed && NextNav.predictiveBackEnabled && gp > 0.02f && gs != null && gs != NextNav.current()) {
                    NextNav.beginExit(gs, gp)
                }
                if (!committed) {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
        setContent {
            val initial = remember { ThemeController(NextTheme.schemeMode(this), keyColor = Color(0xFF3D7DFE)) }
            if (NextNav.themeController == null) NextNav.themeController = initial
            val controller = NextNav.themeController ?: initial
            MochiTheme(controller = controller) {
                AppRoot()
            }
        }
    }

    /** 将窗口底色与当前主题一致，杜绝深色模式下的白闪与白线。 */
    fun syncWindowBackground() {
        val dark = when (NextNav.themeController?.colorSchemeMode ?: NextTheme.schemeMode(this)) {
            ui.feice.mochi.theme.ColorSchemeMode.Light -> false
            ui.feice.mochi.theme.ColorSchemeMode.Dark -> true
            else -> resources.configuration.uiMode and
                    android.content.res.Configuration.UI_MODE_NIGHT_MASK ==
                    android.content.res.Configuration.UI_MODE_NIGHT_YES
        }
        val bg = if (dark) 0xFF111214.toInt() else 0xFFF7F8FA.toInt()
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(bg))
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
    }

    override fun onResume() {
        super.onResume()
        // 从 WebActivity / 系统设置返回时强制重发 insets 并让常驻账号 WebView 重新布局，
        // 避免输入法残留导致后续 MochiDialog 偏移、账号网页侧边栏错位
        window.decorView.post {
            NextIme.hide(this)
            try { AccountWebHost.web?.requestLayout() } catch (_: Exception) { }
            try { AccountWebHost.web?.invalidate() } catch (_: Exception) { }
            // 通知网页重新计算视口，修复输入法收起后 position:fixed 侧边栏面板错位
            try {
                AccountWebHost.web?.evaluateJavascript("window.dispatchEvent(new Event('resize'));", null)
            } catch (_: Exception) { }
        }
    }

    override fun onDestroy() {
        if (isFinishing) AccountWebHost.releaseOnFinish()
        super.onDestroy()
    }

    fun requestLinkPermissions() {
        val perms = if (android.os.Build.VERSION.SDK_INT >= 31) {
            arrayOf(
                android.Manifest.permission.BLUETOOTH_SCAN,
                android.Manifest.permission.BLUETOOTH_CONNECT,
            )
        } else {
            arrayOf(
                android.Manifest.permission.BLUETOOTH,
                android.Manifest.permission.ACCESS_FINE_LOCATION,
            )
        }
        permissionLauncher.launch(perms)
    }
}

@Composable
private fun AppRoot() {
    val activity = LocalContext.current as NextMainActivity
    val rev = NextLinkManager.rev
    val logRev = NextLinkManager.logRev
    val tab = NextNav.tab
    val screen = NextNav.current()
    val scheme = NextNav.themeController?.currentColorScheme()
        ?: ui.feice.mochi.theme.darkColorScheme(Color(0xFF3D7DFE))
    val bottomInset = with(LocalDensity.current) { WindowInsets.systemBars.getBottom(this).toDp() }
    val showBottomBar = !NextNav.hideBottomBar && !NextNav.hasSubPage()
    // Mochi MochiPageTransition.MaterialSharedAxisX：进入子页用 smooth(460) 与 36.dp 水平共享轴位移；
    // 返回（尤其二级页回首页）用更快弹簧以贴近主线返回手感
    val sharedAxisSlide = remember { MochiSprings.smooth<androidx.compose.ui.unit.IntOffset>(460) }
    val sharedAxisFade = remember { MochiSprings.smooth<Float>(460) }
    val backSlide = remember { MochiSprings.smooth<androidx.compose.ui.unit.IntOffset>(180) }
    val backFade = remember { MochiSprings.smooth<Float>(180) }
    val sharedAxisPx = with(LocalDensity.current) { 36.dp.toPx().toInt() }
    val backPx = with(LocalDensity.current) { 20.dp.toPx().toInt() }

    DisposableEffect(scheme.isDark) {
        activity.syncWindowBackground()
        onDispose { }
    }

    // 任何页面切换都确保输入法已完全收起，避免残留 IME insets 使后续 MochiDialog 偏移
    LaunchedEffect(screen) { NextIme.hide(activity) }


    val tabItems = remember {
        persistentListOf(
            MochiTabItem(
                label = NextTab.HOME.label,
                icon = { tint -> NextTabIcon(0, false, tint) },
                selectedIcon = { tint -> NextTabIcon(0, true, tint) },
            ),
            MochiTabItem(
                label = NextTab.REQUESTS.label,
                icon = { tint -> NextTabIcon(1, false, tint) },
                selectedIcon = { tint -> NextTabIcon(1, true, tint) },
            ),
            MochiTabItem(
                label = NextTab.ACCOUNT.label,
                icon = { tint -> NextTabIcon(2, false, tint) },
                selectedIcon = { tint -> NextTabIcon(2, true, tint) },
            ),
            MochiTabItem(
                label = NextTab.SETTINGS.label,
                icon = { tint -> NextTabIcon(3, false, tint) },
                selectedIcon = { tint -> NextTabIcon(3, true, tint) },
            ),
        )
    }

    // 底部毛玻璃采样源：录制页面底部条带供 MochiTabBar 模糊折射
    val tabBackdrop = rememberMochiBackdrop(scheme.surface)
    // WebView 不能被离屏图形层录制（会导致 AuthKey 提取器整页灰化、账号页局部异常）；
    // 仅在非 WebView 的四个根 Tab 上启用背景采样，其余页面直接合成。
    val captureBackdrop = showBottomBar && screen != Screen.Account

    // 整屏底色与主题同步，切页淡入淡出时不会露出白色窗口背景
    Box(Modifier.fillMaxSize().background(scheme.surface)) {
        // 底栏背后保持透明：内容延伸至屏幕底部，由各根页面底部留白避开胶囊。
        // 背景录制源与毛玻璃底栏保持兄弟节点，避免玻璃采样自身。
        Box(
            Modifier.fillMaxSize()
                .then(if (captureBackdrop) Modifier.mochiBackdropSource(tabBackdrop) else Modifier)
                .padding(bottom = if (showBottomBar) 0.dp else bottomInset),
        ) {
            // 系统预测性返回手势进度（0..1），用于页面跟手位移与缩放预览
            val backP = if (NextNav.canBack()) NextNav.backProgress else 0f
            // 手势期间在当前页下方渲染返回目标页（iOS 侧推预览）：
            // 目标页初始缩小并压暗，随进度放大提亮；账号页常驻 WebView 不能重复组合，跳过预览
            val stack = NextNav.tabStacks[NextNav.tab]
            val backTarget: Screen? = when {
                stack.size >= 2 -> stack[stack.size - 2]
                stack.size == 1 -> NextNav.rootOf(NextNav.tab)
                NextNav.tab != 0 -> Screen.Home
                else -> null
            }
            if (backP > 0f && backTarget != null && backTarget != Screen.Account) {
                Box(
                    Modifier.fillMaxSize()
                        .graphicsLayer {
                            val s = 1f - 0.06f * (1f - backP)
                            scaleX = s
                            scaleY = s
                        }
                        .background(scheme.surface),
                ) {
                    NextScreenContent(backTarget, activity, rev, logRev)
                    // 顶页未完全滑走时压暗底层，进度越大越亮
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f * (1f - backP))))
                }
            }
            // Material 3 水平共享轴：旧页向首端 36.dp 退让淡出，新页带实色背景自尾端 +36.dp 同步滑入；
            // 预测性返回手势期间仅手势记录的那一页跟手右移缩放，提交后该页继续飞出，新页不受影响
            AnimatedContent(
                targetState = screen,
                transitionSpec = {
                    when (NextNav.navOp) {
                        1 -> (slideInHorizontally(sharedAxisSlide) { sharedAxisPx } + fadeIn(sharedAxisFade)) togetherWith
                                (slideOutHorizontally(sharedAxisSlide) { -sharedAxisPx } + fadeOut(sharedAxisFade))
                        -1 -> (slideInHorizontally(backSlide) { -backPx } + fadeIn(backFade)) togetherWith
                                (slideOutHorizontally(backSlide) { backPx } + fadeOut(backFade))
                        else -> fadeIn(tween(100)) togetherWith fadeOut(tween(100))
                    }
                },
                label = "next_nav",
            ) { target ->
                // 手势预览只作用于手势开始时记录的页；提交返回后该页以 exitAnim 继续飞出，
                // 不会因为 backProgress 归零而闪回原位
                val layerP = when {
                    target == NextNav.gestureScreen -> NextNav.backProgress
                    target == NextNav.exitScreen -> NextNav.exitAnim.value
                    else -> 0f
                }
                Box(
                    Modifier.fillMaxSize().background(scheme.surface).graphicsLayer {
                        if (layerP > 0f) {
                            translationX = layerP * size.width * 0.75f
                            val s = 1f - layerP * 0.06f
                            scaleX = s
                            scaleY = s
                        }
                    },
                ) {
                    NextScreenContent(target, activity, rev, logRev)
                }
            }
        }
        // 快速绑定弹窗由主页与设置页共用，避免重复实例
        val bindReq = NextNav.bindDialogRequest
        var bindShownReq by remember { mutableIntStateOf(0) }
        LaunchedEffect(bindReq) { if (bindReq > 0) NextIme.hide(activity) }
        if (bindReq > 0 && bindShownReq != bindReq) {
            BindDialog { bindShownReq = bindReq }
        }
        if (showBottomBar) {
            CompositionLocalProvider(LocalMochiBackdrop provides tabBackdrop) {
            MochiTabBar(
                selectedIndex = tab,
                onSelect = { NextNav.select(it) },
                items = tabItems,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                // 毛玻璃（Frosted）底栏，采样页面底部条带而非纯色融球
                material = MochiGlass(MochiGlassStyle.Frosted),
                backdrop = tabBackdrop,
                onReselect = { idx ->
                    val key = when (idx) {
                        0 -> "home"
                        1 -> "requests"
                        3 -> "settings"
                        else -> ""
                    }
                    if (key.isNotEmpty()) {
                        kotlinx.coroutines.GlobalScope.launch(kotlinx.coroutines.Dispatchers.Main) {
                            try { NextNav.listStateFor(key).animateScrollToItem(0) } catch (_: Exception) { }
                        }
                    }
                },
            )
            }
        }
    }
}

/** 单个页面的内容（主栈与预测性返回预览共用）。 */
@Composable
private fun NextScreenContent(screen: Screen, activity: NextMainActivity, rev: Int, logRev: Int) {
    when (screen) {
        Screen.Home -> HomeScreen(activity, rev, logRev)
        Screen.RequestsLogs -> RequestsLogsPage(rev, logRev)
        Screen.Account -> AccountTabPage()
        Screen.Settings -> SettingsNextPage()
        Screen.Devices -> DevicesPage(activity)
        Screen.DeviceInfo -> DeviceInfoPage()
        Screen.Manage -> ManagePage()
        Screen.AppBridge -> AppBridgePage()
        Screen.Install -> InstallPage()
        Screen.SyncerPicker -> SyncerPickerPage()
        Screen.FileDrop -> FileDropPage()
        Screen.WsBridge -> WsBridgePage()
        Screen.NotifSync -> NotificationSyncPage()
        Screen.Logs -> LogsPage()
        Screen.About -> AboutPage()
        is Screen.Web -> WebShellPage(screen.title, screen.url)
    }
}

@Composable
private fun NextTabIcon(index: Int, active: Boolean, color: Color) {
    Canvas(Modifier.size(22.dp)) {
        val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
        when (index) {
            0 -> { // 首页：房子
                val w = size.width; val h = size.height
                drawLine(color, Offset(w * 0.12f, h * 0.48f), Offset(w * 0.5f, h * 0.14f), stroke.width, stroke.cap)
                drawLine(color, Offset(w * 0.5f, h * 0.14f), Offset(w * 0.88f, h * 0.48f), stroke.width, stroke.cap)
                drawRect(color, Offset(w * 0.22f, h * 0.45f), Size(w * 0.56f, h * 0.44f), style = stroke)
                if (active) drawCircle(color, 2.dp.toPx(), Offset(w * 0.5f, h * 0.68f))
            }
            1 -> { // 请求&日志：三行列表
                val w = size.width; val h = size.height
                for (r in 0..2) {
                    val y = h * (0.28f + r * 0.22f)
                    drawCircle(color, 1.6.dp.toPx(), Offset(w * 0.18f, y))
                    drawLine(color, Offset(w * 0.34f, y), Offset(w * 0.9f, y), stroke.width, stroke.cap)
                }
            }
            2 -> { // 账号：头像
                val w = size.width; val h = size.height
                drawCircle(color, h * 0.16f, Offset(w * 0.5f, h * 0.32f), style = stroke)
                drawArc(
                    color = color, startAngle = 180f, sweepAngle = 180f, useCenter = false,
                    topLeft = Offset(w * 0.16f, h * 0.53f), size = Size(w * 0.68f, h * 0.52f), style = stroke,
                )
            }
            else -> { // 设置：齿轮简化
                val w = size.width; val h = size.height
                drawCircle(color, h * 0.19f, Offset(w * 0.5f, h * 0.5f), style = stroke)
                for (a in 0 until 8) {
                    val rad = Math.toRadians((a * 45).toDouble())
                    val cx = w * 0.5f; val cy = h * 0.5f
                    drawLine(
                        color,
                        Offset(cx + Math.cos(rad).toFloat() * h * 0.29f, cy + Math.sin(rad).toFloat() * h * 0.29f),
                        Offset(cx + Math.cos(rad).toFloat() * h * 0.44f, cy + Math.sin(rad).toFloat() * h * 0.44f),
                        stroke.width, stroke.cap,
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeScreen(activity: NextMainActivity, rev: Int, logRev: Int) {
    val context = LocalContext.current
    val p = NextLinkManager.prefs()
    val session = NextLinkManager.activeSession()
    val entry = NextLinkManager.entryFor(NextLinkManager.activeMac)
    val authed = session?.isAuthed() == true
    val connecting = entry?.connecting == true
    val name = NextLinkManager.activeName()
    val lastMac = p.lastDeviceMac
    val lastName = p.lastDeviceName
    val reconnectNotice = NextLinkManager.reconnectNotice
    val bridging = remember(rev) { NextLinkManager.activeBridgingApp() }
    val bridgingName = bridging?.let {
        NextLinkManager.entryFor(it.mac)?.apps?.get(it.pkg)?.appName?.ifEmpty { it.pkg } ?: it.pkg
    } ?: ""
    // statsForServices: [count, totalRequests, okRequests, failedRequests]
    val stats = try { NextLinkManager.statsForServices() } catch (_: Exception) { longArrayOf(0, 0, 0, 0) }
    val battery = entry?.batteryValue ?: -1
    val batteryResolved = entry?.batteryResolved == true
    val batteryQueryBusy = entry?.batteryQueryBusy == true
    val recentApps = remember(rev, logRev) { NextLinkManager.recentApps() }
    val bottomInset = with(LocalDensity.current) { WindowInsets.systemBars.getBottom(this).toDp() }

    fun toast(s: String) = Toast.makeText(context, s, Toast.LENGTH_SHORT).show()

    MochiLazyLargeTitleScaffold(
        title = "SF Next",
        listState = NextNav.listStateFor("home"),
        actions = {
            MochiButton(onClick = { NextNav.push(Screen.Logs) }) { Text("设备日志") }
        },
    ) {
        // 顶部状态与统计（设备名全宽不截断）
        mochiListSection(key = "top") {
            row("status") {
                val statusName = if (name.isNotEmpty()) name else (entry?.name ?: "设备")
                MochiWideValueRow(
                    title = when {
                        authed -> "已连接"
                        connecting -> "连接中…"
                        else -> "未连接"
                    },
                    value = if (authed) statusName else "",
                    subtitle = "总请求 %d · 成功 %d · 失败 %d".format(
                        stats.getOrElse(1) { 0L }, stats.getOrElse(2) { 0L }, stats.getOrElse(3) { 0L }
                    ),
                )
            }
            // 意外断开且已开启自动重连时，在主页显示倒计时与尝试次数
            if (reconnectNotice != null && !authed && !connecting) {
                row("reconnect_notice") {
                    MochiWideValueRow(
                        title = "连接因未知原因而断开，将在 ${reconnectNotice.secondsLeft} 秒后尝试第 ${reconnectNotice.attempt} 次重连",
                        value = "",
                        subtitle = "自动重连上限 ${reconnectNotice.max} 次 · ${reconnectNotice.name}",
                    )
                }
            }
        }

        //  Hero 连接卡片（与 SF 一致：未连接扫描/继续/手动 MAC；已连接切换/断开/内联设备信息）
        mochiListSection(key = "hero") {
            if (!authed && !connecting) {
                row("hero_scan") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                        MochiButton(
                            onClick = { NextNav.push(Screen.Devices) },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("扫描设备") }
                    }
                }
                if (!lastMac.isNullOrEmpty()) {
                    row("hero_continue") {
                        MochiListRow(
                            title = "继续连接：$lastName",
                            subtitle = lastMac,
                            chevron = true,
                            onClick = {
                                val dev = NextLinkManager.getRemoteDevice(lastMac)
                                if (dev == null) {
                                    toast("未找到上次设备，请进入扫描页重新连接")
                                    NextNav.push(Screen.Devices)
                                } else {
                                    NextLinkManager.connect(dev, p.getAuthKey(lastMac))
                                }
                            },
                        )
                    }
                }
            } else if (connecting) {
                row("hero_connecting") {
                    MochiListRow(
                        title = "正在连接 ${entry?.name ?: name}",
                        subtitle = "请确保手环处于「连接新手机」状态或已与本机配对",
                        trailing = {
                            MochiButton(onClick = { NextLinkManager.disconnect(NextLinkManager.activeMac, true) }) {
                                Text("取消")
                            }
                        },
                    )
                }
            } else {
                row("hero_switch") {
                    MochiListRow(
                        title = "切换设备",
                        subtitle = "打开扫描页，连接或切换其他设备",
                        chevron = true,
                        onClick = { NextNav.push(Screen.Devices) },
                    )
                }
                row("hero_disconnect") {
                    MochiListRow(
                        title = "断开",
                        onClick = { NextLinkManager.disconnect(NextLinkManager.activeMac, true) },
                    )
                }
            }
            if (authed) {
                row("info_name") {
                    MochiWideValueRow(
                        title = "设备名称",
                        value = if (name.isNotEmpty()) name else (entry?.name ?: "—"),
                    )
                }
                // 正在桥接的应用（最新优先；无则不显示）
                if (bridgingName.isNotEmpty()) {
                    row("info_bridging") {
                        MochiWideValueRow(title = "正在桥接应用", value = bridgingName)
                    }
                }
                row("info_transport") {
                    MochiListRow(title = "传输方式", value = entry?.transportKind ?: "—")
                }
                row("info_battery") {
                    MochiListRow(
                        title = "电量",
                        value = if (battery >= 0) "$battery%"
                        else if (batteryQueryBusy) "查询中…"
                        else if (batteryResolved) "未知"
                        else "未查询",
                        onClick = { NextLinkManager.refreshBattery() },
                    )
                }
                row("info_refresh") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                        MochiButton(
                            onClick = { NextLinkManager.refreshBattery() },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("刷新设备信息") }
                    }
                }
            }
        }

        // 绑定账号卡片（跳过或确认已完成绑定后从主页移除，设置页仍可再次进入）
        if (!NextNav.bindEntryHidden) {
            mochiListSection(key = "bind") {
                row("bind") {
                    MochiListRow(
                        title = "快速绑定到 MingChengAPI 账号",
                        subtitle = "读取设备信息与 APIKEY，结果可逐项复制",
                        chevron = true,
                        onClick = { NextIme.hide(activity); NextNav.bindDialogRequest++ },
                    )
                }
            }
        }

        // 使用提示（未连接时显示，与 SF 一致）
        if (!authed) {
            mochiListSection(key = "tips") {
                row("tips_state") {
                    MochiListRow(title = "连接提示", subtitle = "BLE 连接时请将设备切换到「连接新手机」状态；已配对设备可直接走 SPP 连接")
                }
                row("tips_faq") {
                    MochiListRow(title = "常见问题", subtitle = "若反复连接失败，检查蓝牙权限、系统配对状态与已保存的 AuthKey")
                }
            }
        }

        // 最近桥接应用（与主线一致：最多 4 个，点击重新桥接）
        if (recentApps.isNotEmpty()) {
            mochiListSection(key = "recent") {
                row("recent_label") {
                    Text(
                        "最近桥接应用",
                        color = NextNav.themeController?.currentColorScheme()?.onSurfaceVariant
                            ?: Color(0xFF9AA0A6),
                        style = androidx.compose.ui.text.TextStyle(fontSize = 12.sp),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                for ((pkg, nm) in recentApps) {
                    row("recent_$pkg") {
                        MochiListRow(
                            title = nm,
                            subtitle = pkg + "\n● 已成功桥接 · 点击重连",
                            onClick = {
                                if (NextLinkManager.activeBridge() != null && authed) {
                                    NextLinkManager.connectApp(NextLinkManager.activeMac, pkg)
                                    toast("正在桥接: $nm")
                                } else {
                                    toast("设备未连接，请先连接设备")
                                }
                            },
                        )
                    }
                }
            }
        }

        // 功能区（与 SF 主线的 6 张功能卡片一致，不铺开全部工具）
        mochiListSection(key = "funcs") {
            row("app_bridge") {
                MochiListRow(
                    title = "应用桥接",
                    subtitle = "查看并桥接设备上的快应用",
                    chevron = true,
                    onClick = { if (authed) NextNav.push(Screen.AppBridge) else toast("尚未连接设备") },
                )
            }
            row("device_syncer") {
                MochiListRow(
                    title = "设备上应用同步器",
                    subtitle = "选择设备上的同步器并进入",
                    chevron = true,
                    onClick = { if (authed) NextNav.push(Screen.SyncerPicker) else toast("尚未连接设备") },
                )
            }
            row("dev_manage") {
                MochiListRow(
                    title = "管理设备应用/表盘",
                    subtitle = "切换/删除表盘，卸载快应用",
                    chevron = true,
                    onClick = { if (authed) NextNav.push(Screen.Manage) else toast("尚未连接设备") },
                )
            }
            row("install") {
                MochiListRow(
                    title = "安装快应用 / 表盘",
                    subtitle = "上传 .rpk / .face 安装到设备",
                    chevron = true,
                    onClick = { if (authed) NextNav.push(Screen.Install) else toast("尚未连接设备") },
                )
            }
            row("device_info") {
                MochiListRow(
                    title = "设备信息",
                    subtitle = "名称 / 型号 / 序列号 / AuthKey",
                    chevron = true,
                    onClick = { if (authed) NextNav.push(Screen.DeviceInfo) else toast("尚未连接设备") },
                )
            }
            row("notif_sync") {
                MochiListRow(
                    title = "通知同步(实验性)",
                    subtitle = "把手机通知推送到手表，可按需筛选应用",
                    chevron = true,
                    onClick = { NextNav.push(Screen.NotifSync) },
                )
            }
        }

        // 版本信息
        mochiListSection(key = "version") {
            row("version") {
                MochiListRow(
                    title = "版本",
                    value = "v${BuildConfig.VERSION_NAME}",
                )
            }
        }
        // 透明底部留白：最后一项可滚到胶囊上方，不生成空白卡片，内容可透过底栏背后
        item(key = "bottom_pad") { Spacer(Modifier.height(112.dp + bottomInset)) }
    }
}
