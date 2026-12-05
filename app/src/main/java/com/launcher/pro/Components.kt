package com.launcher.pro

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** Frosted-glass surface: translucent gradient fill + light-catching edge. */
fun Modifier.glass(p: Prefs, shape: Shape): Modifier = this
    .clip(shape)
    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = p.glass + 0.08f), Color.White.copy(alpha = p.glass * 0.5f))))
    .border(1.dp, Brush.linearGradient(listOf(Color.White.copy(0.55f), Color.White.copy(0.05f), Color.White.copy(0.25f))), shape)

/** Animated neon light sweeping around the edge. */
@Composable
fun Modifier.neonBorder(color: Color, corner: Dp): Modifier {
    val t by rememberInfiniteTransition(label = "neon").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(3500, easing = LinearEasing)), label = "t"
    )
    return this.drawWithContent {
        drawContent()
        val w = size.width
        drawRoundRect(
            brush = Brush.linearGradient(
                listOf(color, Color.Transparent, color),
                start = Offset(t * w, 0f), end = Offset(t * w + w, 0f), tileMode = TileMode.Repeated
            ),
            cornerRadius = CornerRadius(corner.toPx()),
            style = Stroke(2.5.dp.toPx())
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppIcon(
    app: AppItem, p: Prefs, index: Int,
    showLabel: Boolean = p.labels,
    onOpen: (Rect) -> Unit, onLong: () -> Unit
) {
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val press by animateFloatAsState(
        if (pressed) 0.78f else 1f, spring(dampingRatio = 0.35f, stiffness = 500f), label = "press"
    )
    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(minOf(index, 20) * p.d(28).toLong())
        enter.animateTo(1f, tween(p.d(520), easing = FastOutSlowInEasing))
    }
    Column(
        Modifier
            .widthIn(max = 84.dp)
            .graphicsLayer {
                val s = press * (0.5f + 0.5f * enter.value)
                scaleX = s; scaleY = s
                alpha = enter.value
                translationY = (1f - enter.value) * 70f
                rotationX = (1f - enter.value) * 35f
            }
            .onGloballyPositioned { bounds = it.boundsInWindow() }
            .combinedClickable(interactionSource = src, indication = null, onClick = { onOpen(bounds) }, onLongClick = onLong)
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            app.icon, app.label,
            Modifier.size(p.iconSize.dp).clip(RoundedCornerShape(p.iconCorner.toInt().coerceIn(0, 50)))
        )
        if (showLabel) {
            Text(
                app.label, color = Color.White, fontSize = 11.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp),
                style = LocalTextStyle.current.copy(shadow = Shadow(Color.Black, Offset(0f, 2f), 6f))
            )
        }
    }
}
