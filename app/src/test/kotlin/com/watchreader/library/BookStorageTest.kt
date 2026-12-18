package com.watchreader.library

import android.content.Context
import android.content.ContextWrapper
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import com.watchreader.core.Book
import com.watchreader.core.LibraryState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.rules.TemporaryFolder
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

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
