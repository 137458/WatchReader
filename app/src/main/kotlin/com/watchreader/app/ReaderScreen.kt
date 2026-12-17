package com.watchreader.app

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import com.watchreader.core.FontMode
import com.watchreader.core.Preferences
import com.watchreader.device.CrownInput
import com.watchreader.device.CrownEventCollector
import com.watchreader.device.GearVibration
import com.watchreader.reading.ReaderTextProjection
import com.watchreader.reading.ReaderWindow
import com.watchreader.ui.CrownScalingList
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.wear.compose.material3.Button as WearButton
import androidx.wear.compose.material3.CompactButton as WearCompactButton
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme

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
        onDispose { model.savePosition(open.book.id, offset) }
    }
    val family = when (prefs.font) { FontMode.SERIF -> FontFamily.Serif; FontMode.MONO -> FontFamily.Monospace; FontMode.SANS -> FontFamily.SansSerif }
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
                kotlinx.coroutines.delay(250)
                model.savePosition(open.book.id, nextOffset)
            }
        }
    }
    if (showTools) {
        val direction = LocalLayoutDirection.current
        CrownScalingList(
            crown = crown,
            hapticsEnabled = prefs.haptics,
            vibration = vibration,
            modifier = Modifier.fillMaxSize().padding(
                start = pad.calculateLeftPadding(direction),
                end = pad.calculateRightPadding(direction)
            ),
            contentPadding = PaddingValues(top = pad.calculateTopPadding() + 8.dp, bottom = pad.calculateBottomPadding() + 8.dp)
        ) {
            item { Text("阅读工具", Modifier.fillMaxWidth(), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium) }
            item { Text(open.document.index.chapterAt(offset).title, Modifier.fillMaxWidth(), maxLines = 2, overflow = TextOverflow.Ellipsis, style = WearMaterialTheme.typography.bodySmall) }
            item { WearButton({ setShowTools(false) }, Modifier.fillMaxWidth()) { Text("继续阅读") } }
            item { WearButton(chapters, Modifier.fillMaxWidth()) { Text("目录") } }
            item { WearButton(bookmarks, Modifier.fillMaxWidth()) { Text("书签") } }
            item { WearButton(rsvp, Modifier.fillMaxWidth()) { Text("闪读") } }
            item { WearButton({ jumpTo(0) }, Modifier.fillMaxWidth()) { Text("回到开头") } }
            item { WearButton({ jumpTo((documentLength - 1).coerceAtLeast(0)) }, Modifier.fillMaxWidth()) { Text("跳到末尾") } }
        }
        return
    }
    val layoutDirection = LocalLayoutDirection.current
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().padding(
        start = pad.calculateLeftPadding(layoutDirection),
        end = pad.calculateRightPadding(layoutDirection),
        top = pad.calculateTopPadding(),
        bottom = pad.calculateBottomPadding() + 6.dp
    )) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(open.book.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
            val percent = if (documentLength == 0) 0 else
                (offset.toFloat() / documentLength * 100).roundToInt().coerceIn(0, 100)
            Text("$percent%", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
        }
        Box(
            Modifier.weight(1f).fillMaxWidth().pointerInput(prefs.tapMode) {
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
            }.semantics { role = Role.Button }.verticalScroll(scroll)
        ) {
            Text(projection.text, Modifier.fillMaxWidth(), onTextLayout = { textLayout = it }, fontSize = prefs.textSize.sp, lineHeight = (prefs.textSize * prefs.lineSpacing).sp, fontFamily = family, fontWeight = FontWeight.Normal)
        }
    }
        Row(
            Modifier.align(Alignment.BottomCenter)
                .padding(bottom = pad.calculateBottomPadding() + 8.dp)
                .width(104.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            WearCompactButton({ model.addBookmark(open.book.id, offset); model.showMessage("已添加书签") }, Modifier.weight(1f)) { Text("书签") }
            WearCompactButton({ setShowTools(true) }, Modifier.weight(1f)) { Text("工具") }
        }
    }
}
