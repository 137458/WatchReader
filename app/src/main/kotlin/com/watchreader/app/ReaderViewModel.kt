package com.watchreader.app

import android.app.Application
import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.watchreader.core.Book
import com.watchreader.core.Bookmark
import com.watchreader.core.ImportProgress
import com.watchreader.core.LibraryState
import com.watchreader.core.Preferences
import com.watchreader.core.ReadingLedger
import com.watchreader.core.SearchHit
import com.watchreader.library.BackupManager
import com.watchreader.library.BackupPreview
import com.watchreader.library.BookStorage
import com.watchreader.library.LibraryStore
import com.watchreader.text.TextDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDate

data class OpenBook(val book: Book, val document: TextDocument)

class ReaderViewModel(application: Application) : AndroidViewModel(application) {
    private val store = LibraryStore(application)
    private val storage = BookStorage(File(application.filesDir, "library"), store)
    private val backups = BackupManager(File(application.filesDir, "library"), store)
    private val recovery = RecoveryBarrier(viewModelScope, Dispatchers.IO) { storage.recover() }
    private val importMutex = Mutex()
    private var searchJob: Job? = null
    private var searchGeneration = 0
    private val resolver = application.contentResolver
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    private val _stateLoaded = MutableStateFlow(false)
    val stateLoaded: StateFlow<Boolean> = _stateLoaded.asStateFlow()
    val state: StateFlow<LibraryState> = store.state
        .onEach { _stateLoaded.value = true }
        .catch {
            _stateLoaded.value = true
            _message.value = "书架状态无法读取，原有数据未被覆盖"
            emit(LibraryState())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryState())
    private val _progress = MutableStateFlow(ImportProgress())
    val progress: StateFlow<ImportProgress> = _progress.asStateFlow()
    private val _opened = MutableStateFlow<OpenBook?>(null)
    val opened: StateFlow<OpenBook?> = _opened.asStateFlow()
    private val _search = MutableStateFlow<List<SearchHit>>(emptyList())
    val search: StateFlow<List<SearchHit>> = _search.asStateFlow()
    private val _restore = MutableStateFlow<BackupPreview?>(null)
    val restore: StateFlow<BackupPreview?> = _restore.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                recovery.runAfterRecovery {}
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _message.value = error.message ?: "启动恢复失败"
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
            _message.value = "已加入《${book.title}》"
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            _message.value = error.message ?: "导入失败"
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
            _message.value = "已加入《${book.title}》"
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            _message.value = error.message ?: "导入失败"
        } finally {
            _progress.value = ImportProgress()
        }
    }

    suspend fun importStreamBlocking(name: String, input: InputStream) = withContext(Dispatchers.IO) {
        importMutex.withLock {
            recovery.runAfterRecovery { storage.import(name, input) }
        }
    }

    fun transferStaging(): File = File(getApplication<Application>().filesDir, "library/.pending")
    fun showMessage(value: String) { _message.value = value }
    fun clearMessage() { _message.value = null }

    fun previewRestoreUri(uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        try {
            _restore.value = recovery.runAfterRecovery {
                resolver.openInputStream(uri)?.use { backups.preview(it) } ?: error("无法打开备份")
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            _message.value = error.message ?: "备份无效"
        }
    }
    fun cancelRestore() { _restore.value?.let(backups::discard); _restore.value = null }
    fun confirmRestore(keepSettings: Boolean) = viewModelScope.launch(Dispatchers.IO) {
        val preview = _restore.value ?: return@launch
        try {
            val count = restore(preview, keepSettings)
            _message.value = "已恢复 $count 本书"
            _restore.value = null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            _message.value = error.message ?: "恢复失败"
        }
    }

    fun open(book: Book) = viewModelScope.launch(Dispatchers.IO) {
        try {
            val document = recovery.runAfterRecovery { storage.open(book) }
            _opened.value?.document?.close()
            _opened.value = OpenBook(book, document)
            storage.updateBook(book.id) { it.copy(openedAt = System.currentTimeMillis()) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            _message.value = error.message ?: "无法打开书籍"
        }
    }

    fun closeBook() { _opened.value?.document?.close(); _opened.value = null }

    fun savePosition(bookId: String, offset: Int) = viewModelScope.launch(Dispatchers.IO) {
        recovery.runAfterRecovery {
            val safe = offset.coerceAtLeast(0)
            storage.updateBook(bookId) { it.copy(progress = safe, openedAt = System.currentTimeMillis()) }
        }
    }

    fun addBookmark(bookId: String, offset: Int, label: String = "") = viewModelScope.launch(Dispatchers.IO) {
        recovery.runAfterRecovery {
            storage.updateBook(bookId) { book -> book.copy(bookmarks = (book.bookmarks + Bookmark(offset = offset, label = label)).distinctBy { it.offset }.sortedBy { it.offset }) }
        }
    }

    fun removeBookmark(bookId: String, id: String) = viewModelScope.launch(Dispatchers.IO) {
        recovery.runAfterRecovery { storage.updateBook(bookId) { book -> book.copy(bookmarks = book.bookmarks.filterNot { it.id == id }) } }
    }

    fun delete(book: Book) = viewModelScope.launch(Dispatchers.IO) {
        recovery.runAfterRecovery { storage.remove(book.id) }
        if (_opened.value?.book?.id == book.id) closeBook()
    }

    fun updatePreferences(transform: (Preferences) -> Preferences) = viewModelScope.launch(Dispatchers.IO) {
        recovery.runAfterRecovery { store.update { it.copy(preferences = transform(it.preferences).bounded()) } }
    }

    fun search(query: String) {
        searchJob?.cancel()
        val request = ++searchGeneration
        _search.value = emptyList()
        val normalized = query.trim()
        if (normalized.length < 2) return
        searchJob = viewModelScope.launch(Dispatchers.IO) {
            delay(160)
            val coroutineJob = currentCoroutineContext()[Job]
            val results = recovery.runAfterRecovery {
                buildList {
                    state.value.books.forEach { book ->
                        coroutineJob?.ensureActive()
                        storage.open(book).use { document ->
                            document.search(normalized, 25) { coroutineJob?.isActive == false }
                                .forEach { add(SearchHit(book.id, it.first, it.second)) }
                        }
                    }
                }
            }
            currentCoroutineContext().ensureActive()
            if (request == searchGeneration) _search.value = results
        }
    }

    fun recordReading(seconds: Long) = viewModelScope.launch(Dispatchers.IO) {
        if (seconds <= 0) return@launch
        val day = LocalDate.now().toString()
        recovery.runAfterRecovery {
            store.update { state -> state.copy(days = ReadingLedger.add(state.days, day, seconds)) }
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
