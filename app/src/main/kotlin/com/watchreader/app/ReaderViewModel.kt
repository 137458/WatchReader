package com.watchreader.app

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.watchreader.core.Book
import com.watchreader.core.Bookmark
import com.watchreader.core.ImportProgress
import com.watchreader.core.LibrarySearch
import com.watchreader.core.LibraryState
import com.watchreader.core.MessageQueue
import com.watchreader.core.Preferences
import com.watchreader.core.ReadingLedger
import com.watchreader.core.SearchHit
import com.watchreader.core.SearchProgress
import com.watchreader.library.BackupManager
import com.watchreader.library.BackupPreview
import com.watchreader.library.BookStorage
import com.watchreader.library.LibraryStore
import com.watchreader.text.TextDocument
import com.watchreader.transfer.TransferBookSummary
import com.watchreader.transfer.TransferLibraryOps
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap

data class OpenBook(val book: Book, val document: TextDocument)

class ReaderViewModel(application: Application) : AndroidViewModel(application) {
    private val store = LibraryStore(application)
    private val storage = BookStorage(File(application.filesDir, "library"), store)
    private val backups = BackupManager(File(application.filesDir, "library"), store)
    private val recovery = RecoveryBarrier(viewModelScope, Dispatchers.IO) { storage.recover() }
    private val importMutex = Mutex()
    private val openLock = Any()
    private val deletedBookIds = ConcurrentHashMap.newKeySet<String>()
    private var searchJob: Job? = null
    private var searchGeneration = 0
    private val resolver = application.contentResolver
    private val messageLock = Any()
    private val messageQueue = MessageQueue()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    private val _stateLoaded = MutableStateFlow(false)
    val stateLoaded: StateFlow<Boolean> = _stateLoaded.asStateFlow()

    val state: StateFlow<LibraryState> = store.state
        .onEach { _stateLoaded.value = true }
        .catch {
            _stateLoaded.value = true
            showMessage("书架状态无法读取，原有数据未被覆盖", important = true)
            emit(LibraryState())
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, LibraryState())

