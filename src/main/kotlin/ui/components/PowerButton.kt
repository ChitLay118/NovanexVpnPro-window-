package ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import ui.theme.NovanexVpnProAmber
import ui.theme.NovanexVpnProGreen
import ui.theme.NovanexVpnProOrange

@Composable
fun PowerButton(
    isConnected: Boolean,
    isConnecting: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val infiniteTransition = rememberInfiniteTransition(label = "power_btn_effects")

    val scale by animateFloatAsState(
        targetValue = when {
            isHovered && !isConnecting -> 1.06f
            isConnected -> 1.03f
            isConnecting -> 0.97f
            else -> 1f
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "scale"
    )

    val ripple1 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ripple1"
    )
    val ripple2 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, delayMillis = 1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ripple2"
    )

    val idleBreath by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.65f,
        animationSpec = infiniteRepeatable(
            animation = tween(2000, easing = EaseInOutSine),
            repeatMode = RepeatMode.Reverse
        ),
        label = "idleBreath"
    )

    val orbitalAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (isConnecting) 1400 else 6000,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbitalAngle"
    )

    val corePulse by infiniteTransition.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.22f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = EaseInOutSine),
            repeatMode = RepeatMode.Reverse
        ),
        label = "corePulse"
    )

    val ringAccentColor by animateColorAsState(
        targetValue = when {
            isConnected -> NovanexVpnProGreen
            isConnecting -> NovanexVpnProAmber
            else -> MaterialTheme.colorScheme.primary
        },
        animationSpec = tween(500),
        label = "ringAccent"
    )

    val coreSurfaceColor by animateColorAsState(
        targetValue = MaterialTheme.colorScheme.surface.copy(alpha = if (isHovered) 0.96f else 0.88f),
        animationSpec = tween(300),
        label = "coreSurface"
    )

    val iconTint by animateColorAsState(
        targetValue = when {
            isConnected -> Color.White
            isConnecting -> NovanexVpnProAmber
            else -> MaterialTheme.colorScheme.onSurface
        },
        animationSpec = tween(400),
        label = "iconTint"
    )

    Box(
        modifier = modifier.size(236.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = 86.dp.toPx()
            val maxRippleExpand = 30.dp.toPx()

            if (isConnected || isConnecting) {
                val r1 = baseRadius + ripple1 * maxRippleExpand
                val a1 = (1f - ripple1) * 0.42f
                drawCircle(
                    color = ringAccentColor.copy(alpha = a1),
                    radius = r1,
                    center = center,
                    style = Stroke(width = 2.5.dp.toPx())
                )
                val r2 = baseRadius + ripple2 * maxRippleExpand
                val a2 = (1f - ripple2) * 0.35f
                drawCircle(
                    color = ringAccentColor.copy(alpha = a2),
                    radius = r2,
                    center = center,
                    style = Stroke(width = 2.dp.toPx())
                )
            } else {
                drawCircle(
                    color = ringAccentColor.copy(alpha = (0.14f + idleBreath * 0.18f) + if (isHovered) 0.12f else 0f),
                    radius = baseRadius + 10.dp.toPx() + idleBreath * 4.dp.toPx(),
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx())
                )
            }

            val glowAlpha = when {
                isConnected -> 0.38f
                isConnecting -> 0.30f
                isHovered -> 0.24f
                else -> 0.12f * idleBreath
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ringAccentColor.copy(alpha = glowAlpha),
                        Color.Transparent
                    ),
                    center = center,
                    radius = baseRadius + 32.dp.toPx()
                ),
                radius = baseRadius + 32.dp.toPx(),
                center = center
            )

            val arcRadius = baseRadius + 7.dp.toPx()
            val arcSize = Size(arcRadius * 2, arcRadius * 2)
            val arcTopLeft = Offset(center.x - arcRadius, center.y - arcRadius)

            rotate(degrees = orbitalAngle, pivot = center) {
                if (isConnecting) {
                    drawArc(
                        brush = Brush.sweepGradient(
                            colors = listOf(
                                Color.Transparent,
                                NovanexVpnProAmber.copy(alpha = 0.4f),
                                NovanexVpnProOrange
                            ),
                            center = center
                        ),
                        startAngle = 0f,
                        sweepAngle = 220f,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                    )
                } else if (isConnected) {
                    drawArc(
                        brush = Brush.sweepGradient(
                            colors = listOf(
                                NovanexVpnProGreen.copy(alpha = 0.15f),
                                NovanexVpnProGreen.copy(alpha = 0.75f),
                                NovanexVpnProAmber.copy(alpha = 0.65f),
                                NovanexVpnProGreen.copy(alpha = 0.15f)
                            ),
                            center = center
                        ),
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = arcSize,
                        style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .size(168.dp)
                .scale(scale)
                .shadow(
                    elevation = if (isConnected) 24.dp else 12.dp,
                    shape = CircleShape,
                    ambientColor = ringAccentColor.copy(alpha = 0.4f),
                    spotColor = ringAccentColor.copy(alpha = 0.4f)
                )
                .clip(CircleShape)
                .background(
                    if (isConnected) {
                        Brush.linearGradient(
                            colors = listOf(NovanexVpnProAmber, NovanexVpnProOrange)
                        )
                    } else {
                        Brush.radialGradient(
                            colors = listOf(
                                coreSurfaceColor,
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
                            )
                        )
                    }
                )
                .border(
                    width = if (isConnected || isHovered) 2.dp else 1.5.dp,
                    brush = Brush.linearGradient(
                        colors = if (isConnected) {
                            listOf(Color.White.copy(alpha = 0.65f), Color.White.copy(alpha = 0.15f))
                        } else {
                            listOf(
                                ringAccentColor.copy(alpha = if (isHovered) 0.7f else 0.45f),
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                            )
                        }
                    ),
                    shape = CircleShape
                )
                .hoverable(interactionSource)
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(bounded = true, color = ringAccentColor),
                    onClick = onClick
                )
                .testTag("power_toggle_button"),
            contentAlignment = Alignment.Center
        ) {
            if (isConnected || isConnecting) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = corePulse),
                                    Color.Transparent
                                )
                            )
                        )
                )
            }

            Icon(
                imageVector = Icons.Default.PowerSettingsNew,
                contentDescription = if (isConnected) "Disconnect VPN" else "Connect VPN",
                tint = iconTint,
                modifier = Modifier.size(64.dp)
            )
        }
    }
}
