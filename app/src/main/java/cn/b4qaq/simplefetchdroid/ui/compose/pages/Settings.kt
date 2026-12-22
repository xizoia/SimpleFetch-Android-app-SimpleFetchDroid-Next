package cn.b4qaq.simplefetchdroid.ui.compose.pages

import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.b4qaq.simplefetchdroid.service.KeepAliveService
import cn.b4qaq.simplefetchdroid.store.Prefs
import cn.b4qaq.simplefetchdroid.ui.MainActivity
import cn.b4qaq.simplefetchdroid.ui.compose.NextLinkManager
import cn.b4qaq.simplefetchdroid.ui.compose.NextTheme
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.basic.Text
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.mochiListSection
import ui.feice.mochi.navigation.MochiLazyLargeTitleScaffold
import ui.feice.mochi.theme.ColorSchemeMode

private fun androidx.compose.foundation.lazy.LazyListScope.toggleRow(
    key: String, title: String, subtitle: String? = null, checked: Boolean, onChange: (Boolean) -> Unit,
) {
    mochiListSection(key = key) {
        row(key) {
            MochiListRow(
                title = title,
                subtitle = subtitle,
                trailing = { MochiSwitch(checked = checked, onCheckedChange = onChange) },
            )
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.valueRow(
    key: String, title: String, value: String, onClick: () -> Unit, footer: String? = null,
) {
    mochiListSection(key = key) {
        row(key) {
            MochiListRow(title = title, trailing = { Text(value) }, onClick = onClick)
        }
        if (footer != null) {
            row(key + "_note") {
                MochiListRow(title = title + " · 说明", subtitle = footer)
            }
        }
    }
}

// ==================== 设置页 ====================

@Composable
fun SettingsNextPage() {
    val context = LocalContext.current
    val p = NextLinkManager.prefs()
    var transport by remember { mutableStateOf(p.transportMode) }
    var concurrent by remember { mutableStateOf(MainActivity.isConcurrent()) }
    var autoReconnect by remember { mutableStateOf(p.isAutoReconnectEnabled) }
    var reconnectDelay by remember { mutableStateOf(p.reconnectDelaySeconds) }
    var reconnectMax by remember { mutableStateOf(p.reconnectMax) }
    var autoBridge by remember { mutableStateOf(p.isAutoBridgeRecentEnabled) }
    var sendDelay by remember { mutableStateOf(p.installSendDelayMs) }
    var devUnlocked by remember { mutableStateOf(p.isDeveloperModeUnlocked) }
    var devEnabled by remember { mutableStateOf(p.isDeveloperModeEnabled) }
    var scheme by remember { mutableStateOf(NextTheme.schemeMode(context)) }
    var rev by remember { mutableStateOf(0) }

    fun toast(s: String) = Toast.makeText(context, s, Toast.LENGTH_SHORT).show()

    val stats = p.stats
    val statsText = "总请求 ${stats[0]} · 成功 ${stats[1]} · 失败 ${stats[2]}"

    MochiLazyLargeTitleScaffold(title = "设置") {
        valueRow(
            key = "scheme", title = "外观模式",
            value = when (scheme) { ColorSchemeMode.Light -> "浅色"; ColorSchemeMode.Dark -> "深色"; else -> "跟随系统" },
            onClick = {
                val next = when (scheme) { ColorSchemeMode.System -> ColorSchemeMode.Light; ColorSchemeMode.Light -> ColorSchemeMode.Dark; else -> ColorSchemeMode.System }
                scheme = next
                NextTheme.setSchemeMode(context, next)
                cn.b4qaq.simplefetchdroid.ui.compose.NextNav.applyTheme(next)
            },
            footer = "立即生效",
        )
        valueRow(
            key = "transport", title = "连接传输方式",
            value = when (transport) { "spp" -> "优先 SPP"; "ble" -> "仅 BLE"; else -> "自动" },
            onClick = {
                transport = when (transport) { "auto" -> "spp"; "spp" -> "ble"; else -> "auto" }
                p.transportMode = transport
            },
            footer = "自动：系统已配对的设备优先经典蓝牙 SPP，否则走 BLE 广播",
        )
        toggleRow(
            key = "concurrent", title = "多设备同时连接",
            subtitle = "开启后可同时连接多台手环",
            checked = concurrent,
            onChange = { concurrent = it; MainActivity.setConcurrent(it) },
        )
        toggleRow(
            key = "autoreconn", title = "意外断开后自动重连",
            checked = autoReconnect,
            onChange = { autoReconnect = it; p.isAutoReconnectEnabled = it },
        )
        valueRow(
            key = "reconn_delay", title = "重连间隔",
            value = "${reconnectDelay}s",
            onClick = {
                reconnectDelay = if (reconnectDelay >= 30) 3 else reconnectDelay + 3
                p.reconnectDelaySeconds = reconnectDelay
            },
        )
        valueRow(
            key = "reconn_max", title = "重连次数上限",
            value = "$reconnectMax",
            onClick = {
                reconnectMax = if (reconnectMax >= 30) 3 else reconnectMax + 3
                p.reconnectMax = reconnectMax
            },
        )
        toggleRow(
            key = "autobridge", title = "自动桥接最近应用",
            subtitle = "快应用上线后自动重新握手",
            checked = autoBridge,
            onChange = { autoBridge = it; p.isAutoBridgeRecentEnabled = it },
        )
        valueRow(
            key = "senddelay", title = "安装分片发送延迟",
            value = "${sendDelay}ms",
            onClick = {
                sendDelay = when (sendDelay) { 0 -> 30; 30 -> 60; 60 -> 120; 120 -> 200; else -> 0 }
                p.installSendDelayMs = sendDelay
            },
            footer = "发送太快导致安装失败时，可增加分片间延迟",
        )
        if (devUnlocked) {
            toggleRow(
                key = "dev", title = "开发者模式",
                subtitle = "显示文件投送 / WS 上屏等高级功能",
                checked = devEnabled,
                onChange = { devEnabled = it; p.isDeveloperModeEnabled = it },
            )
        } else {
            valueRow(
                key = "dev_unlock", title = "开发者模式",
                value = "未解锁",
                onClick = {
                    devUnlocked = true
                    p.isDeveloperModeUnlocked = true
                    toast("开发者模式已解锁")
                },
                footer = "点击解锁",
            )
        }
        mochiListSection(key = "about") {
            row("stats") { MochiListRow(title = "历史统计", trailing = { Text(statsText) }) }
            row("reset_stats") {
                MochiListRow(title = "重置统计", onClick = {
                    NextLinkManager.appendLocalLog("统计已重置")
                    toast("本次会话统计将随下次断开重新累计")
                })
            }
        
            row("about_note") { MochiListRow(title = "提示", subtitle = ("SF Next · 全 Compose UI（Mochi）").toString()) }}
    }
}

// ==================== 通知同步页 ====================

@Composable
fun NotificationSyncPage() {
    val context = LocalContext.current
    val p = NextLinkManager.prefs()
    var enabled by remember { mutableStateOf(p.isNotificationSyncEnabled) }
    var showSystem by remember { mutableStateOf(p.isNotificationShowSystemApps) }
    var listenerEnabled by remember { mutableStateOf(false) }
    var pkgList by remember { mutableStateOf(listOf<Pair<String, String>>()) }
    var filter by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        val raw = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: ""
        listenerEnabled = raw.split(":").any {
            it.equals(context.packageName, ignoreCase = true) || it.endsWith("/" + context.packageName) || it.contains(context.packageName)
        }
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val out = ArrayList<Pair<String, String>>()
        for (ri in pm.queryIntentActivities(intent, 0)) {
            val pkg = ri.activityInfo.packageName
            if (pkg == context.packageName) continue
            val label = ri.loadLabel(pm)?.toString() ?: pkg
            out.add(pkg to label)
        }
        pkgList = out.sortedBy { it.second }
    }

    fun allowed(): MutableSet<String> = p.notificationApps.toMutableSet()

    MochiLazyLargeTitleScaffold(title = "通知同步") {
        toggleRow(
            key = "notif_on", title = "通知同步总开关",
            subtitle = if (enabled && !listenerEnabled) "需先授予通知使用权" else "将白名单应用的通知转发到手环",
            checked = enabled,
            onChange = {
                enabled = it
                p.isNotificationSyncEnabled = it
                if (it && !listenerEnabled) {
                    Toast.makeText(context, "请先授予通知使用权", Toast.LENGTH_LONG).show()
                    try {
                        context.startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
                    } catch (_: Exception) { }
                }
            },
        )
        mochiListSection(key = "listener") {
            row("grant") {
                MochiListRow(
                    title = "通知使用权",
                    trailing = { Text(if (listenerEnabled) "已授权" else "未授权") },
                    onClick = {
                        try {
                            context.startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
                        } catch (_: Exception) { }
                    },
                )
            }
            row("session") {
                MochiListRow(
                    title = "设备会话",
                    trailing = { Text(if (NextLinkManager.activeSession()?.isAuthed() == true) "已连接" else "未连接") },
                )
            }
        
            row("listener_note") { MochiListRow(title = "提示", subtitle = ("通知使用权用于读取系统通知；未授权时无法转发").toString()) }}
        toggleRow(
            key = "showsys", title = "显示系统应用",
            checked = showSystem,
            onChange = { showSystem = it; p.isNotificationShowSystemApps = it },
        )
        mochiListSection(key = "apps") {
            for ((pkg, label) in pkgList) {
                if (!showSystem && isSystemApp(context, pkg)) continue
                if (filter.isNotEmpty() && !label.contains(filter, true) && !pkg.contains(filter, true)) continue
                row("a_$pkg") {
                    MochiListRow(
                        title = label,
                        subtitle = pkg,
                        trailing = { MochiSwitch(checked = p.isNotificationAppAllowed(pkg), onCheckedChange = { on ->
                            val set = allowed()
                            if (on) set.add(pkg) else set.remove(pkg)
                            p.notificationApps = set
                        }) },
                    )
                }
            }
        
            row("apps_note") { MochiListRow(title = "提示", subtitle = ("开启的应用通知会被转发到手环（${p.notificationApps.size} 个已启用）").toString()) }}
    }
}

private fun isSystemApp(context: android.content.Context, pkg: String): Boolean = try {
    val ai = context.packageManager.getApplicationInfo(pkg, 0)
    (ai.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
} catch (_: Exception) { false }
