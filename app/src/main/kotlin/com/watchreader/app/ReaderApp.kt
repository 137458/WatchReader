package com.watchreader.app

import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.MaterialTheme as WearMaterialTheme
import androidx.wear.compose.material3.Text
import com.watchreader.core.Book
import com.watchreader.core.ShelfFilter
import com.watchreader.device.GearVibration
import com.watchreader.device.LinearmotorHapticOutput
import com.watchreader.ui.WatchActionButton
import com.watchreader.ui.WatchActionTone
import com.watchreader.ui.WatchMotion
import com.watchreader.ui.WatchOverlay
import com.watchreader.ui.WatchScaffold
import com.watchreader.ui.WatchSwipeToDismiss
import com.watchreader.ui.WatchTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow

private class ReadingOffsetRef(var value: Int = -1)

@Composable
fun ReaderApp(
    model: ReaderViewModel,
    crown: MutableSharedFlow<Float>,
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
    // 仅在外部显式跳转进书时修改 requestedOffset，滚动过程通过 liveOffsetRef 静音追踪，避免每帧触发顶层重组
    var requestedOffset by rememberSaveable { mutableIntStateOf(-1) }
    val liveOffsetRef = remember { ReadingOffsetRef(-1) }
    var readerTools by rememberSaveable { mutableStateOf(false) }
    var shelfFilter by rememberSaveable { mutableStateOf(ShelfFilter.ALL) }
    var pendingDelete by remember { mutableStateOf<Book?>(null) }
    val shelfListState = rememberScalingLazyListState(initialCenterItemIndex = 0)
    val overlayVisible = progress.active || message != null || pendingDelete != null || restore != null
    val suspendedCrown = remember { MutableSharedFlow<Float>() }
    val pageCrown = if (overlayVisible) suspendedCrown else crown
    val contentPage = page in setOf(ReaderPage.READER, ReaderPage.CHAPTERS, ReaderPage.BOOKMARKS, ReaderPage.RSVP)
    val transferOps = remember(model) { model.createTransferLibraryOps() }
    val requestOpenBook: (Book, Int?) -> Unit = { book, offset ->
        selectedBookId = book.id
        val nextOffset = offset ?: -1
        requestedOffset = nextOffset
        liveOffsetRef.value = nextOffset
        readerTools = false
        page = ReaderPage.READER
    }
    val backTarget = ReaderNavigation.backTarget(page)
    val handleBack = {
        if (page == ReaderPage.READER && readerTools) {
            readerTools = false
        } else if (backTarget != null) {
            if (page == ReaderPage.READER && backTarget == ReaderPage.SHELF) {
                selectedBookId = null
                liveOffsetRef.value = -1
                model.closeBook()
            }
            page = backTarget
        }
    }
    BackHandler(backTarget != null && !overlayVisible) {
        handleBack()
    }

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
            liveOffsetRef.value = -1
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
        DisposableEffect(state.preferences.brightness) {
            val window = (view.context as? android.app.Activity)?.window
            if (window != null) {
                val params = window.attributes
                params.screenBrightness = state.preferences.screenBrightnessOverride()
                window.attributes = params
            }
            onDispose {
                if (window != null) {
                    val params = window.attributes
                    params.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    window.attributes = params
                }
            }
        }
        val latestHaptics by rememberUpdatedState(state.preferences.haptics)
        LaunchedEffect(model, hapticOutput) {
            model.goalReachedEvents.collect {
                if (latestHaptics) {
                    hapticOutput.playTick()
                    delay(120L)
                    hapticOutput.playTick()
                }
                model.showMessage("今日阅读目标已达成")
            }
        }

        val showGlobalTimeText = page !in setOf(ReaderPage.READER, ReaderPage.RSVP, ReaderPage.SEARCH)

        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            WatchScaffold(showTimeText = showGlobalTimeText) { pad ->
                val canSwipeBack = (backTarget != null || (page == ReaderPage.READER && readerTools)) && !overlayVisible
                // 使用 Wear Compose 原生 SwipeToDismissBox：右滑前景缩放、圆角收拢，背景直接露出上一级真实页面
                key(page, readerTools) {
                    WatchSwipeToDismiss(
                        userSwipeEnabled = canSwipeBack,
                        backgroundKey = if (page == ReaderPage.READER && readerTools) "reader-body" else (backTarget ?: page),
                        contentKey = page to readerTools,
                        onDismissed = { handleBack() }
                    ) { isBackground ->
                        val renderPage = if (isBackground) {
                            if (page == ReaderPage.READER && readerTools) ReaderPage.READER else (backTarget ?: page)
                        } else {
                            page
                        }
                        val renderCrown = if (isBackground) suspendedCrown else pageCrown
                        RenderWatchPage(
                            activePage = renderPage,
                            isBackgroundPreview = isBackground,
                            state = state,
                            progress = progress,
                            opened = opened,
                            selectedBookId = selectedBookId,
                            requestedOffset = requestedOffset,
                            liveOffsetRef = liveOffsetRef,
                            readerTools = if (isBackground) false else readerTools,
                            setReaderTools = { readerTools = it },
                            shelfFilter = shelfFilter,
                            setShelfFilter = { shelfFilter = it },
                            shelfListState = shelfListState,
                            query = query,
                            setQuery = {
                                query = it
                                model.search(it, searchBookId)
                            },
                            search = search,
                            searching = searching,
                            searchProgress = searchProgress,
                            searchBookId = searchBookId,
                            crown = renderCrown,
                            vibration = vibration,
                            pad = pad,
                            model = model,
                            transferOps = transferOps,
                            overlayVisible = overlayVisible,
                            onImport = onImport,
                            onBackup = onBackup,
                            onRestore = onRestore,
                            onRequestOpenBook = requestOpenBook,
                            onNavigate = { next -> page = next },
                            onDeleteBook = { pendingDelete = it },
                            onBack = handleBack,
                            onSyncRequestedOffset = { pos ->
                                requestedOffset = pos
                                liveOffsetRef.value = pos
                            }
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
                progress.active -> WatchOverlay(
                    title = "正在导入",
                    crown = crown,
                    hapticsEnabled = state.preferences.haptics,
                    vibration = vibration,
                    icon = Icons.Default.Add
                ) {
                    item { OverlayCard(progress.label) }
                    item {
                        if (progress.total > 0) LinearProgressIndicator({ progress.done.toFloat() / progress.total }, Modifier.fillMaxWidth())
                        else Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(26.dp)) }
                    }
                }
                message != null -> WatchOverlay(
                    title = "提示",
                    crown = crown,
                    hapticsEnabled = state.preferences.haptics,
                    vibration = vibration,
                    onDismiss = model::clearMessage,
                    icon = Icons.Default.Info
                ) {
                    item { OverlayCard(message.orEmpty()) }
                    item {
                        WatchActionButton(
                            label = "知道了",
                            onClick = model::clearMessage,
                            modifier = Modifier.fillMaxWidth(),
                            tone = WatchActionTone.PRIMARY,
                            icon = Icons.Default.Check
                        )
                    }
                }
                pendingDelete != null -> {
                    val book = pendingDelete!!
                    WatchOverlay(
                        title = "删除书籍",
                        crown = crown,
                        hapticsEnabled = state.preferences.haptics,
                        vibration = vibration,
                        onDismiss = { pendingDelete = null },
                        accentColor = MaterialTheme.colorScheme.error,
                        icon = Icons.Default.Delete
                    ) {
                        item { OverlayCard("将删除《${book.title}》以及阅读进度和全部书签。") }
                        item {
                            WatchActionButton(
                                label = "确认删除",
                                onClick = { pendingDelete = null; model.delete(book) },
                                modifier = Modifier.fillMaxWidth(),
                                tone = WatchActionTone.DESTRUCTIVE,
                                icon = Icons.Default.Delete
                            )
                        }
                        item {
                            WatchActionButton(
                                label = "取消",
                                onClick = { pendingDelete = null },
                                modifier = Modifier.fillMaxWidth(),
                                tone = WatchActionTone.SURFACE
                            )
                        }
                    }
                }
                restore != null -> {
                    val preview = restore!!
                    WatchOverlay(
                        title = "恢复备份",
                        crown = crown,
                        hapticsEnabled = state.preferences.haptics,
                        vibration = vibration,
                        onDismiss = model::cancelRestore,
                        icon = Icons.Default.Refresh
                    ) {
                        item { OverlayCard("包含 ${preview.state.books.size} 本书，其中 ${preview.duplicateIds.size} 本将合并现有记录。") }
                        item {
                            WatchActionButton(
                                label = "恢复书籍和设置",
                                onClick = { model.confirmRestore(true) },
                                modifier = Modifier.fillMaxWidth(),
                                tone = WatchActionTone.PRIMARY
                            )
                        }
                        item {
                            WatchActionButton(
                                label = "只恢复书籍",
                                onClick = { model.confirmRestore(false) },
                                modifier = Modifier.fillMaxWidth(),
                                tone = WatchActionTone.SURFACE
                            )
                        }
                        item {
                            WatchActionButton(
                                label = "取消",
                                onClick = model::cancelRestore,
                                modifier = Modifier.fillMaxWidth(),
                                tone = WatchActionTone.OUTLINED
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RenderWatchPage(
    activePage: ReaderPage,
    isBackgroundPreview: Boolean,
    state: com.watchreader.core.LibraryState,
    progress: com.watchreader.core.ImportProgress,
    opened: OpenBook?,
    selectedBookId: String?,
    requestedOffset: Int,
    liveOffsetRef: ReadingOffsetRef,
    readerTools: Boolean,
    setReaderTools: (Boolean) -> Unit,
    shelfFilter: ShelfFilter,
    setShelfFilter: (ShelfFilter) -> Unit,
    shelfListState: ScalingLazyListState,
    query: String,
    setQuery: (String) -> Unit,
    search: List<com.watchreader.core.SearchHit>,
    searching: Boolean,
    searchProgress: com.watchreader.core.SearchProgress,
    searchBookId: String?,
    crown: MutableSharedFlow<Float>,
    vibration: GearVibration,
    pad: PaddingValues,
    model: ReaderViewModel,
    transferOps: com.watchreader.transfer.TransferLibraryOps,
    overlayVisible: Boolean,
    onImport: () -> Unit,
    onBackup: () -> Unit,
    onRestore: () -> Unit,
    onRequestOpenBook: (Book, Int?) -> Unit,
    onNavigate: (ReaderPage) -> Unit,
    onDeleteBook: (Book) -> Unit,
    onBack: () -> Unit,
    onSyncRequestedOffset: (Int) -> Unit
) {
    when (activePage) {
        ReaderPage.SHELF -> Shelf(
            books = state.books,
            days = state.days,
            importing = progress,
            hapticsEnabled = state.preferences.haptics,
            crown = crown,
            vibration = vibration,
            pad = pad,
            import = onImport,
            search = {
                model.setSearchScope(null)
                onNavigate(ReaderPage.SEARCH)
            },
            settings = { onNavigate(ReaderPage.SETTINGS) },
            transfer = { onNavigate(ReaderPage.TRANSFER) },
            backup = onBackup,
            restore = onRestore,
            open = { book -> onRequestOpenBook(book, null) },
            delete = onDeleteBook,
            sortMode = state.preferences.sort,
            state = shelfListState,
            filter = shelfFilter,
            dailyGoalMinutes = state.preferences.dailyGoalMinutes,
            onFilterChange = setShelfFilter,
            onTogglePin = { model.togglePin(it.id) },
            onToggleFinished = { model.toggleFinished(it.id) }
        )
        ReaderPage.READER -> opened?.takeIf { it.book.id == selectedBookId }?.let { current ->
            val effectiveOffset = liveOffsetRef.value.takeIf { it >= 0 } ?: requestedOffset.takeIf { it >= 0 }
            Reader(
                open = current.copy(book = state.books.firstOrNull { it.id == current.book.id } ?: current.book),
                prefs = state.preferences,
                crown = crown,
                vibration = vibration,
                model = model,
                pad = pad,
                requestedOffset = effectiveOffset,
                onPositionChange = { pos -> liveOffsetRef.value = pos },
                showTools = readerTools,
                setShowTools = setReaderTools,
                chapters = {
                    if (liveOffsetRef.value >= 0) onSyncRequestedOffset(liveOffsetRef.value)
                    setReaderTools(false)
                    onNavigate(ReaderPage.CHAPTERS)
                },
                bookmarks = {
                    if (liveOffsetRef.value >= 0) onSyncRequestedOffset(liveOffsetRef.value)
                    setReaderTools(false)
                    onNavigate(ReaderPage.BOOKMARKS)
                },
                rsvp = {
                    if (liveOffsetRef.value >= 0) onSyncRequestedOffset(liveOffsetRef.value)
                    setReaderTools(false)
                    onNavigate(ReaderPage.RSVP)
                },
                onSearchInBook = {
                    setReaderTools(false)
                    setQuery("")
                    model.setSearchScope(current.book.id)
                    onNavigate(ReaderPage.SEARCH)
                }
            )
        } ?: Empty("正在打开…")
        ReaderPage.SEARCH -> Search(
            query = query,
            setQuery = setQuery,
            hits = search,
            books = state.books,
            hapticsEnabled = state.preferences.haptics,
            crown = crown,
            vibration = vibration,
            open = onRequestOpenBook,
            pad = pad,
            searching = searching,
            searchProgress = searchProgress,
            scopedBook = state.books.firstOrNull { it.id == searchBookId },
            onClearScope = { model.search(query, null) }
        )
        ReaderPage.SETTINGS -> Settings(
            prefs = state.preferences,
            model = model,
            hapticsEnabled = state.preferences.haptics,
            crown = crown,
            vibration = vibration,
            pad = pad,
            backup = onBackup,
            restore = onRestore,
            days = state.days
        )
        ReaderPage.CHAPTERS -> opened?.let { current ->
            val currentPos = liveOffsetRef.value.takeIf { it >= 0 }
                ?: requestedOffset.takeIf { it >= 0 }
                ?: current.book.progress
            ChapterScreen(
                open = current.copy(book = state.books.firstOrNull { b -> b.id == current.book.id } ?: current.book),
                currentOffset = currentPos,
                select = { offset ->
                    onSyncRequestedOffset(offset)
                    onNavigate(ReaderPage.READER)
                },
                crown = crown,
                hapticsEnabled = state.preferences.haptics,
                vibration = vibration,
                pad = pad
            )
        }
        ReaderPage.BOOKMARKS -> opened?.let { current ->
            BookmarkScreen(
                open = current.copy(book = state.books.firstOrNull { b -> b.id == current.book.id } ?: current.book),
                select = { offset ->
                    onSyncRequestedOffset(offset)
                    onNavigate(ReaderPage.READER)
                },
                crown = crown,
                hapticsEnabled = state.preferences.haptics,
                vibration = vibration,
                pad = pad,
                onDelete = { bookmarkId -> model.removeBookmark(current.book.id, bookmarkId) },
                onUpdateNote = { bookmarkId, note -> model.updateBookmarkNote(current.book.id, bookmarkId, note) }
            )
        }
        ReaderPage.RSVP -> opened?.let { current ->
            val startPos = liveOffsetRef.value.takeIf { it >= 0 }
                ?: requestedOffset.takeIf { it >= 0 }
                ?: current.book.progress
            RsvpScreen(
                open = current.copy(
                    book = (state.books.firstOrNull { b -> b.id == current.book.id } ?: current.book).copy(progress = startPos)
                ),
                prefs = state.preferences,
                crown = crown,
                vibration = vibration,
                pad = pad,
                onBack = onBack,
                active = !overlayVisible && !isBackgroundPreview,
                onRateChange = { nextRate -> model.updatePreferences { pref -> pref.copy(readingSpeed = nextRate) } },
                onPositionChange = { pos ->
                    liveOffsetRef.value = pos
                    model.savePosition(current.book.id, pos)
                },
                onRecordReading = { seconds -> model.recordReading(seconds) }
            )
        }
        ReaderPage.TRANSFER -> TransferScreen(
            model = model,
            crown = crown,
            hapticsEnabled = state.preferences.haptics,
            vibration = vibration,
            pad = pad,
            onBack = onBack,
            libraryOps = transferOps,
            onStagedImport = { name, file -> model.importStagedFileBlocking(name, file) }
        )
    }
}

@Composable
private fun OverlayCard(text: String) {
    Text(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        style = WearMaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center
    )
}

@Composable
private fun Empty(title: String, subtitle: String = "") {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
    ) {
        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp)
        Text(title, style = WearMaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
        if (subtitle.isNotBlank()) {
            Text(
                subtitle,
                style = WearMaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
