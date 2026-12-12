package app.pinnace.android.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pinnace.android.R
import app.pinnace.android.ui.theme.pinnaceCardBackground
import app.pinnace.android.ui.theme.pinnaceNestedSurface
import kotlin.math.PI
import kotlin.math.sin

/** Section eyebrow above a grouped card or segmented list, using the primary accent color. */
@Composable
internal fun SectionHeader(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(horizontal = 4.dp),
    )
}

/**
 * Explanatory footer below a grouped card or segmented list, following the Android Settings
 * footer pattern without a leading icon.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SectionFooter(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val motion = MaterialTheme.motionScheme
    CompositionLocalProvider(
        LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant,
        LocalTextStyle provides MaterialTheme.typography.bodySmall,
    ) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
                .animateContentSize(motion.defaultSpatialSpec()),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            content = content,
        )
    }
}

/** Bulleted item inside [SectionFooter] with a hanging indent matching the iOS footer style. */
@Composable
internal fun SectionFooterBullet(
    text: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(text = "·")
        Text(
            text = text,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * Rounded surface card used to group related form fields or controls in Material 3 Expressive
 * without full-width dividers.
 */
@Composable
internal fun ExpressiveGroupCard(
    modifier: Modifier = Modifier,
    containerColor: Color = pinnaceCardBackground(),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = containerColor,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

/**
 * Material 3 Expressive connected button group for mutually exclusive options. Uses
 * [ButtonGroupDefaults] connected shapes so the active option morphs into a pill with the global
 * expressive motion scheme.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun <T> ExpressiveSingleChoiceGroup(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        val tightPadding = if (options.size >= 4) {
            PaddingValues(horizontal = 8.dp, vertical = 10.dp)
        } else {
            PaddingValues(horizontal = 12.dp, vertical = 10.dp)
        }
        val colors = ToggleButtonDefaults.colors(
            containerColor = pinnaceNestedSurface(),
        )
        options.forEachIndexed { index, option ->
            val shapes = when {
                options.size == 1 -> ToggleButtonDefaults.shapesFor(ToggleButtonDefaults.MinHeight)
                index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                index == options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            }
            ToggleButton(
                checked = selected == option,
                onCheckedChange = { onSelect(option) },
                enabled = enabled,
                shapes = shapes,
                colors = colors,
                contentPadding = tightPadding,
                modifier = Modifier
                    .weight(1f)
                    .semantics { role = Role.RadioButton },
            ) {
                Text(
                    text = label(option),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

internal val TonalCircleIconSize = 40.dp

/** Leading icon inside a 40 dp tonal circle matching AddDeviceScreen's Expressive rows. */
@Composable
internal fun TonalCircleIcon(
    @DrawableRes icon: Int,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onSecondaryContainer,
) {
    Box(
        modifier = modifier
            .size(TonalCircleIconSize)
            .background(containerColor, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = contentColor,
        )
    }
}

/** Standard trailing navigation chevron for list items that push a child destination. */
@Composable
internal fun TrailingChevron(modifier: Modifier = Modifier) {
    Icon(
        painter = painterResource(R.drawable.symbol_keyboard_arrow_right_mirrored),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

/** Segmented list colors paired with the expressive page background. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun expressiveSegmentedListColors(): ListItemColors =
    ListItemDefaults.segmentedColors(
        containerColor = pinnaceCardBackground(),
    )

/**
 * Material 3 expressive's wavy progress indicator: a quiet straight track with a moving wave for
 * the loaded part. It is determinate, so each finished stage travels to its own fraction.
 */
@Composable
internal fun WavyProgressIndicator(progress: Float, modifier: Modifier = Modifier) {
    val loaded = animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 450),
        label = "loading progress",
    )
    val transition = rememberInfiniteTransition(label = "wavy progress")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "wave phase",
    )
    val waveColor = MaterialTheme.colorScheme.primary
    val trackColor = waveColor.copy(alpha = 0.3f)
    Canvas(
        modifier = modifier
            .height(12.dp)
            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(loaded.value, 0f..1f) },
    ) {
        val stroke = 4.dp.toPx()
        val mid = size.height / 2f
        val amplitude = 2.5.dp.toPx()
        val wavelength = 12.dp.toPx()
        val tau = (2.0 * PI).toFloat()
        drawLine(
            color = trackColor,
            start = Offset(0f, mid),
            end = Offset(size.width, mid),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        val end = size.width * loaded.value
        if (end <= 0f) return@Canvas
        fun waveY(x: Float): Float =
            mid + sin((x / wavelength * tau + phase).toDouble()).toFloat() * amplitude
        val step = 2.dp.toPx()
        val path = Path()
        path.moveTo(0f, waveY(0f))
        var x = 0f
        while (x < end) {
            path.lineTo(x, waveY(x))
            x += step
        }
        path.lineTo(end, waveY(end))
        drawPath(
            path = path,
            color = waveColor,
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
    }
}
