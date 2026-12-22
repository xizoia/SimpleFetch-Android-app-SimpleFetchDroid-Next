package cn.b4qaq.simplefetchdroid.ui.compose

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import cn.b4qaq.simplefetchdroid.BuildConfig
import cn.b4qaq.simplefetchdroid.device.DeviceSession
import cn.b4qaq.simplefetchdroid.store.Prefs
import cn.b4qaq.simplefetchdroid.ui.DeviceInfoActivity
import cn.b4qaq.simplefetchdroid.ui.MainActivity
import cn.b4qaq.simplefetchdroid.ui.SettingsActivity
import ui.feice.mochi.basic.Text
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.mochiListSection
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold
import ui.feice.mochi.theme.ColorSchemeMode
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.ThemeController
import ui.feice.mochi.utils.mochiEnableEdgeToEdge

/**
 * SF Next：Jetpack Compose + Mochi Compose 主页试点。
 *
 * 业务层完全复用 main 路线的纯 Java 实现（ble / device / proto / canopus ...）：
 * 通过 MainActivity 的静态会话访问器读取当前连接状态，电量走与设备信息页一致的
 * DeviceSession.queryBatteryInfo（加密 PB 通道 System.GetDeviceStatus）。
 * 完整功能页（旧 View UI）保留并通过「完整功能」入口可达，两套 UI 共存于同一进程。
 */
class NextMainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        mochiEnableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            MochiTheme(
                controller = remember {
                    ThemeController(ColorSchemeMode.System, keyColor = Color(0xFF3D7DFE))
                },
            ) {
                HomeScreen()
            }
        }
    }
}

@Composable
private fun HomeScreen() {
    val context = LocalContext.current
    val activity = context as? Activity

    var sessionState by remember { mutableStateOf("检查中…") }
    var authed by remember { mutableStateOf(false) }
    var battery by remember { mutableStateOf<Int?>(null) }
    var lastDevice by remember { mutableStateOf("") }

    fun refresh() {
        if (activity == null || activity.isFinishing) return
        sessionState = "刷新中…"
        Thread {
            val s: DeviceSession? = MainActivity.getStaticSessionFor("")
            val name = MainActivity.getStaticName()
            val ok = s != null && s.isAuthed()
            val b = if (s != null && s.isAuthed()) s.queryBatteryInfo(8000) else -1
            activity.runOnUiThread {
                authed = ok
                sessionState = if (ok) "已连接 · $name" else "未连接"
                battery = if (b >= 0) b else null
            }
        }.start()
    }

    LaunchedEffect(Unit) {
        val prefs = Prefs(context)
        val mac = prefs.getLastDeviceMac()
        lastDevice = if (mac.isEmpty()) "—" else
            (prefs.getDeviceName(mac).ifEmpty { mac })
        refresh()
    }

    MochiLazyLargeTitleScaffold(title = "SimpleFetchDroid") {
        mochiListSection(key = "device") {
            row("device") { MochiListRow(title = "设备", trailing = { Text(sessionState) }) }
            row("battery") {
                MochiListRow(
                    title = "电量",
                    trailing = { Text(battery?.let { "$it%" } ?: "未知") },
                )
            }
            row("last") { MochiListRow(title = "上次连接", trailing = { Text(lastDevice) }) }
        }
        mochiListSection(key = "actions") {
            row("open_full") {
                MochiListRow(
                    title = "连接设备 / 完整功能",
                    chevron = true,
                    onClick = {
                        context.startActivity(Intent(context, MainActivity::class.java))
                    },
                )
            }
            row("devinfo") {
                MochiListRow(
                    title = "设备信息",
                    chevron = true,
                    onClick = { context.startActivity(Intent(context, DeviceInfoActivity::class.java)) },
                )
            }
            row("settings") {
                MochiListRow(
                    title = "设置",
                    chevron = true,
                    onClick = { context.startActivity(Intent(context, SettingsActivity::class.java)) },
                )
            }
            row("refresh") {
                MochiListRow(
                    title = "刷新状态与电量",
                    onClick = {
                        if (!authed) {
                            Toast.makeText(context, "尚未连接设备，请先进入完整功能连接", Toast.LENGTH_SHORT).show()
                        }
                        refresh()
                    },
                )
            }
        }
        mochiListSection(key = "about") {
            row("version") {
                MochiListRow(
                    title = "版本",
                    trailing = { Text("v${BuildConfig.VERSION_NAME} · SF Next") },
                )
            }
        }
    }
}
