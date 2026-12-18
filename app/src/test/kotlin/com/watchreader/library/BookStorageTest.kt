package com.watchreader.library

import android.content.Context
import android.content.ContextWrapper
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import com.watchreader.core.Book
import com.watchreader.core.LibraryState
import com.watchreader.core.SizeLimitExceeded
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.rules.TemporaryFolder
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
class BookStorageTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun importKeepsAnExactPrivateCopyOfTheOriginalFile() = runBlocking {
        val fixture = fixture()
        val source = "第一章\n海风与灯塔".toByteArray(Charsets.UTF_8)

        val book = fixture.storage.import("海边.txt", ByteArrayInputStream(source))

        val directory = File(fixture.root, "library/books/${book.id}")
        assertEquals("海边.txt", book.sourceName)
        assertEquals(source.size.toLong(), book.bytes)
        assertArrayEquals(source, File(directory, "source.bin").readBytes())
        assertEquals(book.fingerprint, File(directory, "source.sha256").readText())
        assertTrue(File(directory, "body.txt").isFile)
        assertTrue(File(directory, "index.json").isFile)
    }

    @Test
    fun updateOfMissingBookDoesNotPersistAnInvalidLastBookId() = runBlocking {
        val fixture = fixture()
        val book = Book("book-1", "Book", format = "TXT", bytes = 4, characters = 4, chapters = 1)
        fixture.store.replace(LibraryState(books = listOf(book), lastBookId = book.id))

        fixture.storage.updateBook("deleted-book") { it.copy(progress = 2) }

        val saved = fixture.store.state.first()
        assertEquals(listOf(book), saved.books)
        assertEquals(book.id, saved.lastBookId)
    }

    @Test
    fun failedStateUpdateDoesNotDeleteTheBookFiles() = runBlocking {
        val fixture = fixture()
        val book = Book("book-1", "Book", format = "TXT", bytes = 4, characters = 4, chapters = 1)
        fixture.store.replace(LibraryState(books = listOf(book), lastBookId = book.id))
        fixture.store.state.first()
        val bookDirectory = File(fixture.root, "library/books/${book.id}").apply { mkdirs() }
        File(bookDirectory, "body.txt").writeText("body")

        val dataStoreDirectory = fixture.context.preferencesDataStoreFile("watchreader-library.preferences_pb").parentFile!!
        val movedDirectory = File(dataStoreDirectory.parentFile, "datastore-backup")
        var moved = false
        try {
            Files.move(dataStoreDirectory.toPath(), movedDirectory.toPath())
            moved = true
            dataStoreDirectory.writeText("not a directory")

            try {
                fixture.storage.remove(book.id)
                fail("removal must report the DataStore write failure")
            } catch (_: Exception) {
                assertTrue(bookDirectory.isDirectory)
                assertTrue(File(bookDirectory, "body.txt").isFile)
            }
        } finally {
            dataStoreDirectory.delete()
            if (moved) Files.move(movedDirectory.toPath(), dataStoreDirectory.toPath())
        }
    }

    @Test
    fun failedShelfCommitRemovesThePublishedImportDirectory() = runBlocking {
        val fixture = fixture()
        fixture.store.replace(LibraryState())
        val dataStoreDirectory = fixture.context.preferencesDataStoreFile("watchreader-library.preferences_pb").parentFile!!
        val movedDirectory = File(dataStoreDirectory.parentFile, "datastore-backup")
        val staging = File(fixture.root, "library/.pending")
        val sabotaged = CountDownLatch(1)
        val watcherFailure = AtomicReference<Throwable?>()
        val watcher = Thread {
            try {
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
                while (System.nanoTime() < deadline) {
                    if (staging.listFiles()?.any { it.isDirectory } == true) {
                        Files.move(dataStoreDirectory.toPath(), movedDirectory.toPath())
                        dataStoreDirectory.writeText("not a directory")
                        sabotaged.countDown()
                        return@Thread
                    }
                    Thread.sleep(1)
                }
                error("import staging directory was not created")
            } catch (error: Throwable) {
                watcherFailure.set(error)
            }
        }.apply { isDaemon = true }
        watcher.start()

        var importFailed = false
        try {
            fixture.storage.import("sample.txt", ByteArrayInputStream("x".repeat(1_000_000).toByteArray()))
        } catch (_: Exception) {
            importFailed = true
        } finally {
            watcher.join(TimeUnit.SECONDS.toMillis(10))
            dataStoreDirectory.delete()
            if (movedDirectory.isDirectory) Files.move(movedDirectory.toPath(), dataStoreDirectory.toPath())
        }

        assertNull(watcherFailure.get())
        assertTrue(sabotaged.await(0, TimeUnit.MILLISECONDS))
        assertTrue(importFailed)
        assertTrue(File(fixture.root, "library/books").listFiles().isNullOrEmpty())
        assertTrue(staging.listFiles().isNullOrEmpty())
    }

    @Test
    fun concurrentImportAndRecoverDoNotLeaveOrphanDirectories() = runBlocking {
        val fixture = fixture()
        val payload = "第一章\n海风".toByteArray(Charsets.UTF_8)
        val importJob = async(Dispatchers.IO) {
            fixture.storage.import("sea.txt", ByteArrayInputStream(payload))
        }
        val recoverJob = async(Dispatchers.IO) {
            fixture.storage.recover()
        }
        val imported = importJob.await()
        recoverJob.await()

        val saved = fixture.store.state.first()
        assertEquals(listOf(imported.id), saved.books.map { it.id })
        assertTrue(File(fixture.root, "library/books/${imported.id}").isDirectory)
        assertTrue(File(fixture.root, "library/.pending").listFiles().isNullOrEmpty())
    }

    @Test
    fun importPreservesExplicitChaptersFromEpubIntoIndexJson() = runBlocking {
        val fixture = fixture()
        val epubBytes = sampleEpubWithExplicitToc()

        val book = fixture.storage.import("lighthouse.epub", ByteArrayInputStream(epubBytes))

        assertEquals(3, book.chapters)
        val titles = fixture.storage.open(book).use { it.index.chapters.map { chapter -> chapter.title } }
        assertEquals(listOf("序幕", "风起之时", "归航"), titles)
    }

    @Test
    fun importStagedFileMovesSourceAtomicallyAndPreservesExplicitChapters() = runBlocking {
        val fixture = fixture()
        val epubBytes = sampleEpubWithExplicitToc()
        val stagedFile = File(fixture.root, "library/.pending/upload-staged.tmp").apply {
            parentFile?.mkdirs()
            writeBytes(epubBytes)
        }
        var progressBytes = 0L

        val book = fixture.storage.importStagedFile("lighthouse.epub", stagedFile) { progressBytes = it }

        assertFalse("staged file should be moved instead of duplicated", stagedFile.exists())
        assertEquals(epubBytes.size.toLong(), progressBytes)
        assertEquals(3, book.chapters)
        assertArrayEquals(epubBytes, File(fixture.root, "library/books/${book.id}/source.bin").readBytes())
        val titles = fixture.storage.open(book).use { it.index.chapters.map { chapter -> chapter.title } }
        assertEquals(listOf("序幕", "风起之时", "归航"), titles)
    }

    @Test
    fun importStagedFileDeletesDuplicateSourceAndReturnsExistingBook() = runBlocking {
        val fixture = fixture()
        val epubBytes = sampleEpubWithExplicitToc()
        val first = fixture.storage.import("lighthouse.epub", ByteArrayInputStream(epubBytes))
        val duplicateStaged = File(fixture.root, "library/.pending/upload-dup.tmp").apply {
            parentFile?.mkdirs()
            writeBytes(epubBytes)
        }

        val second = fixture.storage.importStagedFile("lighthouse-copy.epub", duplicateStaged)

        assertEquals(first.id, second.id)
        assertFalse("duplicate staged file must be deleted", duplicateStaged.exists())
        assertEquals(1, fixture.store.state.first().books.size)
    }

    @Test
    fun importStagedFileCleansUpStagedFileOnEmptyOversizedOrParseFailure() = runBlocking {
        val fixture = fixture()

        val emptyStaged = File(fixture.root, "library/.pending/upload-empty.tmp").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(0))
        }
        try {
            fixture.storage.importStagedFile("empty.txt", emptyStaged)
            fail("empty staged file must fail")
        } catch (_: IllegalArgumentException) {
            assertFalse("empty staged file must be removed", emptyStaged.exists())
        }

        val oversized = File(fixture.root, "library/.pending/upload-huge.tmp").apply {
            parentFile?.mkdirs()
            RandomAccessFile(this, "rw").use { it.setLength(BookStorage.MAX_BYTES + 1L) }
        }
        try {
            fixture.storage.importStagedFile("huge.txt", oversized)
            fail("oversized staged file must fail")
        } catch (_: SizeLimitExceeded) {
            assertFalse("oversized staged file must be removed", oversized.exists())
        }

        val brokenEpub = File(fixture.root, "library/.pending/upload-broken.tmp").apply {
            parentFile?.mkdirs()
            writeBytes("not-a-valid-zip-epub".toByteArray())
        }
        try {
            fixture.storage.importStagedFile("broken.epub", brokenEpub)
            fail("corrupt staged epub must fail")
        } catch (_: Exception) {
            assertFalse("corrupt staged file must be removed", brokenEpub.exists())
        }
        assertTrue(File(fixture.root, "library/.pending").listFiles().isNullOrEmpty())
    }

    @Test
    fun resolveSourceFileReturnsSafeDisplayNameOrTxtFallbackAndRejectsTraversal() = runBlocking {
        val fixture = fixture()
        val payload = "第一章\n海风".toByteArray(Charsets.UTF_8)
        val book = fixture.storage.import("dir/海边.txt", ByteArrayInputStream(payload))

        val resolved = fixture.storage.resolveSourceFile(book.id)
        assertNotNull(resolved)
        assertEquals("dir_海边.txt", resolved!!.first)
        assertEquals(File(fixture.root, "library/books/${book.id}/source.bin").canonicalPath, resolved.second.canonicalPath)

        File(fixture.root, "library/books/${book.id}/source.bin").delete()
        val fallback = fixture.storage.resolveSourceFile(book.id)
        assertNotNull(fallback)
        assertTrue(fallback!!.first.endsWith(".txt"))
        assertEquals(File(fixture.root, "library/books/${book.id}/body.txt").canonicalPath, fallback.second.canonicalPath)

        assertNull(fixture.storage.resolveSourceFile("missing-book"))
        assertNull(fixture.storage.resolveSourceFile("../secret"))
        assertNull(fixture.storage.resolveSourceFile("a/b"))
        assertNull(fixture.storage.resolveSourceFile(""))
    }

    @Test
    fun updateBookWithoutLastChangeUpdatesMetadataWithoutChangingLastBookId() = runBlocking {
        val fixture = fixture()
        val first = fixture.storage.import("first.txt", ByteArrayInputStream("第一本书内容".toByteArray()))
        val second = fixture.storage.import("second.txt", ByteArrayInputStream("第二本书内容".toByteArray()))
        assertEquals(second.id, fixture.store.state.first().lastBookId)

        fixture.storage.updateBookWithoutLastChange(first.id) { it.copy(pinned = true, finished = true) }

        val saved = fixture.store.state.first()
        val updatedFirst = saved.books.first { it.id == first.id }
        assertTrue(updatedFirst.pinned)
        assertTrue(updatedFirst.finished)
        assertEquals(second.id, saved.lastBookId)
    }

    private fun sampleEpubWithExplicitToc(): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            fun add(name: String, value: String) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(value.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            add("META-INF/container.xml", "<container><rootfiles><rootfile full-path='OEBPS/content.opf'/></rootfiles></container>")
            add(
                "OEBPS/content.opf",
                """
                <package version="3.0" xmlns="http://www.idpf.org/2007/opf">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>海上灯塔</dc:title></metadata>
                  <manifest>
                    <item id="nav" href="nav.xhtml" properties="nav" media-type="application/xhtml+xml"/>
                    <item id="c1" href="chap1.xhtml" media-type="application/xhtml+xml"/>
                    <item id="c2" href="chap2.xhtml" media-type="application/xhtml+xml"/>
                  </manifest>
                  <spine>
                    <itemref idref="c1"/>
                    <itemref idref="c2"/>
                  </spine>
                </package>
                """.trimIndent()
            )
            add(
                "OEBPS/nav.xhtml",
                """
                <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                <body>
                  <nav epub:type="toc">
                    <ol>
                      <li><a href="chap1.xhtml">序幕</a></li>
                      <li><a href="chap1.xhtml#sec2">风起之时</a></li>
                      <li><a href="chap2.xhtml">归航</a></li>
                    </ol>
                  </nav>
                </body>
                </html>
                """.trimIndent()
            )
            add("OEBPS/chap1.xhtml", "<html><body><p>开场白</p><h2 id='sec2'>第二节</h2><p>浪涌</p></body></html>")
            add("OEBPS/chap2.xhtml", "<html><body><p>尾声正文</p></body></html>")
        }
    }.toByteArray()

    private fun fixture(): Fixture {
        val root = temporary.newFolder()
        val files = File(root, "app-files").apply { mkdirs() }
        val base = ApplicationProvider.getApplicationContext<Context>()
        val context = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir(): File = files
        }
        val store = LibraryStore(context)
        return Fixture(root, context, store, BookStorage(File(root, "library"), store))
    }

    private data class Fixture(
        val root: File,
        val context: Context,
        val store: LibraryStore,
        val storage: BookStorage
    )
}
