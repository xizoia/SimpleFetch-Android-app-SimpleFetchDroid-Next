package cn.b4qaq.simplefetchdroid.ui.compose

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.systemBars
import cn.b4qaq.simplefetchdroid.BuildConfig
import cn.b4qaq.simplefetchdroid.sf.SfBridge
import cn.b4qaq.simplefetchdroid.ui.compose.pages.AccountTabPage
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
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.Text
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.mochiListSection
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold
import ui.feice.mochi.theme.ColorSchemeMode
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
    /** 快速绑定结果页请求账号页 WebView 加载的目标 URL（空表示账号主页）。 */
    var accountTargetUrl by mutableStateOf("")
    /** 一键绑定 / 前往用户中心绑定流程中，账号页顶栏显示「我已完成」。 */
    var bindFlowActive by mutableStateOf(false)

    /** 当前主题控制器（设置页切换外观时替换触发全局换肤）。 */
    var themeController by mutableStateOf<ThemeController?>(null)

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
        accountTargetUrl = ""
        bindFlowActive = false
        for (st in tabStacks) st.clear()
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
        setContent {
            val initial = remember { ThemeController(NextTheme.schemeMode(this), keyColor = Color(0xFF3D7DFE)) }
            if (NextNav.themeController == null) NextNav.themeController = initial
            val controller = NextNav.themeController ?: initial
            MochiTheme(controller = controller) {
                AppRoot()
            }
        }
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
    val bottomInset = with(LocalDensity.current) { WindowInsets.systemBars.getBottom(this).toDp() }
    val showBottomBar = !NextNav.hideBottomBar && !NextNav.hasSubPage()

    BackHandler(enabled = NextNav.canBack()) { NextNav.onBack() }

    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().padding(bottom = if (showBottomBar) 72.dp + bottomInset else bottomInset),
        ) {
            // 与主线打开 / 关闭二级页的滑入淡入、滑出淡出动效一致
            AnimatedContent(
                targetState = screen,
                transitionSpec = {
                    when (NextNav.navOp) {
                        1 -> (slideInHorizontally(tween(240)) { it / 4 } + fadeIn(tween(180))) togetherWith
                                (slideOutHorizontally(tween(240)) { -it / 8 } + fadeOut(tween(180)))
                        -1 -> (slideInHorizontally(tween(240)) { -it / 4 } + fadeIn(tween(180))) togetherWith
                                (slideOutHorizontally(tween(240)) { it / 8 } + fadeOut(tween(180)))
                        else -> fadeIn(tween(160)) togetherWith fadeOut(tween(160))
                    }
                },
                label = "next_nav",
            ) { target ->
                when (target) {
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
                    is Screen.Web -> WebShellPage(target.title, target.url)
                }
            }
        }
        if (showBottomBar) {
            NextBottomTabBar(
                selected = tab,
                onSelect = { NextNav.select(it) },
                modifier = Modifier.align(Alignment.BottomCenter),
                bottomInset = bottomInset,
            )
        }
    }
}

/** Mochi 风格底部四 Tab 栏（首页 / 请求&日志 / 账号 / 设置）。 */
@Composable
private fun NextBottomTabBar(
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    bottomInset: androidx.compose.ui.unit.Dp,
) {
    val scheme = NextNav.themeController?.currentColorScheme() ?: ui.feice.mochi.theme.darkColorScheme(Color(0xFF3D7DFE))
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(scheme.surfaceContainer)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .padding(bottom = bottomInset),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NextTab.entries.forEachIndexed { idx, tab ->
            val active = idx == selected
            val fg = if (active) scheme.onPrimaryContainer else scheme.onSurfaceVariant
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (active) scheme.primaryContainer else Color.Transparent)
                    .clickable { onSelect(idx) }
                    .padding(vertical = 7.dp, horizontal = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                NextTabIcon(idx, active, fg)
                Spacer(Modifier.height(3.dp))
                Text(
                    tab.label,
                    color = fg,
                    style = androidx.compose.ui.text.TextStyle(
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                    maxLines = 1,
                )
            }
        }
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
    var showBind by remember { mutableStateOf(false) }
    val bridge = NextLinkManager.activeBridge()
    // statsForServices: [count, totalRequests, okRequests, failedRequests]
    val stats = try { NextLinkManager.statsForServices() } catch (_: Exception) { longArrayOf(0, 0, 0, 0) }
    val battery = entry?.batteryValue ?: -1
    val batteryResolved = entry?.batteryResolved == true
    val batteryQueryBusy = entry?.batteryQueryBusy == true
    val recentApps = remember(rev, logRev) { NextLinkManager.recentApps() }

    fun toast(s: String) = Toast.makeText(context, s, Toast.LENGTH_SHORT).show()

    MochiLazyLargeTitleScaffold(
        title = "SF Next",
        actions = {
            MochiButton(onClick = { NextNav.push(Screen.Logs) }) { Text("设备日志") }
        },
    ) {
        // 顶部状态与统计
        mochiListSection(key = "top") {
            row("status") {
                MochiListRow(
                    title = when {
                        authed -> "已连接 · ${if (name.isNotEmpty()) name else (entry?.name ?: "设备")}"
                        connecting -> "连接中…"
                        else -> "未连接"
                    },
                    subtitle = "总请求 %d · 成功 %d · 失败 %d".format(
                        stats.getOrElse(1) { 0L }, stats.getOrElse(2) { 0L }, stats.getOrElse(3) { 0L }
                    ),
                )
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
                    MochiListRow(title = "设备名称", trailing = { Text(if (name.isNotEmpty()) name else (entry?.name ?: "—")) })
                }
                row("info_transport") {
                    MochiListRow(title = "传输方式", trailing = { Text(entry?.transportKind ?: "—") })
                }
                row("info_battery") {
                    MochiListRow(
                        title = "电量",
                        trailing = {
                            Text(if (battery >= 0) "$battery%"
                            else if (batteryQueryBusy) "查询中…"
                            else if (batteryResolved) "未知"
                            else "未查询")
                        },
                        onClick = { NextLinkManager.refreshBattery() },
                    )
                }
                row("info_refresh") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                        MochiButton(
                            onClick = { NextLinkManager.refreshBattery() },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("刷新设备信息") }
                    }
                }
            }
        }

        // 绑定账号卡片（进入「账号」Tab）
        mochiListSection(key = "bind") {
            row("bind") {
                MochiListRow(
                    title = "快速绑定到 MingChengAPI 账号",
                    subtitle = "读取设备信息与 APIKEY，结果可逐项复制",
                    chevron = true,
                    onClick = { showBind = true },
                )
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
                                val b = NextLinkManager.activeBridge()
                                if (b != null && authed) {
                                    b.connectApp(pkg)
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
                    trailing = { Text("v${BuildConfig.VERSION_NAME}") },
                )
            }
        }
    }
    if (showBind) BindDialog { showBind = false }
}
