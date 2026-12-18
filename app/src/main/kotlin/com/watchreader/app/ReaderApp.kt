package com.watchreader.app

import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.Button as WearButton
import androidx.wear.compose.material3.ButtonDefaults as WearButtonDefaults
import androidx.wear.compose.material3.FilledTonalButton as WearFilledTonalButton
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme
import androidx.wear.compose.material3.Text
import com.watchreader.core.Book
import com.watchreader.core.ShelfFilter
import com.watchreader.device.GearVibration
import com.watchreader.device.LinearmotorHapticOutput
import com.watchreader.ui.WatchMotion
import com.watchreader.ui.WatchOverlay
import com.watchreader.ui.WatchScaffold
import com.watchreader.ui.WatchTheme
import com.watchreader.ui.swipeBack
import kotlinx.coroutines.flow.MutableSharedFlow

@Composable
fun ReaderApp(
    model: ReaderViewModel,
    crown: MutableSharedFlow<Float>,
    focusCrown: MutableSharedFlow<Float>,
    gearThreshold: Int,
    onImport: () -> Unit,
    onBackup: () -> Unit,
    onRestore: () -> Unit
) {
    val state by model.state.collectAsState()
    val progress by model.progress.collectAsState()
    val message by model.message.collectAsState()
    val stateLoaded by model.stateLoaded.collectAsState()
    val opened by model.opened.collectAsState()
    val search by model.search.collectAsState()
    val searching by model.searching.collectAsState()
    val searchProgress by model.searchProgress.collectAsState()
    val searchBookId by model.searchBookId.collectAsState()
    val restore by model.restore.collectAsState()
    var page by rememberSaveable { mutableStateOf(ReaderPage.SHELF) }
    var query by rememberSaveable { mutableStateOf("") }
    var selectedBookId by rememberSaveable { mutableStateOf<String?>(null) }
    var requestedOffset by rememberSaveable { mutableIntStateOf(-1) }
    var readerTools by rememberSaveable { mutableStateOf(false) }
    var shelfFilter by rememberSaveable { mutableStateOf(ShelfFilter.ALL) }
    var pendingDelete by remember { mutableStateOf<Book?>(null) }
    val shelfListState = rememberScalingLazyListState(initialCenterItemIndex = 1)
    val overlayVisible = progress.active || message != null || pendingDelete != null || restore != null
    val suspendedCrown = remember { MutableSharedFlow<Float>() }
    val pageCrown = if (overlayVisible) suspendedCrown else crown
    val pageFocusCrown = if (overlayVisible) suspendedCrown else focusCrown
    val contentPage = page in setOf(ReaderPage.READER, ReaderPage.CHAPTERS, ReaderPage.BOOKMARKS, ReaderPage.RSVP)
    val transferOps = remember(model) { model.createTransferLibraryOps() }
    val requestOpenBook: (Book, Int?) -> Unit = { book, offset ->
        selectedBookId = book.id
        requestedOffset = offset ?: -1
        readerTools = false
        page = ReaderPage.READER
    }
    val backTarget = ReaderNavigation.backTarget(page)
    val swipeOriginPage = page
    val handleBack = {
        if (page == ReaderPage.READER && readerTools) {
            readerTools = false
        } else if (backTarget != null) {
            if (page == ReaderPage.READER && backTarget == ReaderPage.SHELF) {
                selectedBookId = null
                model.closeBook()
            }
            page = backTarget
        }
    }
    BackHandler(backTarget != null && !overlayVisible, onBack = handleBack)

    // 切出搜索页时立即取消后台扫描，避免空转耗电
    LaunchedEffect(page) {
        if (page != ReaderPage.SEARCH) {
            model.cancelSearch()
        }
    }

    LaunchedEffect(page, selectedBookId, contentPage, stateLoaded, state.books, opened?.book?.id) {
        if (!contentPage || !stateLoaded) return@LaunchedEffect
        val resolvedId = ReaderResume.resolveBookId(selectedBookId, state.books)
        val book = state.books.firstOrNull { it.id == resolvedId }
        if (book == null) {
            readerTools = false
            page = ReaderPage.SHELF
            selectedBookId = null
            model.closeBook()
        } else if (opened?.book?.id != book.id) {
            model.open(book)
        }
    }

    WatchTheme(displayMode = state.preferences.display) {
        val appContext = LocalContext.current.applicationContext
        val hapticOutput = remember(appContext) { LinearmotorHapticOutput(appContext) }
        DisposableEffect(hapticOutput) {
            onDispose { hapticOutput.close() }
        }
        val vibration = remember(gearThreshold, hapticOutput) {
            GearVibration(
                threshold = gearThreshold,
                playScrollTicks = { count ->
                    repeat(count) {
                        hapticOutput.playTick()
                    }
                },
                playFocusTick = hapticOutput::playTick
            )
        }
        val view = LocalView.current
        DisposableEffect(page, state.preferences.keepScreenOn) {
            val window = (view.context as? android.app.Activity)?.window
            val keep = state.preferences.keepScreenOn && (page == ReaderPage.READER || page == ReaderPage.RSVP)
            if (keep) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        }
        Box(
            Modifier.fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .swipeBack(
                    enabled = backTarget != null && !overlayVisible,
                    navigationKey = page to readerTools,
                    onBack = { if (page == swipeOriginPage) handleBack() }
                )
        ) {
            WatchScaffold { pad ->
                AnimatedContent(
                    targetState = page,
                    transitionSpec = {
                        val forward = pageDepth(targetState) >= pageDepth(initialState)
                        if (forward) {
                            (fadeIn(tween(WatchMotion.DUR_FADE_IN)) +
                                slideInHorizontally(tween(WatchMotion.DUR_PAGE_ENTER)) { it / 4 } +
                                scaleIn(tween(WatchMotion.DUR_PAGE_ENTER), initialScale = 0.94f)) togetherWith
                                (fadeOut(tween(WatchMotion.DUR_FADE_OUT)) +
                                    scaleOut(tween(WatchMotion.DUR_FADE_OUT), targetScale = 0.95f))
                        } else {
                            (fadeIn(tween(WatchMotion.DUR_FADE_IN)) +
                                scaleIn(tween(WatchMotion.DUR_PAGE_ENTER), initialScale = 0.94f)) togetherWith
                                (fadeOut(tween(WatchMotion.DUR_FADE_OUT)) +
                                    slideOutHorizontally(tween(WatchMotion.DUR_FADE_OUT)) { it / 3 })
                        }
                    },
                    label = "page-transition"
                ) { activePage ->
                    when (activePage) {
                        ReaderPage.SHELF -> Shelf(
                            books = state.books,
                            days = state.days,
                            importing = progress,
                            hapticsEnabled = state.preferences.haptics,
                            crown = pageCrown,
                            focusCrown = pageFocusCrown,
                            vibration = vibration,
                            pad = pad,
                            import = onImport,
                            search = {
                                model.setSearchScope(null)
                                page = ReaderPage.SEARCH
                            },
                            settings = { page = ReaderPage.SETTINGS },
                            transfer = { page = ReaderPage.TRANSFER },
                            backup = onBackup,
                            restore = onRestore,
                            open = { book -> requestOpenBook(book, null) },
                            delete = { pendingDelete = it },
                            sortMode = state.preferences.sort,
                            state = shelfListState,
                            filter = shelfFilter,
                            onFilterChange = { shelfFilter = it },
                            onTogglePin = { model.togglePin(it.id) },
                            onToggleFinished = { model.toggleFinished(it.id) }
                        )
                        ReaderPage.READER -> opened?.takeIf { it.book.id == selectedBookId }?.let { current ->
                            Reader(
                                open = current.copy(book = state.books.firstOrNull { it.id == current.book.id } ?: current.book),
                                prefs = state.preferences,
                                crown = pageCrown,
                                vibration = vibration,
                                model = model,
                                pad = pad,
                                requestedOffset = requestedOffset.takeIf { it >= 0 },
                                onPositionChange = { requestedOffset = it },
                                showTools = readerTools,
                                setShowTools = { readerTools = it },
                                chapters = { readerTools = false; page = ReaderPage.CHAPTERS },
                                bookmarks = { readerTools = false; page = ReaderPage.BOOKMARKS },
                                rsvp = { readerTools = false; page = ReaderPage.RSVP },
                                onSearchInBook = {
                                    readerTools = false
                                    query = ""
                                    model.setSearchScope(current.book.id)
                                    page = ReaderPage.SEARCH
                                }
                            )
                        } ?: Empty("正在打开…")
                        ReaderPage.SEARCH -> Search(
                            query = query,
                            setQuery = {
                                query = it
                                model.search(it, searchBookId)
                            },
                            hits = search,
                            books = state.books,
                            hapticsEnabled = state.preferences.haptics,
                            crown = pageCrown,
                            vibration = vibration,
                            open = requestOpenBook,
                            pad = pad,
                            searching = searching,
                            searchProgress = searchProgress,
                            scopedBook = state.books.firstOrNull { it.id == searchBookId },
                            onClearScope = {
                                model.search(query, null)
                            }
                        )
                        ReaderPage.SETTINGS -> Settings(state.preferences, model, state.preferences.haptics, pageCrown, vibration, pad, onBackup, onRestore, days = state.days)
                        ReaderPage.CHAPTERS -> opened?.let { current ->
                            ChapterScreen(
                                open = current.copy(book = state.books.firstOrNull { b -> b.id == current.book.id } ?: current.book),
                                currentOffset = requestedOffset.takeIf { it >= 0 } ?: current.book.progress,
                                select = { offset -> requestedOffset = offset; page = ReaderPage.READER },
                                crown = pageCrown,
                                hapticsEnabled = state.preferences.haptics,
                                vibration = vibration,
                                pad = pad
                            )
                        }
                        ReaderPage.BOOKMARKS -> opened?.let { current ->
                            BookmarkScreen(
                                open = current.copy(book = state.books.firstOrNull { b -> b.id == current.book.id } ?: current.book),
                                select = { offset -> requestedOffset = offset; page = ReaderPage.READER },
                                crown = pageCrown,
                                hapticsEnabled = state.preferences.haptics,
                                vibration = vibration,
                                pad = pad,
                                onDelete = { bookmarkId -> model.removeBookmark(current.book.id, bookmarkId) }
                            )
                        }
                        ReaderPage.RSVP -> opened?.let {
                            RsvpScreen(
                                open = it.copy(book = (state.books.firstOrNull { b -> b.id == it.book.id } ?: it.book).let { book -> book.copy(progress = requestedOffset.takeIf { offset -> offset >= 0 } ?: book.progress) }),
                                prefs = state.preferences,
                                crown = pageCrown,
                                vibration = vibration,
                                pad = pad,
                                onBack = handleBack,
                                active = !overlayVisible,
                                onRateChange = { nextRate -> model.updatePreferences { pref -> pref.copy(readingSpeed = nextRate) } },
                                onPositionChange = { pos -> requestedOffset = pos; model.savePosition(it.book.id, pos) },
                                onRecordReading = { seconds -> model.recordReading(seconds) }
                            )
                        }
                        ReaderPage.TRANSFER -> TransferScreen(
                            model = model,
                            crown = pageCrown,
                            focusCrown = pageFocusCrown,
                            hapticsEnabled = state.preferences.haptics,
                            vibration = vibration,
                            pad = pad,
                            onBack = handleBack,
                            libraryOps = transferOps,
                            onStagedImport = { name, file -> model.importStagedFileBlocking(name, file) }
                        )
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = overlayVisible,
            enter = fadeIn(tween(WatchMotion.DUR_FADE_IN)) + scaleIn(tween(WatchMotion.DUR_CONTENT_CHANGE), initialScale = 0.95f),
            exit = fadeOut(tween(WatchMotion.DUR_FADE_OUT)) + scaleOut(tween(WatchMotion.DUR_CONTENT_EXIT), targetScale = 0.95f)
        ) {
            when {
                progress.active -> WatchOverlay("正在导入", crown, state.preferences.haptics, vibration) {
                    item {
                        OverlayCard(progress.label)
                    }
                    item {
                        if (progress.total > 0) LinearProgressIndicator({ progress.done.toFloat() / progress.total }, Modifier.fillMaxWidth())
                        else Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(26.dp)) }
                    }
                }
                message != null -> WatchOverlay("提示", crown, state.preferences.haptics, vibration, model::clearMessage) {
                    item { OverlayCard(message.orEmpty()) }
                    item { WearButton(model::clearMessage, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("知道了") } }
                }
                pendingDelete != null -> {
                    val book = pendingDelete!!
                    WatchOverlay(
                        title = "删除书籍",
                        crown = crown,
                        hapticsEnabled = state.preferences.haptics,
                        vibration = vibration,
                        onDismiss = { pendingDelete = null },
                        accentColor = MaterialTheme.colorScheme.error
                    ) {
                        item { OverlayCard("将删除《${book.title}》以及阅读进度和全部书签。") }
                        item {
                            WearButton(
                                onClick = { pendingDelete = null; model.delete(book) },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                colors = WearButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError
                                )
                            ) { Text("确认删除") }
                        }
                        item { WearFilledTonalButton({ pendingDelete = null }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("取消") } }
                    }
                }
                restore != null -> {
                    val preview = restore!!
                    WatchOverlay("恢复备份", crown, state.preferences.haptics, vibration, model::cancelRestore) {
                        item { OverlayCard("包含 ${preview.state.books.size} 本书，其中 ${preview.duplicateIds.size} 本将合并现有记录。") }
                        item { WearButton({ model.confirmRestore(true) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("恢复书籍和设置") } }
                        item { WearFilledTonalButton({ model.confirmRestore(false) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("只恢复书籍") } }
                        item { WearFilledTonalButton(model::cancelRestore, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("取消") } }
                    }
                }
            }
        }
    }
}

private fun pageDepth(page: ReaderPage): Int = when (page) {
    ReaderPage.SHELF -> 0
    ReaderPage.SEARCH, ReaderPage.SETTINGS, ReaderPage.TRANSFER, ReaderPage.READER -> 1
    ReaderPage.CHAPTERS, ReaderPage.BOOKMARKS, ReaderPage.RSVP -> 2
}

@Composable
private fun OverlayCard(text: String) {
    Text(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        style = WearMaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center
    )
}

@Composable private fun Empty(title: String, subtitle: String = "") {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
    ) {
        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp)
        Text(title, style = WearMaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
        if (subtitle.isNotBlank()) Text(subtitle, style = WearMaterialTheme.typography.bodySmall, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
