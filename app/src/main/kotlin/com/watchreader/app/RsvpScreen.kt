package com.watchreader.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.IconButton
import androidx.wear.compose.material3.LocalContentColor
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.watchreader.core.Preferences
import com.watchreader.device.GearVibration
import com.watchreader.reading.ReadingSessionTracker
import com.watchreader.reading.Rsvp
import com.watchreader.reading.RsvpCrownInput
import com.watchreader.reading.Token
import com.watchreader.ui.WatchMotion
import com.watchreader.ui.rememberRoundMetrics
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
    onRateChange: (Int) -> Unit = {},
    wait: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it) },
    onPositionChange: (Int) -> Unit = {},
    onRecordReading: (Long) -> Unit = {}
) {
    val documentLength = open.document.index.length
    var windowStart by remember(open.book.id) {
        mutableIntStateOf(open.book.progress.coerceIn(0, documentLength))
    }
    val windowPlan = remember(open.book.id, windowStart, open.document) {
        Rsvp.planWindow(
            chunkText = open.document.read(windowStart, Rsvp.WINDOW_CHARS),
            chunkStart = windowStart,
            documentLength = documentLength
        )
    }
    val tokens = windowPlan.tokens
    var index by remember(open.book.id) { mutableIntStateOf(0) }
    var rate by remember(open.book.id) { mutableIntStateOf(prefs.readingSpeed) }
    var playing by remember(open.book.id) { mutableStateOf(true) }
    val crownInput = remember(open.book.id) { RsvpCrownInput() }
    val metrics = rememberRoundMetrics()
    val lifecycleOwner = LocalLifecycleOwner.current
    val sessionTracker = remember(open.book.id) { ReadingSessionTracker() }
    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    var lastReportedPosition by remember(open.book.id) { mutableIntStateOf(-1) }
    var completedBook by remember(open.book.id) { mutableStateOf(false) }

    val latestPositionChange by rememberUpdatedState(onPositionChange)
    val latestRecordReading by rememberUpdatedState(onRecordReading)
    val latestRateChange by rememberUpdatedState(onRateChange)
    val latestBack by rememberUpdatedState(onBack)

    LaunchedEffect(prefs.readingSpeed) {
        rate = prefs.readingSpeed
    }

    val currentToken = tokens.getOrNull(index)
    val currentPosition = when {
        completedBook -> documentLength
        currentToken != null -> currentToken.start
        else -> windowStart.coerceIn(0, documentLength)
    }
    val latestPosition by rememberUpdatedState(currentPosition)

    val reportPosition: (Int) -> Unit = { pos ->
        val safe = pos.coerceIn(0, documentLength)
        if (safe != lastReportedPosition) {
            lastReportedPosition = safe
            latestPositionChange(safe)
        }
    }

    val flushPosition: (Int) -> Unit = { pos ->
        val safe = pos.coerceIn(0, documentLength)
        lastReportedPosition = safe
        latestPositionChange(safe)
    }

    val flushSession: () -> Unit = {
        val elapsed = sessionTracker.onPauseOrStop(System.currentTimeMillis())
        if (elapsed > 0L) latestRecordReading(elapsed)
    }

    LaunchedEffect(open.book.id, currentToken, completedBook) {
        if (completedBook) {
            reportPosition(documentLength)
        } else if (currentToken != null) {
            reportPosition(currentToken.start)
        }
    }

    LaunchedEffect(active, playing, isResumed, open.book.id) {
        if (active && playing && isResumed) {
            sessionTracker.onResume(System.currentTimeMillis())
        } else {
            flushSession()
        }
    }

    DisposableEffect(lifecycleOwner, open.book.id) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isResumed = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    isResumed = false
                    flushPosition(latestPosition)
                    flushSession()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            flushPosition(latestPosition)
            flushSession()
        }
    }

    LaunchedEffect(playing, index, rate, windowPlan, active) {
        if (!active || !playing) return@LaunchedEffect
        if (tokens.isEmpty()) {
            if (!windowPlan.reachesDocumentEnd && windowPlan.nextWindowStart < documentLength && windowPlan.nextWindowStart > windowStart) {
                windowStart = windowPlan.nextWindowStart
                index = 0
            } else {
                completedBook = true
                playing = false
                reportPosition(documentLength)
            }
            return@LaunchedEffect
        }
        val safeIndex = index.coerceIn(tokens.indices)
        wait(Rsvp.millis(tokens[safeIndex], rate))
        if (safeIndex + 1 < tokens.size) {
            index = safeIndex + 1
        } else if (!windowPlan.reachesDocumentEnd && windowPlan.nextWindowStart < documentLength) {
            windowStart = windowPlan.nextWindowStart
            index = 0
        } else {
            completedBook = true
            playing = false
            reportPosition(documentLength)
        }
    }

    LaunchedEffect(open.book.id, crown, prefs.haptics) {
        crown.collectLatest { delta ->
            val response = crownInput.consume(delta, System.currentTimeMillis(), prefs.haptics)
            if (response.rateDelta != 0) {
                val nextRate = (rate + response.rateDelta * 20).coerceIn(60, 900)
                if (nextRate != rate) {
                    rate = nextRate
                    latestRateChange(nextRate)
                }
            }
            if (response.vibrationPixels != 0) vibration.onConsumed(response.vibrationPixels)
        }
    }

    val progress = when {
        completedBook -> 1f
        documentLength > 0 && currentToken != null -> (currentToken.start.toFloat() / documentLength).coerceIn(0f, 1f)
        tokens.isEmpty() -> 0f
        else -> ((index + 1).toFloat() / tokens.size).coerceIn(0f, 1f)
    }
    val topPadding = pad.calculateTopPadding().coerceAtLeast(12.dp)
    val bottomPadding = pad.calculateBottomPadding().coerceAtLeast(10.dp)

    Column(
        Modifier
            .fillMaxSize()
            .padding(top = topPadding, bottom = bottomPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        RsvpTopStatus(
            rate = rate,
            index = index,
            tokenCount = tokens.size,
            progress = progress,
            horizontalDp = metrics.topBarHorizontalDp
        )

        RsvpStage(
            currentToken = currentToken,
            playing = playing,
            fontFamily = remember(prefs.font) { resolveReaderFontFamily(prefs.font) },
            horizontalDp = metrics.readingHorizontalDp,
            modifier = Modifier.weight(1f),
            onTogglePlay = {
                val next = !playing
                if (!next) {
                    flushPosition(currentPosition)
                    flushSession()
                } else {
                    completedBook = false
                }
                playing = next
            }
        )

        RsvpBottomControls(
            playing = playing,
            horizontalDp = metrics.bottomBarHorizontalDp,
            onBack = {
                flushPosition(currentPosition)
                flushSession()
                latestBack()
            },
            onRewind = {
                completedBook = false
                val targetIndex = (index - 5).coerceAtLeast(0)
                index = targetIndex
                tokens.getOrNull(targetIndex)?.let { reportPosition(it.start) }
            },
            onTogglePlay = {
                val next = !playing
                if (!next) {
                    flushPosition(currentPosition)
                    flushSession()
                } else {
                    completedBook = false
                }
                playing = next
            }
        )
    }
}

