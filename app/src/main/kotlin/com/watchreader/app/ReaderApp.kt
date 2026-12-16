package com.watchreader.app

import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material3.TextButton
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.heightIn
import com.watchreader.core.Book
import com.watchreader.core.DisplayMode
import com.watchreader.core.FontMode
import com.watchreader.core.Preferences
import com.watchreader.core.SearchHit
import com.watchreader.core.TapMode
import com.watchreader.device.CrownInput
import com.watchreader.device.GearVibration
import com.watchreader.reading.ReaderTextProjection
import com.watchreader.ui.WatchTheme
import com.watchreader.ui.WatchScaffold
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

private enum class Page { SHELF, READER, SEARCH, SETTINGS, CHAPTERS, BOOKMARKS, RSVP, TRANSFER }

@Composable
fun ReaderApp(model: ReaderViewModel, crown: MutableSharedFlow<Float>, vibration: GearVibration, onImport: () -> Unit, onTransfer: () -> Unit, onBackup: () -> Unit, onRestore: () -> Unit) {
    val state by model.state.collectAsState()
    val progress by model.progress.collectAsState()
    val message by model.message.collectAsState()
    val stateLoaded by model.stateLoaded.collectAsState()
    val opened by model.opened.collectAsState()
    val search by model.search.collectAsState()
    val restore by model.restore.collectAsState()
    var page by rememberSaveable { mutableStateOf(Page.SHELF) }
    var query by rememberSaveable { mutableStateOf("") }
    var selectedBookId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<Book?>(null) }
    val contentPage = page in setOf(Page.READER, Page.CHAPTERS, Page.BOOKMARKS, Page.RSVP)
    val requestOpenBook: (Book) -> Unit = { book ->
        selectedBookId = book.id
        page = Page.READER
    }
    BackHandler(page != Page.SHELF) {
        if (page == Page.READER) { page = Page.SHELF; selectedBookId = null; model.closeBook() } else if (opened != null && page in setOf(Page.CHAPTERS, Page.BOOKMARKS, Page.RSVP)) page = Page.READER else page = Page.SHELF
    }
    LaunchedEffect(page, selectedBookId, contentPage, stateLoaded, state.books, opened?.book?.id) {
        if (!contentPage || !stateLoaded) return@LaunchedEffect
        val resolvedId = ReaderResume.resolveBookId(selectedBookId, state.books)
        val book = state.books.firstOrNull { it.id == resolvedId }
        if (book == null) {
            page = Page.SHELF
            selectedBookId = null
            model.closeBook()
        } else if (opened?.book?.id != book.id) {
            model.open(book)
        }
    }
    WatchTheme(dark = state.preferences.display == DisplayMode.DARK || (state.preferences.display == DisplayMode.SYSTEM && androidx.compose.foundation.isSystemInDarkTheme())) {
        val view = LocalView.current
        DisposableEffect(page, state.preferences.keepScreenOn) {
            val window = (view.context as? android.app.Activity)?.window
            val keep = state.preferences.keepScreenOn && page == Page.READER
            if (keep) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        }
        WatchScaffold { pad ->
            when (page) {
                Page.SHELF -> Shelf(state.books, state.days, progress, pad, onImport, { page = Page.SEARCH }, { page = Page.SETTINGS }, { page = Page.TRANSFER }, requestOpenBook, { pendingDelete = it })
                Page.READER -> opened?.let { current -> Reader(current.copy(book = state.books.firstOrNull { it.id == current.book.id } ?: current.book), state.preferences, crown, vibration, model, pad, { page = Page.CHAPTERS }, { page = Page.BOOKMARKS }, { page = Page.RSVP }) } ?: Empty("正在打开…")
                Page.SEARCH -> Search(query, { query = it; model.search(it) }, search, state.books, requestOpenBook, pad)
                Page.SETTINGS -> Settings(state.preferences, model, pad, onBackup, onRestore)
                Page.CHAPTERS -> opened?.let { current -> ChapterScreen(current.copy(book = state.books.firstOrNull { b -> b.id == current.book.id } ?: current.book), { page = Page.READER }, { offset -> model.savePosition(current.book.id, offset); page = Page.READER }, pad) }
                Page.BOOKMARKS -> opened?.let { current -> BookmarkScreen(current.copy(book = state.books.firstOrNull { b -> b.id == current.book.id } ?: current.book), { page = Page.READER }, { offset -> model.savePosition(current.book.id, offset); page = Page.READER }, pad) }
                Page.RSVP -> opened?.let { RsvpScreen(it.copy(book = state.books.firstOrNull { b -> b.id == it.book.id } ?: it.book), state.preferences, crown, vibration, { page = Page.READER }, pad) }
                Page.TRANSFER -> TransferScreen(model, pad)
            }
        }
        if (progress.active) AlertDialog(onDismissRequest = {}, title = { Text("正在导入") }, text = { Column { Text(progress.label, maxLines = 2, overflow = TextOverflow.Ellipsis); if (progress.total > 0) LinearProgressIndicator({ progress.done.toFloat() / progress.total }) else CircularProgressIndicator(Modifier.size(24.dp)) } }, confirmButton = {})
        message?.let { text -> AlertDialog(onDismissRequest = model::clearMessage, title = { Text("提示") }, text = { Text(text) }, confirmButton = { OutlinedButton(model::clearMessage, Modifier.height(48.dp)) { Text("知道了") } }) }
        pendingDelete?.let { book ->
            AlertDialog(
                onDismissRequest = { pendingDelete = null },
                title = { Text("删除书籍") },
                text = { Text("将删除《${book.title}》以及进度和书签。") },
                confirmButton = { FilledTonalButton({ pendingDelete = null; model.delete(book) }, Modifier.height(48.dp)) { Text("删除") } },
                dismissButton = { OutlinedButton({ pendingDelete = null }, Modifier.height(48.dp)) { Text("取消") } }
            )
        }
        restore?.let { preview ->
            AlertDialog(
                onDismissRequest = model::cancelRestore,
                title = { Text("恢复备份") },
                text = { Text("包含 ${preview.state.books.size} 本书，${preview.duplicateIds.size} 本将合并现有记录。") },
                confirmButton = { FilledTonalButton({ model.confirmRestore(true) }, Modifier.height(48.dp)) { Text("恢复并使用备份设置") } },
                dismissButton = { OutlinedButton({ model.confirmRestore(false) }, Modifier.height(48.dp)) { Text("只恢复书籍") } }
            )
        }
    }
}

