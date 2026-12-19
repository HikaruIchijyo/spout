package com.shadow.blockshorts.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

fun Modifier.glowBackdrop(primary: Color, strength: Float = 1f): Modifier = drawBehind {
    val w = size.width; val h = size.height
    drawRect(Brush.radialGradient(listOf(primary.copy(alpha = 0.30f * strength), Color.Transparent), center = androidx.compose.ui.geometry.Offset(w * 0.12f, h * 0.06f), radius = w * 0.95f))
    drawRect(Brush.radialGradient(listOf(Color(0xFF7B5CFF).copy(alpha = 0.26f * strength), Color.Transparent), center = androidx.compose.ui.geometry.Offset(w * 0.98f, h * 0.34f), radius = w * 0.95f))
    drawRect(Brush.radialGradient(listOf(Color(0xFF00A6C8).copy(alpha = 0.20f * strength), Color.Transparent), center = androidx.compose.ui.geometry.Offset(w * 0.28f, h), radius = w * 1.05f))
}

@Composable
fun cardBorder(): BorderStroke = if (LocalExtras.current.glass)
    BorderStroke(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.06f))))
else
    BorderStroke(1.dp, androidx.compose.material3.MaterialTheme.colorScheme.outlineVariant)

@Composable
fun Modifier.tap(role: Role = Role.Button, onClick: () -> Unit): Modifier = composed {
    val h = LocalHapticFeedback.current
    clickable(role = role) {
        h.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        onClick()
    }
}

@Composable
fun Modifier.stagger(index: Int): Modifier = composed {
    val reduced = LocalReducedMotion.current
    var shown by remember { mutableStateOf(reduced) }
    LaunchedEffect(reduced) {
        if (!reduced) {
            delay(minOf(index, 8) * 40L)
            shown = true
        } else {
            shown = true
        }
    }
    val a by animateFloatAsState(
        targetValue = if (shown || reduced) 1f else 0f,
        animationSpec = tween(if (reduced) 0 else 240),
        label = "stagger"
    )
    graphicsLayer {
        alpha = a
        if (!reduced) translationY = (1f - a) * 12.dp.toPx()
    }
}
