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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme
import androidx.wear.compose.material3.Text
import com.watchreader.core.ReadingSummary

/**
 * 近 7 日阅读统计卡片：展示本周柱状图、每日目标进度及今日达标状态徽章。
 */
@Composable
internal fun WeeklyReadingCard(summary: ReadingSummary) {
    val dailyMinutes = summary.dailyMinutes.map { it.minutes }
    val maxMinutes = (dailyMinutes.maxOrNull() ?: 0L).coerceAtLeast(1L)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "近 7 日阅读",
                style = WearMaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                "本周 ${summary.weekMinutes} 分",
                style = WearMaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        if (summary.goalReachedToday) {
            Text(
                "今日已达标",
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .padding(horizontal = 7.dp, vertical = 2.dp),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                style = WearMaterialTheme.typography.labelSmall,
                maxLines = 1
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            val bars = if (dailyMinutes.isEmpty()) List(7) { 0L } else dailyMinutes
            bars.forEach { minutes ->
                val ratio = if (minutes <= 0L) 0.16f else (minutes.toFloat() / maxMinutes).coerceIn(0.22f, 1f)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height((20f * ratio).dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(
                            if (minutes > 0L) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                )
            }
        }
        LinearProgressIndicator(
            progress = { summary.todayGoalFraction },
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            "今日 ${summary.todayMinutes} / ${summary.dailyGoalMinutes} 分 · 活跃 ${summary.activeDays}/7 天",
            style = WearMaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