@Composable private fun Shelf(books: List<Book>, days: List<com.watchreader.core.DailyReading>, importing: com.watchreader.core.ImportProgress, pad: PaddingValues, import: () -> Unit, search: () -> Unit, settings: () -> Unit, transfer: () -> Unit, open: (Book) -> Unit, delete: (Book) -> Unit) {
    Column(Modifier.padding(pad).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("WatchReader", style = MaterialTheme.typography.titleLarge); Text("今日 ${days.firstOrNull()?.seconds?.div(60) ?: 0} 分", style = MaterialTheme.typography.labelSmall) }; TextButton(transfer, Modifier.heightIn(min = 48.dp)) { Text("传书") }; IconButton(settings) { Icon(Icons.Default.Settings, "设置") } }
        if (books.isEmpty()) Empty("还没有书", "导入 TXT、EPUB、FB2 或 MOBI") else Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) { books.sortedByDescending { it.openedAt }.forEach { book -> BookCard(book, open, delete) } }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { FilledTonalButton(import, Modifier.weight(1f).height(48.dp)) { Icon(Icons.Default.Add, null); Spacer(Modifier.width(4.dp)); Text("导入") }; OutlinedButton(search, Modifier.weight(1f).height(48.dp)) { Icon(Icons.Default.Search, null); Spacer(Modifier.width(4.dp)); Text("搜索") } }
    }
}

