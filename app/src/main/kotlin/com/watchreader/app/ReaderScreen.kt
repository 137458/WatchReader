package com.watchreader.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Button as WearButton
import androidx.wear.compose.material3.ButtonDefaults as WearButtonDefaults
import androidx.wear.compose.material3.FilledTonalButton as WearFilledTonalButton
import androidx.wear.compose.material3.LinearProgressIndicator as WearLinearProgressIndicator
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme
import androidx.wear.compose.material3.OutlinedButton as WearOutlinedButton
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.Text
import com.watchreader.core.DisplayMode
import com.watchreader.core.FontMode
import com.watchreader.core.Preferences
import com.watchreader.device.CrownEventCollector
import com.watchreader.device.CrownInput
import com.watchreader.device.GearVibration
import com.watchreader.device.RoundLayout
import com.watchreader.reading.ReaderTextProjection
import com.watchreader.reading.ReaderWindow
import com.watchreader.ui.CrownScalingList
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
    val scope = rememberCoroutineScope()
    val projection = remember(windowStart, prefs.cleanTypography, open.document) {
        ReaderTextProjection.create(open.document.read(windowStart, ReaderWindow.CAPACITY), prefs.cleanTypography)
    }
    var textLayout by remember(projection) { mutableStateOf<TextLayoutResult?>(null) }

    DisposableEffect(open.book.id) {
        val enteredAt = System.currentTimeMillis()
        onDispose {
            model.savePosition(open.book.id, offset)
            val elapsed = ((System.currentTimeMillis() - enteredAt) / 1000L).coerceIn(0L, 1800L)
            if (elapsed > 0L) model.recordReading(elapsed)
        }
    }

    val family = when (prefs.font) {
        FontMode.SERIF -> FontFamily.Serif
        FontMode.MONO -> FontFamily.Monospace
        FontMode.SANS -> FontFamily.SansSerif
    }
    val jumpTo: (Int) -> Unit = { target ->
        offset = target.coerceIn(0, documentLength)
        pendingScrollOffset = offset
        windowStart = ReaderWindow.startFor(offset, documentLength)
        onPositionChange(offset)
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
            val nextOffset = (windowStart + projection.sourceOffset(renderedOffset))
                .coerceIn(0, documentLength)
            offset = nextOffset
            onPositionChange(nextOffset)
            val nextStart = ReaderWindow.startFor(nextOffset, documentLength)
            val previousWindow = scrollY == 0 && windowStart > 0
            val nextWindow = scroll.maxValue > 0 && scrollY >= scroll.maxValue &&
                windowStart + projection.sourceOffset(projection.text.length) < documentLength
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

    if (showTools) {
        val direction = LocalLayoutDirection.current
        val displayLabel = when (prefs.display) {
            DisplayMode.SYSTEM -> "系统"
            DisplayMode.DARK -> "深色"
            DisplayMode.LIGHT -> "浅色"
        }
        val nextDisplay = when (prefs.display) {
            DisplayMode.SYSTEM -> DisplayMode.DARK
            DisplayMode.DARK -> DisplayMode.LIGHT
            DisplayMode.LIGHT -> DisplayMode.SYSTEM
        }
        CrownScalingList(
            crown = crown,
            hapticsEnabled = prefs.haptics,
            vibration = vibration,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = pad.calculateLeftPadding(direction),
                end = pad.calculateRightPadding(direction),
                top = pad.calculateTopPadding() + 6.dp,
                bottom = pad.calculateBottomPadding() + 8.dp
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
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        currentChapter.title.ifBlank { open.book.title },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = WearMaterialTheme.typography.bodySmall
                    )
                    Text(
                        "$percent% · ${open.book.bookmarks.size} 个书签",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
            item(key = "tools-resume") {
                WearButton({ setShowTools(false) }, Modifier.fillMaxWidth()) { Text("继续阅读") }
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
                    ) { Text(displayLabel) }
                }
            }
            item(key = "tools-fontsize") {
                Row(
                    Modifier.fillMaxWidth(),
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
                        modifier = Modifier.padding(horizontal = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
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
                        onClick = { jumpTo(0) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) { Text("回到开头", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    WearOutlinedButton(
                        onClick = { jumpTo((documentLength - 1).coerceAtLeast(0)) },
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) { Text("跳到末尾", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
        }
        return
    }

    val layoutDirection = LocalLayoutDirection.current
    val configuration = LocalConfiguration.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val bodyHorizontal = RoundLayout.readingHorizontalDp(
            widthDp = maxWidth.value,
            heightDp = maxHeight.value,
            round = configuration.isScreenRound
        ).dp

        Column(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(
                        start = pad.calculateLeftPadding(layoutDirection),
                        end = pad.calculateRightPadding(layoutDirection),
                        top = pad.calculateTopPadding()
                    ),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        currentChapter.title.ifBlank { open.book.title },
                        Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall
                    )
                    Text(
                        "$percent%",
                        modifier = Modifier.padding(start = 6.dp),
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
                WearLinearProgressIndicator(
                    progress = { (percent / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = bodyHorizontal, vertical = 2.dp)
                        .pointerInput(prefs.tapMode) {
                            detectTapGestures { point ->
                                val direction = ReaderTapInput.direction(
                                    prefs.tapMode,
                                    point.x,
                                    point.y,
                                    size.width.toFloat(),
                                    size.height.toFloat()
                                )
                                if (direction != 0) scope.launch {
                                    val delta = direction * scroll.viewportSize
                                    scroll.scrollTo(
                                        CrownInput.scrollTarget(scroll.value, scroll.maxValue, delta)
                                    )
                                }
                            }
                        }
                        .semantics { role = Role.Button }
                        .verticalScroll(scroll)
                ) {
                    Text(
                        projection.text,
                        Modifier.fillMaxWidth(),
                        onTextLayout = { textLayout = it },
                        fontSize = prefs.textSize.sp,
                        lineHeight = (prefs.textSize * prefs.lineSpacing).sp,
                        fontFamily = family,
                        fontWeight = FontWeight.Normal,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                ScrollIndicator(
                    state = scroll,
                    modifier = Modifier.align(Alignment.CenterEnd)
                )
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(
                        start = pad.calculateLeftPadding(layoutDirection),
                        end = pad.calculateRightPadding(layoutDirection),
                        top = 4.dp,
                        bottom = pad.calculateBottomPadding() + 4.dp
                    ),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                WearFilledTonalButton(
                    onClick = { model.addBookmark(open.book.id, offset); model.showMessage("已添加书签") },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    shape = CircleShape,
                    colors = WearButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Text("书签", maxLines = 1, style = WearMaterialTheme.typography.labelLarge)
                }
                WearFilledTonalButton(
                    onClick = { setShowTools(true) },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    shape = CircleShape,
                    colors = WearButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Text("工具", maxLines = 1, style = WearMaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
