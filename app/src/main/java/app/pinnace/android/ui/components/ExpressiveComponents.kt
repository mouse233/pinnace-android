package app.pinnace.android.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pinnace.android.R
import app.pinnace.android.ui.theme.pinnaceCardBackground
import app.pinnace.android.ui.theme.pinnaceNestedSurface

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
 * Official Material 3 Expressive linear wavy progress indicator: smoothly animates between discrete
 * loading stages while keeping the active wavy segment, track gap, and stop indicator on spec.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun WavyProgressIndicator(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = WavyProgressIndicatorDefaults.indicatorColor,
    trackColor: Color = WavyProgressIndicatorDefaults.trackColor,
) {
    val loaded = animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = WavyProgressIndicatorDefaults.ProgressAnimationSpec,
        label = "loading progress",
    )
    LinearWavyProgressIndicator(
        progress = { loaded.value },
        modifier = modifier,
        color = color,
        trackColor = trackColor,
    )
}
