package cn.b4qaq.simplefetchdroid.ui.compose.pages

import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.systemBars
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.b4qaq.simplefetchdroid.R
import cn.b4qaq.simplefetchdroid.service.KeepAliveService
import cn.b4qaq.simplefetchdroid.store.Prefs
import cn.b4qaq.simplefetchdroid.ui.MainActivity
import cn.b4qaq.simplefetchdroid.ui.compose.NextBackButton
import cn.b4qaq.simplefetchdroid.ui.compose.NextLinkManager
import cn.b4qaq.simplefetchdroid.ui.compose.NextNav
import cn.b4qaq.simplefetchdroid.ui.compose.NextTheme
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiTextField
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
    key: String, title: String, value: String, onClick: () -> Unit,
) {
    mochiListSection(key = key) {
        row(key) {
            MochiListRow(title = title, value = value, onClick = onClick)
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
    var reconnectDelayText by remember { mutableStateOf(p.reconnectDelaySeconds.toString()) }
    var reconnectMaxText by remember { mutableStateOf(p.reconnectMax.toString()) }
    var autoBridge by remember { mutableStateOf(p.isAutoBridgeRecentEnabled) }
    var predictiveBack by remember { mutableStateOf(p.isPredictiveBackEnabled) }
    var sendDelayText by remember { mutableStateOf(p.installSendDelayMs.toString()) }
    var reconnectDelay by remember { mutableStateOf(p.reconnectDelaySeconds) }
    var reconnectMax by remember { mutableStateOf(p.reconnectMax) }
    var sendDelay by remember { mutableStateOf(p.installSendDelayMs) }
    var scheme by remember { mutableStateOf(NextTheme.schemeMode(context)) }

    fun toast(s: String) = Toast.makeText(context, s, Toast.LENGTH_SHORT).show()

    /** 与 SF SettingsPage.saveReconnectParams 一致：失焦时夹紧并保存。 */
    fun saveReconnectParams() {
        fun clamp(s: String, min: Int, max: Int, fallback: Int): Int =
            (s.trim().toIntOrNull() ?: fallback).coerceIn(min, max)
        reconnectDelay = clamp(reconnectDelayText, 1, 600, p.reconnectDelaySeconds)
        reconnectMax = clamp(reconnectMaxText, 1, 50, p.reconnectMax)
        sendDelay = clamp(sendDelayText, 0, 500, p.installSendDelayMs)
        p.reconnectDelaySeconds = reconnectDelay
        p.reconnectMax = reconnectMax
        p.installSendDelayMs = sendDelay
        reconnectDelayText = reconnectDelay.toString()
        reconnectMaxText = reconnectMax.toString()
        sendDelayText = sendDelay.toString()
    }

    val stats = p.stats
    val statsText = "总请求 ${stats[0]} · 成功 ${stats[1]} · 失败 ${stats[2]}"
    val bottomInset = with(LocalDensity.current) { WindowInsets.systemBars.getBottom(this).toDp() }

    MochiLazyLargeTitleScaffold(title = "设置", listState = NextNav.listStateFor("settings")) {
        valueRow(
            key = "scheme", title = "外观模式",
            value = when (scheme) { ColorSchemeMode.Light -> "浅色"; ColorSchemeMode.Dark -> "深色"; else -> "跟随系统" },
            onClick = {
                val next = when (scheme) { ColorSchemeMode.System -> ColorSchemeMode.Light; ColorSchemeMode.Light -> ColorSchemeMode.Dark; else -> ColorSchemeMode.System }
                scheme = next
                NextTheme.setSchemeMode(context, next)
                cn.b4qaq.simplefetchdroid.ui.compose.NextNav.applyTheme(next)
            },
        )
        valueRow(
            key = "transport", title = "连接传输方式",
            value = when (transport) { "spp" -> "优先 SPP"; "ble" -> "仅 BLE"; else -> "自动" },
            onClick = {
                transport = when (transport) { "auto" -> "spp"; "spp" -> "ble"; else -> "auto" }
                p.transportMode = transport
            },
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
        mochiListSection(key = "reconn_params") {
            row("reconn_delay") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    Text("重连间隔（秒）", modifier = Modifier.weight(1f))
                    MochiTextField(
                        value = reconnectDelayText,
                        onValueChange = { reconnectDelayText = it },
                        placeholder = "1-600",
                        modifier = Modifier.width(96.dp).onFocusChanged { if (!it.isFocused) saveReconnectParams() },
                    )
                }
            }
            row("reconn_max") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    Text("重连次数上限", modifier = Modifier.weight(1f))
                    MochiTextField(
                        value = reconnectMaxText,
                        onValueChange = { reconnectMaxText = it },
                        placeholder = "1-50",
                        modifier = Modifier.width(96.dp).onFocusChanged { if (!it.isFocused) saveReconnectParams() },
                    )
                }
            }
        }
        toggleRow(
            key = "autobridge", title = "自动桥接最近应用",
            subtitle = "快应用上线后自动重新握手",
            checked = autoBridge,
            onChange = { autoBridge = it; p.isAutoBridgeRecentEnabled = it },
        )
        toggleRow(
            key = "predictive_back", title = "预测性返回",
            subtitle = "返回手势跟手预览上一页（关闭后返回立即退页）",
            checked = predictiveBack,
            onChange = {
                predictiveBack = it
                p.isPredictiveBackEnabled = it
                NextNav.predictiveBackEnabled = it
            },
        )
        mochiListSection(key = "senddelay") {
            row("senddelay") {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    Text("安装分片发送延迟（毫秒）", modifier = Modifier.weight(1f))
                    MochiTextField(
                        value = sendDelayText,
                        onValueChange = { sendDelayText = it },
                        placeholder = "0-500",
                        modifier = Modifier.width(96.dp).onFocusChanged { if (!it.isFocused) saveReconnectParams() },
                    )
                }
            }
        }
        mochiListSection(key = "bind") {
            row("bind") {
                MochiListRow(
                    title = context.getString(R.string.set_bind_entry_title),
                    subtitle = context.getString(R.string.set_bind_entry_desc),
                    chevron = true,
                    onClick = {
                        cn.b4qaq.simplefetchdroid.ui.compose.NextIme.hide(context)
                        NextNav.bindDialogRequest++
                    },
                )
            }
        }
        mochiListSection(key = "about") {
            row("stats") { MochiListRow(title = "历史统计", value = statsText) }
            row("reset_stats") {
                MochiListRow(title = "重置统计", onClick = {
                    NextLinkManager.appendLocalLog("统计已重置")
                    toast("本次会话统计将随下次断开重新累计")
                })
            }
            row("about_page") {
                MochiListRow(
                    title = "关于",
                    subtitle = "开源项目 / 作者 / 开发者模式",
                    chevron = true,
                    onClick = { NextNav.push(cn.b4qaq.simplefetchdroid.ui.compose.Screen.About) },
                )
            }
        }
        item(key = "bottom_pad") { Spacer(Modifier.height(112.dp + bottomInset)) }
    }
}

