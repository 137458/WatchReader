package com.watchreader.library

import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import com.watchreader.core.Book
import com.watchreader.core.Bookmark
import com.watchreader.core.DailyReading
import com.watchreader.core.DisplayMode
import com.watchreader.core.FontMode
import com.watchreader.core.LibraryState
import com.watchreader.core.Preferences
import com.watchreader.core.SortMode
import com.watchreader.core.StateCodec
import com.watchreader.core.TapMode
import com.watchreader.core.TextAlignMode
import com.watchreader.text.DocumentBuilder
import org.json.JSONArray
import org.json.JSONObject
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

    @Test fun exportAndRestoreRoundTripsNightRedTypographyFlagsAndBookmarkNotes() = runBlocking {
        val sourceRoot = temporary.newFolder()
        val sourceStore = libraryStore(sourceRoot)
        val sourceManager = BackupManager(sourceRoot, sourceStore)
        val sourceBytes = "第一章 海风\n灯塔微光".toByteArray(Charsets.UTF_8)
        val fingerprint = sha256(sourceBytes)
        val bookDir = File(sourceRoot, "books/book-rich").apply { assertTrue(mkdirs()) }
        val index = DocumentBuilder.write("第一章 海风\n灯塔微光", bookDir)
        File(bookDir, "source.bin").writeBytes(sourceBytes)
        File(bookDir, "source.sha256").writeText(fingerprint)

        val expectedPrefs = Preferences(
            display = DisplayMode.NIGHT_RED,
            font = FontMode.SERIF,
            textSize = 21,
            lineSpacing = 1.6f,
            cleanTypography = true,
            keepScreenOn = false,
            haptics = true,
            tapMode = TapMode.VERTICAL,
            sort = SortMode.TITLE,
            readingSpeed = 340,
            autoAdvance = true,
            textAlign = TextAlignMode.JUSTIFY,
            letterSpacingEm = 0.06f,
            enhancedClean = true,
            dailyGoalMinutes = 45,
            autoScrollSpeed = 60
        )
        val expectedBook = Book(
            id = "book-rich",
            title = "潮声夜读",
            author = "林海",
            format = "TXT",
            fingerprint = fingerprint,
            bytes = sourceBytes.size.toLong(),
            characters = index.length,
            chapters = index.chapters.size,
            progress = 4,
            bookmarks = listOf(
                Bookmark(id = "bm-1", offset = 2, label = "海风", createdAt = 1000L, note = "夜读批注内容")
            ),
            sourceName = "tide.txt",
            pinned = true,
            finished = true
        )
        sourceStore.replace(LibraryState(books = listOf(expectedBook), preferences = expectedPrefs))

        val exported = ByteArrayOutputStream()
        sourceManager.export(exported)

        val targetRoot = temporary.newFolder()
        val targetStore = libraryStore(targetRoot)
        val targetManager = BackupManager(targetRoot, targetStore)
        val preview = targetManager.preview(ByteArrayInputStream(exported.toByteArray()))
        assertEquals(expectedPrefs, preview.state.preferences)
        assertEquals(1, targetManager.restore(preview, keepSettings = true))

        val restored = targetStore.state.first()
        assertEquals(expectedPrefs, restored.preferences)
        val restoredBook = restored.books.single()
        assertTrue(restoredBook.pinned)
        assertTrue(restoredBook.finished)
        assertEquals("夜读批注内容", restoredBook.bookmarks.single().note)
    }

    @Test fun previewAndRestoreAcceptLegacyV1JsonWithoutNewOptionalFields() = runBlocking {
        val root = temporary.newFolder()
        val store = libraryStore(root)
        val manager = BackupManager(root, store)
        val body = "legacy"
        val legacyJson = JSONObject().apply {
            put("version", 1)
            put("lastBookId", JSONObject.NULL)
            put("preferences", JSONObject().apply {
                put("display", "DARK")
                put("font", "MONO")
                put("textSize", 18)
                put("lineSpacing", 1.4)
                put("cleanTypography", true)
                put("keepScreenOn", true)
                put("haptics", false)
                put("tapMode", "LEFT_RIGHT")
                put("sort", "RECENT")
                put("readingSpeed", 280)
                put("autoAdvance", false)
            })
            put("days", JSONArray())
            put("books", JSONArray().apply {
                put(JSONObject().apply {
                    put("id", "legacy-1")
                    put("title", "Legacy Book")
                    put("author", "Author")
                    put("format", "TXT")
                    put("fingerprint", "")
                    put("bytes", body.length)
                    put("characters", body.length)
                    put("chapters", 1)
                    put("progress", 0)
                    put("addedAt", 100L)
                    put("openedAt", 100L)
                    put("bookmarks", JSONArray().apply {
                        put(JSONObject().apply {
                            put("id", "bm-legacy")
                            put("offset", 1)
                            put("label", "Mark")
                            put("createdAt", 200L)
                        })
                    })
                })
            })
        }.toString()

        val preview = manager.preview(
            backup(
                "state.json" to legacyJson,
                "books/legacy-1/body.txt" to body,
                "books/legacy-1/index.json" to backupIndex(body.length)
            )
        )
        assertEquals(1, manager.restore(preview, keepSettings = true))
        val restored = store.state.first()
        assertEquals(DisplayMode.DARK, restored.preferences.display)
        assertEquals(TextAlignMode.START, restored.preferences.textAlign)
        assertEquals(0f, restored.preferences.letterSpacingEm, 0.0001f)
        assertFalse(restored.preferences.enhancedClean)
        assertEquals(15, restored.preferences.dailyGoalMinutes)
        assertEquals(36, restored.preferences.autoScrollSpeed)
        val restoredBook = restored.books.single()
        assertFalse(restoredBook.pinned)
        assertFalse(restoredBook.finished)
        assertEquals("", restoredBook.bookmarks.single().note)
    }

    @Test fun previewRejectsInvalidNewOptionalFieldsStrictly() = runBlocking {
        val manager = manager()
        val baseState = LibraryState(
            books = listOf(
                Book(
                    id = "book-1",
                    title = "Book",
                    format = "TXT",
                    bytes = 4,
                    characters = 4,
                    chapters = 1,
                    bookmarks = listOf(Bookmark(id = "bm-1", offset = 1, label = "L", createdAt = 1L, note = "n"))
                )
            )
        )
        val validJson = StateCodec.encode(baseState)
        val cases: List<(JSONObject) -> Unit> = listOf(
            { root -> root.getJSONObject("preferences").put("textAlign", "CENTER") },
            { root -> root.getJSONObject("preferences").put("letterSpacingEm", 0.5) },
            { root -> root.getJSONObject("preferences").put("enhancedClean", "yes") },
            { root -> root.getJSONObject("preferences").put("dailyGoalMinutes", 999) },
            { root -> root.getJSONObject("preferences").put("autoScrollSpeed", 5) },
            { root -> root.getJSONArray("books").getJSONObject(0).put("pinned", "true") },
            { root -> root.getJSONArray("books").getJSONObject(0).put("finished", 1) },
            { root -> root.getJSONArray("books").getJSONObject(0).getJSONArray("bookmarks").getJSONObject(0).put("note", 42) }
        )

        cases.forEachIndexed { idx, mutate ->
            val mutated = JSONObject(validJson).also(mutate).toString()
            try {
                manager.preview(
                    backup(
                        "state.json" to mutated,
                        "books/book-1/body.txt" to "body",
                        "books/book-1/index.json" to backupIndex(4)
                    )
                )
                fail("case $idx must be rejected strictly")
            } catch (error: IllegalArgumentException) {
                assertFalse(error.message.isNullOrBlank())
            }
        }
    }

    @Test fun previewRejectsPathTraversalEntriesAndCorruptZip() = runBlocking {
        val root = temporary.newFolder()
        val manager = manager(root)
        val state = LibraryState(books = listOf(Book("book-1", "Book", format = "TXT", bytes = 4, characters = 4, chapters = 1)))

        listOf("../evil.txt", "books/book-1/../../evil.txt").forEach { unsafeEntry ->
            try {
                manager.preview(
                    backup(
                        "state.json" to StateCodec.encode(state),
                        "books/book-1/body.txt" to "body",
                        "books/book-1/index.json" to backupIndex(4),
                        unsafeEntry to "evil"
                    )
                )
                fail("unsafe entry $unsafeEntry must be rejected")
            } catch (error: IllegalArgumentException) {
                assertFalse(error.message.isNullOrBlank())
            }
        }

        try {
            manager.preview(ByteArrayInputStream("not-a-zip".toByteArray()))
            fail("corrupt zip must be rejected")
        } catch (error: IllegalArgumentException) {
            assertFalse(error.message.isNullOrBlank())
        }
        assertTrue(File(root, ".pending").listFiles().isNullOrEmpty())
    }

    @Test fun previewAndRestoreRejectWhenAvailableSpaceIsInsufficientAndCleanUp() = runBlocking {
        val existingRoot = temporary.newFolder()
        val nestedNonExistent = File(existingRoot, "nested/not/created/yet/library")
        assertTrue(
            "availableBytes should walk up to existing parent directory",
            BackupArchive.availableBytes(nestedNonExistent) > 0L
        )

        val root = temporary.newFolder()
        val store = libraryStore(root)
        val state = LibraryState(books = listOf(Book("book-1", "Book", format = "TXT", bytes = 4, characters = 4, chapters = 1)))
        val archiveBytes = backup(
            "state.json" to StateCodec.encode(state),
            "books/book-1/body.txt" to "body",
            "books/book-1/index.json" to backupIndex(4)
        ).readBytes()

        val lowSpaceManager = BackupManager(root, store) { 1024L }
        try {
            lowSpaceManager.preview(ByteArrayInputStream(archiveBytes))
            fail("preview must fail when available bytes are below reserve")
        } catch (error: IllegalArgumentException) {
            assertFalse(error.message.isNullOrBlank())
        }
        assertTrue(File(root, ".pending").listFiles().isNullOrEmpty())

        var available = 128L * 1024 * 1024
        val dynamicManager = BackupManager(root, store) { available }
        val preview = dynamicManager.preview(ByteArrayInputStream(archiveBytes))
        available = 1024L
        try {
            dynamicManager.restore(preview, keepSettings = false)
            fail("restore must fail when available bytes drop below reserve")
        } catch (error: IllegalArgumentException) {
            assertFalse(error.message.isNullOrBlank())
        } finally {
            dynamicManager.discard(preview)
        }
        assertFalse(File(root, "books/book-1").exists())
        assertTrue(File(root, ".pending").listFiles().isNullOrEmpty())
    }

    @Test fun restoreMergesLargeLibraryWithDuplicatesAndCapsDaysAndPreservesExistingProgress() = runBlocking {
        val root = temporary.newFolder()
        val store = libraryStore(root)
        val manager = BackupManager(root, store)

        val dupBody = "重复书籍正文"
        val dupBytes = dupBody.toByteArray(Charsets.UTF_8)
        val dupHash = sha256(dupBytes)
        val dupDir = File(root, "books/dup-local").apply { assertTrue(mkdirs()) }
        val dupIdx = DocumentBuilder.write(dupBody, dupDir)
        File(dupDir, "source.bin").writeBytes(dupBytes)
        File(dupDir, "source.sha256").writeText(dupHash)
        val dupBook = Book(
            id = "dup-local",
            title = "Local Dup",
            format = "TXT",
            fingerprint = dupHash,
            bytes = dupBytes.size.toLong(),
            characters = dupIdx.length,
            chapters = dupIdx.chapters.size,
            progress = 3
        )

        val collisionLocalBody = "本地碰撞书"
        val collisionLocalBytes = collisionLocalBody.toByteArray(Charsets.UTF_8)
        val collisionLocalHash = sha256(collisionLocalBytes)
        val collisionLocalDir = File(root, "books/shared-id").apply { assertTrue(mkdirs()) }
        val collisionLocalIdx = DocumentBuilder.write(collisionLocalBody, collisionLocalDir)
        File(collisionLocalDir, "source.bin").writeBytes(collisionLocalBytes)
        File(collisionLocalDir, "source.sha256").writeText(collisionLocalHash)
        val collisionLocal = Book(
            id = "shared-id",
            title = "Collision Local",
            format = "TXT",
            fingerprint = collisionLocalHash,
            bytes = collisionLocalBytes.size.toLong(),
            characters = collisionLocalIdx.length,
            chapters = collisionLocalIdx.chapters.size,
            progress = 2
        )

        store.replace(
            LibraryState(
                books = listOf(dupBook, collisionLocal),
                days = listOf(DailyReading("2026-01-01", 60))
            )
        )

        val incomingEntries = mutableListOf<Pair<String, String>>()
        val incomingBooks = mutableListOf<Book>()
        incomingBooks += dupBook.copy(id = "dup-in-backup", progress = 0)
        incomingEntries += "books/dup-in-backup/body.txt" to dupBody
        incomingEntries += "books/dup-in-backup/index.json" to validIndexText(dupBody)
        incomingEntries += "books/dup-in-backup/source.sha256" to dupHash
        incomingEntries += "books/dup-in-backup/source.bin" to dupBody

        val collisionIncomingBody = "备份碰撞新书"
        val collisionIncomingHash = sha256(collisionIncomingBody.toByteArray(Charsets.UTF_8))
        incomingBooks += Book(
            id = "shared-id",
            title = "Collision Incoming",
            format = "TXT",
            fingerprint = collisionIncomingHash,
            bytes = collisionIncomingBody.toByteArray(Charsets.UTF_8).size.toLong(),
            characters = collisionIncomingBody.length,
            chapters = 1
        )
        incomingEntries += "books/shared-id/body.txt" to collisionIncomingBody
        incomingEntries += "books/shared-id/index.json" to validIndexText(collisionIncomingBody)
        incomingEntries += "books/shared-id/source.sha256" to collisionIncomingHash
        incomingEntries += "books/shared-id/source.bin" to collisionIncomingBody

        repeat(15) { i ->
            val id = "batch-$i"
            val text = "Batch book content #$i"
            val bytes = text.toByteArray(Charsets.UTF_8)
            val hash = sha256(bytes)
            incomingBooks += Book(
                id = id,
                title = "Batch $i",
                format = "TXT",
                fingerprint = hash,
                bytes = bytes.size.toLong(),
                characters = text.length,
                chapters = 1
            )
            incomingEntries += "books/$id/body.txt" to text
            incomingEntries += "books/$id/index.json" to backupIndex(text.length)
            incomingEntries += "books/$id/source.sha256" to hash
            incomingEntries += "books/$id/source.bin" to text
        }

        val days = (1..90).map { d ->
            val month = ((d - 1) / 28) + 2
            val dayOfMonth = ((d - 1) % 28) + 1
            DailyReading("2026-%02d-%02d".format(month, dayOfMonth), 100L)
        }
        val incomingState = LibraryState(books = incomingBooks, days = days)
        val preview = manager.preview(
            backup(*((listOf("state.json" to StateCodec.encode(incomingState)) + incomingEntries).toTypedArray()))
        )

        val restoredCount = manager.restore(preview, keepSettings = false)
        assertEquals(16, restoredCount)

        val finalState = store.state.first()
        assertEquals(18, finalState.books.size)
        assertEquals(3, finalState.books.first { it.id == "dup-local" }.progress)
        assertEquals(2, finalState.books.first { it.id == "shared-id" }.progress)
        val renamedCollision = finalState.books.first { it.title == "Collision Incoming" }
        assertTrue(renamedCollision.id != "shared-id")
        assertTrue(File(root, "books/${renamedCollision.id}/body.txt").isFile)
        assertEquals(90, finalState.days.size)
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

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

    private fun validIndexText(body: String): String {
        val dir = temporary.newFolder()
        DocumentBuilder.write(body, dir)
        return File(dir, "index.json").readText()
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
