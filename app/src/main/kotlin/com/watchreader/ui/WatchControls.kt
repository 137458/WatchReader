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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.FilledTonalButton as WearFilledTonalButton
import androidx.wear.compose.material3.LocalContentColor
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme
import androidx.wear.compose.material3.OutlinedButton as WearOutlinedButton
import androidx.wear.compose.material3.SliderColors
import androidx.wear.compose.material3.SliderDefaults
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text

internal enum class WatchActionTone {
    PRIMARY,
    TONAL,
    SURFACE,
    OUTLINED,
    DESTRUCTIVE
}

/**
 * 腕表 Wear M3 统一胶囊操作按钮：
 * 去除多余硬边框，仅通过 OLED 柔和容器阶梯区分操作权重，保证最小 48dp 触控高度。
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
    transformation: SurfaceTransformation? = null,
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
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
                        modifier = Modifier.size(16.dp),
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
            transformation = transformation,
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
            transformation = transformation,
            colors = WearButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ),
            contentPadding = contentPadding,
            content = { content() }
        )
        WatchActionTone.SURFACE -> WearFilledTonalButton(
            onClick = onClick,
            modifier = buttonModifier,
            enabled = enabled,
            shape = shape,
            transformation = transformation,
            colors = WearButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                contentColor = MaterialTheme.colorScheme.onSurface
            ),
            contentPadding = contentPadding,
            content = { content() }
        )
        WatchActionTone.OUTLINED -> WearOutlinedButton(
            onClick = onClick,
            modifier = buttonModifier,
            enabled = enabled,
            shape = shape,
            transformation = transformation,
            colors = WearButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
            ),
            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant),
            contentPadding = contentPadding,
            content = { content() }
        )
        WatchActionTone.DESTRUCTIVE -> WearButton(
            onClick = onClick,
            modifier = buttonModifier,
            enabled = enabled,
            shape = shape,
            transformation = transformation,
            colors = WearButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer
            ),
            contentPadding = contentPadding,
            content = { content() }
        )
    }
}

/**
 * 贴合圆屏底弧的原生 Wear M3 EdgeButton 封装，彻底杜绝底栏按钮左右边角被裁切。
 */
@Composable
internal fun WatchEdgeButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: WatchActionTone = WatchActionTone.PRIMARY,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    val colors = when (tone) {
        WatchActionTone.PRIMARY -> WearButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        )
        WatchActionTone.TONAL -> WearButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
        WatchActionTone.DESTRUCTIVE -> WearButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer
        )
        else -> WearButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface
        )
    }
    EdgeButton(
        onClick = onClick,
        modifier = modifier.semantics { role = Role.Button },
        buttonSize = EdgeButtonSize.Small,
        enabled = enabled,
        colors = colors
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = LocalContentColor.current
                )
            }
            Text(
                text = label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = WearMaterialTheme.typography.labelLarge
            )
        }
    }
}

/**
 * 腕表紧凑图标+短标签网格按键（无杂乱硬边框，靠容器色阶区分普通态与激活态）。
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
        MaterialTheme.colorScheme.surfaceContainer
    }
    val content = if (highlighted) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val iconTint = if (highlighted) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(
        modifier = modifier
            .heightIn(min = 50.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(container)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = 6.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = iconTint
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
 * 腕表圆屏紧凑页面标题：居中排布，避免默认 ListHeader 48dp+24dp 占位挤压首屏内容。
 */
@Composable
internal fun WatchPageTitle(
    title: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary
) {
    Text(
        text = title,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp),
        color = color,
        style = WearMaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

/**
 * 腕表圆屏极简居中分组小标题：无横线干扰，干净克制。
 */
@Composable
internal fun WatchSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    accentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    Text(
        text = title,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 2.dp),
        color = accentColor,
        style = WearMaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        textAlign = TextAlign.Center,
        maxLines = 1
    )
}

/**
 * 一体式无边框分段胶囊选择器：最多 3 项使用单行胶囊底槽，4 项及以上自动布局为 2 列大圆角网格。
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
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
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
                            shape = RoundedCornerShape(18.dp),
                            unselectedContainer = MaterialTheme.colorScheme.surfaceContainer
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
    unselectedContainer: Color = Color.Transparent
) {
    val bg = if (isSelected) MaterialTheme.colorScheme.primaryContainer else unselectedContainer
    val fg = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(shape)
            .background(bg)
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