@Composable
private fun RsvpTopStatus(
    rate: Int,
    index: Int,
    tokenCount: Int,
    progress: Float,
    horizontalDp: Float
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalDp.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "$rate WPM",
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1
            )
            Text(
                if (tokenCount == 0) "0 / 0" else "${index + 1} / $tokenCount",
                Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 7.dp, vertical = 1.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(2.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        ) {
            Box(
                Modifier
                    .fillMaxWidth(progress)
                    .height(2.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
            )
        }
    }
}

@Composable
private fun RsvpStage(
    currentToken: Token?,
    playing: Boolean,
    fontFamily: FontFamily,
    horizontalDp: Float,
    modifier: Modifier = Modifier,
    onTogglePlay: () -> Unit
) {
    val stageBorderColor by animateColorAsState(
        targetValue = if (playing) {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.8f)
        },
        animationSpec = tween(WatchMotion.DUR_CONTENT_CHANGE),
        label = "rsvp-stage-border"
    )

    Box(
        modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalDp.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(BorderStroke(1.dp, stageBorderColor), RoundedCornerShape(22.dp))
            .clickable(
                role = Role.Button,
                onClickLabel = if (playing) "暂停闪读" else "继续闪读",
                onClick = onTogglePlay
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                Modifier
                    .width(2.dp)
                    .height(8.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.7f))
            )
            if (currentToken != null) {
                val word = currentToken.text
                val focus = Rsvp.focusIndex(currentToken).coerceIn(0, (word.length - 1).coerceAtLeast(0))
                val focusColor = MaterialTheme.colorScheme.tertiary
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
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    textAlign = TextAlign.Center,
                    fontFamily = fontFamily,
                    fontSize = 26.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Text(
                    "没有可读文本",
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    textAlign = TextAlign.Center,
                    fontSize = 18.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box(
                Modifier
                    .width(2.dp)
                    .height(8.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.7f))
            )
        }
        Text(
            if (playing) "表冠调速 · 点按暂停" else "已暂停 · 点按继续",
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 6.dp),
            style = MaterialTheme.typography.labelSmall,
            color = if (playing) {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
            } else {
                MaterialTheme.colorScheme.tertiary
            }
        )
    }
}

@Composable
private fun RsvpBottomControls(
    playing: Boolean,
    horizontalDp: Float,
    onBack: () -> Unit,
    onRewind: () -> Unit,
    onTogglePlay: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalDp.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.size(48.dp).semantics { contentDescription = "返回正文" }
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = LocalContentColor.current)
        }
        IconButton(
            onClick = onRewind,
            modifier = Modifier.size(48.dp).semantics { contentDescription = "回退五词" }
        ) {
            Text("-5", style = MaterialTheme.typography.labelLarge)
        }
        FilledIconButton(
            onClick = onTogglePlay,
            modifier = Modifier.size(48.dp).semantics { contentDescription = if (playing) "暂停" else "继续" }
        ) {
            if (playing) Text("||", style = MaterialTheme.typography.titleMedium)
            else Icon(Icons.Default.PlayArrow, contentDescription = null, tint = LocalContentColor.current)
        }
    }
}
