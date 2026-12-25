package cn.b4qaq.simplefetchdroid.ui.compose

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ui.feice.mochi.basic.Text
import ui.feice.mochi.theme.darkColorScheme

/** 二级页面左上角返回按钮（对应正常版 SF 的左上角返回箭头）。 */
@Composable
fun NextBackButton(onClick: () -> Unit) {
    val scheme = NextNav.themeController?.currentColorScheme()
        ?: darkColorScheme(Color(0xFF3D7DFE))
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(scheme.surfaceContainerHigh)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(20.dp)) {
            val stroke = 2.dp.toPx()
            val c = scheme.onSurface
            val y = size.height * 0.5f
            val left = size.width * 0.16f
            drawLine(c, Offset(size.width * 0.86f, y), Offset(left, y), stroke, StrokeCap.Round)
            drawLine(c, Offset(size.width * 0.44f, size.height * 0.22f), Offset(left, y), stroke, StrokeCap.Round)
            drawLine(c, Offset(size.width * 0.44f, size.height * 0.78f), Offset(left, y), stroke, StrokeCap.Round)
        }
    }
}

/**
 * 全宽键值行：MochiListRow 的 value 被限制为 168.dp 单行省略，长设备名 / 序列号 /
 * AuthKey 会被截断；本组件使用整行宽度自动换行，保证任何长度完整显示。
 * 放在 mochiListSection 的 row(key) 内使用，继承分组卡片与分隔线样式。
 */
@Composable
fun MochiWideValueRow(
    title: String,
    value: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val scheme = NextNav.themeController?.currentColorScheme()
        ?: darkColorScheme(Color(0xFF3D7DFE))
    val clickable = if (onClick != null || onLongClick != null) {
        Modifier.combinedClickable(onClick = { onClick?.invoke() }, onLongClick = onLongClick)
    } else Modifier
    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .then(clickable),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Text(
                title,
                color = scheme.onSurface,
                style = TextStyle(fontSize = 15.sp, lineHeight = 21.sp),
                modifier = Modifier.weight(0.9f),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                value,
                color = scheme.onSurfaceVariant,
                style = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, textAlign = TextAlign.End),
                modifier = Modifier.weight(1.6f),
            )
        }
        if (!subtitle.isNullOrEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(
                subtitle,
                color = scheme.onSurfaceVariant,
                style = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
            )
        }
    }
}

/** Android 10 及以下：Dialog 窗口默认不随输入法缩放，Compose 拿不到 IME insets 高度，
 *  MochiDialog 也就不会随键盘上移。在对话框内容里调用本助手，为对话框窗口强制
 *  SOFT_INPUT_ADJUST_RESIZE，让低版本同样报告 IME insets。 */
@Composable
fun NextDialogImeResize() {
    if (android.os.Build.VERSION.SDK_INT >= 30) return
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(Unit) {
        try {
            val w = (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
            w?.setSoftInputMode(
                android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or
                        android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
            )
        } catch (_: Exception) { }
        onDispose { }
    }
}
