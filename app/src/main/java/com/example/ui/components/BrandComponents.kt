package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Group
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.ui.theme.BrandBlue
import com.example.ui.theme.BrandSuccess
import com.example.ui.theme.LocalHeyDudeColors
import com.example.ui.theme.RobotoFamily

/**
 * Custom vector brand mark matching the hey Dude smiling "hd" chat bubble reference logo.
 */
@Composable
fun HeyDudeLogo(
    modifier: Modifier = Modifier,
    size: Dp = 88.dp,
    bubbleColor: Color = BrandBlue,
    contentColor: Color = Color.White
) {
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            val bubblePath = Path().apply {
                moveTo(w * 0.50f, h * 0.08f)
                cubicTo(w * 0.20f, h * 0.08f, w * 0.06f, h * 0.26f, w * 0.06f, h * 0.47f)
                cubicTo(w * 0.06f, h * 0.59f, w * 0.11f, h * 0.69f, w * 0.19f, h * 0.76f)
                lineTo(w * 0.12f, h * 0.94f)
                quadraticTo(w * 0.11f, h * 0.98f, w * 0.16f, h * 0.96f)
                lineTo(w * 0.34f, h * 0.85f)
                cubicTo(w * 0.39f, h * 0.87f, w * 0.45f, h * 0.88f, w * 0.50f, h * 0.88f)
                cubicTo(w * 0.80f, h * 0.88f, w * 0.94f, h * 0.70f, w * 0.94f, h * 0.47f)
                cubicTo(w * 0.94f, h * 0.26f, w * 0.80f, h * 0.08f, w * 0.50f, h * 0.08f)
                close()
            }
            drawPath(bubblePath, color = bubbleColor)

            val smilePath = Path().apply {
                moveTo(w * 0.34f, h * 0.67f)
                quadraticTo(w * 0.50f, h * 0.79f, w * 0.66f, h * 0.67f)
            }
            drawPath(
                smilePath,
                color = contentColor,
                style = Stroke(width = w * 0.062f, cap = StrokeCap.Round)
            )
        }
        Text(
            text = "hd",
            color = contentColor,
            fontFamily = RobotoFamily,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.39f).sp,
            letterSpacing = (-1).sp,
            modifier = Modifier.padding(bottom = size * 0.14f)
        )
    }
}

@Composable
fun AvatarCircle(
    name: String,
    imageUrl: String? = null,
    size: Dp = 48.dp,
    isGroup: Boolean = false,
    showOnlineDot: Boolean = false,
    ringColor: Color? = null,
    modifier: Modifier = Modifier
) {
    val extra = LocalHeyDudeColors.current
    val initialColor = avatarColorFor(name)
    val outerSize = if (ringColor != null) size + 6.dp else size

    Box(modifier = modifier.size(outerSize), contentAlignment = Alignment.Center) {
        if (ringColor != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .border(2.5.dp, ringColor, CircleShape)
            )
        }
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(initialColor, initialColor.copy(alpha = 0.80f))
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            if (!imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = "$name avatar",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (isGroup) {
                Icon(
                    imageVector = Icons.Filled.Group,
                    contentDescription = "$name group icon",
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.52f)
                )
            } else {
                Text(
                    text = name.trim().take(2).uppercase().ifBlank { "HD" },
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = (size.value * 0.34f).sp
                )
            }
        }
        if (showOnlineDot) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size((size * 0.28f).coerceAtLeast(11.dp))
                    .clip(CircleShape)
                    .background(extra.incomingBubble)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(BrandSuccess)
            )
        }
    }
}

private fun avatarColorFor(name: String): Color {
    val palette = listOf(
        Color(0xFF1769E8),
        Color(0xFF0F9D6B),
        Color(0xFF6D28D9),
        Color(0xFF0284C7),
        Color(0xFFD97706),
        Color(0xFFDB2777),
        Color(0xFF4F46E5)
    )
    val idx = (name.hashCode() and Int.MAX_VALUE) % palette.size
    return palette[idx]
}

@Composable
fun ReadReceiptIcon(status: String, modifier: Modifier = Modifier) {
    val extra = LocalHeyDudeColors.current
    val (icon, tint, desc) = when (status) {
        "read" -> Triple(Icons.Filled.DoneAll, extra.readTick, "Read")
        "delivered" -> Triple(Icons.Filled.DoneAll, MaterialTheme.colorScheme.onSurfaceVariant, "Delivered")
        else -> Triple(Icons.Filled.Done, MaterialTheme.colorScheme.onSurfaceVariant, "Sent")
    }
    Icon(
        imageVector = icon,
        contentDescription = desc,
        tint = tint,
        modifier = modifier.size(16.dp)
    )
}

@Composable
fun WaveformBarView(
    amplitudes: List<Float>,
    progress: Float,
    activeColor: Color,
    inactiveColor: Color,
    modifier: Modifier = Modifier
) {
    val bars = if (amplitudes.isNotEmpty()) amplitudes else listOf(
        0.25f, 0.55f, 0.35f, 0.8f, 0.65f, 0.4f, 0.9f, 0.7f, 0.3f, 0.55f,
        0.85f, 0.5f, 0.35f, 0.75f, 0.6f, 0.4f, 0.9f, 0.5f, 0.3f, 0.6f,
        0.45f, 0.7f, 0.35f, 0.5f
    )
    Canvas(modifier = modifier.height(26.dp)) {
        val count = bars.size
        val step = size.width / count.toFloat()
        val barWidth = (step * 0.52f).coerceAtLeast(2.dp.toPx())
        bars.forEachIndexed { idx, amp ->
            val ratio = idx.toFloat() / count.toFloat()
            val color = if (ratio <= progress) activeColor else inactiveColor
            val barHeight = (size.height * amp.coerceIn(0.15f, 1f)).coerceAtLeast(4.dp.toPx())
            val x = idx * step + step / 2f
            drawLine(
                color = color,
                start = Offset(x, (size.height - barHeight) / 2f),
                end = Offset(x, (size.height + barHeight) / 2f),
                strokeWidth = barWidth,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
fun EmptyStateView(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(72.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(34.dp)
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = onAction,
                shape = RoundedCornerShape(24.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier.height(48.dp)
            ) {
                Text(actionLabel, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
fun StatusBadgePill(
    text: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color
        )
    }
}