// ==================== 关于页（设置底部进入，含开源项目、作者署名与开发者模式） ====================

private const val NEXT_APP_REPO = "https://github.com/xizoia/SimpleFetch-Android-app-SimpleFetchDroid-Next"

/** 所有使用的开源项目：{名称, 说明, 网址}（与主线 SettingsPage.PROJECTS 一致）。 */
private val OPEN_SOURCE_PROJECTS = arrayOf(
    arrayOf("SimpleFetch（B4QAQ）", "小米手环/手表互联协议，本应用桥接逻辑来源",
        "https://github.com/B4QAQ/SimpleFetch-AstroBoxV2-Plugins"),
    arrayOf("AstroBox V2", "SimpleFetch 原 Rust 宿主，本应用移植来源", ""),
    arrayOf("Gadgetbridge", "V2 帧协议（SppPacketV2）参考实现",
        "https://github.com/Freeyourgadget/Gadgetbridge"),
    arrayOf("Android Open Source Project", "Android 平台基础（AOSP）",
        "https://source.android.com"),
    arrayOf("AuthKey 提取器", "提取器由该站点提供",
        "https://ikun-cxkpro.top/miwear-auth/"),
    arrayOf("Mochi Compose", "本应用界面组件库（iOS 风格动效与毛玻璃）",
        "https://github.com/feice11/mochi-compose"),
    arrayOf("SimpleFetchDroid", "本应用主线实现（SF Next 功能对齐来源）",
        "https://github.com/xizoia/SimpleFetch-Android-app-SimpleFetchDroid"),
)

