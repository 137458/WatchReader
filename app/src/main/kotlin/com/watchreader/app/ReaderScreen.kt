package com.watchreader.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.wear.compose.material3.ButtonDefaults as WearButtonDefaults
import androidx.wear.compose.material3.FilledTonalButton as WearFilledTonalButton
import androidx.wear.compose.material3.LocalContentColor
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.Text
import com.watchreader.core.Preferences
import com.watchreader.core.TapMode
import com.watchreader.core.TextAlignMode
import com.watchreader.device.CrownEventCollector
import com.watchreader.device.CrownInput
import com.watchreader.device.GearVibration
import com.watchreader.device.RoundLayout
import com.watchreader.reading.AutoScrollEngine
import com.watchreader.reading.ReaderTextProjection
import com.watchreader.reading.ReaderWindow
import com.watchreader.reading.ReadingSessionTracker
import com.watchreader.ui.WatchMotion
import com.watchreader.ui.rememberRoundMetrics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private data class WatchStatusSnapshot(val timeText: String = "", val batteryPercent: Int? = null)

@Composable
private fun rememberWatchStatusSnapshot(): WatchStatusSnapshot {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val formatter = remember { DateTimeFormatter.ofPattern("HH:mm") }

    fun readSnapshot(): WatchStatusSnapshot {
        val time = runCatching { LocalTime.now().format(formatter) }.getOrDefault("")
        val battery = runCatching {
            val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            if (level >= 0 && scale > 0) ((level * 100f) / scale).roundToInt().coerceIn(0, 100) else null
        }.getOrNull()
        return WatchStatusSnapshot(time, battery)
    }

    var snapshot by remember { mutableStateOf(readSnapshot()) }

    DisposableEffect(context, lifecycleOwner) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                snapshot = readSnapshot()
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_BATTERY_CHANGED)
        }
        val registered = runCatching { context.registerReceiver(receiver, filter) }.isSuccess
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                snapshot = readSnapshot()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (registered) runCatching { context.unregisterReceiver(receiver) }
        }
    }
    return snapshot
}

