package com.theveloper.pixelplay.presentation.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.theveloper.pixelplay.ui.theme.rememberScenaAnimationsEnabled
import kotlinx.coroutines.launch

/** One choice of a [StylePicker]: the value it stands for, its name and its icon. */
@Immutable
data class StylePickerOption<T>(
    val value: T,
    val label: String,
    val icon: ImageVector
)

/**
 * A row of tiles, one per style, with the name under each tile. The chosen tile takes
 * [selectedColor] and a tighter corner; a tap gives a little bounce and a haptic tick.
 */
@Composable
fun <T> StylePicker(
    options: List<StylePickerOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    selectedColor: Color = MaterialTheme.colorScheme.primary,
    onSelectedColor: Color = MaterialTheme.colorScheme.onPrimary,
    idleColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    onIdleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    labelColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { option ->
            StylePickerTile(
                option = option,
                isSelected = option.value == selected,
                onClick = { onSelect(option.value) },
                selectedColor = selectedColor,
                onSelectedColor = onSelectedColor,
                idleColor = idleColor,
                onIdleColor = onIdleColor,
                labelColor = labelColor,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun <T> StylePickerTile(
    option: StylePickerOption<T>,
    isSelected: Boolean,
    onClick: () -> Unit,
    selectedColor: Color,
    onSelectedColor: Color,
    idleColor: Color,
    onIdleColor: Color,
    labelColor: Color,
    modifier: Modifier = Modifier
) {
    val animationsEnabled = rememberScenaAnimationsEnabled()
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val bounce = remember { Animatable(1f) }
    val tileColor by animateColorAsState(
        targetValue = if (isSelected) selectedColor else idleColor,
        animationSpec = if (animationsEnabled) spring(stiffness = Spring.StiffnessMediumLow) else snap(),
        label = "styleTileColor"
    )
    val iconColor by animateColorAsState(
        targetValue = if (isSelected) onSelectedColor else onIdleColor,
        animationSpec = if (animationsEnabled) spring(stiffness = Spring.StiffnessMediumLow) else snap(),
        label = "styleTileIconColor"
    )
    val corner by animateDpAsState(
        targetValue = if (isSelected) 14.dp else 26.dp,
        animationSpec = if (animationsEnabled) {
            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)
        } else {
            snap()
        },
        label = "styleTileCorner"
    )

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .selectable(
                selected = isSelected,
                role = Role.RadioButton,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (animationsEnabled) {
                        scope.launch {
                            bounce.snapTo(0.9f)
                            bounce.animateTo(
                                1f,
                                spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMedium)
                            )
                        }
                    }
                    onClick()
                }
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .graphicsLayer {
                    scaleX = bounce.value
                    scaleY = bounce.value
                }
                .clip(RoundedCornerShape(corner))
                .background(tileColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = option.icon,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(24.dp)
            )
        }
        Text(
            text = option.label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
            color = labelColor,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