@Composable
fun AboutPage() {
    val context = LocalContext.current
    val p = NextLinkManager.prefs()
    var devUnlocked by remember { mutableStateOf(p.isDeveloperModeUnlocked) }
    var devEnabled by remember { mutableStateOf(p.isDeveloperModeEnabled) }
    var tapCount by remember { mutableIntStateOf(0) }
    var lastTap by remember { mutableLongStateOf(0L) }
    var tapsRemaining by remember { mutableIntStateOf(0) }

    fun openUrl(url: String) {
        try {
            context.startActivity(android.content.Intent(
                android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)
            ))
        } catch (_: Exception) { }
    }

    MochiLazyLargeTitleScaffold(
        title = "关于",
        listState = NextNav.listStateFor("about"),
        navigationIcon = { NextBackButton { NextNav.pop() } },
    ) {
        mochiListSection(key = "app") {
            row("version") {
                MochiListRow(
                    title = context.getString(R.string.about_title),
                    value = "v${cn.b4qaq.simplefetchdroid.BuildConfig.VERSION_NAME}" +
                        " (${cn.b4qaq.simplefetchdroid.BuildConfig.VERSION_CODE})",
                )
            }
            row("author") {
                // 与主线一致：连续点击作者署名 7 次（2 秒内）解锁开发者模式
                MochiListRow(
                    title = context.getString(R.string.about_developer),
                    subtitle = if (tapsRemaining > 0) "再点击 $tapsRemaining 次解锁开发者模式" else null,
                    onClick = {
                        val now = System.currentTimeMillis()
                        tapCount = if (now - lastTap > 2000L) 1 else tapCount + 1
                        lastTap = now
                        if (!p.isDeveloperModeUnlocked) {
                            tapsRemaining = 7 - tapCount
                            if (tapCount >= 7) {
                                tapCount = 0
                                tapsRemaining = 0
                                devUnlocked = true
                                p.isDeveloperModeUnlocked = true
                                Toast.makeText(context, R.string.dev_mode_unlocked, Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                )
            }
            row("repo") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    MochiButton(onClick = { openUrl(NEXT_APP_REPO) }, modifier = Modifier.fillMaxWidth()) {
                        Text(context.getString(R.string.about_open_source))
                    }
                }
            }
        }
        if (devUnlocked) {
            mochiListSection(key = "dev") {
                row("dev_mode") {
                    MochiListRow(
                        title = "开发者模式",
                        subtitle = "显示文件投送 / WS 上屏等高级功能",
                        trailing = {
                            MochiSwitch(checked = devEnabled, onCheckedChange = {
                                devEnabled = it; p.isDeveloperModeEnabled = it
                            })
                        },
                    )
                }
            }
        }
        mochiListSection(key = "projects") {
            row("projects_label") {
                Text(
                    context.getString(R.string.about_projects),
                    color = NextNav.themeController?.currentColorScheme()?.onSurfaceVariant
                        ?: androidx.compose.ui.graphics.Color(0xFF9AA0A6),
                    style = androidx.compose.ui.text.TextStyle(fontSize = 12.sp),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
            for ((name, desc, url) in OPEN_SOURCE_PROJECTS) {
                row("proj_$name") {
                    MochiListRow(
                        title = name,
                        subtitle = if (url.isEmpty()) desc else "$desc\n$url",
                        chevron = url.isNotEmpty(),
                        onClick = { if (url.isNotEmpty()) openUrl(url) },
                    )
                }
            }
        }
        mochiListSection(key = "desc") {
            row("desc") {
                Text(
                    context.getString(R.string.about_desc),
                    color = NextNav.themeController?.currentColorScheme()?.onSurfaceVariant
                        ?: androidx.compose.ui.graphics.Color(0xFF9AA0A6),
                    style = androidx.compose.ui.text.TextStyle(fontSize = 12.sp),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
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
    var allowedRev by remember { mutableIntStateOf(0) }
    val allowedSet = remember(allowedRev) { p.notificationApps.toSet() }

    fun refreshListenerState() {
        val raw = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: ""
        listenerEnabled = raw.split(":").any {
            it.equals(context.packageName, ignoreCase = true) || it.endsWith("/" + context.packageName) || it.contains(context.packageName)
        }
    }

    // 从系统通知使用权页返回时同步 Prefs 与授权状态，避免开关显示与实际状态不一致
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        enabled = p.isNotificationSyncEnabled
        refreshListenerState()
    }

    LaunchedEffect(Unit) {
        refreshListenerState()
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

    MochiLazyLargeTitleScaffold(
        title = "通知同步",
        listState = NextNav.listStateFor("notifsync"),
        navigationIcon = { NextBackButton { NextNav.pop() } },
    ) {
        toggleRow(
            key = "notif_on", title = context.getString(R.string.notif_enable),
            subtitle = if (enabled && !listenerEnabled)
                context.getString(R.string.notif_permission_hint)
            else context.getString(R.string.notif_intro),
            checked = enabled,
            onChange = {
                enabled = it
                p.isNotificationSyncEnabled = it
                // 与主线一致：仅提示授权，不自动跳转系统设置页（避免页面重建导致开关显示回弹）
                if (it && !listenerEnabled) {
                    Toast.makeText(context, R.string.notif_permission_hint, Toast.LENGTH_LONG).show()
                }
            },
        )
        mochiListSection(key = "listener") {
            row("grant") {
                MochiListRow(
                    title = context.getString(R.string.notif_permission),
                    trailing = {
                        Text(context.getString(
                            if (listenerEnabled) R.string.notif_permission_granted
                            else R.string.notif_permission_denied
                        ))
                    },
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
        }
        toggleRow(
            key = "showsys", title = context.getString(R.string.notif_show_system),
            checked = showSystem,
            onChange = { showSystem = it; p.isNotificationShowSystemApps = it },
        )
        mochiListSection(key = "apps") {
            row("search") {
                MochiTextField(
                    value = filter,
                    onValueChange = { filter = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    placeholder = "搜索应用",
                )
            }
            row("select_all") {
                MochiListRow(
                    title = context.getString(R.string.notif_select_all),
                    subtitle = "按当前显示的系统应用开关与搜索条件全选",
                    onClick = {
                        val set = allowed()
                        var n = 0
                        for ((pkg, label) in pkgList) {
                            if (!showSystem && isSystemApp(context, pkg)) continue
                            if (filter.isNotEmpty() && !label.contains(filter, true) && !pkg.contains(filter, true)) continue
                            set.add(pkg)
                            n++
                        }
                        p.notificationApps = set
                        allowedRev++
                        Toast.makeText(context, context.getString(R.string.notif_select_all_done, n), Toast.LENGTH_SHORT).show()
                    },
                )
            }
            row("remove_all") {
                MochiListRow(
                    title = context.getString(R.string.notif_remove_all),
                    onClick = {
                        p.notificationApps = emptySet()
                        allowedRev++
                        Toast.makeText(context, R.string.notif_remove_all_done, Toast.LENGTH_SHORT).show()
                    },
                )
            }
            for ((pkg, label) in pkgList) {
                if (!showSystem && isSystemApp(context, pkg)) continue
                if (filter.isNotEmpty() && !label.contains(filter, true) && !pkg.contains(filter, true)) continue
                row("a_$pkg") {
                    MochiListRow(
                        title = label,
                        subtitle = pkg,
                        trailing = {
                            MochiSwitch(checked = allowedSet.contains(pkg), onCheckedChange = { on ->
                                val set = allowed()
                                if (on) set.add(pkg) else set.remove(pkg)
                                p.notificationApps = set
                                // 立即触发重组，避免 MochiSwitch 显示状态回弹（重进才更新）
                                allowedRev++
                            })
                        },
                    )
                }
            }
        }
    }
}

private fun isSystemApp(context: android.content.Context, pkg: String): Boolean = try {
    val ai = context.packageManager.getApplicationInfo(pkg, 0)
    (ai.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
} catch (_: Exception) { false }
