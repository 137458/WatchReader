package com.watchreader.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme
import androidx.wear.compose.material3.Text
import com.watchreader.core.ReadingSummary

/**
 * 近 7 日阅读统计卡片：展示本周带日序柱状图、每日目标进度及今日达标状态徽章。
 */
@Composable
internal fun WeeklyReadingCard(
    summary: ReadingSummary,
    totalBooks: Int? = null,
    finishedBooks: Int? = null
) {
    val dailyMinutes = summary.dailyMinutes.map { it.minutes }
    val maxMinutes = (dailyMinutes.maxOrNull() ?: 0L).coerceAtLeast(1L)
    val bars = if (dailyMinutes.isEmpty()) List(7) { 0L } else dailyMinutes

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer, RoundedCornerShape(22.dp))
            .border(BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant), RoundedCornerShape(22.dp))
            .padding(horizontal = 13.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    "今日阅读",
                    style = WearMaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text(
                        "${summary.todayMinutes}",
                        style = WearMaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        "/ ${summary.dailyGoalMinutes} 分",
                        modifier = Modifier.padding(bottom = 2.dp),
                        style = WearMaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (summary.goalReachedToday) {
                Text(
                    "已达标",
                    modifier = Modifier
                        .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    style = WearMaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1
                )
            } else {
                Text(
                    "${(summary.todayGoalFraction * 100).toInt()}%",
                    style = WearMaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
        LinearProgressIndicator(
            progress = { summary.todayGoalFraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(CircleShape),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            ReadingMetricTile(
                label = "本周",
                value = "${summary.weekMinutes}分",
                modifier = Modifier.weight(1f)
            )
            ReadingMetricTile(
                label = "活跃",
                value = "${summary.activeDays}/7天",
                modifier = Modifier.weight(1f)
            )
            if (totalBooks != null && finishedBooks != null) {
                ReadingMetricTile(
                    label = "已读",
                    value = "$finishedBooks/$totalBooks",
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            bars.forEachIndexed { index, minutes ->
                val isToday = index == bars.lastIndex
                val ratio = if (minutes <= 0L) 0.14f else (minutes.toFloat() / maxMinutes).coerceIn(0.24f, 1f)
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height((22f * ratio).dp)
                                .background(
                                    when {
                                        minutes > 0L && isToday -> MaterialTheme.colorScheme.primary
                                        minutes > 0L -> MaterialTheme.colorScheme.secondary
                                        else -> MaterialTheme.colorScheme.surfaceContainerHighest
                                    },
                                    RoundedCornerShape(4.dp)
                                )
                        )
                    }
                    Text(
                        text = if (isToday) "今" else "${index + 1}",
                        color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = WearMaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal
                        ),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun ReadingMetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(12.dp))
            .padding(horizontal = 6.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Text(
            value,
            style = WearMaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            label,
            style = WearMaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}