@Composable
internal fun Reader(
    open: OpenBook,
    prefs: Preferences,
    crown: MutableSharedFlow<Float>,
    vibration: GearVibration,
    model: ReaderViewModel,
    pad: PaddingValues,
    requestedOffset: Int?,
    onPositionChange: (Int) -> Unit,
    showTools: Boolean,
    setShowTools: (Boolean) -> Unit,
    chapters: () -> Unit,
    bookmarks: () -> Unit,
    rsvp: () -> Unit,
    onSearchInBook: () -> Unit = {}
) {
    val scroll = rememberScrollState()
    val documentLength = open.document.index.length
    val initialOffset = ReaderResume.resolveInitialOffset(open.book.progress, requestedOffset, documentLength)
    var windowStart by rememberSaveable(open.book.id) { mutableIntStateOf(ReaderWindow.startFor(initialOffset, documentLength)) }
    var offset by rememberSaveable(open.book.id) { mutableIntStateOf(initialOffset) }
    var pendingScrollOffset by remember(open.book.id) { mutableStateOf<Int?>(initialOffset) }
    var immersive by rememberSaveable { mutableStateOf(false) }
    var autoScrollActive by remember(open.book.id) { mutableStateOf(false) }
    var showSeek by remember(open.book.id) { mutableStateOf(false) }
    var bookmarkPulseCount by remember { mutableIntStateOf(0) }
    var showBookmarkToast by remember { mutableStateOf(false) }
    var lastActivityMs by remember { mutableLongStateOf(0L) }
    var showImmersiveHint by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()

    val projection = remember(windowStart, prefs.cleanTypography, prefs.enhancedClean, open.document) {
        ReaderTextProjection.create(
            source = open.document.read(windowStart, ReaderWindow.CAPACITY),
            cleanTypography = prefs.cleanTypography,
            enhancedClean = prefs.enhancedClean
        )
    }
    LaunchedEffect(prefs.cleanTypography, prefs.enhancedClean) {
        pendingScrollOffset = offset
    }

    val windowCoversEnd = remember(windowStart, projection, documentLength) {
        ReaderWindow.coversDocumentEnd(
            windowStart = windowStart,
            projectionSourceEndOffset = projection.sourceOffset(projection.text.length),
            documentLength = documentLength
        )
    }
    var textLayout by remember(projection) { mutableStateOf<TextLayoutResult?>(null) }

    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    val sessionTracker = remember(open.book.id) { ReadingSessionTracker() }
    val densityScale = LocalDensity.current.density
    val autoScrollEngine = remember(open.book.id, densityScale) {
        AutoScrollEngine(prefs.autoScrollSpeed, densityScale)
    }

    val latestOffset by rememberUpdatedState(offset)
    val latestPositionChange by rememberUpdatedState(onPositionChange)
    val latestBookId by rememberUpdatedState(open.book.id)
    val latestAutoScrollActive by rememberUpdatedState(autoScrollActive)

    LaunchedEffect(prefs.autoScrollSpeed) {
        autoScrollEngine.updateSpeed(prefs.autoScrollSpeed)
    }

    LaunchedEffect(bookmarkPulseCount) {
        if (bookmarkPulseCount > 0) {
            showBookmarkToast = true
            delay(1600)
            showBookmarkToast = false
        }
    }

    DisposableEffect(lifecycleOwner, open.book.id) {
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            sessionTracker.onResume(System.currentTimeMillis())
        }
        val flushProgressAndTime = {
            autoScrollActive = false
            autoScrollEngine.onLifecyclePause()
            val savedOffset = latestOffset.coerceIn(0, documentLength)
            latestPositionChange(savedOffset)
            model.savePosition(latestBookId, savedOffset)
            val elapsed = sessionTracker.onPauseOrStop(System.currentTimeMillis())
            if (elapsed > 0L) model.recordReading(elapsed)
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    isResumed = true
                    sessionTracker.onResume(System.currentTimeMillis())
                }
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    isResumed = false
                    flushProgressAndTime()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            flushProgressAndTime()
        }
    }

    val family = remember(prefs.font) { resolveReaderFontFamily(prefs.font) }
    val jumpTo: (Int) -> Unit = { target ->
        val safe = target.coerceIn(0, documentLength)
        autoScrollActive = false
        autoScrollEngine.stop()
        offset = safe
        pendingScrollOffset = safe
        windowStart = ReaderWindow.startFor(safe, documentLength)
        onPositionChange(safe)
        showSeek = false
        setShowTools(false)
    }

    // 捕获手动拖拽手势以防自动滚屏撕裂并标记活跃避让
    LaunchedEffect(scroll.interactionSource) {
        scroll.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) {
                lastActivityMs = System.currentTimeMillis()
                if (latestAutoScrollActive) {
                    autoScrollActive = false
                    autoScrollEngine.onUserInteraction()
                }
            }
        }
    }

    // 沉浸微光提示在滚动或操作结束后 1200ms 柔和重现
    LaunchedEffect(immersive, autoScrollActive, lastActivityMs, scroll.isScrollInProgress) {
        if (!immersive) {
            showImmersiveHint = false
            return@LaunchedEffect
        }
        if (autoScrollActive || scroll.isScrollInProgress) {
            showImmersiveHint = false
            return@LaunchedEffect
        }
        val remaining = 1200L - (System.currentTimeMillis() - lastActivityMs)
        if (remaining > 0L) {
            showImmersiveHint = false
            delay(remaining)
        }
        if (!autoScrollActive && !scroll.isScrollInProgress) {
            showImmersiveHint = true
        }
    }

    LaunchedEffect(open.book.id, crown, prefs.haptics, showTools, showSeek) {
        if (showTools || showSeek) return@LaunchedEffect
        CrownEventCollector.collect(crown) { pixels ->
            lastActivityMs = System.currentTimeMillis()
            if (latestAutoScrollActive) {
                autoScrollActive = false
                autoScrollEngine.onUserInteraction()
            }
            val before = scroll.value
            scroll.scrollTo(CrownInput.scrollTarget(before, scroll.maxValue, pixels.toInt()))
            val actual = scroll.value - before
            if (actual != 0 && prefs.haptics) vibration.onConsumed(actual)
        }
    }

    // 自动滚屏帧循环：切出、锁屏或打开浮层即自动停止
    LaunchedEffect(autoScrollActive, showTools, showSeek, isResumed, open.book.id, prefs.autoScrollSpeed, windowStart, projection, textLayout) {
        if (!autoScrollActive || showTools || showSeek || !isResumed) {
            autoScrollEngine.stop()
            return@LaunchedEffect
        }
        if (textLayout == null) {
            return@LaunchedEffect
        }
        autoScrollEngine.start()
        var lastFrameNs = 0L
        var settledFrames = 0
        while (isActive && autoScrollActive) {
            withFrameNanos { frameNs ->
                if (lastFrameNs != 0L) {
                    val deltaMs = ((frameNs - lastFrameNs) / 1_000_000L).coerceAtLeast(0L)
                    val maxScroll = scroll.maxValue
                    if (maxScroll < Int.MAX_VALUE && (maxScroll > 0 || settledFrames >= 2)) {
                        val step = autoScrollEngine.step(
                            deltaMillis = deltaMs,
                            scrollY = scroll.value,
                            maxScroll = maxScroll,
                            windowCoversEnd = windowCoversEnd,
                            speedOverride = prefs.autoScrollSpeed
                        )
                        if (step.deltaPx > 0) {
                            scroll.dispatchRawDelta(step.deltaPx.toFloat())
                        }
                        if (step.reachedEnd || !step.isRunning) {
                            autoScrollActive = false
                        }
                    }
                    settledFrames++
                }
                lastFrameNs = frameNs
            }
        }
    }

    LaunchedEffect(windowStart, projection, textLayout, pendingScrollOffset, showTools, showSeek) {
        if (showTools || showSeek) return@LaunchedEffect
        val target = pendingScrollOffset ?: return@LaunchedEffect
        val layout = textLayout ?: return@LaunchedEffect
        val rendered = projection.renderedOffset(target - windowStart)
        val line = layout.getLineForOffset(rendered)
        withFrameNanos { }
        scroll.scrollTo(layout.getLineTop(line).roundToInt())
        pendingScrollOffset = null
    }

    LaunchedEffect(open.book.id, windowStart, projection, pendingScrollOffset, showTools, showSeek) {
        if (showTools || showSeek || pendingScrollOffset != null) return@LaunchedEffect
        snapshotFlow { scroll.value to textLayout }.collectLatest { (scrollY, layout) ->
            layout ?: return@collectLatest
            val line = layout.getLineForVerticalPosition(scrollY.toFloat())
            val renderedOffset = layout.getLineStart(line)
            val nextOffset = ReaderWindow.resolveScrollOffset(
                windowStart = windowStart,
                lineStartSourceOffset = projection.sourceOffset(renderedOffset),
                scrollY = scrollY,
                maxScroll = scroll.maxValue,
                windowCoversEnd = windowCoversEnd,
                documentLength = documentLength,
                currentOffset = offset
            )
            offset = nextOffset
            onPositionChange(nextOffset)
            val previousWindow = scrollY == 0 && windowStart > 0
            val nextWindow = scroll.maxValue > 0 && scrollY >= scroll.maxValue && !windowCoversEnd
            val shiftDecision = ReaderWindow.planWindowShift(
                windowStart = windowStart,
                projectionSourceEndOffset = projection.sourceOffset(projection.text.length),
                currentOffset = nextOffset,
                documentLength = documentLength
            )
            val shouldEdgeShift = previousWindow || nextWindow ||
                (!scroll.isScrollInProgress && shiftDecision.shouldShift)
            if (shouldEdgeShift) {
                val targetStart = if (shiftDecision.shouldShift) {
                    shiftDecision.nextWindowStart
                } else {
                    ReaderWindow.adjacentWindowStart(nextOffset, windowStart, documentLength)
                }
                if (targetStart != windowStart) {
                    model.savePosition(open.book.id, nextOffset)
                    pendingScrollOffset = nextOffset
                    windowStart = targetStart
                    return@collectLatest
                }
            }
            delay(250)
            model.savePosition(open.book.id, nextOffset)
        }
    }

    val currentChapter = remember(open.document, offset) { open.document.index.chapterAt(offset) }
    val percent = if (documentLength == 0) 0 else
        (offset.toFloat() / documentLength * 100).roundToInt().coerceIn(0, 100)
    val roundMetrics = rememberRoundMetrics()
    val watchStatus = rememberWatchStatusSnapshot()

    val displayModeKey = when {
        showSeek -> "seek"
        showTools -> "tools"
        else -> "reader"
    }

    AnimatedContent(
        targetState = displayModeKey,
        transitionSpec = {
            (fadeIn(tween(WatchMotion.DUR_FADE_IN)) +
                scaleIn(tween(WatchMotion.DUR_CONTENT_CHANGE), initialScale = 0.96f)) togetherWith
                (fadeOut(tween(WatchMotion.DUR_FADE_OUT)) +
                    scaleOut(tween(WatchMotion.DUR_CONTENT_EXIT), targetScale = 0.96f))
        },
        label = "reader-mode-switch"
    ) { mode ->
        when (mode) {
            "seek" -> ReaderSeekOverlay(
                open = open,
                currentOffset = offset,
                hapticsEnabled = prefs.haptics,
                crown = crown,
                vibration = vibration,
                pad = pad,
                listHorizontal = roundMetrics.listHorizontalDp.dp,
                onConfirmSeek = jumpTo,
                onCancel = { showSeek = false }
            )
            "tools" -> ReaderToolsOverlay(
                open = open,
                prefs = prefs,
                crown = crown,
                vibration = vibration,
                model = model,
                pad = pad,
                listHorizontal = roundMetrics.listHorizontalDp.dp,
                chapterTitle = currentChapter.title.ifBlank { open.book.title },
                percent = percent,
                immersive = immersive,
                autoScrollActive = autoScrollActive,
                onToggleAutoScroll = {
                    autoScrollActive = !autoScrollActive
                    setShowTools(false)
                },
                onOpenSeek = {
                    setShowTools(false)
                    showSeek = true
                },
                onToggleImmersive = { immersive = !immersive },
                onResume = { setShowTools(false) },
                onJumpStart = { jumpTo(0) },
                onJumpEnd = { jumpTo(documentLength) },
                chapters = chapters,
                bookmarks = bookmarks,
                rsvp = rsvp,
                searchInBook = {
                    setShowTools(false)
                    onSearchInBook()
                }
            )
            else -> {
                val configuration = LocalConfiguration.current
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val widthDp = maxWidth.value
                    val heightDp = maxHeight.value
                    val round = configuration.isScreenRound
                    val bodyHorizontal = RoundLayout.readingHorizontalDp(widthDp, heightDp, round).dp
                    val topBarHorizontal = RoundLayout.arcEdgeHorizontalDp(widthDp, heightDp, 22f, round).dp
                    val bottomBarHorizontal = RoundLayout.arcEdgeHorizontalDp(widthDp, heightDp, 30f, round).dp

                    Column(Modifier.fillMaxSize()) {
                        ReaderTopStatusBar(
                            chapterTitle = currentChapter.title.ifBlank { open.book.title },
                            percent = percent,
                            watchStatus = watchStatus,
                            autoScrollActive = autoScrollActive,
                            onPauseAutoScroll = {
                                autoScrollActive = false
                                autoScrollEngine.stop()
                            },
                            horizontalPadding = topBarHorizontal
                        )

                        ReaderTextViewport(
                            text = projection.text,
                            prefs = prefs,
                            family = family,
                            scroll = scroll,
                            immersive = immersive,
                            autoScrollActive = autoScrollActive,
                            onPauseAutoScroll = {
                                autoScrollActive = false
                                autoScrollEngine.onUserInteraction()
                            },
                            showImmersiveHint = showImmersiveHint,
                            immersiveHintText = "${currentChapter.title.ifBlank { open.book.title }} · $percent%",
                            bodyHorizontal = bodyHorizontal,
                            showBookmarkToast = showBookmarkToast,
                            scope = scope,
                            onUserTurnPage = { lastActivityMs = System.currentTimeMillis() },
                            onTextLayout = { textLayout = it },
                            onOpenTools = { setShowTools(true) },
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        )

                        if (!immersive) {
                            ReaderBottomActionBar(
                                horizontalPadding = bottomBarHorizontal,
                                onAddBookmark = {
                                    val snippet = open.document.snippetAt(offset)
                                    model.addBookmark(open.book.id, offset, label = snippet)
                                    if (prefs.haptics) vibration.onFocusStep()
                                    bookmarkPulseCount++
                                },
                                onOpenTools = { setShowTools(true) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderTopStatusBar(
    chapterTitle: String,
    percent: Int,
    watchStatus: WatchStatusSnapshot,
    autoScrollActive: Boolean,
    onPauseAutoScroll: () -> Unit,
    horizontalPadding: Dp
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = horizontalPadding, end = horizontalPadding, top = 8.dp, bottom = 2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                chapterTitle,
                Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = WearMaterialTheme.typography.labelSmall
            )
            if (autoScrollActive) {
                Text(
                    "滚屏·点停",
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .clickable(role = Role.Button, onClick = onPauseAutoScroll)
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    style = WearMaterialTheme.typography.labelSmall,
                    maxLines = 1
                )
            } else {
                val metaText = buildList {
                    if (watchStatus.timeText.isNotEmpty()) add(watchStatus.timeText)
                    watchStatus.batteryPercent?.let { add("${it}%") }
                }.joinToString("·")
                if (metaText.isNotEmpty()) {
                    Text(
                        metaText,
                        modifier = Modifier.padding(start = 4.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = WearMaterialTheme.typography.labelSmall,
                        maxLines = 1
                    )
                }
            }
            Text(
                "$percent%",
                modifier = Modifier.padding(start = 6.dp),
                color = MaterialTheme.colorScheme.primary,
                style = WearMaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold)
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(2.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        ) {
            Box(
                Modifier
                    .fillMaxWidth((percent / 100f).coerceIn(0f, 1f))
                    .height(2.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
            )
        }
    }
}

@Composable
private fun ReaderTextViewport(
    text: String,
    prefs: Preferences,
    family: FontFamily,
    scroll: ScrollState,
    immersive: Boolean,
    autoScrollActive: Boolean,
    onPauseAutoScroll: () -> Unit,
    showImmersiveHint: Boolean,
    immersiveHintText: String,
    bodyHorizontal: Dp,
    showBookmarkToast: Boolean,
    scope: CoroutineScope,
    onUserTurnPage: () -> Unit,
    onTextLayout: (TextLayoutResult) -> Unit,
    onOpenTools: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = MaterialTheme.colorScheme.background
    val align = if (prefs.textAlign == TextAlignMode.JUSTIFY) TextAlign.Justify else TextAlign.Start
    val spacing = if (prefs.letterSpacingEm > 0f) prefs.letterSpacingEm.em else TextUnit.Unspecified

    Box(modifier) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(
                    start = bodyHorizontal,
                    end = bodyHorizontal,
                    top = 2.dp,
                    bottom = if (immersive) 18.dp else 2.dp
                )
                .pointerInput(prefs.tapMode, immersive, autoScrollActive) {
                    detectTapGestures(
                        onLongPress = {
                            if (autoScrollActive) onPauseAutoScroll()
                            onOpenTools()
                        },
                        onTap = { point ->
                            if (autoScrollActive) {
                                onPauseAutoScroll()
                                return@detectTapGestures
                            }
                            if (immersive && point.y >= size.height * 0.78f) {
                                onOpenTools()
                                return@detectTapGestures
                            }
                            val direction = ReaderTapInput.direction(
                                prefs.tapMode,
                                point.x,
                                point.y,
                                size.width.toFloat(),
                                size.height.toFloat()
                            )
                            if (direction != 0) {
                                onUserTurnPage()
                                scope.launch {
                                    val step = (scroll.viewportSize * 0.86f).roundToInt().coerceAtLeast(1)
                                    val target = CrownInput.scrollTarget(
                                        scroll.value,
                                        scroll.maxValue,
                                        direction * step
                                    )
                                    scroll.animateScrollTo(target, tween(WatchMotion.DUR_FADE_OUT))
                                }
                            } else if (immersive || prefs.tapMode == TapMode.OFF) {
                                onOpenTools()
                            }
                        }
                    )
                }
                .semantics {
                    role = Role.Button
                    contentDescription = if (autoScrollActive) "自动滚屏中，点按暂停" else "阅读正文"
                }
                .verticalScroll(scroll)
        ) {
            Text(
                text,
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                onTextLayout = onTextLayout,
                fontSize = prefs.textSize.sp,
                lineHeight = (prefs.textSize * prefs.lineSpacing).sp,
                letterSpacing = spacing,
                fontFamily = family,
                fontWeight = FontWeight.Normal,
                textAlign = align,
                softWrap = true,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(10.dp)
                .background(Brush.verticalGradient(listOf(bg, Color.Transparent)))
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(12.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, bg)))
        )
        ScrollIndicator(
            state = scroll,
            modifier = Modifier.align(Alignment.CenterEnd)
        )
        AnimatedVisibility(
            visible = showImmersiveHint,
            enter = fadeIn(tween(WatchMotion.DUR_FADE_IN)),
            exit = fadeOut(tween(WatchMotion.DUR_FADE_OUT)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = bodyHorizontal + 12.dp, vertical = 4.dp)
        ) {
            Text(
                immersiveHintText,
                modifier = Modifier.alpha(0.68f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = WearMaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center
            )
        }
        AnimatedVisibility(
            visible = showBookmarkToast,
            enter = fadeIn(tween(WatchMotion.DUR_FADE_IN)) + scaleIn(tween(WatchMotion.DUR_FADE_IN), initialScale = 0.9f),
            exit = fadeOut(tween(WatchMotion.DUR_FADE_OUT)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 8.dp)
        ) {
            Row(
                Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = null,
                    modifier = Modifier.size(13.dp),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    "已添书签",
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    style = WearMaterialTheme.typography.labelMedium
                )
            }
        }
    }
}

@Composable
private fun ReaderBottomActionBar(
    horizontalPadding: Dp,
    onAddBookmark: () -> Unit,
    onOpenTools: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(
                start = horizontalPadding,
                end = horizontalPadding,
                top = 2.dp,
                bottom = 8.dp
            ),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        WearFilledTonalButton(
            onClick = onAddBookmark,
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            shape = CircleShape,
            colors = WearButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Star,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = LocalContentColor.current
                )
                Spacer(Modifier.width(4.dp))
                Text("书签", maxLines = 1, style = WearMaterialTheme.typography.labelLarge)
            }
        }
        WearFilledTonalButton(
            onClick = onOpenTools,
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            shape = CircleShape,
            colors = WearButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Menu,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = LocalContentColor.current
                )
                Spacer(Modifier.width(4.dp))
                Text("工具", maxLines = 1, style = WearMaterialTheme.typography.labelLarge)
            }
        }
    }
}
