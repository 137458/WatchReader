package com.watchreader.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.IconButton
import androidx.wear.compose.material3.LinearProgressIndicator
import androidx.wear.compose.material3.LocalContentColor
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.watchreader.core.Preferences
import com.watchreader.device.GearVibration
import com.watchreader.reading.Rsvp
import com.watchreader.reading.RsvpCrownInput
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest

@Composable
fun RsvpScreen(
    open: OpenBook,
    prefs: Preferences,
    crown: MutableSharedFlow<Float>,
    vibration: GearVibration,
    pad: PaddingValues,
    onBack: () -> Unit = {},
    active: Boolean = true,
    wait: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it) }
) {
    val source = remember(open.book.id) { open.document.read(open.book.progress, 64 * 1024) }
    val tokens = remember(source) { Rsvp.tokenize(source, open.book.progress) }
    var index by remember(open.book.id) { mutableIntStateOf(0) }
    var rate by remember { mutableIntStateOf(prefs.readingSpeed) }
    var playing by remember { mutableStateOf(true) }
    val crownInput = remember { RsvpCrownInput() }

    LaunchedEffect(playing, index, rate, tokens, active) {
        if (active && playing && tokens.isNotEmpty()) {
            wait(Rsvp.millis(tokens[index.coerceIn(tokens.indices)], rate))
            if (index + 1 < tokens.size) index++ else playing = false
        }
    }

    LaunchedEffect(open.book.id, crown, prefs.haptics) {
        crown.collectLatest { delta ->
            val response = crownInput.consume(delta, System.currentTimeMillis(), prefs.haptics)
            if (response.rateDelta != 0) rate = (rate + response.rateDelta * 20).coerceIn(60, 900)
            if (response.vibrationPixels != 0) vibration.onConsumed(response.vibrationPixels)
        }
    }

    val currentToken = tokens.getOrNull(index)
    val progress = if (tokens.isEmpty()) 0f else ((index + 1).toFloat() / tokens.size).coerceIn(0f, 1f)

    Column(
        Modifier.padding(pad).fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "闪读 · $rate WPM · 表冠调速",
                Modifier.weight(1f),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                if (tokens.isEmpty()) "0 / 0" else "${index + 1} / ${tokens.size}",
                Modifier
                    .padding(start = 6.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 6.dp, vertical = 1.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1
            )
        }

        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)
        )

        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .clickable(
                    role = Role.Button,
                    onClickLabel = if (playing) "暂停闪读" else "继续闪读"
                ) { playing = !playing },
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    Modifier
                        .width(2.dp)
                        .height(6.dp)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                )
                if (currentToken != null) {
                    val word = currentToken.text
                    val focus = Rsvp.focusIndex(currentToken).coerceIn(0, (word.length - 1).coerceAtLeast(0))
                    val focusColor = MaterialTheme.colorScheme.primary
                    val styled = buildAnnotatedString {
                        append(word)
                        if (word.isNotEmpty()) {
                            addStyle(
                                SpanStyle(color = focusColor, fontWeight = FontWeight.Bold),
                                focus,
                                focus + 1
                            )
                        }
                    }
                    Text(
                        text = styled,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                        textAlign = TextAlign.Center,
                        fontSize = 24.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Text(
                        "没有可读文本",
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        textAlign = TextAlign.Center,
                        fontSize = 20.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Box(
                    Modifier
                        .width(2.dp)
                        .height(6.dp)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                )
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(48.dp).semantics { contentDescription = "返回正文" }
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = LocalContentColor.current)
            }
            IconButton(
                onClick = { index = (index - 5).coerceAtLeast(0) },
                modifier = Modifier.size(48.dp).semantics { contentDescription = "回退五词" }
            ) {
                Text("-5", style = MaterialTheme.typography.labelLarge)
            }
            FilledIconButton(
                onClick = { playing = !playing },
                modifier = Modifier.size(48.dp).semantics { contentDescription = if (playing) "暂停" else "继续" }
            ) {
                if (playing) Text("||", style = MaterialTheme.typography.titleMedium)
                else Icon(Icons.Default.PlayArrow, contentDescription = null, tint = LocalContentColor.current)
            }
        }
    }
}
