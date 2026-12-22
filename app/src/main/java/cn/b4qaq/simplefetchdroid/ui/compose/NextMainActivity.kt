package cn.b4qaq.simplefetchdroid.ui.compose

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import cn.b4qaq.simplefetchdroid.BuildConfig
import cn.b4qaq.simplefetchdroid.ui.compose.pages.DevicesPage
import cn.b4qaq.simplefetchdroid.ui.compose.pages.DeviceInfoPage
import cn.b4qaq.simplefetchdroid.ui.compose.pages.EclipsePage
import cn.b4qaq.simplefetchdroid.ui.compose.pages.EternalPage
import cn.b4qaq.simplefetchdroid.ui.compose.pages.FileDropPage
import cn.b4qaq.simplefetchdroid.ui.compose.pages.InstallPage
import cn.b4qaq.simplefetchdroid.ui.compose.pages.LogsPage
import cn.b4qaq.simplefetchdroid.ui.compose.pages.ManagePage
import cn.b4qaq.simplefetchdroid.ui.compose.pages.NotificationSyncPage
import cn.b4qaq.simplefetchdroid.ui.compose.pages.SettingsNextPage
import cn.b4qaq.simplefetchdroid.ui.compose.pages.WebShellPage
import cn.b4qaq.simplefetchdroid.ui.compose.pages.WsBridgePage
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.mochiListSection
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold
import ui.feice.mochi.theme.ColorSchemeMode
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.ThemeController
import ui.feice.mochi.utils.mochiEnableEdgeToEdge

/** SF Next 页面路由。 */
sealed interface Screen {
    data object Home : Screen
    data object Devices : Screen
    data object DeviceInfo : Screen
    data object Manage : Screen
    data object Install : Screen
    data object FileDrop : Screen
    data object WsBridge : Screen
    data object NotifSync : Screen
    data object Eclipse : Screen
    data object Eternal : Screen
    data object Logs : Screen
    data object Settings : Screen
    data class Web(val url: String, val title: String) : Screen
}

/** 全局导航栈（单 Activity 内切换）。 */
object NextNav {
    val stack = mutableStateListOf<Screen>()

    /** 当前主题控制器（设置页切换外观时替换触发全局换肤）。 */
    var themeController by mutableStateOf<ThemeController?>(null)

    fun applyTheme(mode: ColorSchemeMode) {
        themeController = ThemeController(mode, Color(0xFF3D7DFE))
    }

    fun push(s: Screen) { stack.add(s) }
    fun pop() { if (stack.isNotEmpty()) stack.removeAt(stack.size - 1) }
    fun current(): Screen = stack.lastOrNull() ?: Screen.Home
    fun reset() { stack.clear() }
}

class NextMainActivity : ComponentActivity() {

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        mochiEnableEdgeToEdge()
        super.onCreate(savedInstanceState)
        NextLinkManager.init(applicationContext)
        NextNav.reset()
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
    // 依赖 rev/logRev 触发重组（NextLinkManager 内部状态变化）
    val rev = NextLinkManager.rev
    val logRev = NextLinkManager.logRev
    when (val screen = NextNav.current()) {
        Screen.Home -> HomeScreen(activity, rev, logRev)
        Screen.Devices -> {
            BackHandler { NextNav.pop() }
            DevicesPage(activity)
        }
        Screen.DeviceInfo -> {
            BackHandler { NextNav.pop() }
            DeviceInfoPage()
        }
        Screen.Manage -> {
            BackHandler { NextNav.pop() }
            ManagePage()
        }
        Screen.Install -> {
            BackHandler { NextNav.pop() }
            InstallPage()
        }
        Screen.FileDrop -> {
            BackHandler { NextNav.pop() }
            FileDropPage()
        }
        Screen.WsBridge -> {
            BackHandler { NextNav.pop() }
            WsBridgePage()
        }
        Screen.NotifSync -> {
            BackHandler { NextNav.pop() }
            NotificationSyncPage()
        }
        Screen.Eclipse -> {
            BackHandler { NextNav.pop() }
            EclipsePage()
        }
        Screen.Eternal -> {
            BackHandler { NextNav.pop() }
            EternalPage()
        }
        Screen.Logs -> {
            BackHandler { NextNav.pop() }
            LogsPage()
        }
        Screen.Settings -> {
            BackHandler { NextNav.pop() }
            SettingsNextPage()
        }
        is Screen.Web -> {
            BackHandler { NextNav.pop() }
            WebShellPage(screen.title, screen.url)
        }
    }
}

