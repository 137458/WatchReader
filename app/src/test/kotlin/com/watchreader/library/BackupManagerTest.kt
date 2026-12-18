package com.watchreader.library

import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import com.watchreader.core.Book
import com.watchreader.core.DailyReading
import com.watchreader.core.LibraryState
import com.watchreader.core.StateCodec
import com.watchreader.text.DocumentBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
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
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
class BackupManagerTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test fun previewRejectsMalformedState() = runBlocking {
        val root = temporary.newFolder()
        val manager = manager(root)

        try {
            manager.preview(backup("state.json" to "{broken"))
            fail("malformed backup state must be rejected")
        } catch (error: IllegalArgumentException) {
            assertFalse(error.message.isNullOrBlank())
        }
        assertTrue(File(root, ".pending").listFiles().isNullOrEmpty())
    }

    @Test fun exportAndRestorePreserveOriginalSourceBytesAndName() = runBlocking {
        val sourceBytes = "第一章 海风\n灯塔".toByteArray(Charsets.UTF_8)
        val fingerprint = MessageDigest.getInstance("SHA-256").digest(sourceBytes)
            .joinToString("") { "%02x".format(it) }
        val sourceRoot = temporary.newFolder()
        val sourceStore = libraryStore(sourceRoot)
        val sourceManager = BackupManager(sourceRoot, sourceStore)
        val bookDirectory = File(sourceRoot, "books/book-1").apply { assertTrue(mkdirs()) }
        val index = DocumentBuilder.write("第一章 海风\n灯塔", bookDirectory)
        File(bookDirectory, "source.bin").writeBytes(sourceBytes)
        File(bookDirectory, "source.sha256").writeText(fingerprint)
        sourceStore.replace(
            LibraryState(
                books = listOf(
                    Book(
                        id = "book-1",
                        title = "海边",
                        format = "TXT",
                        fingerprint = fingerprint,
                        bytes = sourceBytes.size.toLong(),
                        characters = index.length,
                        chapters = index.chapters.size,
                        sourceName = "original.txt"
                    )
                )
            )
        )
        val archive = ByteArrayOutputStream()
        sourceManager.export(archive)

        val restoredRoot = temporary.newFolder()
        val restoredStore = libraryStore(restoredRoot)
        val restoredManager = BackupManager(restoredRoot, restoredStore)
        val preview = restoredManager.preview(ByteArrayInputStream(archive.toByteArray()))

        assertEquals("original.txt", preview.state.books.single().sourceName)
        assertEquals(1, restoredManager.restore(preview, keepSettings = true))
        val restoredBook = restoredStore.state.first().books.single()
        assertEquals("original.txt", restoredBook.sourceName)
        assertArrayEquals(
            sourceBytes,
            File(restoredRoot, "books/${restoredBook.id}/source.bin").readBytes()
        )
    }

    @Test fun backupPreviewAcceptsSupplementaryCharacterAtCheckpointBoundary() = runBlocking {
        val body = "a".repeat(4095) + "😀"
        val sourceBytes = body.toByteArray(Charsets.UTF_8)
        val fingerprint = MessageDigest.getInstance("SHA-256").digest(sourceBytes)
            .joinToString("") { "%02x".format(it) }
        val root = temporary.newFolder()
        val store = libraryStore(root)
        val manager = BackupManager(root, store)
        val bookDirectory = File(root, "books/book-boundary").apply { assertTrue(mkdirs()) }
        val index = DocumentBuilder.write(body, bookDirectory)
        File(bookDirectory, "source.bin").writeBytes(sourceBytes)
        File(bookDirectory, "source.sha256").writeText(fingerprint)
        store.replace(
            LibraryState(
                books = listOf(
                    Book(
                        id = "book-boundary",
                        title = "Checkpoint boundary",
                        format = "TXT",
                        fingerprint = fingerprint,
                        bytes = sourceBytes.size.toLong(),
                        characters = index.length,
                        chapters = index.chapters.size,
                        sourceName = "boundary.txt"
                    )
                )
            )
        )
        val archive = ByteArrayOutputStream()
        manager.export(archive)

        val preview = manager.preview(ByteArrayInputStream(archive.toByteArray()))
        try {
            assertEquals(body.length, preview.state.books.single().characters)
        } finally {
            manager.discard(preview)
        }
    }

    @Test fun previewRejectsPreferenceValuesThatWouldBeSilentlyNormalized() = runBlocking {
        val manager = manager()
        val encoded = StateCodec.encode(LibraryState())
        val malformed = encoded.replace("\"display\":\"SYSTEM\"", "\"display\":\"UNKNOWN\"")
        assertFalse("test fixture must contain the expected preference field", malformed == encoded)

        try {
            manager.preview(backup("state.json" to malformed))
            fail("invalid preference enum must not be replaced with a default")
        } catch (error: IllegalArgumentException) {
            assertFalse(error.message.isNullOrBlank())
        }
    }

    @Test fun previewRejectsUnrecognizedBookEntries() = runBlocking {
        val state = LibraryState(books = listOf(Book("book-1", "Book", format = "TXT", bytes = 4, characters = 4, chapters = 1)))
        val manager = manager()
        val input = backup(
            "state.json" to StateCodec.encode(state),
            "books/book-1/body.txt" to "body",
            "books/book-1/index.json" to "4\n[chapters]\n0\t4\t开篇\n[checkpoints]\n0\t0\n4\t4\n",
            "books/book-1/unexpected.bin" to "unexpected"
        )

        try {
            manager.preview(input)
            fail("unrecognized backup entries must be rejected")
        } catch (error: IllegalArgumentException) {
            assertFalse(error.message.isNullOrBlank())
        }
    }

    @Test fun previewRemovesPartialArchiveWhenInputReadFails() = runBlocking {
        val root = temporary.newFolder()
        val manager = manager(root)
        val input = object : InputStream() {
            private var sentPrefix = false

            override fun read(): Int = throw IOException("synthetic input failure")

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (sentPrefix) throw IOException("synthetic input failure")
                sentPrefix = true
                buffer[offset] = 'P'.code.toByte()
                return 1
            }
        }

        try {
            manager.preview(input)
            fail("input read failure must abort preview")
        } catch (error: IOException) {
            assertEquals("synthetic input failure", error.message)
        }

        assertTrue(File(root, ".pending").listFiles().isNullOrEmpty())
    }

    @Test fun previewRejectsOversizedHashEntry() = runBlocking {
        val state = LibraryState(books = listOf(Book("book-1", "Book", format = "TXT", bytes = 4, characters = 4, chapters = 1)))
        val manager = manager()

        try {
            manager.preview(
                backup(
                    "state.json" to StateCodec.encode(state),
                    "books/book-1/body.txt" to "body",
                    "books/book-1/index.json" to "4\n[chapters]\n0\t4\t开篇\n[checkpoints]\n0\t0\n4\t4\n",
                    "books/book-1/source.sha256" to "0".repeat(1024)
                )
            )
            fail("oversized source hash entry must be rejected")
        } catch (error: IllegalArgumentException) {
            assertFalse(error.message.isNullOrBlank())
        }
    }

    @Test fun restoreRejectsArchiveChangedAfterPreviewWithoutPublishingBooks() = runBlocking {
        val root = temporary.newFolder()
        val manager = manager(root)
        val state = LibraryState(books = listOf(Book("book-1", "Book", format = "TXT", bytes = 4, characters = 4, chapters = 1)))
        val preview = manager.preview(
            backup(
                "state.json" to StateCodec.encode(state),
                "books/book-1/body.txt" to "body",
                "books/book-1/index.json" to "4\n[chapters]\n0\t4\t开篇\n[checkpoints]\n0\t0\n4\t4\n"
            )
        )
        preview.source.writeBytes(
            backup(
                "state.json" to StateCodec.encode(state),
                "books/book-1/body.txt" to "body"
            ).readBytes()
        )

        try {
            manager.restore(preview, keepSettings = false)
            fail("restore must reject a changed archive missing a required index")
        } catch (error: IllegalArgumentException) {
            assertFalse(error.message.isNullOrBlank())
        } finally {
            manager.discard(preview)
        }

        assertFalse(File(root, "books/book-1").exists())
        assertTrue(File(root, ".pending").listFiles().isNullOrEmpty())
    }

    @Test fun restoreRejectsBodyAndIndexThatDisagreeWithStateMetadata() = runBlocking {
        val root = temporary.newFolder()
        val manager = manager(root)
        val state = LibraryState(books = listOf(Book("book-1", "Book", format = "TXT", bytes = 4, characters = 5, chapters = 1)))
        var preview: BackupPreview? = null

        try {
            preview = manager.preview(backup(
                "state.json" to StateCodec.encode(state),
                "books/book-1/body.txt" to "body",
                "books/book-1/index.json" to "4\n[chapters]\n0\t4\t开篇\n[checkpoints]\n0\t0\n4\t4\n"
            ))
            manager.restore(requireNotNull(preview), keepSettings = false)
            fail("body and index must match the book metadata")
        } catch (error: IllegalArgumentException) {
            assertFalse(error.message.isNullOrBlank())
        } finally {
            preview?.let(manager::discard)
        }

        assertTrue(File(root, "books").listFiles().isNullOrEmpty())
    }

    @Test fun restorePreservesLibraryChangesCommittedWhileArchiveIsStaged() = runBlocking {
        val root = temporary.newFolder()
        val store = libraryStore(root)
        val manager = BackupManager(root, store)
        val body = "x".repeat(12_000_000)
        val existing = Book("existing", "Existing", format = "TXT", bytes = 1, characters = 1, chapters = 1)
        store.replace(LibraryState(books = listOf(existing)))
        val state = LibraryState(
            books = listOf(Book("incoming", "Incoming", format = "TXT", bytes = body.length.toLong(), characters = body.length, chapters = 1))
        )
        val preview = manager.preview(
            backup(
                "state.json" to StateCodec.encode(state),
                "books/incoming/body.txt" to body,
                "books/incoming/index.json" to backupIndex(body.length)
            )
        )
        val restore = async(Dispatchers.IO) { manager.restore(preview, keepSettings = false) }

        try {
            val stagedBody = withTimeout(30_000) {
                while (true) {
                    val bodyFile = File(root, ".pending").walkTopDown()
                        .firstOrNull { it.isFile && it.name == "body.txt" && it.parentFile?.parentFile?.parentFile?.name?.startsWith("restore-") == true }
                    if (bodyFile != null && bodyFile.length() >= 128 * 1024) return@withTimeout bodyFile
                    check(!restore.isCompleted) { "restore finished before its staged body became observable" }
                    delay(5)
                }
                error("unreachable")
            }
            assertTrue(stagedBody.isFile)

            val concurrentDay = DailyReading("2026-01-02", 120)
            store.update { current ->
                current.copy(
                    books = current.books.map { if (it.id == existing.id) it.copy(progress = 1) else it },
                    preferences = current.preferences.copy(readingSpeed = 400),
                    days = listOf(concurrentDay)
                )
            }

            assertEquals(1, restore.await())
            val restored = store.state.first()
            assertEquals(listOf(concurrentDay), restored.days)
            assertEquals(400, restored.preferences.readingSpeed)
            assertEquals(1, restored.books.first { it.id == existing.id }.progress)
            assertEquals(setOf("existing", "incoming"), restored.books.map { it.id }.toSet())
        } finally {
            manager.discard(preview)
            restore.cancel()
        }
    }

    @Test fun concurrentExportAndRemoveDoNotFailWithMissingBookFiles() = runBlocking {
        val root = temporary.newFolder()
        val store = libraryStore(root)
        val storage = BookStorage(root, store)
        val manager = BackupManager(root, store)
        val payload = "第一章 海风\n".repeat(4000).toByteArray(Charsets.UTF_8)

        repeat(6) { round ->
            val book = storage.import("book-$round.txt", ByteArrayInputStream(payload))
            val exportJob = async(Dispatchers.IO) {
                val out = ByteArrayOutputStream()
                manager.export(out)
                out.toByteArray()
            }
            val removeJob = async(Dispatchers.IO) {
                storage.remove(book.id)
            }
            val exported = exportJob.await()
            removeJob.await()
            assertTrue("export must produce a valid zip archive", exported.isNotEmpty())
            assertFalse(File(root, "books/${book.id}").exists())
        }
    }

    private fun manager(root: File = temporary.newFolder()): BackupManager {
        return BackupManager(root, libraryStore(root))
    }

    private fun libraryStore(root: File): LibraryStore {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val files = File(root, "app-files").apply { mkdirs() }
        val context = object : ContextWrapper(base) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir(): File = files
        }
        return LibraryStore(context)
    }

    private fun backupIndex(length: Int): String = buildString {
        append("$length\n[chapters]\n0\t$length\tIncoming\n[checkpoints]\n")
        var chars = 0
        while (chars < length) {
            append("$chars\t$chars\n")
            chars += 4096
        }
        append("$length\t$length\n")
    }

    private fun backup(vararg entries: Pair<String, String>): ByteArrayInputStream {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            entries.forEach { (name, value) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(value.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        return ByteArrayInputStream(bytes.toByteArray())
    }
}