    private val _progress = MutableStateFlow(ImportProgress())
    val progress: StateFlow<ImportProgress> = _progress.asStateFlow()
    private val _opened = MutableStateFlow<OpenBook?>(null)
    val opened: StateFlow<OpenBook?> = _opened.asStateFlow()
    private val _search = MutableStateFlow<List<SearchHit>>(emptyList())
    val search: StateFlow<List<SearchHit>> = _search.asStateFlow()
    private val _searching = MutableStateFlow(false)
    val searching: StateFlow<Boolean> = _searching.asStateFlow()
    private val _searchProgress = MutableStateFlow(SearchProgress())
    val searchProgress: StateFlow<SearchProgress> = _searchProgress.asStateFlow()
    private val _searchBookId = MutableStateFlow<String?>(null)
    val searchBookId: StateFlow<String?> = _searchBookId.asStateFlow()
    private val _restore = MutableStateFlow<BackupPreview?>(null)
    val restore: StateFlow<BackupPreview?> = _restore.asStateFlow()
    private val _goalReachedEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val goalReachedEvents: SharedFlow<Unit> = _goalReachedEvents.asSharedFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                recovery.runAfterRecovery {}
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                showMessage(error.message ?: "启动恢复失败", important = true)
            }
        }
    }

    fun importUris(uris: List<Uri>) = viewModelScope.launch(Dispatchers.IO) {
        importMutex.withLock { uris.forEach { importUriNow(it) } }
    }

    fun importUri(uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        importMutex.withLock { importUriNow(uri) }
    }

    private suspend fun importUriNow(uri: Uri) {
        val name = displayName(uri)
        _progress.value = ImportProgress(true, name)
        try {
            val book = recovery.runAfterRecovery {
                resolver.openInputStream(uri)?.let { input ->
                    storage.import(name, input) { done -> _progress.value = _progress.value.copy(done = done) }
                } ?: error("无法打开文件")
            }
            deletedBookIds.remove(book.id)
            showMessage("已加入《${book.title}》")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            showMessage(error.message ?: "导入失败", important = true)
        } finally {
            _progress.value = ImportProgress()
        }
    }

    fun importStream(name: String, input: InputStream) = viewModelScope.launch(Dispatchers.IO) {
        importMutex.withLock { importInputNow(name, input) }
    }

    private suspend fun importInputNow(name: String, input: InputStream) {
        _progress.value = ImportProgress(true, name)
        try {
            val book = recovery.runAfterRecovery {
                storage.import(name, input) { done -> _progress.value = _progress.value.copy(done = done) }
            }
            deletedBookIds.remove(book.id)
            showMessage("已加入《${book.title}》")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            showMessage(error.message ?: "导入失败", important = true)
        } finally {
            _progress.value = ImportProgress()
        }
    }

    suspend fun importStreamBlocking(name: String, input: InputStream) = withContext(Dispatchers.IO) {
        importMutex.withLock {
            val book = recovery.runAfterRecovery { storage.import(name, input) }
            deletedBookIds.remove(book.id)
            book
        }
    }

    /**
     * 接管已落盘暂存文件并导入书库，避免二次磁盘拷贝。
     */
    suspend fun importStagedFileBlocking(name: String, stagedSource: File): Book = withContext(Dispatchers.IO) {
        importMutex.withLock {
            val book = recovery.runAfterRecovery { storage.importStagedFile(name, stagedSource) }
            deletedBookIds.remove(book.id)
            showMessage("已加入《${book.title}》")
            book
        }
    }

    /**
     * 生成供局域网双向传书服务使用的书架操作接口。
     */
    fun createTransferLibraryOps(): TransferLibraryOps = object : TransferLibraryOps {
        override fun listBooks(): List<TransferBookSummary> {
            val currentBooks = runCatching {
                runBlocking(Dispatchers.IO) { store.state.first().books }
            }.getOrElse { state.value.books }
            return currentBooks.map { book ->
                TransferBookSummary(
                    id = book.id,
                    title = book.title,
                    author = book.author,
                    format = book.format,
                    bytes = book.bytes,
                    percent = book.percent,
                    pinned = book.pinned,
                    finished = book.isFinished
                )
            }
        }

        override fun openBookSource(bookId: String): Pair<String, File>? = storage.resolveSourceFile(bookId)

        override suspend fun deleteBook(bookId: String): Boolean = withContext(Dispatchers.IO) {
            recovery.runAfterRecovery {
                val exists = store.state.first().books.any { it.id == bookId }
                if (!exists) return@runAfterRecovery false
                deletedBookIds.add(bookId)
                closeBookIfMatches(bookId)
                storage.remove(bookId)
                true
            }
        }
    }

    fun transferStaging(): File = File(getApplication<Application>().filesDir, "library/.pending")

    fun showMessage(value: String, important: Boolean = false) {
        synchronized(messageLock) {
            _message.value = messageQueue.enqueue(value, important)
        }
    }

    fun clearMessage() {
        synchronized(messageLock) {
            _message.value = messageQueue.dismiss()
        }
    }

    fun previewRestoreUri(uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        try {
            _restore.value = recovery.runAfterRecovery {
                resolver.openInputStream(uri)?.use { backups.preview(it) } ?: error("无法打开备份")
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            showMessage(error.message ?: "备份无效", important = true)
        }
    }

    fun cancelRestore() { _restore.value?.let(backups::discard); _restore.value = null }

    fun confirmRestore(keepSettings: Boolean) = viewModelScope.launch(Dispatchers.IO) {
        val preview = _restore.value ?: return@launch
        try {
            val count = restore(preview, keepSettings)
            preview.state.books.forEach { deletedBookIds.remove(it.id) }
            showMessage("已恢复 $count 本书")
            _restore.value = null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            showMessage(error.message ?: "恢复失败", important = true)
        }
    }

    fun open(book: Book) = viewModelScope.launch(Dispatchers.IO) {
        if (book.id in deletedBookIds) return@launch
        try {
            val document = recovery.runAfterRecovery {
                if (book.id in deletedBookIds) return@runAfterRecovery null
                storage.open(book)
            } ?: return@launch
            synchronized(openLock) {
                if (book.id in deletedBookIds) {
                    document.close()
                    return@launch
                }
                _opened.value?.document?.close()
                _opened.value = OpenBook(book, document)
            }
            storage.updateBook(book.id) { it.copy(openedAt = System.currentTimeMillis()) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            showMessage(error.message ?: "无法打开书籍", important = true)
        }
    }

    fun closeBook() {
        synchronized(openLock) {
            _opened.value?.document?.close()
            _opened.value = null
        }
    }

    private fun closeBookIfMatches(bookId: String) {
        synchronized(openLock) {
            val current = _opened.value
            if (current?.book?.id == bookId) {
                current.document.close()
                _opened.value = null
            }
        }
    }

    fun savePosition(bookId: String, offset: Int) = viewModelScope.launch(Dispatchers.IO) {
        if (bookId in deletedBookIds) return@launch
        recovery.runAfterRecovery {
            if (bookId in deletedBookIds) return@runAfterRecovery
            val safe = offset.coerceAtLeast(0)
            storage.updateBook(bookId) { book ->
                val clamped = safe.coerceAtMost(book.characters)
                val reachedEndNow = book.characters > 0 && book.progress < book.characters && clamped >= book.characters
                book.copy(
                    progress = clamped,
                    openedAt = System.currentTimeMillis(),
                    finished = book.finished || reachedEndNow
                )
            }
        }
    }

    /**
     * 添加书签：缺省标签时自动提取对应位置干净首行摘要。
     */
    fun addBookmark(bookId: String, offset: Int, label: String = "", note: String = "") = viewModelScope.launch(Dispatchers.IO) {
        if (bookId in deletedBookIds) return@launch
        recovery.runAfterRecovery {
            if (bookId in deletedBookIds) return@runAfterRecovery
            val cleanNote = note.trim().take(120)
            val resolvedLabel = label.trim().ifBlank {
                extractBookmarkSnippet(bookId, offset)
            }
            storage.updateBook(bookId) { book ->
                val safeOffset = offset.coerceIn(0, book.characters)
                val finalLabel = resolvedLabel.ifBlank { "位置 ${safeOffset}" }
                val mark = Bookmark(
                    offset = safeOffset,
                    label = finalLabel,
                    note = cleanNote
                )
                book.copy(
                    bookmarks = (book.bookmarks + mark)
                        .distinctBy { it.offset }
                        .sortedBy { it.offset }
                )
            }
        }
    }

    private fun extractBookmarkSnippet(bookId: String, offset: Int): String {
        val currentOpen = synchronized(openLock) { _opened.value }
        if (currentOpen?.book?.id == bookId) {
            return currentOpen.document.snippetAt(offset)
        }
        val book = state.value.books.firstOrNull { it.id == bookId } ?: return ""
        return runCatching {
            storage.open(book).use { doc -> doc.snippetAt(offset) }
        }.getOrDefault("")
    }

    fun togglePin(bookId: String) = viewModelScope.launch(Dispatchers.IO) {
        if (bookId in deletedBookIds) return@launch
        recovery.runAfterRecovery {
            if (bookId in deletedBookIds) return@runAfterRecovery
            storage.updateBookWithoutLastChange(bookId) { book ->
                book.copy(pinned = !book.pinned)
            }
        }
    }

    fun toggleFinished(bookId: String) = viewModelScope.launch(Dispatchers.IO) {
        if (bookId in deletedBookIds) return@launch
        recovery.runAfterRecovery {
            if (bookId in deletedBookIds) return@runAfterRecovery
            storage.updateBookWithoutLastChange(bookId) { book ->
                book.copy(finished = !book.finished)
            }
        }
    }

    fun removeBookmark(bookId: String, id: String) = viewModelScope.launch(Dispatchers.IO) {
        if (bookId in deletedBookIds) return@launch
        recovery.runAfterRecovery {
            storage.updateBook(bookId) { book ->
                book.copy(bookmarks = book.bookmarks.filterNot { it.id == id })
            }
        }
    }

    /**
     * 更新指定书签的备注内容，自动去除首尾空白并限制最长 120 字。
     */
    fun updateBookmarkNote(bookId: String, bookmarkId: String, note: String) = viewModelScope.launch(Dispatchers.IO) {
        if (bookId in deletedBookIds) return@launch
        val cleanNote = note.trim().take(120)
        recovery.runAfterRecovery {
            if (bookId in deletedBookIds) return@runAfterRecovery
            storage.updateBookWithoutLastChange(bookId) { book ->
                book.copy(
                    bookmarks = book.bookmarks.map { mark ->
                        if (mark.id == bookmarkId) mark.copy(note = cleanNote) else mark
                    }
                )
            }
        }
    }

    fun delete(book: Book) = viewModelScope.launch(Dispatchers.IO) {
        deletedBookIds.add(book.id)
        closeBookIfMatches(book.id)
        recovery.runAfterRecovery { storage.remove(book.id) }
    }

    fun updatePreferences(transform: (Preferences) -> Preferences) = viewModelScope.launch(Dispatchers.IO) {
        recovery.runAfterRecovery { store.update { it.copy(preferences = transform(it.preferences).bounded()) } }
    }

    fun setSearchScope(bookId: String?) {
        if (_searchBookId.value != bookId) {
            _searchBookId.value = bookId
            cancelSearch()
            _search.value = emptyList()
            _searchProgress.value = SearchProgress()
        }
    }

    fun cancelSearch() {
        searchJob?.cancel()
        searchGeneration++
        _searching.value = false
    }

    fun search(query: String, bookId: String? = _searchBookId.value) {
        searchJob?.cancel()
        val request = ++searchGeneration
        _searchBookId.value = bookId
        _search.value = emptyList()
        _searchProgress.value = SearchProgress()
        val normalized = query.trim()
        if (normalized.length < 2) {
            _searching.value = false
            return
        }
        _searching.value = true
        searchJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                delay(160)
                val coroutineJob = currentCoroutineContext()[Job]
                val results = recovery.runAfterRecovery {
                    val allBooks = store.state.first().books
                    val targetBooks = if (bookId != null) allBooks.filter { it.id == bookId } else allBooks
                    if (request == searchGeneration && coroutineJob?.isActive != false) {
                        _searchProgress.value = SearchProgress(
                            scannedBooks = 0,
                            totalBooks = targetBooks.size,
                            hitCount = 0,
                            truncated = false
                        )
                    }
                    LibrarySearch.searchStreamWithProgress(
                        books = targetBooks,
                        query = normalized,
                        maxTotalHits = LibrarySearch.DEFAULT_MAX_TOTAL_HITS,
                        isCancelled = { coroutineJob?.isActive == false || request != searchGeneration },
                        searchBody = { book, keyword ->
                            storage.open(book).use { document ->
                                document.search(keyword, 25) { coroutineJob?.isActive == false || request != searchGeneration }
                            }
                        },
                        onProgress = { progress ->
                            if (request == searchGeneration && coroutineJob?.isActive != false) {
                                _searchProgress.value = progress
                            }
                        },
                        onUpdate = { partial ->
                            if (request == searchGeneration && coroutineJob?.isActive != false) {
                                _search.value = partial
                            }
                        }
                    )
                }
                currentCoroutineContext().ensureActive()
                if (request == searchGeneration) _search.value = results
            } finally {
                if (request == searchGeneration) _searching.value = false
            }
        }
    }

    fun recordReading(seconds: Long) = viewModelScope.launch(Dispatchers.IO) {
        if (seconds <= 0) return@launch
        val day = LocalDate.now().toString()
        var reachedNow = false
        recovery.runAfterRecovery {
            store.update { state ->
                val updatedDays = ReadingLedger.add(state.days, day, seconds)
                reachedNow = ReadingLedger.crossedDailyGoal(state.days, updatedDays, day, state.preferences.dailyGoalMinutes)
                state.copy(days = updatedDays)
            }
        }
        if (reachedNow) {
            _goalReachedEvents.tryEmit(Unit)
        }
    }

    suspend fun export(out: OutputStream) = withContext(Dispatchers.IO) {
        recovery.runAfterRecovery { backups.export(out) }
    }

    suspend fun previewRestore(input: InputStream): BackupPreview = withContext(Dispatchers.IO) {
        recovery.runAfterRecovery { backups.preview(input) }
    }

    suspend fun restore(preview: BackupPreview, keepSettings: Boolean): Int = withContext(Dispatchers.IO) {
        recovery.runAfterRecovery { backups.restore(preview, keepSettings) }
    }

    fun discard(preview: BackupPreview) = backups.discard(preview)

    private fun displayName(uri: Uri): String = resolver.query(uri, arrayOf("_display_name"), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        ?: uri.lastPathSegment?.substringAfterLast('/') ?: "未命名.txt"
}
