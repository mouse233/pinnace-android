package app.pinnace.android.ui.remote

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/**
 * Figma's corner smoothing for a continuous corner: 60% is the iOS squircle preset, and the
 * same parameterization is what the community uses to reproduce AppKit/Core Animation's
 * `cornerCurve = .continuous`. Its published construction is a circular arc of the corner
 * radius between two cubic Béziers, with the corner reaching `(1 + smoothing) * radius` along
 * each edge. Apple itself documents only the `.continuous` name, not the math.
 */
private const val CORNER_SMOOTHING = 0.6f

/**
 * The largest corner macOS gives a standard window: macOS 26 uses 16 pt for a plain window,
 * 20 pt for Chrome, and 26 pt for a window with a toolbar. The front window on the stage can be
 * any of them, so the mask covers the largest; a smaller window only loses a sliver of its own
 * rounded edge. The client cannot know a window's radius: AppKit exposes no API for it, and the
 * protocol does not carry it.
 */
private const val WINDOW_CORNER_RADIUS_POINTS = 26f

/** The host captures its stage at two pixels per point. A 1x display (some VMs) doubles the estimate; the cap absorbs it. */
private const val HOST_PIXELS_PER_POINT = 2f

/** A Mac window's corner can never appear larger than this: the stage is never scaled below the viewport. */
internal val LARGEST_PICTURE_CORNER = 26.dp

/**
 * The radius of the black continuous corners over the remote picture, in the picture's own dp.
 *
 * A window on the Mac has rounded corners, and the pixels outside them are transparent in the
 * stream, so the window behind it — Chrome when ZCode is in front, for instance — shows through
 * at the picture's four corners. The host lays the stage out at the phone's viewport in points
 * and scales it up when a window needs more room, so the corner shrinks by the same factor. The
 * video's encoded width divided by its resolution tier is the stage's native capture width, and
 * the host captures at two pixels per point, which gives the stage's width in points; this maps
 * the corner's points into [pictureWidth] dp instead of assuming it lost no scale.
 *
 * The encoded width and tier are the stream's own pair (`StreamQuality.size` and `scale`); while
 * they are unknown the largest corner is used, which only clips a little more picture. A 1x host
 * makes the stage look half its point width here and the estimate twice the corner, so the cap
 * keeps that from cutting too far in.
 */
internal fun pictureCornerRadius(
    pictureWidth: Dp,
    encodedWidthPx: Long?,
    tierScale: Double?,
): Dp {
    val width = pictureWidth.value
    val encoded = encodedWidthPx ?: return LARGEST_PICTURE_CORNER
    val tier = tierScale ?: 1.0
    if (width <= 0f || encoded <= 0L || !tier.isFinite() || tier <= 0.0) {
        return LARGEST_PICTURE_CORNER
    }
    val stageWidthPoints = encoded.toDouble() / (HOST_PIXELS_PER_POINT * tier)
    if (!stageWidthPoints.isFinite() || stageWidthPoints <= 0.0) {
        return LARGEST_PICTURE_CORNER
    }
    val radius = WINDOW_CORNER_RADIUS_POINTS * width / stageWidthPoints
    return radius.toFloat().dp.coerceAtMost(LARGEST_PICTURE_CORNER)
}

/**
 * One continuous corner's geometry, following Figma's corner-smoothing formulas.
 *
 * [extent] is how far the corner reaches along each edge (`p`); [arcStartAngle] and [arcSweep]
 * are for a top-left corner (degrees, 0 at 3 o'clock, clockwise); [arcSection] is the arc's
 * endpoint offset (`L`); [a], [b], [c] and [d] are the published control-point distances.
 */
internal data class ContinuousCorner(
    val extent: Float,
    val arcStartAngle: Float,
    val arcSweep: Float,
    val arcSection: Float,
    val a: Float,
    val b: Float,
    val c: Float,
    val d: Float,
)

/**
 * Figma's `getPathParamsForCorner`: `p = (1 + smoothing) * radius`, the circular part spans
 * `90 * (1 - smoothing)` degrees, and two cubic Béziers carry the rest.
 */