@Composable
private fun BookCard(book: Book, open: (Book) -> Unit, delete: (Book) -> Unit) {
    Card(
        onClick = { open(book) },
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("书", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.width(6.dp))
                Text(
                    book.title,
                    Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall
                )
                IconButton({ delete(book) }, Modifier.size(48.dp)) {
                    Icon(Icons.Default.Delete, "删除")
                }
            }
            LinearProgressIndicator({ book.fraction }, Modifier.fillMaxWidth())
            Text(
                "${book.format} · ${book.percent}% · ${book.chapters} 章",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable private fun Reader(open: OpenBook, prefs: Preferences, crown: MutableSharedFlow<Float>, vibration: GearVibration, model: ReaderViewModel, pad: PaddingValues, chapters: () -> Unit, bookmarks: () -> Unit, rsvp: () -> Unit) {
    val scroll = rememberScrollState()
    val documentLength = open.document.index.length
    val initialOffset = open.book.progress.coerceIn(0, documentLength)
    var windowStart by rememberSaveable(open.book.id) { mutableIntStateOf(initialOffset) }
    var offset by rememberSaveable(open.book.id) { mutableIntStateOf(initialOffset) }
    var showBar by rememberSaveable { mutableStateOf(false) }
    var scrollToEnd by remember(open.book.id) { mutableStateOf(false) }
    var textLayout by remember(open.book.id) { mutableStateOf<TextLayoutResult?>(null) }
    val scope = rememberCoroutineScope()
    val projection = remember(windowStart, prefs.cleanTypography, open.document) {
        ReaderTextProjection.create(open.document.read(windowStart, 12000), prefs.cleanTypography)
    }
    val family = when (prefs.font) { FontMode.SERIF -> FontFamily.Serif; FontMode.MONO -> FontFamily.Monospace; FontMode.SANS -> FontFamily.SansSerif }
    LaunchedEffect(open.book.id, prefs.haptics) {
        crown.collectLatest { pixels ->
            val before = scroll.value
            scroll.scrollTo(CrownInput.scrollTarget(before, scroll.maxValue, pixels.toInt()))
            val actual = scroll.value - before
            if (actual != 0 && prefs.haptics) vibration.onConsumed(actual)
        }
    }
    LaunchedEffect(open.book.id, windowStart, projection) {
        snapshotFlow { scroll.value to textLayout }.collectLatest { (scrollY, layout) ->
            layout ?: return@collectLatest
            val line = layout.getLineForVerticalPosition(scrollY.toFloat())
            val renderedOffset = layout.getLineStart(line)
            val nextOffset = (windowStart + projection.sourceOffset(renderedOffset))
                .coerceIn(0, documentLength)
            offset = nextOffset
            if (scroll.maxValue > 0 && scrollY >= scroll.maxValue &&
                nextOffset > windowStart && nextOffset < documentLength
            ) {
                model.savePosition(open.book.id, nextOffset)
                windowStart = nextOffset
                scroll.scrollTo(0)
            } else {
                kotlinx.coroutines.delay(250)
                model.savePosition(open.book.id, nextOffset)
            }
        }
    }
    LaunchedEffect(windowStart, scrollToEnd) {
        if (scrollToEnd) {
            androidx.compose.runtime.withFrameNanos { }
            scroll.scrollTo(scroll.maxValue)
            scrollToEnd = false
        }
    }
    Column(Modifier.padding(pad).fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(open.book.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge)
            val percent = if (documentLength == 0) 0 else
                (offset.toFloat() / documentLength * 100).roundToInt().coerceIn(0, 100)
            Text("$percent%", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
        }
        Text(open.document.index.chapterAt(offset).title, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
        Box(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).pointerInput(prefs.tapMode) {
                detectTapGestures { point ->
                    when (prefs.tapMode) {
                        TapMode.LEFT_RIGHT -> scope.launch { if (point.x < 233) scroll.scrollTo((scroll.value - scroll.viewportSize).coerceAtLeast(0)) else scroll.scrollTo((scroll.value + scroll.viewportSize).coerceAtMost(scroll.maxValue)) }
                        TapMode.VERTICAL -> scope.launch { if (point.y < 233) scroll.scrollTo((scroll.value - scroll.viewportSize).coerceAtLeast(0)) else scroll.scrollTo((scroll.value + scroll.viewportSize).coerceAtMost(scroll.maxValue)) }
                        TapMode.OFF -> Unit
                    }
                }
            }
        ) {
            Text(projection.text, Modifier.fillMaxWidth(), onTextLayout = { textLayout = it }, fontSize = prefs.textSize.sp, lineHeight = (prefs.textSize * prefs.lineSpacing).sp, fontFamily = family, fontWeight = FontWeight.Normal)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton({ model.addBookmark(open.book.id, offset); showBar = true }, Modifier.weight(1f).height(48.dp)) { Text("书签") }
            FilledTonalButton({ showBar = !showBar }, Modifier.weight(1f).height(48.dp)) { Text(if (showBar) "收起" else "工具") }
        }
        if (showBar) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton({ windowStart = 0; offset = 0; model.savePosition(open.book.id, 0); scope.launch { scroll.scrollTo(0) } }, Modifier.weight(1f).height(48.dp)) { Text("开头") }
            OutlinedButton({
                val end = (documentLength - 1).coerceAtLeast(0)
                windowStart = (end - 12000).coerceAtLeast(0)
                offset = end
                scrollToEnd = true
                model.savePosition(open.book.id, end)
            }, Modifier.weight(1f).height(48.dp)) { Text("末尾") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(chapters, Modifier.weight(1f).height(48.dp)) { Text("目录") }
            OutlinedButton(bookmarks, Modifier.weight(1f).height(48.dp)) { Text("书签") }
            OutlinedButton(rsvp, Modifier.weight(1f).height(48.dp)) { Text("闪读") }
        }
    }
}
@Composable private fun Search(query: String, setQuery: (String) -> Unit, hits: List<SearchHit>, books: List<Book>, open: (Book) -> Unit, pad: PaddingValues) { Column(Modifier.padding(pad).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) { OutlinedTextField(query, setQuery, Modifier.fillMaxWidth(), singleLine = true, label = { Text("搜索全书") }); Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) { hits.forEach { hit -> val book = books.firstOrNull { it.id == hit.bookId } ?: return@forEach; Card(onClick = { open(book) }, Modifier.fillMaxWidth()) { Column(Modifier.padding(10.dp)) { Text(book.title, style = MaterialTheme.typography.titleSmall); Text(hit.context, maxLines = 2, overflow = TextOverflow.Ellipsis) } } } } } }
@Composable
private fun Settings(
    prefs: Preferences,
    model: ReaderViewModel,
    pad: PaddingValues,
    backup: () -> Unit,
    restore: () -> Unit
) {
    Column(
        Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("设置", style = MaterialTheme.typography.headlineSmall)
        Setting("保持亮屏", prefs.keepScreenOn) {
            model.updatePreferences { it.copy(keepScreenOn = !it.keepScreenOn) }
        }
        Setting("表冠振感", prefs.haptics) {
            model.updatePreferences { it.copy(haptics = !it.haptics) }
        }
        Setting("净化排版", prefs.cleanTypography) {
            model.updatePreferences { it.copy(cleanTypography = !it.cleanTypography) }
        }
        Text("字号 ${prefs.textSize}sp", style = MaterialTheme.typography.titleSmall)
        Slider(
            value = prefs.textSize.toFloat(),
            onValueChange = { value ->
                model.updatePreferences { current -> current.copy(textSize = value.roundToInt()) }
            },
            valueRange = 12f..26f,
            steps = 13
        )
        SettingChoice(
            label = "显示主题",
            selected = prefs.display,
            choices = listOf(
                DisplayMode.SYSTEM to "系统",
                DisplayMode.LIGHT to "浅色",
                DisplayMode.DARK to "深色"
            ),
            onSelected = { mode -> model.updatePreferences { it.copy(display = mode) } }
        )
        SettingChoice(
            label = "字体",
            selected = prefs.font,
            choices = listOf(
                FontMode.SANS to "默认",
                FontMode.SERIF to "衬线",
                FontMode.MONO to "等宽"
            ),
            onSelected = { mode -> model.updatePreferences { it.copy(font = mode) } }
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(backup, Modifier.weight(1f).height(48.dp)) { Text("导出备份") }
            OutlinedButton(restore, Modifier.weight(1f).height(48.dp)) { Text("恢复备份") }
        }
    }
}

@Composable
private fun <T> SettingChoice(
    label: String,
    selected: T,
    choices: List<Pair<T, String>>,
    onSelected: (T) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            choices.forEachIndexed { index, (value, text) ->
                SegmentedButton(
                    selected = value == selected,
                    onClick = { onSelected(value) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = choices.size),
                    modifier = Modifier.heightIn(min = 48.dp),
                    label = { Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                )
            }
        }
    }
}
@Composable private fun Setting(label: String, checked: Boolean, onClick: () -> Unit) { Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) { Text(label, Modifier.weight(1f)); Switch(checked, { onClick() }) } }
@Composable private fun Empty(title: String, subtitle: String = "") {
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("阅读", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (subtitle.isNotBlank()) Text(subtitle, textAlign = TextAlign.Center)
    }
}