@Composable
private fun HomeScreen(activity: NextMainActivity, rev: Int, logRev: Int) {
    val context = LocalContext.current
    var battery by remember { mutableIntStateOf(-2) } // -2=未查询
    val session = NextLinkManager.activeSession()
    val entry = NextLinkManager.entryFor(NextLinkManager.activeMac)
    val authed = session?.isAuthed() == true
    val connecting = entry?.connecting == true
    val name = NextLinkManager.activeName()

    fun toast(s: String) = Toast.makeText(context, s, Toast.LENGTH_SHORT).show()

    MochiLazyLargeTitleScaffold(title = "SF Next") {
        mochiListSection(key = "device") {
            row("state") {
                MochiListRow(
                    title = "设备状态",
                    subtitle = if (name.isNotEmpty() && (authed || connecting)) name else null,
                    trailing = {
                        ui.feice.mochi.basic.Text(
                            when {
                                authed -> "已连接"
                                connecting -> "连接中…"
                                else -> "未连接"
                            },
                        )
                    },
                    onClick = { NextNav.push(Screen.Devices) },
                    chevron = true,
                )
            }
            row("transport") {
                MochiListRow(title = "传输方式", trailing = { ui.feice.mochi.basic.Text(entry?.transportKind ?: "—") })
            }
            row("battery") {
                MochiListRow(
                    title = "电量",
                    trailing = {
                        ui.feice.mochi.basic.Text(
                            if (battery >= 0) "$battery%" else if (authed) "未查询" else "—",
                        )
                    },
                    onClick = {
                        if (!authed) { toast("尚未连接设备"); return@MochiListRow }
                        battery = -1
                        NextLinkManager.refreshBattery { b -> battery = b }
                    },
                )
            }
        }
        mochiListSection(key = "funcs") {
            row("info") { MochiListRow(title = "设备信息", chevron = true, onClick = { if (authed) NextNav.push(Screen.DeviceInfo) else toast("尚未连接设备") }) }
            row("manage") { MochiListRow(title = "应用与表盘管理", chevron = true, onClick = { if (authed) NextNav.push(Screen.Manage) else toast("尚未连接设备") }) }
            row("install") { MochiListRow(title = "安装资源（快应用 / 表盘）", chevron = true, onClick = { if (authed) NextNav.push(Screen.Install) else toast("尚未连接设备") }) }
            row("filedrop") { MochiListRow(title = "文件投送（开发者）", chevron = true, onClick = { if (authed) NextNav.push(Screen.FileDrop) else toast("尚未连接设备") }) }
            row("wsbridge") { MochiListRow(title = "WS 消息上屏（开发者）", chevron = true, onClick = { if (authed) NextNav.push(Screen.WsBridge) else toast("尚未连接设备") }) }
            row("notif") { MochiListRow(title = "通知同步", chevron = true, onClick = { NextNav.push(Screen.NotifSync) }) }
            row("eclipse") { MochiListRow(title = "Eclipse 同步器", chevron = true, onClick = { if (authed) NextNav.push(Screen.Eclipse) else toast("尚未连接设备") }) }
            row("eternal") { MochiListRow(title = "Eternal 天气同步器", chevron = true, onClick = { if (authed) NextNav.push(Screen.Eternal) else toast("尚未连接设备") }) }
            row("logs") { MochiListRow(title = "运行日志", chevron = true, onClick = { NextNav.push(Screen.Logs) }) }
        }
        mochiListSection(key = "app") {
            row("settings") { MochiListRow(title = "设置", chevron = true, onClick = { NextNav.push(Screen.Settings) }) }
            row("version") {
                MochiListRow(
                    title = "版本",
                    trailing = { ui.feice.mochi.basic.Text("v${BuildConfig.VERSION_NAME}") },
                )
            }
        }
    }
}
