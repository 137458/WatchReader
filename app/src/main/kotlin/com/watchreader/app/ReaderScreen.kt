package com.watchreader.app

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
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.wear.compose.foundation.lazy.AutoCenteringParams
import androidx.wear.compose.material3.Button as WearButton
import androidx.wear.compose.material3.ButtonDefaults as WearButtonDefaults
import androidx.wear.compose.material3.FilledTonalButton as WearFilledTonalButton
import androidx.wear.compose.material3.LinearProgressIndicator as WearLinearProgressIndicator
import androidx.wear.compose.material3.LocalContentColor
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme
import androidx.wear.compose.material3.OutlinedButton as WearOutlinedButton
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.Text
import com.watchreader.core.DisplayMode
import com.watchreader.core.FontMode
import com.watchreader.core.Preferences
import com.watchreader.core.TapMode
import com.watchreader.device.CrownEventCollector
import com.watchreader.device.CrownInput
import com.watchreader.device.GearVibration
import com.watchreader.device.RoundLayout
import com.watchreader.reading.ReaderTextProjection
import com.watchreader.reading.ReaderWindow
import com.watchreader.reading.ReadingSessionTracker
import com.watchreader.ui.CrownScalingList
import com.watchreader.ui.WatchMotion
import com.watchreader.ui.rememberRoundMetrics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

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
    rsvp: () -> Unit
) {
    val scroll = rememberScrollState()
    val documentLength = open.document.index.length
    val initialOffset = ReaderResume.resolveInitialOffset(open.book.progress, requestedOffset, documentLength)
    var windowStart by rememberSaveable(open.book.id) { mutableIntStateOf(ReaderWindow.startFor(initialOffset, documentLength)) }
    var offset by rememberSaveable(open.book.id) { mutableIntStateOf(initialOffset) }
    var pendingScrollOffset by remember(open.book.id) { mutableStateOf<Int?>(initialOffset) }
    var immersive by rememberSaveable { mutableStateOf(false) }
    var bookmarkPulseCount by remember { mutableIntStateOf(0) }
    var showBookmarkToast by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val projection = remember(windowStart, prefs.cleanTypography, open.document) {
        ReaderTextProjection.create(open.document.read(windowStart, ReaderWindow.CAPACITY), prefs.cleanTypography)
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
    val sessionTracker = remember(open.book.id) { ReadingSessionTracker() }
    val latestOffset by rememberUpdatedState(offset)
    val latestPositionChange by rememberUpdatedState(onPositionChange)
    val latestBookId by rememberUpdatedState(open.book.id)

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
            val savedOffset = latestOffset.coerceIn(0, documentLength)
            latestPositionChange(savedOffset)
            model.savePosition(latestBookId, savedOffset)
            val elapsed = sessionTracker.onPauseOrStop(System.currentTimeMillis())
            if (elapsed > 0L) model.recordReading(elapsed)
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> sessionTracker.onResume(System.currentTimeMillis())
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> flushProgressAndTime()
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
        offset = safe
        pendingScrollOffset = safe
        windowStart = ReaderWindow.startFor(safe, documentLength)
        onPositionChange(safe)
        setShowTools(false)
    }

    LaunchedEffect(open.book.id, crown, prefs.haptics, showTools) {
        if (showTools) return@LaunchedEffect
        CrownEventCollector.collect(crown) { pixels ->
            val before = scroll.value
            scroll.scrollTo(CrownInput.scrollTarget(before, scroll.maxValue, pixels.toInt()))
            val actual = scroll.value - before
            if (actual != 0 && prefs.haptics) vibration.onConsumed(actual)
        }
    }

    LaunchedEffect(windowStart, projection, textLayout, pendingScrollOffset, showTools) {
        if (showTools) return@LaunchedEffect
        val target = pendingScrollOffset ?: return@LaunchedEffect
        val layout = textLayout ?: return@LaunchedEffect
        val rendered = projection.renderedOffset(target - windowStart)
        val line = layout.getLineForOffset(rendered)
        withFrameNanos { }
        scroll.scrollTo(layout.getLineTop(line).roundToInt())
        pendingScrollOffset = null
    }

    LaunchedEffect(open.book.id, windowStart, projection, pendingScrollOffset, showTools) {
        if (showTools || pendingScrollOffset != null) return@LaunchedEffect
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
            val nextStart = ReaderWindow.startFor(nextOffset, documentLength)
            val previousWindow = scrollY == 0 && windowStart > 0
            val nextWindow = scroll.maxValue > 0 && scrollY >= scroll.maxValue && !windowCoversEnd
            if ((previousWindow || nextWindow) && nextStart != windowStart) {
                model.savePosition(open.book.id, nextOffset)
                pendingScrollOffset = nextOffset
                windowStart = nextStart
            } else {
                delay(250)
                model.savePosition(open.book.id, nextOffset)
            }
        }
    }

    val currentChapter = remember(open.document, offset) { open.document.index.chapterAt(offset) }
    val percent = if (documentLength == 0) 0 else
        (offset.toFloat() / documentLength * 100).roundToInt().coerceIn(0, 100)
    val roundMetrics = rememberRoundMetrics()

    AnimatedContent(
        targetState = showTools,
        transitionSpec = {
            (fadeIn(tween(WatchMotion.DUR_FADE_IN)) +
                scaleIn(tween(WatchMotion.DUR_CONTENT_CHANGE), initialScale = 0.96f)) togetherWith
                (fadeOut(tween(WatchMotion.DUR_FADE_OUT)) +
                    scaleOut(tween(WatchMotion.DUR_CONTENT_EXIT), targetScale = 0.96f))
        },
        label = "reader-tools-switch"
    ) { toolsVisible ->
        if (toolsVisible) {
            ReaderToolsOverlay(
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
                onToggleImmersive = { immersive = !immersive },
                onResume = { setShowTools(false) },
                onJumpStart = { jumpTo(0) },
                onJumpEnd = { jumpTo(documentLength) },
                chapters = chapters,
                bookmarks = bookmarks,
                rsvp = rsvp
            )
        } else {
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
                        horizontalPadding = topBarHorizontal
                    )

                    ReaderTextViewport(
                        text = projection.text,
                        prefs = prefs,
                        family = family,
                        scroll = scroll,
                        immersive = immersive,
                        bodyHorizontal = bodyHorizontal,
                        showBookmarkToast = showBookmarkToast,
                        scope = scope,
                        onTextLayout = { textLayout = it },
                        onOpenTools = { setShowTools(true) },
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )

                    if (!immersive) {
                        ReaderBottomActionBar(
                            horizontalPadding = bottomBarHorizontal,
                            onAddBookmark = {
                                model.addBookmark(open.book.id, offset)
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

private fun resolveReaderFontFamily(font: FontMode): FontFamily = when (font) {
    // Compose GenericFontFamily("serif") 在无内置 CJK 宋体 ROM 上会自动回退系统衬线/默认字体
    FontMode.SERIF -> FontFamily.Serif
    FontMode.MONO -> FontFamily.Monospace
    FontMode.SANS -> FontFamily.SansSerif
}

@Composable
private fun ReaderTopStatusBar(
    chapterTitle: String,
    percent: Int,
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
    bodyHorizontal: Dp,
    showBookmarkToast: Boolean,
    scope: CoroutineScope,
    onTextLayout: (TextLayoutResult) -> Unit,
    onOpenTools: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = MaterialTheme.colorScheme.background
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
                .pointerInput(prefs.tapMode, immersive) {
                    detectTapGestures(
                        onLongPress = { onOpenTools() },
                        onTap = { point ->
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
                .semantics { role = Role.Button }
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
                fontFamily = family,
                fontWeight = FontWeight.Normal,
                textAlign = TextAlign.Start,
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

@Composable
private fun ReaderToolsOverlay(
    open: OpenBook,
    prefs: Preferences,
    crown: MutableSharedFlow<Float>,
    vibration: GearVibration,
    model: ReaderViewModel,
    pad: PaddingValues,
    listHorizontal: Dp,
    chapterTitle: String,
    percent: Int,
    immersive: Boolean,
    onToggleImmersive: () -> Unit,
    onResume: () -> Unit,
    onJumpStart: () -> Unit,
    onJumpEnd: () -> Unit,
    chapters: () -> Unit,
    bookmarks: () -> Unit,
    rsvp: () -> Unit
) {
    val displayLabel = when (prefs.display) {
        DisplayMode.SYSTEM -> "主题·系统"
        DisplayMode.DARK -> "主题·深色"
        DisplayMode.LIGHT -> "主题·浅色"
    }
    val nextDisplay = when (prefs.display) {
        DisplayMode.SYSTEM -> DisplayMode.DARK
        DisplayMode.DARK -> DisplayMode.LIGHT
        DisplayMode.LIGHT -> DisplayMode.SYSTEM
    }
    val tapLabel = when (prefs.tapMode) {
        TapMode.LEFT_RIGHT -> "点按·左右"
        TapMode.VERTICAL -> "点按·上下"
        TapMode.OFF -> "点按·关闭"
    }
    val nextTap = when (prefs.tapMode) {
        TapMode.LEFT_RIGHT -> TapMode.VERTICAL
        TapMode.VERTICAL -> TapMode.OFF
        TapMode.OFF -> TapMode.LEFT_RIGHT
    }

    CrownScalingList(
        crown = crown,
        hapticsEnabled = prefs.haptics,
        vibration = vibration,
        modifier = Modifier.fillMaxSize(),
        showEdgeFade = true,
        autoCentering = AutoCenteringParams(itemIndex = 1),
        contentPadding = PaddingValues(
            start = listHorizontal,
            end = listHorizontal,
            top = (pad.calculateTopPadding() - 16.dp).coerceAtLeast(18.dp),
            bottom = (pad.calculateBottomPadding() - 16.dp).coerceAtLeast(20.dp)
        )
    ) {
        item(key = "tools-title") {
            Text(
                "阅读工具",
                Modifier.fillMaxWidth().padding(vertical = 2.dp),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.primary,
                style = WearMaterialTheme.typography.titleMedium
            )
        }
        item(key = "tools-chapter") {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    chapterTitle,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = WearMaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium)
                )
                WearLinearProgressIndicator(
                    progress = { (percent / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "$percent% · ${open.book.bookmarks.size} 个书签",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = WearMaterialTheme.typography.labelSmall
                )
            }
        }
        item(key = "tools-resume") {
            WearButton(
                onClick = onResume,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) { Text("继续阅读") }
        }
        item(key = "tools-nav-1") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WearFilledTonalButton(chapters, Modifier.weight(1f).heightIn(min = 48.dp)) { Text("目录") }
                WearFilledTonalButton(bookmarks, Modifier.weight(1f).heightIn(min = 48.dp)) { Text("书签") }
            }
        }
        item(key = "tools-nav-2") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WearFilledTonalButton(rsvp, Modifier.weight(1f).heightIn(min = 48.dp)) { Text("闪读") }
                WearFilledTonalButton(
                    onClick = { model.updatePreferences { it.copy(display = nextDisplay) } },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) { Text(displayLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
        item(key = "tools-toggles") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WearFilledTonalButton(
                    onClick = onToggleImmersive,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    colors = if (immersive) {
                        WearButtonDefaults.filledTonalButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    } else {
                        WearButtonDefaults.filledTonalButtonColors()
                    }
                ) { Text(if (immersive) "沉浸·开" else "沉浸阅读", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                WearFilledTonalButton(
                    onClick = { model.updatePreferences { it.copy(tapMode = nextTap) } },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) { Text(tapLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
        item(key = "tools-fontsize") {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WearFilledTonalButton(
                    onClick = { model.updatePreferences { it.copy(textSize = it.textSize - 1) } },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    enabled = prefs.textSize > 12
                ) { Text("A-") }
                Text(
                    "${prefs.textSize}sp",
                    modifier = Modifier.padding(horizontal = 6.dp),
                    style = WearMaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                WearFilledTonalButton(
                    onClick = { model.updatePreferences { it.copy(textSize = it.textSize + 1) } },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    enabled = prefs.textSize < 26
                ) { Text("A+") }
            }
        }
        item(key = "tools-jump") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WearOutlinedButton(
                    onClick = onJumpStart,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) { Text("回到开头", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                WearOutlinedButton(
                    onClick = onJumpEnd,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) { Text("跳到末尾", maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}