internal fun continuousCorner(radius: Float, smoothing: Float): ContinuousCorner {
    val r = radius.coerceAtLeast(0f)
    val s = smoothing.coerceIn(0f, 1f)
    val extent = (1f + s) * r
    val arcSweep = 90f * (1f - s)
    val arcSection = sin(radians(arcSweep / 2f)) * r * SQRT_2
    val alpha = (90f - arcSweep) / 2f
    val p3ToP4 = r * tan(radians(alpha / 2f))
    val beta = 45f * s
    val c = p3ToP4 * cos(radians(beta))
    val d = c * tan(radians(beta))
    val b = (extent - arcSection - c - d) / 3f
    return ContinuousCorner(
        extent = extent,
        arcStartAngle = 180f + alpha,
        arcSweep = arcSweep,
        arcSection = arcSection,
        a = 2f * b,
        b = b,
        c = c,
        d = d,
    )
}

/**
 * Covers the picture's four corners with the black around it, so the window behind the stage's
 * own never shows through them. Drawn on top of the video's `SurfaceView`, where Compose still
 * paints; a rounded clip would not reach the surface.
 */
@Composable
internal fun PictureCorners(radius: Dp, modifier: Modifier = Modifier) {
    Spacer(
        modifier
            .fillMaxSize()
            .drawBehind { drawPictureCorners(radius.toPx(), CORNER_SMOOTHING) },
    )
}

/**
 * [radius] is the Mac window's corner radius in the picture's pixels. The nibble is the corner
 * square minus the continuous corner, drawn once and mirrored into the other three corners.
 *
 * The curved edge is antialiased: Compose's `Paint()` already carries `ANTI_ALIAS_FLAG` (along
 * with dither and bitmap filtering), and the semi-transparent edge pixels blend with the video
 * showing through the `SurfaceView` hole, so the corner is smooth at any density.
 */
internal fun DrawScope.drawPictureCorners(radius: Float, smoothing: Float = CORNER_SMOOTHING) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f || radius <= 0f) return
    val budget = size.minDimension / 2f
    val s = smoothing.coerceIn(0f, 1f)
    val r = radius.coerceAtMost(budget / (1f + s))
    if (r <= 0f) return
    val corner = continuousCorner(r, s)
    val p = corner.extent
    // The first cubic ends where the circular arc starts; the arc ends at P2.
    val p1 = Offset(corner.d, p - (corner.a + corner.b + corner.c))
    val p2 = Offset(p1.x + corner.arcSection, p1.y - corner.arcSection)
    // One fill paint for all four corners; the antialiased edge is intentional, not a side
    // effect of whatever the default happens to be.
    val paint = Paint().apply {
        color = Color.Black
        isAntiAlias = true
    }
    val nibble = Path().apply {
        moveTo(0f, 0f)
        lineTo(0f, p)
        cubicTo(0f, p - corner.a, 0f, p - (corner.a + corner.b), p1.x, p1.y)
        arcTo(
            Rect(0f, 0f, 2f * r, 2f * r),
            startAngleDegrees = corner.arcStartAngle,
            sweepAngleDegrees = corner.arcSweep,
            forceMoveTo = false,
        )
        cubicTo(
            p2.x + corner.c, p2.y - corner.d,
            p2.x + corner.b + corner.c, p2.y - corner.d,
            p2.x + corner.a + corner.b + corner.c, p2.y - corner.d,
        )
        close()
    }
    withTransform({ translate(w, 0f); scale(-1f, 1f, pivot = Offset.Zero) }) {
        drawIntoCanvas { it.drawPath(nibble, paint) }
    }
    withTransform({ translate(w, h); scale(-1f, -1f, pivot = Offset.Zero) }) {
        drawIntoCanvas { it.drawPath(nibble, paint) }
    }
    withTransform({ translate(0f, h); scale(1f, -1f, pivot = Offset.Zero) }) {
        drawIntoCanvas { it.drawPath(nibble, paint) }
    }
    drawIntoCanvas { it.drawPath(nibble, paint) }
}

private const val SQRT_2 = 1.41421356237f

private fun radians(degrees: Float): Float = degrees * (PI.toFloat() / 180f)
