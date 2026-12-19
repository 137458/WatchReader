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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.Text
import com.watchreader.core.Preferences
import com.watchreader.core.TextAlignMode
import com.watchreader.device.CrownScrollPhysics
import com.watchreader.device.GearVibration
import com.watchreader.device.RoundLayout
import com.watchreader.reading.AutoScrollEngine
import com.watchreader.reading.ReaderParagraph
import com.watchreader.reading.ReaderParagraphs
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

private class MutableIntHolder(var value: Int)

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
    val listState = rememberLazyListState()
    val documentLength = open.document.index.length
    val initialOffset = ReaderResume.resolveInitialOffset(open.book.progress, requestedOffset, documentLength)
    var windowStart by rememberSaveable(open.book.id) { mutableIntStateOf(ReaderWindow.startFor(initialOffset, documentLength)) }
    // 使用普通持有者追踪滚动实时偏移，避免每一帧滚动触发整个 Reader 重组而破坏惯性帧率
    val liveOffsetHolder = remember(open.book.id) { MutableIntHolder(initialOffset) }
    var syncedOffset by rememberSaveable(open.book.id) { mutableIntStateOf(initialOffset) }
    var pendingScrollOffset by remember(open.book.id) { mutableStateOf<Int?>(initialOffset) }
    var autoScrollActive by remember(open.book.id) { mutableStateOf(false) }
    var autoAdvanceTriggered by remember(open.book.id) { mutableStateOf(false) }
    var showSeek by remember(open.book.id) { mutableStateOf(false) }
    var bookmarkPulseCount by remember { mutableIntStateOf(0) }
    var showBookmarkToast by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val projection = remember(windowStart, prefs.cleanTypography, prefs.enhancedClean, open.document) {
        ReaderTextProjection.create(
            source = open.document.read(windowStart, ReaderWindow.CAPACITY),
            cleanTypography = prefs.cleanTypography,
            enhancedClean = prefs.enhancedClean
        )
    }
    val paragraphs = remember(windowStart, projection) {
        ReaderParagraphs.split(windowStart = windowStart, projection = projection)
    }

    LaunchedEffect(prefs.cleanTypography, prefs.enhancedClean) {
        pendingScrollOffset = liveOffsetHolder.value
    }

    val windowCoversEnd = remember(windowStart, projection, documentLength) {
        ReaderWindow.coversDocumentEnd(
            windowStart = windowStart,
            projectionSourceEndOffset = projection.sourceOffset(projection.text.length),
            documentLength = documentLength
        )
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    val sessionTracker = remember(open.book.id) { ReadingSessionTracker() }
    val densityScale = LocalDensity.current.density
    val autoScrollEngine = remember(open.book.id, densityScale) {
        AutoScrollEngine(prefs.autoScrollSpeed, densityScale)
    }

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
            val savedOffset = liveOffsetHolder.value.coerceIn(0, documentLength)
            syncedOffset = savedOffset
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
        liveOffsetHolder.value = safe
        syncedOffset = safe
        pendingScrollOffset = safe
        windowStart = ReaderWindow.startFor(safe, documentLength)
        onPositionChange(safe)
        model.savePosition(open.book.id, safe)
        showSeek = false
        setShowTools(false)
    }

    // 捕获手动拖拽手势以防自动滚屏撕裂
    LaunchedEffect(listState.interactionSource) {
        listState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start && latestAutoScrollActive) {
                autoScrollActive = false
                autoScrollEngine.onUserInteraction()
            }
        }
    }

    // 表冠物理惯性滚动：直接驱动 LazyListState，旋转丝滑、松手自然衰减并联动线性马达振感
    LaunchedEffect(open.book.id, crown, prefs.haptics, showTools, showSeek) {
        if (showTools || showSeek) return@LaunchedEffect
        CrownScrollPhysics.collectWithInertia(
            crown = crown,
            scrollableState = listState,
            hapticsEnabled = prefs.haptics,
            vibration = vibration,
            onBeforeScroll = {
                if (latestAutoScrollActive) {
                    autoScrollActive = false
                    autoScrollEngine.onUserInteraction()
                }
            }
        )
    }

    // 进书自动滚屏：每本书每次打开最多自动启动一次
    LaunchedEffect(open.book.id, prefs.autoAdvance, isResumed, showTools, showSeek, paragraphs) {
        if (prefs.autoAdvance && !autoAdvanceTriggered && isResumed && !showTools && !showSeek && paragraphs.isNotEmpty()) {
            autoAdvanceTriggered = true
            autoScrollActive = true
        }
    }

    // 自动滚屏帧循环：切出、锁屏或打开浮层即自动停止
    LaunchedEffect(autoScrollActive, showTools, showSeek, isResumed, open.book.id, prefs.autoScrollSpeed, windowStart, paragraphs) {
        if (!autoScrollActive || showTools || showSeek || !isResumed) {
            autoScrollEngine.stop()
            return@LaunchedEffect
        }
        if (paragraphs.isEmpty()) return@LaunchedEffect
        autoScrollEngine.start()
        var lastFrameNs = 0L
        var settledFrames = 0
        while (isActive && autoScrollActive) {
            withFrameNanos { frameNs ->
                if (lastFrameNs != 0L) {
                    val deltaMs = ((frameNs - lastFrameNs) / 1_000_000L).coerceAtLeast(0L)
                    val hasLayout = listState.layoutInfo.visibleItemsInfo.isNotEmpty()
                    if (hasLayout) {
                        val canForward = listState.canScrollForward
                        val virtualScrollY = if (canForward) 0 else 100
                        val virtualMax = 100
                        if (canForward || settledFrames >= 2) {
                            val step = autoScrollEngine.step(
                                deltaMillis = deltaMs,
                                scrollY = virtualScrollY,
                                maxScroll = virtualMax,
                                windowCoversEnd = windowCoversEnd,
                                speedOverride = prefs.autoScrollSpeed
                            )
                            if (step.deltaPx > 0) {
                                listState.dispatchRawDelta(step.deltaPx.toFloat())
                            }
                            if (step.reachedEnd || !step.isRunning) {
                                autoScrollActive = false
                            }
                        }
                        settledFrames++
                    }
                }
                lastFrameNs = frameNs
            }
        }
    }

    // 精确恢复目标偏移对应的段落位置
    LaunchedEffect(windowStart, paragraphs, pendingScrollOffset, showTools, showSeek) {
        if (showTools || showSeek) return@LaunchedEffect
        val target = pendingScrollOffset ?: return@LaunchedEffect
        if (paragraphs.isEmpty()) {
            pendingScrollOffset = null
            return@LaunchedEffect
        }
        val targetIndex = ReaderParagraphs.findIndexForSourceOffset(paragraphs, target)
        withFrameNanos { }
        listState.scrollToItem(targetIndex, 0)
        withFrameNanos { }
        pendingScrollOffset = null
    }

    // 滚动位置追踪与窗口无缝衔接（绝不在空布局或惯性途中打断 Fling / 覆盖有效偏移）
    LaunchedEffect(open.book.id, windowStart, paragraphs, pendingScrollOffset, showTools, showSeek) {
        if (showTools || showSeek || pendingScrollOffset != null || paragraphs.isEmpty()) return@LaunchedEffect
        snapshotFlow {
            val layoutInfo = listState.layoutInfo
            val firstVisible = layoutInfo.visibleItemsInfo.firstOrNull()
            Triple(
                listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset,
                (firstVisible?.size ?: -1) to listState.isScrollInProgress,
                listState.canScrollBackward to listState.canScrollForward
            )
        }.collectLatest { (indexAndOffset, sizeAndScrolling, scrollBounds) ->
            val (firstIndex, firstOffsetPx) = indexAndOffset
            val (itemHeightPx, scrolling) = sizeAndScrolling
            if (itemHeightPx < 0) return@collectLatest
            val (canBackward, canForward) = scrollBounds

            val estimated = ReaderParagraphs.estimateSourceOffset(
                paragraphs = paragraphs,
                firstVisibleIndex = firstIndex,
                firstVisibleScrollOffsetPx = firstOffsetPx,
                firstVisibleItemHeightPx = itemHeightPx
            )
            val nextOffset = if (!canForward && windowCoversEnd && documentLength > 0) {
                documentLength
            } else {
                estimated.coerceIn(0, documentLength)
            }
            liveOffsetHolder.value = nextOffset

            val atWindowTop = !canBackward && windowStart > 0
            val atWindowBottom = !canForward && !windowCoversEnd
            val shiftDecision = ReaderWindow.planWindowShift(
                windowStart = windowStart,
                projectionSourceEndOffset = projection.sourceOffset(projection.text.length),
                currentOffset = nextOffset,
                documentLength = documentLength
            )
            val shouldEdgeShift = atWindowTop || atWindowBottom ||
                (!scrolling && shiftDecision.shouldShift)
            if (shouldEdgeShift) {
                val targetStart = if (shiftDecision.shouldShift) {
                    shiftDecision.nextWindowStart
                } else {
                    ReaderWindow.adjacentWindowStart(nextOffset, windowStart, documentLength)
                }
                if (targetStart != windowStart) {
                    syncedOffset = nextOffset
                    latestPositionChange(nextOffset)
                    model.savePosition(open.book.id, nextOffset)
                    pendingScrollOffset = nextOffset
                    windowStart = targetStart
                    return@collectLatest
                }
            }
            if (!scrolling) {
                delay(250)
                syncedOffset = nextOffset
                latestPositionChange(nextOffset)
                model.savePosition(open.book.id, nextOffset)
            }
        }
    }

    val activeOffset = if (showTools || showSeek) liveOffsetHolder.value else syncedOffset
    val currentChapter = remember(open.document, activeOffset) { open.document.index.chapterAt(activeOffset) }
    val percent = if (documentLength == 0) 0 else
        (activeOffset.toFloat() / documentLength * 100).roundToInt().coerceIn(0, 100)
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
                currentOffset = liveOffsetHolder.value,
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
                statusMetaText = buildList {
                    if (watchStatus.timeText.isNotEmpty()) add(watchStatus.timeText)
                    watchStatus.batteryPercent?.let { add("${it}%") }
                }.joinToString(" · "),
                autoScrollActive = autoScrollActive,
                onToggleAutoScroll = {
                    autoScrollActive = !autoScrollActive
                    setShowTools(false)
                },
                onOpenSeek = {
                    setShowTools(false)
                    showSeek = true
                },
                onAddBookmark = {
                    val current = liveOffsetHolder.value
                    val snippet = open.document.snippetAt(current)
                    model.addBookmark(open.book.id, current, label = snippet)
                    if (prefs.haptics) vibration.onFocusStep()
                    bookmarkPulseCount++
                    setShowTools(false)
                },
                onResume = { setShowTools(false) },
                onJumpStart = { jumpTo(0) },
                onJumpEnd = { jumpTo(documentLength) },
                chapters = {
                    val current = liveOffsetHolder.value
                    syncedOffset = current
                    latestPositionChange(current)
                    chapters()
                },
                bookmarks = {
                    val current = liveOffsetHolder.value
                    syncedOffset = current
                    latestPositionChange(current)
                    bookmarks()
                },
                rsvp = {
                    val current = liveOffsetHolder.value
                    syncedOffset = current
                    latestPositionChange(current)
                    rsvp()
                },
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
                    val topSafePad = if (round) (heightDp * 0.16f).coerceIn(32f, 48f).dp else 24.dp
                    val bottomSafePad = if (round) (heightDp * 0.22f).coerceIn(44f, 64f).dp else 36.dp

                    ReaderTextViewport(
                        paragraphs = paragraphs,
                        prefs = prefs,
                        family = family,
                        listState = listState,
                        autoScrollActive = autoScrollActive,
                        onPauseAutoScroll = {
                            autoScrollActive = false
                            autoScrollEngine.onUserInteraction()
                        },
                        bodyHorizontal = bodyHorizontal,
                        topSafePad = topSafePad,
                        bottomSafePad = bottomSafePad,
                        showBookmarkToast = showBookmarkToast,
                        scope = scope,
                        onOpenTools = {
                            val current = liveOffsetHolder.value
                            syncedOffset = current
                            latestPositionChange(current)
                            if (prefs.haptics) vibration.onFocusStep()
                            setShowTools(true)
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderTextViewport(
    paragraphs: List<ReaderParagraph>,
    prefs: Preferences,
    family: FontFamily,
    listState: LazyListState,
    autoScrollActive: Boolean,
    onPauseAutoScroll: () -> Unit,
    bodyHorizontal: Dp,
    topSafePad: Dp,
    bottomSafePad: Dp,
    showBookmarkToast: Boolean,
    scope: CoroutineScope,
    onOpenTools: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = MaterialTheme.colorScheme.background
    val align = if (prefs.textAlign == TextAlignMode.JUSTIFY) TextAlign.Justify else TextAlign.Start
    val spacing = if (prefs.letterSpacingEm > 0f) prefs.letterSpacingEm.em else TextUnit.Unspecified
    val paragraphGap = (prefs.textSize * 0.48f).coerceIn(6f, 14f).dp

    Box(modifier) {
        LazyColumn(
            state = listState,
            flingBehavior = ScrollableDefaults.flingBehavior(),
            contentPadding = PaddingValues(
                start = bodyHorizontal,
                end = bodyHorizontal,
                top = topSafePad,
                bottom = bottomSafePad
            ),
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(prefs.tapMode, autoScrollActive) {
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
                            val direction = ReaderTapInput.direction(
                                prefs.tapMode,
                                point.x,
                                point.y,
                                size.width.toFloat(),
                                size.height.toFloat()
                            )
                            if (direction != 0) {
                                scope.launch {
                                    val viewportPx = listState.layoutInfo.viewportSize.height
                                        .takeIf { it > 0 } ?: size.height
                                    val step = (viewportPx * 0.84f).coerceAtLeast(1f)
                                    listState.animateScrollBy(
                                        value = direction * step,
                                        animationSpec = tween(WatchMotion.DUR_FADE_OUT)
                                    )
                                }
                            }
                        }
                    )
                }
                .semantics {
                    role = Role.Button
                    contentDescription = if (autoScrollActive) "自动滚屏中，点按暂停；长按打开阅读工具" else "阅读正文，长按打开阅读工具"
                }
        ) {
            itemsIndexed(
                items = paragraphs,
                key = { _, item -> "${item.index}-${item.sourceStart}" }
            ) { _, paragraph ->
                Text(
                    text = paragraph.text,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = if (paragraph.isContinuationChunk || paragraph.index == 0) 0.dp else paragraphGap),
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
        }

        // 顶部/底部柔和渐隐遮罩，让圆屏上下弧缘文字过渡自然
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(22.dp)
                .background(Brush.verticalGradient(listOf(bg, bg.copy(alpha = 0.52f), Color.Transparent)))
        )
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(26.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, bg.copy(alpha = 0.55f), bg)))
        )

        ScrollIndicator(
            state = listState,
            modifier = Modifier.align(Alignment.CenterEnd)
        )

        AnimatedVisibility(
            visible = autoScrollActive,
            enter = fadeIn(tween(WatchMotion.DUR_FADE_IN)),
            exit = fadeOut(tween(WatchMotion.DUR_FADE_OUT)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 12.dp)
        ) {
            Text(
                "滚屏中 · 点按暂停",
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .clickable(role = Role.Button, onClick = onPauseAutoScroll)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                style = WearMaterialTheme.typography.labelSmall,
                maxLines = 1
            )
        }

        AnimatedVisibility(
            visible = showBookmarkToast,
            enter = fadeIn(tween(WatchMotion.DUR_FADE_IN)) + scaleIn(tween(WatchMotion.DUR_FADE_IN), initialScale = 0.9f),
            exit = fadeOut(tween(WatchMotion.DUR_FADE_OUT)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 14.dp)
        ) {
            Row(
                Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 12.dp, vertical = 5.dp),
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
