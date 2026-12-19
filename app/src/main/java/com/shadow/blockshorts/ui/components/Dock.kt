package com.shadow.blockshorts.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.shadow.blockshorts.ui.theme.LocalExtras
import com.shadow.blockshorts.ui.theme.tap

enum class Dest(val label: String) {
    Today("Today"),
    Archive("Archive"),
    Settings("Settings")
}

@Composable
fun Dock(selected: Dest, onSelect: (Dest) -> Unit, modifier: Modifier = Modifier) {
    val x = LocalExtras.current
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.navigationBarsPadding().padding(bottom = 12.dp).height(64.dp),
        shape = CircleShape,
        color = x.dock,
        border = BorderStroke(1.dp, x.dockBorder)
    ) {
        Row(
            Modifier
                .background(Brush.verticalGradient(listOf(cs.primary.copy(alpha = 0.16f), Color.Transparent)))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Dest.entries.forEach { d ->
                val on = d == selected
                val bg by animateColorAsState(if (on) cs.primary else Color.Transparent, label = "dock")
                val fg by animateColorAsState(if (on) cs.onPrimary else cs.onSurface, label = "dockfg")
                Box(
                    Modifier.size(50.dp).clip(CircleShape).background(bg).tap(Role.Tab) { onSelect(d) },
                    Alignment.Center
                ) {
                    DockIcon(d, fg)
                }
            }
        }
    }
}

@Composable
private fun DockIcon(dest: Dest, tint: Color) {
    Canvas(Modifier.size(24.dp)) {
        val s = size.minDimension
        val stroke = Stroke(width = s * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (dest) {
            Dest.Today -> { // house outline
                val p = Path().apply {
                    moveTo(s * 0.5f, s * 0.18f)
                    lineTo(s * 0.82f, s * 0.42f)
                    lineTo(s * 0.82f, s * 0.82f)
                    lineTo(s * 0.18f, s * 0.82f)
                    lineTo(s * 0.18f, s * 0.42f)
                    close()
                }
                drawPath(p, tint, style = stroke)
                drawLine(tint, androidx.compose.ui.geometry.Offset(s * 0.4f, s * 0.82f), androidx.compose.ui.geometry.Offset(s * 0.4f, s * 0.58f), strokeWidth = s * 0.085f, cap = StrokeCap.Round)
                drawLine(tint, androidx.compose.ui.geometry.Offset(s * 0.4f, s * 0.58f), androidx.compose.ui.geometry.Offset(s * 0.6f, s * 0.58f), strokeWidth = s * 0.085f, cap = StrokeCap.Round)
                drawLine(tint, androidx.compose.ui.geometry.Offset(s * 0.6f, s * 0.58f), androidx.compose.ui.geometry.Offset(s * 0.6f, s * 0.82f), strokeWidth = s * 0.085f, cap = StrokeCap.Round)
            }
            Dest.Archive -> { // stacked cards / list
                val r = s * 0.12f
                drawRoundRect(tint, topLeft = androidx.compose.ui.geometry.Offset(s * 0.18f, s * 0.2f), size = androidx.compose.ui.geometry.Size(s * 0.64f, s * 0.18f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r), style = stroke)
                drawRoundRect(tint, topLeft = androidx.compose.ui.geometry.Offset(s * 0.18f, s * 0.46f), size = androidx.compose.ui.geometry.Size(s * 0.64f, s * 0.18f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(r, r), style = stroke)
                drawLine(tint, androidx.compose.ui.geometry.Offset(s * 0.26f, s * 0.76f), androidx.compose.ui.geometry.Offset(s * 0.74f, s * 0.76f), strokeWidth = s * 0.085f, cap = StrokeCap.Round)
            }
            Dest.Settings -> { // sliders
                fun slider(y: Float, x: Float) {
                    drawLine(tint, androidx.compose.ui.geometry.Offset(s * 0.2f, s * y), androidx.compose.ui.geometry.Offset(s * 0.8f, s * y), strokeWidth = s * 0.075f, cap = StrokeCap.Round)
                    drawCircle(tint, radius = s * 0.09f, center = androidx.compose.ui.geometry.Offset(s * x, s * y), style = stroke)
                }
                slider(0.3f, 0.62f)
                slider(0.52f, 0.38f)
                slider(0.74f, 0.68f)
            }
        }
    }
}
