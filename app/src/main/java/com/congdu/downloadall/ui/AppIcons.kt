package com.congdu.downloadall.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class DetectedPlatform(
    val displayName: String,
    val accentColors: List<Color>,
    val domains: List<String>
) {
    YOUTUBE("YouTube", listOf(Color(0xFFFF0000), Color(0xFFCC0000)), listOf("youtube.com", "youtu.be")),
    TIKTOK("TikTok", listOf(Color(0xFF25F4EE), Color(0xFFFE2C55)), listOf("tiktok.com", "douyin.com")),
    FACEBOOK("Facebook", listOf(Color(0xFF1877F2), Color(0xFF0C5FD4)), listOf("facebook.com", "fb.watch", "fb.com")),
    INSTAGRAM("Instagram", listOf(Color(0xFFF58529), Color(0xFFDD2A7B), Color(0xFF8134AF)), listOf("instagram.com", "instagr.am")),
    X("X", listOf(Color(0xFF1E293B), Color(0xFF0F172A)), listOf("x.com", "twitter.com")),
    THREADS("Threads", listOf(Color(0xFF1E1E24), Color(0xFF0F0F12)), listOf("threads.net", "threads.com"));

    companion object {
        fun detectFromUrl(url: String): DetectedPlatform? {
            val lower = url.lowercase()
            return entries.firstOrNull { platform ->
                platform.domains.any { domain -> lower.contains(domain) }
            }
        }
    }
}

/**
 * Renders the authentic official brand icon for each supported platform using crisp vector paths.
 */
@Composable
fun OfficialPlatformIcon(
    platform: DetectedPlatform,
    size: Dp = 42.dp,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(size * 0.28f)
    when (platform) {
        DetectedPlatform.YOUTUBE -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(shape)
                    .background(Color(0xFFFF0000)),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = this.size.width
                    val h = this.size.height
                    // Crisp centered YouTube play triangle
                    val path = Path().apply {
                        moveTo(w * 0.40f, h * 0.30f)
                        lineTo(w * 0.72f, h * 0.50f)
                        lineTo(w * 0.40f, h * 0.70f)
                        close()
                    }
                    drawPath(path, Color.White)
                }
            }
        }

        DetectedPlatform.TIKTOK -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(shape)
                    .background(Color(0xFF0B0B0F))
                    .border(0.75.dp, Color(0xFF27272A), shape),
                contentAlignment = Alignment.Center
            ) {
                // Authentic layered cyan + red + white TikTok musical note
                Icon(
                    imageVector = BrandVectorIcons.TikTokNote,
                    contentDescription = "TikTok",
                    tint = Color(0xFF25F4EE),
                    modifier = Modifier
                        .size(size * 0.62f)
                        .padding(end = 2.dp, bottom = 2.dp)
                )
                Icon(
                    imageVector = BrandVectorIcons.TikTokNote,
                    contentDescription = null,
                    tint = Color(0xFFFE2C55),
                    modifier = Modifier
                        .size(size * 0.62f)
                        .padding(start = 2.dp, top = 2.dp)
                )
                Icon(
                    imageVector = BrandVectorIcons.TikTokNote,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.62f)
                )
            }
        }

        DetectedPlatform.FACEBOOK -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(shape)
                    .background(Color(0xFF1877F2)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = BrandVectorIcons.FacebookF,
                    contentDescription = "Facebook",
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.72f)
                )
            }
        }

        DetectedPlatform.INSTAGRAM -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(shape)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                Color(0xFFFEDA75),
                                Color(0xFFFA7E1E),
                                Color(0xFFD62976),
                                Color(0xFF962FBF),
                                Color(0xFF4F5BD5)
                            ),
                            start = Offset(0f, Float.POSITIVE_INFINITY),
                            end = Offset(Float.POSITIVE_INFINITY, 0f)
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(size * 0.62f)) {
                    val strokeW = this.size.width * 0.105f
                    val inset = strokeW / 2f
                    // Outer rounded camera body
                    drawRoundRect(
                        color = Color.White,
                        topLeft = Offset(inset, inset),
                        size = Size(this.size.width - strokeW, this.size.height - strokeW),
                        cornerRadius = CornerRadius(this.size.width * 0.28f),
                        style = Stroke(width = strokeW)
                    )
                    // Center lens ring
                    drawCircle(
                        color = Color.White,
                        radius = this.size.width * 0.22f,
                        center = Offset(this.size.width / 2f, this.size.height / 2f),
                        style = Stroke(width = strokeW)
                    )
                    // Top-right flash dot
                    drawCircle(
                        color = Color.White,
                        radius = this.size.width * 0.065f,
                        center = Offset(this.size.width * 0.76f, this.size.height * 0.24f)
                    )
                }
            }
        }

        DetectedPlatform.X -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(shape)
                    .background(Color(0xFF0A0A0D))
                    .border(0.75.dp, Color(0xFF334155), shape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = BrandVectorIcons.XLogo,
                    contentDescription = "X",
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.56f)
                )
            }
        }

        DetectedPlatform.THREADS -> {
            Box(
                modifier = modifier
                    .size(size)
                    .clip(shape)
                    .background(Color(0xFF101014))
                    .border(0.75.dp, Color(0xFF334155), shape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = BrandVectorIcons.ThreadsAt,
                    contentDescription = "Threads",
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.62f)
                )
            }
        }
    }
}

