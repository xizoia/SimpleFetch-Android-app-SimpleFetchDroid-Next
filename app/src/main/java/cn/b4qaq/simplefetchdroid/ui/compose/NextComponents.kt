package cn.b4qaq.simplefetchdroid.ui.compose

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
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
