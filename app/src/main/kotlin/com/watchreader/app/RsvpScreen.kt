package com.watchreader.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.material3.MaterialTheme as M3MaterialTheme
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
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
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.LocalContentColor
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.watchreader.core.Preferences
import com.watchreader.device.GearVibration
import com.watchreader.device.RoundLayout
import com.watchreader.reading.ReadingSessionTracker
import com.watchreader.reading.Rsvp
import com.watchreader.reading.RsvpCrownInput
import com.watchreader.reading.Token
import com.watchreader.ui.WatchMotion
import com.watchreader.ui.rememberRoundMetrics
import com.watchreader.ui.watchEdgeSwipeToDismiss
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
    val topPadding = if (metrics.isRound) (metrics.heightDp * 0.11f).coerceIn(22f, 32f).dp else 14.dp
    val bottomPadding = if (metrics.isRound) (metrics.heightDp * 0.08f).coerceIn(16f, 24f).dp else 12.dp
    val rsvpTopHorizontal = RoundLayout.arcEdgeHorizontalDp(
        widthDp = metrics.widthDp,
        heightDp = metrics.heightDp,
        edgeOffsetDp = 28f,
        round = metrics.isRound
    )
    val rsvpBottomHorizontal = RoundLayout.arcEdgeHorizontalDp(
        widthDp = metrics.widthDp,
        heightDp = metrics.heightDp,
        edgeOffsetDp = 42f,
        round = metrics.isRound
    )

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
            horizontalDp = rsvpTopHorizontal
        )

        val stepTokens: (Int) -> Unit = { delta ->
            completedBook = false
            val targetIndex = Rsvp.stepIndex(index, delta, tokens.size)
            index = targetIndex
            tokens.getOrNull(targetIndex)?.let { reportPosition(it.start) }
            if (prefs.haptics) vibration.onFocusStep()
        }

        RsvpStage(
            currentToken = currentToken,
            playing = playing,
            fontFamily = remember(prefs.font) { resolveReaderFontFamily(prefs.font) },
            horizontalDp = metrics.readingHorizontalDp,
            modifier = Modifier.weight(1f),
            onStep = stepTokens,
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
            horizontalDp = rsvpBottomHorizontal,
            onBack = {
                flushPosition(currentPosition)
                flushSession()
                latestBack()
            },
            onRewind = { stepTokens(-5) },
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
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "$rate WPM",
                color = M3MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                maxLines = 1
            )
            Text(
                if (tokenCount == 0) "0 / 0" else "${index + 1} / $tokenCount",
                Modifier
                    .clip(CircleShape)
                    .background(M3MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                color = M3MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(CircleShape)
                .background(M3MaterialTheme.colorScheme.surfaceContainerHighest)
        ) {
            Box(
                Modifier
                    .fillMaxWidth(progress)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(M3MaterialTheme.colorScheme.primary)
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
    onStep: (Int) -> Unit = {},
    onTogglePlay: () -> Unit
) {
    val latestOnStep by rememberUpdatedState(onStep)
    val density = LocalDensity.current
    val stepThresholdPx = remember(density) { with(density) { 44.dp.toPx() } }
    val edgeGuardPx = remember(density) { with(density) { 28.dp.toPx() } }
    val stageBorderColor by animateColorAsState(
        targetValue = if (playing) {
            M3MaterialTheme.colorScheme.outlineVariant
        } else {
            M3MaterialTheme.colorScheme.tertiary
        },
        animationSpec = tween(WatchMotion.DUR_CONTENT_CHANGE),
        label = "rsvp-stage-border"
    )
    val reticleColor = M3MaterialTheme.colorScheme.tertiary.copy(alpha = 0.72f)

    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalDp.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(
                if (playing) M3MaterialTheme.colorScheme.surfaceContainer
                else M3MaterialTheme.colorScheme.surfaceContainerHigh
            )
            .watchEdgeSwipeToDismiss()
            .pointerInput(stepThresholdPx, edgeGuardPx) {
                var startedInEdge = false
                var totalDrag = 0f
                detectHorizontalDragGestures(
                    onDragStart = { start ->
                        startedInEdge = start.x < edgeGuardPx
                        totalDrag = 0f
                    },
                    onHorizontalDrag = { _, dragAmount ->
                        if (!startedInEdge) totalDrag += dragAmount
                    },
                    onDragEnd = {
                        if (!startedInEdge) {
                            when {
                                totalDrag <= -stepThresholdPx -> latestOnStep(5)
                                totalDrag >= stepThresholdPx -> latestOnStep(-5)
                            }
                        }
                        startedInEdge = false
                        totalDrag = 0f
                    },
                    onDragCancel = {
                        startedInEdge = false
                        totalDrag = 0f
                    }
                )
            }
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction("回退五词") {
                        latestOnStep(-5)
                        true
                    },
                    CustomAccessibilityAction("快进五词") {
                        latestOnStep(5)
                        true
                    }
                )
            }
            .clickable(
                role = Role.Button,
                onClickLabel = if (playing) "暂停闪读" else "继续闪读",
                onClick = onTogglePlay
            )
            .padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            Modifier
                .width(2.dp)
                .height(7.dp)
                .clip(CircleShape)
                .background(reticleColor)
        )

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            if (currentToken != null) {
                val word = currentToken.text
                val focus = Rsvp.focusIndex(currentToken).coerceIn(0, (word.length - 1).coerceAtLeast(0))
                val focusColor = M3MaterialTheme.colorScheme.tertiary
                val wordFontSize = when {
                    word.length <= 2 -> 28.sp
                    word.length <= 4 -> 24.sp
                    word.length <= 6 -> 20.sp
                    else -> 18.sp
                }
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
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp).testTag("rsvp-word"),
                    textAlign = TextAlign.Center,
                    color = M3MaterialTheme.colorScheme.onSurface,
                    fontFamily = fontFamily,
                    fontSize = wordFontSize,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Text(
                    "没有可读文本",
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    textAlign = TextAlign.Center,
                    fontSize = 17.sp,
                    color = M3MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                Modifier
                    .width(2.dp)
                    .height(7.dp)
                    .clip(CircleShape)
                    .background(reticleColor)
            )
            Text(
                if (playing) "滑±5词 · 点按暂停" else "已暂停 · 点按继续",
                modifier = Modifier
                    .testTag("rsvp-hint")
                    .clip(CircleShape)
                    .background(
                        if (playing) M3MaterialTheme.colorScheme.surfaceContainerLow
                        else M3MaterialTheme.colorScheme.tertiaryContainer
                    )
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                style = MaterialTheme.typography.labelSmall,
                color = if (playing) {
                    M3MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    M3MaterialTheme.colorScheme.onTertiaryContainer
                },
                maxLines = 1
            )
        }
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
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.size(48.dp).semantics { contentDescription = "返回正文" },
            shapes = IconButtonDefaults.shapes(CircleShape),
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = M3MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = M3MaterialTheme.colorScheme.onSurface
            ),
            border = BorderStroke(0.8.dp, M3MaterialTheme.colorScheme.outlineVariant)
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = LocalContentColor.current)
        }
        IconButton(
            onClick = onRewind,
            modifier = Modifier.size(48.dp).semantics { contentDescription = "回退五词" },
            shapes = IconButtonDefaults.shapes(CircleShape),
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = M3MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = M3MaterialTheme.colorScheme.onSurface
            ),
            border = BorderStroke(0.8.dp, M3MaterialTheme.colorScheme.outlineVariant)
        ) {
            Text(
                "-5",
                color = LocalContentColor.current,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
            )
        }
        FilledIconButton(
            onClick = onTogglePlay,
            modifier = Modifier.size(48.dp).semantics { contentDescription = if (playing) "暂停" else "继续" },
            shapes = IconButtonDefaults.shapes(CircleShape),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = M3MaterialTheme.colorScheme.primary,
                contentColor = M3MaterialTheme.colorScheme.onPrimary
            )
        ) {
            if (playing) {
                val glyphColor = LocalContentColor.current
                Canvas(Modifier.size(16.dp)) {
                    val barW = size.width * 0.26f
                    val barH = size.height * 0.78f
                    val top = (size.height - barH) / 2f
                    val left1 = size.width * 0.18f
                    val left2 = size.width - left1 - barW
                    val radius = CornerRadius(barW / 2f, barW / 2f)
                    drawRoundRect(glyphColor, Offset(left1, top), Size(barW, barH), radius)
                    drawRoundRect(glyphColor, Offset(left2, top), Size(barW, barH), radius)
                }
            } else {
                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = LocalContentColor.current)
            }
        }
    }
}