@Composable
fun PlatformDockItem(
    platform: DetectedPlatform,
    isHighlighted: Boolean,
    modifier: Modifier = Modifier
) {
    val scale by animateFloatAsState(if (isHighlighted) 1.08f else 1f, label = "dockScale")
    val ringColor by animateColorAsState(
        if (isHighlighted) MaterialTheme.colorScheme.primary else Color.Transparent,
        label = "dockRing"
    )

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .scale(scale)
                .clip(RoundedCornerShape(15.dp))
                .border(2.dp, ringColor, RoundedCornerShape(15.dp))
                .padding(2.dp),
            contentAlignment = Alignment.Center
        ) {
            OfficialPlatformIcon(platform = platform, size = 40.dp)
        }
        Text(
            text = platform.displayName,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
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
        Icon(
            imageVector = AppVectorIcons.Download,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(22.dp)
        )
    }
}

private object BrandVectorIcons {

    val FacebookF: ImageVector by lazy {
        ImageVector.Builder(
            name = "FacebookF",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.White)) {
                moveTo(13.8f, 22f)
                verticalLineTo(13.2f)
                horizontalLineTo(16.7f)
                lineTo(17.15f, 9.8f)
                horizontalLineTo(13.8f)
                verticalLineTo(7.6f)
                curveTo(13.8f, 6.6f, 14.1f, 5.9f, 15.5f, 5.9f)
                horizontalLineTo(17.3f)
                verticalLineTo(2.9f)
                curveTo(16.95f, 2.85f, 15.85f, 2.75f, 14.6f, 2.75f)
                curveTo(11.9f, 2.75f, 10.1f, 4.4f, 10.1f, 7.35f)
                verticalLineTo(9.8f)
                horizontalLineTo(7.1f)
                verticalLineTo(13.2f)
                horizontalLineTo(10.1f)
                verticalLineTo(22f)
                close()
            }
        }.build()
    }

    val TikTokNote: ImageVector by lazy {
        ImageVector.Builder(
            name = "TikTokNote",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.White)) {
                moveTo(16.6f, 5.82f)
                curveTo(15.72f, 4.82f, 15.2f, 3.51f, 15.2f, 2.08f)
                horizontalLineTo(12.1f)
                verticalLineTo(15.52f)
                curveTo(12.1f, 17.07f, 10.85f, 18.32f, 9.3f, 18.32f)
                curveTo(7.75f, 18.32f, 6.5f, 17.07f, 6.5f, 15.52f)
                curveTo(6.5f, 13.97f, 7.75f, 12.72f, 9.3f, 12.72f)
                curveTo(9.58f, 12.72f, 9.85f, 12.76f, 10.1f, 12.84f)
                verticalLineTo(9.64f)
                curveTo(9.84f, 9.6f, 9.57f, 9.58f, 9.3f, 9.58f)
                curveTo(6.02f, 9.58f, 3.36f, 12.24f, 3.36f, 15.52f)
                curveTo(3.36f, 18.8f, 6.02f, 21.46f, 9.3f, 21.46f)
                curveTo(12.58f, 21.46f, 15.24f, 18.8f, 15.24f, 15.52f)
                verticalLineTo(8.56f)
                curveTo(16.5f, 9.47f, 18.04f, 10f, 19.72f, 10f)
                verticalLineTo(6.9f)
                curveTo(18.5f, 6.9f, 17.4f, 6.48f, 16.6f, 5.82f)
                close()
            }
        }.build()
    }

    val XLogo: ImageVector by lazy {
        ImageVector.Builder(
            name = "XLogo",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.White)) {
                moveTo(18.244f, 2.25f)
                horizontalLineTo(21.552f)
                lineTo(14.325f, 10.51f)
                lineTo(22.827f, 21.75f)
                horizontalLineTo(16.17f)
                lineTo(10.956f, 14.933f)
                lineTo(4.99f, 21.75f)
                horizontalLineTo(1.68f)
                lineTo(9.41f, 12.915f)
                lineTo(1.254f, 2.25f)
                horizontalLineTo(8.08f)
                lineTo(12.793f, 8.481f)
                close()
                moveTo(17.083f, 19.77f)
                horizontalLineTo(18.916f)
                lineTo(7.084f, 4.126f)
                horizontalLineTo(5.117f)
                close()
            }
        }.build()
    }

    val ThreadsAt: ImageVector by lazy {
        ImageVector.Builder(
            name = "ThreadsAt",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                // Outer Threads C-loop
                moveTo(17.8f, 18.6f)
                curveTo(16.2f, 20.1f, 14.2f, 20.9f, 11.9f, 20.9f)
                curveTo(6.9f, 20.9f, 3.3f, 17.2f, 3.3f, 12.0f)
                curveTo(3.3f, 6.8f, 6.9f, 3.1f, 12.1f, 3.1f)
                curveTo(17.2f, 3.1f, 20.6f, 6.6f, 20.6f, 11.8f)
                curveTo(20.6f, 15.1f, 18.9f, 17.0f, 16.5f, 17.0f)
                curveTo(14.8f, 17.0f, 13.8f, 15.9f, 13.8f, 14.2f)
                verticalLineTo(10.5f)
                curveTo(13.8f, 8.7f, 12.6f, 7.6f, 10.9f, 7.6f)
                curveTo(9.3f, 7.6f, 8.1f, 8.6f, 7.9f, 10.0f)
                // Inner loop
                moveTo(13.8f, 12.1f)
                curveTo(13.0f, 11.4f, 11.9f, 11.1f, 10.7f, 11.2f)
                curveTo(8.9f, 11.4f, 7.8f, 12.6f, 7.9f, 14.2f)
                curveTo(8.0f, 15.7f, 9.2f, 16.7f, 10.9f, 16.6f)
                curveTo(12.5f, 16.5f, 13.7f, 15.4f, 13.8f, 13.9f)
            }
        }.build()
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

    val Pause: ImageVector by lazy {
        ImageVector.Builder(
            name = "Pause",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(6f, 5f)
                horizontalLineTo(10f)
                verticalLineTo(19f)
                horizontalLineTo(6f)
                close()
                moveTo(14f, 5f)
                horizontalLineTo(18f)
                verticalLineTo(19f)
                horizontalLineTo(14f)
                close()
            }
        }.build()
    }

    val SkipPrevious: ImageVector by lazy {
        ImageVector.Builder(
            name = "SkipPrevious",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(6f, 6f)
                horizontalLineTo(8.5f)
                verticalLineTo(18f)
                horizontalLineTo(6f)
                close()
                moveTo(18f, 6f)
                lineTo(9.5f, 12f)
                lineTo(18f, 18f)
                close()
            }
        }.build()
    }

    val SkipNext: ImageVector by lazy {
        ImageVector.Builder(
            name = "SkipNext",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(15.5f, 6f)
                horizontalLineTo(18f)
                verticalLineTo(18f)
                horizontalLineTo(15.5f)
                close()
                moveTo(6f, 6f)
                lineTo(14.5f, 12f)
                lineTo(6f, 18f)
                close()
            }
        }.build()
    }

    val Repeat: ImageVector by lazy {
        ImageVector.Builder(
            name = "Repeat",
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
                moveTo(17f, 2f)
                lineTo(21f, 6f)
                lineTo(17f, 10f)
                moveTo(3f, 11f)
                verticalLineTo(9f)
                quadTo(3f, 6f, 6f, 6f)
                horizontalLineTo(21f)
                moveTo(7f, 22f)
                lineTo(3f, 18f)
                lineTo(7f, 14f)
                moveTo(21f, 13f)
                verticalLineTo(15f)
                quadTo(21f, 18f, 18f, 18f)
                horizontalLineTo(3f)
            }
        }.build()
    }

    val OpenExternal: ImageVector by lazy {
        ImageVector.Builder(
            name = "OpenExternal",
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
                moveTo(14f, 4f)
                horizontalLineTo(20f)
                verticalLineTo(10f)
                moveTo(10f, 14f)
                lineTo(20f, 4f)
                moveTo(18f, 13f)
                verticalLineTo(18f)
                quadTo(18f, 20f, 16f, 20f)
                horizontalLineTo(6f)
                quadTo(4f, 20f, 4f, 18f)
                verticalLineTo(8f)
                quadTo(4f, 6f, 6f, 6f)
                horizontalLineTo(11f)
            }
        }.build()
    }

    val Shuffle: ImageVector by lazy {
        ImageVector.Builder(
            name = "Shuffle",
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
                moveTo(16f, 3f)
                horizontalLineTo(21f)
                verticalLineTo(8f)
                moveTo(4f, 20f)
                lineTo(21f, 3f)
                moveTo(21f, 16f)
                verticalLineTo(21f)
                horizontalLineTo(16f)
                moveTo(15f, 15f)
                lineTo(21f, 21f)
                moveTo(4f, 4f)
                lineTo(9f, 9f)
            }
        }.build()
    }

    val QueueMusic: ImageVector by lazy {
        ImageVector.Builder(
            name = "QueueMusic",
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
                moveTo(3f, 6f)
                horizontalLineTo(15f)
                moveTo(3f, 11f)
                horizontalLineTo(15f)
                moveTo(3f, 16f)
                horizontalLineTo(11f)
                moveTo(16f, 19f)
                verticalLineTo(10f)
                lineTo(21f, 9f)
                moveTo(16f, 19f)
                arcTo(2f, 2f, 0f, true, true, 12f, 19f)
                arcTo(2f, 2f, 0f, true, true, 16f, 19f)
            }
        }.build()
    }

    val Timer: ImageVector by lazy {
        ImageVector.Builder(
            name = "Timer",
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
                moveTo(10f, 2f)
                horizontalLineTo(14f)
                moveTo(12f, 14f)
                lineTo(15f, 11f)
                moveTo(12f, 6f)
                arcTo(8f, 8f, 0f, true, true, 11.99f, 6f)
            }
        }.build()
    }

    val Speed: ImageVector by lazy {
        ImageVector.Builder(
            name = "Speed",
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
                moveTo(4f, 16f)
                arcTo(8f, 8f, 0f, false, true, 20f, 16f)
                moveTo(12f, 16f)
                lineTo(16f, 10f)
                moveTo(12f, 16f)
                arcTo(1.2f, 1.2f, 0f, true, true, 11.99f, 16f)
            }
        }.build()
    }

    val ChevronDown: ImageVector by lazy {
        ImageVector.Builder(
            name = "ChevronDown",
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
                moveTo(6f, 9f)
                lineTo(12f, 15f)
                lineTo(18f, 9f)
            }
        }.build()
    }

    val SunMoon: ImageVector by lazy {
        ImageVector.Builder(
            name = "SunMoon",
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
                moveTo(12f, 16f)
                arcTo(4f, 4f, 0f, true, true, 12f, 8f)
                arcTo(4f, 4f, 0f, true, true, 12f, 16f)
                moveTo(12f, 2f)
                verticalLineTo(4f)
                moveTo(12f, 20f)
                verticalLineTo(22f)
                moveTo(4.93f, 4.93f)
                lineTo(6.34f, 6.34f)
                moveTo(17.66f, 17.66f)
                lineTo(19.07f, 19.07f)
                moveTo(2f, 12f)
                horizontalLineTo(4f)
                moveTo(20f, 12f)
                horizontalLineTo(22f)
                moveTo(6.34f, 17.66f)
                lineTo(4.93f, 19.07f)
                moveTo(19.07f, 4.93f)
                lineTo(17.66f, 6.34f)
            }
        }.build()
    }

    val Equalizer: ImageVector by lazy {
        ImageVector.Builder(
            name = "Equalizer",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(5f, 19f)
                verticalLineTo(11f)
                moveTo(10f, 19f)
                verticalLineTo(5f)
                moveTo(15f, 19f)
                verticalLineTo(9f)
                moveTo(20f, 19f)
                verticalLineTo(13f)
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

    val Lyrics: ImageVector by lazy {
        ImageVector.Builder(
            name = "Lyrics",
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
                horizontalLineTo(16f)
                moveTo(4f, 11f)
                horizontalLineTo(14f)
                moveTo(4f, 16f)
                horizontalLineTo(10f)
                moveTo(18f, 10f)
                verticalLineTo(17.5f)
                moveTo(18f, 10f)
                lineTo(21f, 9f)
                moveTo(18f, 17.5f)
                arcTo(2f, 2f, 0f, true, true, 14f, 17.5f)
                arcTo(2f, 2f, 0f, true, true, 18f, 17.5f)
            }
        }.build()
    }
}
