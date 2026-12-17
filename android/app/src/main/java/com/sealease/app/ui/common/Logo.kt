package com.sealease.app.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform

/**
 * The SeaLease mark: three stacked blocks, the top one in the accent colour. The shapes are those of the website's logo
 * (frontend components/brand/logo.tsx), which span x 1-39 and y 7.5-38. Decorative: name it where it is used.
 */
@Composable
fun LogoMark(modifier: Modifier = Modifier) {
    val ink = MaterialTheme.colorScheme.onBackground
    val accent = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val scale = minOf(size.width / 38f, size.height / 30.5f)
        withTransform({
            translate((size.width - 38f * scale) / 2, (size.height - 30.5f * scale) / 2)
            scale(scale, scale, pivot = Offset.Zero)
            translate(-1f, -7.5f)
        }) {
            block(2f, 29f, ink)
            block(5f, 20.5f, ink)
            block(8f, 12f, accent)
        }
    }
}

/** One block in perspective: its front face is 24 wide and 8 high, with lighter top and end faces. */
private fun DrawScope.block(x: Float, y: Float, color: Color) {
    fun face(vararg points: Pair<Float, Float>) = Path().apply {
        points.forEachIndexed { i, (px, py) -> if (i == 0) moveTo(px, py) else lineTo(px, py) }
        close()
    }
    val right = x + 24f
    drawPath(face(x to y, x + 5.5f to y - 3.5f, right + 5.5f to y - 3.5f, right to y), color, alpha = 0.55f)
    drawPath(face(right to y, right + 5.5f to y - 3.5f, right + 5.5f to y + 4.5f, right to y + 8f), color, alpha = 0.78f)
    drawPath(face(x to y, right to y, right to y + 8f, x to y + 8f), color)
}
