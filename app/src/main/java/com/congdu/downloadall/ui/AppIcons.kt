package com.congdu.downloadall.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class DetectedPlatform(
    val displayName: String,
    val badgeText: String,
    val colors: List<Color>,
    val domains: List<String>
) {
    YOUTUBE("YouTube", "▶", listOf(Color(0xFFFF0033), Color(0xFFCC0022)), listOf("youtube.com", "youtu.be")),
    TIKTOK("TikTok", "♪", listOf(Color(0xFF00F2EA), Color(0xFFFF0050)), listOf("tiktok.com", "douyin.com")),
    FACEBOOK("Facebook", "f", listOf(Color(0xFF1877F2), Color(0xFF0B5ED7)), listOf("facebook.com", "fb.watch", "fb.com")),
    INSTAGRAM("Instagram", "◎", listOf(Color(0xFFF58529), Color(0xFFDD2A7B), Color(0xFF8134AF)), listOf("instagram.com", "instagr.am")),
    X("X", "𝕏", listOf(Color(0xFF334155), Color(0xFF0F172A)), listOf("x.com", "twitter.com")),
    THREADS("Threads", "@", listOf(Color(0xFF8B5CF6), Color(0xFF4C1D95)), listOf("threads.net", "threads.com"));

    companion object {
        fun detectFromUrl(url: String): DetectedPlatform? {
            val lower = url.lowercase()
            return entries.firstOrNull { platform ->
                platform.domains.any { domain -> lower.contains(domain) }
            }
        }
    }
}

@Composable
fun PlatformBadgeItem(
    platform: DetectedPlatform,
    isHighlighted: Boolean,
    modifier: Modifier = Modifier
) {
    val borderWidth by animateDpAsState(if (isHighlighted) 2.dp else 0.dp, label = "border")
    val borderColor by animateColorAsState(
        if (isHighlighted) Color.White else Color.Transparent,
        label = "borderColor"
    )

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(if (isHighlighted) 46.dp else 42.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Brush.linearGradient(platform.colors))
                .border(borderWidth, borderColor, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = platform.badgeText,
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
        Text(
            text = platform.displayName,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.Medium,
            color = if (isHighlighted) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
    }
}

@Composable
fun AppLogoBadge(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF06B6D4), Color(0xFF3B82F6), Color(0xFF8B5CF6))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.material3.Icon(
            imageVector = AppVectorIcons.Download,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(24.dp)
        )
    }
}

/**
 * Lightweight custom vector icons so we don't need the 15MB material-icons-extended library.
 */
object AppVectorIcons {

    val Download: ImageVector by lazy {
        ImageVector.Builder(
            name = "Download",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3f)
                lineTo(12f, 15f)
                moveTo(7f, 10f)
                lineTo(12f, 15f)
                lineTo(17f, 10f)
                moveTo(5f, 19f)
                lineTo(19f, 19f)
            }
        }.build()
    }

    val Video: ImageVector by lazy {
        ImageVector.Builder(
            name = "Video",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(4f, 6f)
                horizontalLineTo(15f)
                quadTo(17f, 6f, 17f, 8f)
                verticalLineTo(16f)
                quadTo(17f, 18f, 15f, 18f)
                horizontalLineTo(4f)
                quadTo(2f, 18f, 2f, 16f)
                verticalLineTo(8f)
                quadTo(2f, 6f, 4f, 6f)
                close()
                moveTo(17f, 10f)
                lineTo(22f, 7f)
                verticalLineTo(17f)
                lineTo(17f, 14f)
            }
        }.build()
    }

    val Music: ImageVector by lazy {
        ImageVector.Builder(
            name = "Music",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(9f, 18f)
                verticalLineTo(5f)
                lineTo(20f, 3f)
                verticalLineTo(16f)
                moveTo(9f, 18f)
                arcTo(2.5f, 2.5f, 0f, true, true, 4f, 18f)
                arcTo(2.5f, 2.5f, 0f, true, true, 9f, 18f)
                moveTo(20f, 16f)
                arcTo(2.5f, 2.5f, 0f, true, true, 15f, 16f)
                arcTo(2.5f, 2.5f, 0f, true, true, 20f, 16f)
            }
        }.build()
    }

    val Folder: ImageVector by lazy {
        ImageVector.Builder(
            name = "Folder",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(3f, 7f)
                quadTo(3f, 5f, 5f, 5f)
                horizontalLineTo(9.5f)
                lineTo(11.5f, 7.5f)
                horizontalLineTo(19f)
                quadTo(21f, 7.5f, 21f, 9.5f)
                verticalLineTo(17.5f)
                quadTo(21f, 19.5f, 19f, 19.5f)
                horizontalLineTo(5f)
                quadTo(3f, 19.5f, 3f, 17.5f)
                close()
            }
        }.build()
    }

    val Paste: ImageVector by lazy {
        ImageVector.Builder(
            name = "Paste",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(9f, 4f)
                horizontalLineTo(15f)
                verticalLineTo(7f)
                horizontalLineTo(9f)
                close()
                moveTo(9f, 5f)
                horizontalLineTo(6f)
                quadTo(5f, 5f, 5f, 6f)
                verticalLineTo(19f)
                quadTo(5f, 20f, 6f, 20f)
                horizontalLineTo(18f)
                quadTo(19f, 20f, 19f, 19f)
                verticalLineTo(6f)
                quadTo(19f, 5f, 18f, 5f)
                horizontalLineTo(15f)
            }
        }.build()
    }

    val Update: ImageVector by lazy {
        ImageVector.Builder(
            name = "Update",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 3f)
                arcTo(9f, 9f, 0f, true, true, 5.6f, 18.4f)
                moveTo(12f, 8f)
                verticalLineTo(15f)
                moveTo(9f, 12f)
                lineTo(12f, 15f)
                lineTo(15f, 12f)
            }
        }.build()
    }

    val Image: ImageVector by lazy {
        ImageVector.Builder(
            name = "Image",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5f, 4f)
                horizontalLineTo(19f)
                quadTo(21f, 4f, 21f, 6f)
                verticalLineTo(18f)
                quadTo(21f, 20f, 19f, 20f)
                horizontalLineTo(5f)
                quadTo(3f, 20f, 3f, 18f)
                verticalLineTo(6f)
                quadTo(3f, 4f, 5f, 4f)
                close()
                moveTo(4f, 16.5f)
                lineTo(9.5f, 11.5f)
                lineTo(13.5f, 15.5f)
                lineTo(16.5f, 12.5f)
                lineTo(20.5f, 16.5f)
                moveTo(10f, 8.5f)
                arcTo(1.5f, 1.5f, 0f, true, true, 7f, 8.5f)
                arcTo(1.5f, 1.5f, 0f, true, true, 10f, 8.5f)
            }
        }.build()
    }

    val Key: ImageVector by lazy {
        ImageVector.Builder(
            name = "Key",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(10f, 14f)
                arcTo(4f, 4f, 0f, true, true, 10f, 6f)
                arcTo(4f, 4f, 0f, true, true, 10f, 14f)
                moveTo(13.5f, 10f)
                horizontalLineTo(21f)
                moveTo(18f, 10f)
                verticalLineTo(13f)
                moveTo(21f, 10f)
                verticalLineTo(13f)
            }
        }.build()
    }
}
