package com.watchreader.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.Button as WearButton
import androidx.wear.compose.material3.ButtonDefaults as WearButtonDefaults
import androidx.wear.compose.material3.FilledTonalButton as WearFilledTonalButton
import androidx.wear.compose.material3.LocalContentColor
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme
import androidx.wear.compose.material3.OutlinedButton as WearOutlinedButton
import androidx.wear.compose.material3.SliderColors
import androidx.wear.compose.material3.SliderDefaults
import androidx.wear.compose.material3.Text

internal enum class WatchActionTone {
    PRIMARY,
    TONAL,
    SURFACE,
    OUTLINED,
    DESTRUCTIVE
}

/**
 * 腕表统一居中胶囊操作按钮：强制水平/垂直居中并保证最小 48dp 触控尺寸与 Button 语义，
 * 修正 Wear Compose 默认按钮文本左对齐偏置的问题。
 */
@Composable
internal fun WatchActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: WatchActionTone = WatchActionTone.SURFACE,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    shape: Shape = CircleShape,
    maxLines: Int = 1,
    contentPadding: PaddingValues = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
) {
    val buttonModifier = modifier
        .heightIn(min = 48.dp)
        .semantics { role = Role.Button }

    val content: @Composable () -> Unit = {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = LocalContentColor.current
                    )
                }
                Text(
                    text = label,
                    maxLines = maxLines,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    style = WearMaterialTheme.typography.labelLarge
                )
            }
        }
    }

    when (tone) {
        WatchActionTone.PRIMARY -> WearButton(
            onClick = onClick,
            modifier = buttonModifier,
            enabled = enabled,
            shape = shape,
            colors = WearButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ),
            contentPadding = contentPadding,
            content = { content() }
        )
        WatchActionTone.TONAL -> WearFilledTonalButton(
            onClick = onClick,
            modifier = buttonModifier,
            enabled = enabled,
            shape = shape,
            colors = WearButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
            contentPadding = contentPadding,
            content = { content() }
        )
        WatchActionTone.SURFACE -> WearFilledTonalButton(
            onClick = onClick,
            modifier = buttonModifier,
            enabled = enabled,
            shape = shape,
            colors = WearButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            contentPadding = contentPadding,
            content = { content() }
        )
        WatchActionTone.OUTLINED -> WearOutlinedButton(
            onClick = onClick,
            modifier = buttonModifier,
            enabled = enabled,
            shape = shape,
            colors = WearButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.onSurface
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            contentPadding = contentPadding,
            content = { content() }
        )
        WatchActionTone.DESTRUCTIVE -> WearButton(
            onClick = onClick,
            modifier = buttonModifier,
            enabled = enabled,
            shape = shape,
            colors = WearButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
            contentPadding = contentPadding,
            content = { content() }
        )
    }
}

/**
 * 腕表紧凑图标+短标签网格按键（用于书架快捷栏与阅读工具 2×2 导航面板）。
 */
@Composable
internal fun WatchCompactGridButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    description: String = label
) {
    val container = if (highlighted) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val content = if (highlighted) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val border = if (highlighted) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    Column(
        modifier = modifier
            .heightIn(min = 48.dp)
            .background(container, RoundedCornerShape(16.dp))
            .border(BorderStroke(1.dp, border), RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary
        )
        Text(
            text = label,
            color = content,
            style = WearMaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * 腕表圆屏居中分段标题：两侧细线收束视线，避免左挂式标题在圆形边界显得歪斜。
 */
@Composable
internal fun WatchSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.primary
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            thickness = 0.8.dp,
            color = MaterialTheme.colorScheme.outlineVariant
        )
        Text(
            text = title,
            color = accentColor,
            style = WearMaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1
        )
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            thickness = 0.8.dp,
            color = MaterialTheme.colorScheme.outlineVariant
        )
    }
}

/**
 * 一体式分段胶囊选择器：最多 3 项时使用单行胶囊底槽，4 项及以上自动布局为 2 列紧凑圆角网格。
 */
@Composable
internal fun <T> WatchSegmentedSelector(
    options: List<Pair<T, String>>,
    selectedOption: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    itemRole: Role = Role.RadioButton,
    matches: (T, T) -> Boolean = { a, b -> a == b }
) {
    if (options.size <= 3) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLow, CircleShape)
                .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), CircleShape)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEach { (value, label) ->
                val isSelected = matches(value, selectedOption)
                SegmentedCell(
                    label = label,
                    isSelected = isSelected,
                    role = itemRole,
                    onClick = { onSelect(value) },
                    modifier = Modifier.weight(1f),
                    shape = CircleShape
                )
            }
        }
    } else {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            options.chunked(2).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    rowItems.forEach { (value, label) ->
                        val isSelected = matches(value, selectedOption)
                        SegmentedCell(
                            label = label,
                            isSelected = isSelected,
                            role = itemRole,
                            onClick = { onSelect(value) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(16.dp),
                            unselectedContainer = MaterialTheme.colorScheme.surfaceContainer,
                            unselectedBorder = MaterialTheme.colorScheme.outlineVariant
                        )
                    }
                    if (rowItems.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun SegmentedCell(
    label: String,
    isSelected: Boolean,
    role: Role,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    unselectedContainer: Color = Color.Transparent,
    unselectedBorder: Color = Color.Transparent
) {
    val bg = if (isSelected) MaterialTheme.colorScheme.primaryContainer else unselectedContainer
    val fg = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    val border = if (isSelected) MaterialTheme.colorScheme.primary else unselectedBorder
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .background(bg, shape)
            .then(
                if (border != Color.Transparent) {
                    Modifier.border(BorderStroke(if (isSelected) 1.2.dp else 0.8.dp, border), shape)
                } else {
                    Modifier
                }
            )
            .clip(shape)
            .clickable(onClick = onClick)
            .semantics {
                this.role = role
                selected = isSelected
            }
            .padding(horizontal = 6.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = fg,
            style = WearMaterialTheme.typography.labelMedium.copy(
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * 提供高对比度的 Wear 滑块配色，防止浅色或红光夜视模式下进度轨与容器融色。
 */
@Composable
internal fun watchSliderColors(): SliderColors = SliderDefaults.sliderColors(
    containerColor = MaterialTheme.colorScheme.surfaceContainer,
    buttonIconColor = MaterialTheme.colorScheme.onSurface,
    selectedBarColor = MaterialTheme.colorScheme.primary,
    unselectedBarColor = MaterialTheme.colorScheme.surfaceContainerHighest,
    selectedBarSeparatorColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.45f),
    unselectedBarSeparatorColor = MaterialTheme.colorScheme.outlineVariant
)
