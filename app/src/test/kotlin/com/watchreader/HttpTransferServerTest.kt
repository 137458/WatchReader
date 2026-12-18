package com.watchreader

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.watchreader.app.ForegroundTransferBinding
import com.watchreader.library.BookStorage
import com.watchreader.transfer.HttpTransferServer
import com.watchreader.transfer.TransferBookSummary
import com.watchreader.transfer.TransferLibraryOps
import com.watchreader.transfer.TransferState
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URI
import java.net.Socket
import java.net.InetSocketAddress
import java.util.Collections
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

class HttpTransferServerTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun stoppedServerCanBeStartedAgain() {
        val server = HttpTransferServer(temporaryFolder.newFolder("staging")) { _, _ -> }
        try {
            val first = start(server)
            assertTrue(request(first).startsWith("HTTP/1.1 200 "))
            server.stop()
            val second = start(server)
            assertTrue(request(second).startsWith("HTTP/1.1 200 "))
        } finally {
            server.stop()
        }
    }

    @Test
    fun browserPageProvidesAFileUploadControl() {
        val server = HttpTransferServer(temporaryFolder.newFolder("page")) { _, _ -> }
        try {
            val state = start(server)
            val response = request(state)

            assertTrue(response.startsWith("HTTP/1.1 200 OK"))
            assertTrue(response.contains("Content-Type: text/html; charset=utf-8", ignoreCase = true))
            assertTrue(response.contains("id=\"file\""))
            assertTrue(response.contains("type=\"file\""))
            assertTrue(response.contains("multiple"))
            assertTrue(response.contains("accept="))
            assertTrue(response.contains("X-Filename"))
            assertTrue(response.contains("<progress"))
        } finally {
            server.stop()
        }
    }

    @Test
    fun uploadAcceptsUtf8UrlEncodedFilename() {
        val receivedName = AtomicReference<String?>()
        val server = HttpTransferServer(temporaryFolder.newFolder("unicode")) { name, _ -> receivedName.set(name) }
        try {
            val state = start(server)
            val response = upload(state, "%E4%B9%A6%E4%B9%A6.txt", "text")

            assertTrue(response.startsWith("HTTP/1.1 201 "))
            assertEquals("书书.txt", receivedName.get())
        } finally {
            server.stop()
        }
    }

    @Test
    fun uploadProgressKeepsTheServerAddress() {
        val latestState = AtomicReference(TransferState())
        val server = HttpTransferServer(temporaryFolder.newFolder("progress-address")) { _, _ -> }
        try {
            server.start { latestState.set(it) }
            val startedState = latestState.get()
            assertTrue("server should publish a reachable address", startedState.address != null)

            val response = upload(startedState, "book.txt", "payload")
            val progressState = latestState.get()

            assertTrue(response.startsWith("HTTP/1.1 201 "))
            assertEquals(startedState.address, progressState.address)
            assertEquals("upload progress should be reported", 7L, progressState.received)
            assertTrue(progressState.running)
        } finally {
            server.stop()
        }
    }

    @Test
    fun rejectsRequestHeadersThatEndBeforeTheHeaderTerminator() {
        val server = HttpTransferServer(temporaryFolder.newFolder("incomplete")) { _, _ -> }
        try {
            val state = start(server)
            val uri = URI(state.address)
            val responseLine = Socket(uri.host, uri.port).use { socket ->
                socket.getOutputStream().write("GET / HTTP/1.1\r\nHost: localhost\r\n".toByteArray())
                socket.getOutputStream().flush()
                socket.shutdownOutput()
                socket.getInputStream().bufferedReader().readLine().orEmpty()
            }

            assertTrue(responseLine.startsWith("HTTP/1.1 400 "))
        } finally {
            server.stop()
        }
    }

    @Test
    fun closesConnectionsBeyondTheBoundedWorkerQueue() {
        val server = HttpTransferServer(temporaryFolder.newFolder("concurrency")) { _, _ -> }
        val sockets = ArrayList<Socket>()
        try {
            val state = start(server)
            val uri = URI(state.address)
            repeat(13) {
                sockets += Socket(uri.host, uri.port).apply {
                    soTimeout = 2_000
                    getOutputStream().write("GET / HTTP/1.1\r\nHost:".toByteArray())
                    getOutputStream().flush()
                }
            }

            assertEquals(-1, sockets.last().getInputStream().read())
        } finally {
            sockets.forEach { runCatching { it.close() } }
            server.stop()
        }
    }

    @Test
    fun stoppingForegroundLifecycleClosesTheListener() {
        val owner = TestLifecycleOwner()
        val server = HttpTransferServer(temporaryFolder.newFolder("background")) { _, _ -> }
        val state = start(server)
        var notified = false
        val binding = ForegroundTransferBinding(owner, server) { notified = true }
        try {
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_START)
            owner.registry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)

            assertTrue(notified)
            val uri = URI(state.address)
            val connected = runCatching {
                Socket().use { it.connect(InetSocketAddress(uri.host, uri.port), 300) }
                true
            }.getOrDefault(false)
            assertFalse("listener must close when the activity stops", connected)
        } finally {
            binding.dispose()
        }
    }

    @Test
    fun rejectsRequestsWithoutValidTokenWith401() {
        val server = HttpTransferServer(temporaryFolder.newFolder("auth")) { _, _ -> }
        try {
            val state = start(server)
            val uri = URI(state.address)
            assertTrue("address must contain token query", uri.rawQuery?.contains("token=") == true)

            val noTokenGet = rawRequest(uri, "GET / HTTP/1.1\r\nHost: localhost\r\n\r\n")
            assertTrue(noTokenGet.startsWith("HTTP/1.1 401 Unauthorized"))

            val wrongTokenGet = rawRequest(uri, "GET /?token=invalid-token HTTP/1.1\r\nHost: localhost\r\n\r\n")
            assertTrue(wrongTokenGet.startsWith("HTTP/1.1 401 Unauthorized"))

            val noTokenPost = rawRequest(
                uri,
                "POST / HTTP/1.1\r\nHost: localhost\r\nX-Filename: book.txt\r\nContent-Length: 4\r\n\r\ntest"
            )
            assertTrue(noTokenPost.startsWith("HTTP/1.1 401 Unauthorized"))
        } finally {
            server.stop()
        }
    }

    @Test
    fun returnsStandardHttpStatusReasonPhrases() {
        val server = HttpTransferServer(temporaryFolder.newFolder("status")) { _, _ -> }
        try {
            val state = start(server)
            val uri = URI(state.address)
            val query = uri.rawQuery ?: ""

            assertTrue(rawRequest(uri, "GET /?$query HTTP/1.1\r\nHost: localhost\r\n\r\n").startsWith("HTTP/1.1 200 OK"))
            assertTrue(
                rawRequest(
                    uri,
                    "POST /?$query HTTP/1.1\r\nHost: localhost\r\nX-Filename: ok.txt\r\nContent-Length: 2\r\n\r\nhi"
                ).startsWith("HTTP/1.1 201 Created")
            )
            assertTrue(rawRequest(uri, "GET /missing?$query HTTP/1.1\r\nHost: localhost\r\n\r\n").startsWith("HTTP/1.1 404 Not Found"))
            assertTrue(rawRequest(uri, "DELETE /?$query HTTP/1.1\r\nHost: localhost\r\n\r\n").startsWith("HTTP/1.1 405 Method Not Allowed"))
            assertTrue(
                rawRequest(
                    uri,
                    "POST /?$query HTTP/1.1\r\nHost: localhost\r\nX-Filename: huge.txt\r\nContent-Length: ${BookStorage.MAX_BYTES + 1}\r\n\r\n"
                ).startsWith("HTTP/1.1 413 Payload Too Large")
            )
        } finally {
            server.stop()
        }
    }

    @Test
    fun throttlesUploadProgressUpdatesAndAlwaysReportsFinalBytes() {
        val states = Collections.synchronizedList(ArrayList<TransferState>())
        val server = HttpTransferServer(temporaryFolder.newFolder("throttle")) { _, _ -> }
        try {
            server.start { states += it }
            val started = states.last()
            val payloadSize = 256 * 1024
            val payload = ByteArray(payloadSize) { 'a'.code.toByte() }
            val uri = URI(started.address)
            val pathWithQuery = buildString {
                append(uri.rawPath.ifEmpty { "/" })
                if (!uri.rawQuery.isNullOrEmpty()) append("?").append(uri.rawQuery)
            }
            val response = Socket(uri.host, uri.port).use { socket ->
                socket.getOutputStream().write(
                    "POST $pathWithQuery HTTP/1.1\r\nHost: localhost\r\nX-Filename: big.txt\r\nContent-Length: $payloadSize\r\n\r\n".toByteArray()
                )
                socket.getOutputStream().write(payload)
                socket.getOutputStream().flush()
                socket.getInputStream().bufferedReader().readText()
            }

            assertTrue(response.startsWith("HTTP/1.1 201 Created"))
            val progressStates = states.filter { it.received > 0L }
            assertTrue("progress must be reported", progressStates.isNotEmpty())
            assertTrue(
                "progress updates should be throttled (got ${progressStates.size})",
                progressStates.size <= 5
            )
            assertEquals(payloadSize.toLong(), progressStates.last().received)
        } finally {
            server.stop()
        }
    }

    @Test
    fun apiBooksEndpointsEnforceTokenAndSupportListDownloadDeleteAndSecurity() {
        val booksDir = temporaryFolder.newFolder("books-src")
        val file1Bytes = "EPUB_BINARY_\u0000\u0001_CONTENT".toByteArray(Charsets.ISO_8859_1)
        val file1 = File(booksDir, "b1.epub").apply { writeBytes(file1Bytes) }
        val file2 = File(booksDir, "b2.txt").apply { writeText("第二本书内容") }

        val bookList = CopyOnWriteArrayList(
            listOf(
                TransferBookSummary("book_1", "书名\"一\"", "作者甲", "EPUB", file1Bytes.size.toLong(), 42, true, false),
                TransferBookSummary("book-2", "第二本", "作者乙", "TXT", file2.length(), 100, false, true)
            )
        )
        val openCalls = CopyOnWriteArrayList<String>()
        val ops = object : TransferLibraryOps {
            override fun listBooks(): List<TransferBookSummary> = bookList.toList()
            override fun openBookSource(bookId: String): Pair<String, File>? {
                openCalls += bookId
                return when (bookId) {
                    "book_1" -> "海边\"一\"\r\n.epub" to file1
                    "book-2" -> "第二本.txt" to file2
                    else -> null
                }
            }

            override suspend fun deleteBook(bookId: String): Boolean {
                val removed = bookList.removeIf { it.id == bookId }
                return removed
            }
        }
        val server = HttpTransferServer(temporaryFolder.newFolder("api-staging"), ops)
        try {
            val state = start(server)
            val uri = URI(state.address)
            val token = uri.rawQuery!!.substringAfter("token=")

            assertTrue(rawRequest(uri, "GET /api/books HTTP/1.1\r\nHost: localhost\r\n\r\n").startsWith("HTTP/1.1 401 "))
            assertTrue(rawRequest(uri, "GET /api/books?token=bad HTTP/1.1\r\nHost: localhost\r\n\r\n").startsWith("HTTP/1.1 401 "))
            assertTrue(rawRequest(uri, "GET /api/books/download?id=book_1 HTTP/1.1\r\nHost: localhost\r\n\r\n").startsWith("HTTP/1.1 401 "))
            assertTrue(rawRequest(uri, "DELETE /api/books?id=book_1 HTTP/1.1\r\nHost: localhost\r\n\r\n").startsWith("HTTP/1.1 401 "))
            assertTrue(rawRequest(uri, "POST /api/books/delete?id=book_1 HTTP/1.1\r\nHost: localhost\r\n\r\n").startsWith("HTTP/1.1 401 "))

            val listResp = httpCall(uri, "GET /api/books HTTP/1.1\r\nHost: localhost\r\nAuthorization: Bearer $token\r\n\r\n")
            assertEquals(200, listResp.code)
            assertTrue(listResp.headers["content-type"]?.contains("application/json", ignoreCase = true) == true)
            val array = JSONArray(String(listResp.body, Charsets.UTF_8))
            assertEquals(2, array.length())
            val firstJson = array.getJSONObject(0)
            assertEquals("book_1", firstJson.getString("id"))
            assertEquals("书名\"一\"", firstJson.getString("title"))
            assertEquals("作者甲", firstJson.getString("author"))
            assertEquals("EPUB", firstJson.getString("format"))
            assertEquals(file1Bytes.size.toLong(), firstJson.getLong("bytes"))
            assertEquals(42, firstJson.getInt("percent"))
            assertTrue(firstJson.getBoolean("pinned"))
            assertFalse(firstJson.getBoolean("finished"))

            val dlResp = httpCall(uri, "GET /api/books/download?id=book_1 HTTP/1.1\r\nHost: localhost\r\nX-Transfer-Token: $token\r\n\r\n")
            assertEquals(200, dlResp.code)
            assertEquals("application/octet-stream", dlResp.headers["content-type"])
            val disposition = dlResp.headers["content-disposition"].orEmpty()
            assertTrue("Content-Disposition must be attachment: $disposition", disposition.startsWith("attachment;"))
            assertTrue("Content-Disposition must include UTF-8 filename*: $disposition", disposition.contains("filename*=UTF-8''"))
            assertFalse("Content-Disposition must strip control characters", disposition.contains('\r') || disposition.contains('\n'))
            assertArrayEquals(file1Bytes, dlResp.body)

            assertEquals(404, httpCall(uri, "GET /api/books/download?id=missing&token=$token HTTP/1.1\r\nHost: localhost\r\n\r\n").code)
            assertEquals(400, httpCall(uri, "GET /api/books/download?id=../etc/passwd&token=$token HTTP/1.1\r\nHost: localhost\r\n\r\n").code)
            assertFalse("traversal bookId must not reach libraryOps", openCalls.contains("../etc/passwd"))

            assertEquals(405, httpCall(uri, "POST /api/books?token=$token HTTP/1.1\r\nHost: localhost\r\nContent-Length: 0\r\n\r\n").code)
            assertEquals(405, httpCall(uri, "DELETE /api/books/download?id=book_1&token=$token HTTP/1.1\r\nHost: localhost\r\n\r\n").code)

            val delResp = httpCall(uri, "DELETE /api/books?id=book_1&token=$token HTTP/1.1\r\nHost: localhost\r\n\r\n")
            assertEquals(200, delResp.code)
            assertTrue(JSONObject(String(delResp.body, Charsets.UTF_8)).getBoolean("deleted"))
            assertEquals(404, httpCall(uri, "DELETE /api/books?id=book_1&token=$token HTTP/1.1\r\nHost: localhost\r\n\r\n").code)

            val postDelResp = httpCall(uri, "POST /api/books/delete?id=book-2&token=$token HTTP/1.1\r\nHost: localhost\r\nContent-Length: 0\r\n\r\n")
            assertEquals(200, postDelResp.code)
            assertTrue(JSONObject(String(postDelResp.body, Charsets.UTF_8)).getBoolean("deleted"))
            assertEquals(404, httpCall(uri, "POST /api/books/delete?id=book-2&token=$token HTTP/1.1\r\nHost: localhost\r\nContent-Length: 0\r\n\r\n").code)
        } finally {
            server.stop()
        }
    }

    @Test
    fun stagedUploadTransfersFileDirectlyAndCleansTmpOnFailureOrStop() {
        val staging = temporaryFolder.newFolder("staged-upload")
        val movedDir = temporaryFolder.newFolder("moved-target")
        val failNext = AtomicBoolean(false)
        val received = AtomicReference<ByteArray?>()
        val server = HttpTransferServer(
            staging = staging,
            onStagedFile = { name, file ->
                if (failNext.get()) error("staged import failed")
                assertTrue(file.isFile)
                received.set(file.readBytes())
                val dst = File(movedDir, name)
                assertTrue(file.renameTo(dst))
            }
        )
        try {
            val state = start(server)
            val uri = URI(state.address)
            val okResponse = upload(state, "direct.txt", "zero-copy-body")
            assertTrue(okResponse.startsWith("HTTP/1.1 201 "))
            assertEquals("zero-copy-body", String(received.get()!!, Charsets.UTF_8))
            assertTrue(File(movedDir, "direct.txt").isFile)
            assertTrue(staging.listFiles().isNullOrEmpty())

            failNext.set(true)
            val failResponse = upload(state, "boom.txt", "fail-body")
            assertTrue(failResponse.startsWith("HTTP/1.1 500 "))
            assertTrue("failed upload must leave no tmp files", staging.listFiles().isNullOrEmpty())

            val pathWithQuery = "${uri.rawPath.ifEmpty { "/" }}?${uri.rawQuery}"
            Socket(uri.host, uri.port).use { socket ->
                socket.getOutputStream().write(
                    "POST $pathWithQuery HTTP/1.1\r\nHost: localhost\r\nX-Filename: cut.txt\r\nContent-Length: 100\r\n\r\npartial".toByteArray()
                )
                socket.getOutputStream().flush()
                socket.shutdownOutput()
                socket.getInputStream().readBytes()
            }
            assertTrue("truncated upload must leave no tmp files", staging.listFiles().isNullOrEmpty())

            val orphanTmp = File(staging, "upload-orphan-123.tmp").apply { writeText("leftover") }
            val keepDir = File(staging, "restore-keep").apply { mkdirs() }
            val keepFile = File(keepDir, "important.txt").apply { writeText("keep") }
            assertTrue(orphanTmp.isFile)

            server.stop()

            assertFalse("stop() must clean up leftover upload-*.tmp files", orphanTmp.exists())
            assertTrue("stop() must not delete unrelated directories in staging", keepFile.isFile)
        } finally {
            server.stop()
        }
    }

    @Test
    fun browserPageIncludesLibraryManagementAndCancelUploadControls() {
        val server = HttpTransferServer(temporaryFolder.newFolder("page-ui")) { _, _ -> }
        try {
            val state = start(server)
            val response = request(state)

            assertTrue(response.startsWith("HTTP/1.1 200 OK"))
            assertTrue(response.contains("/api/books"))
            assertTrue(response.contains("/api/books/download"))
            assertTrue(response.contains("abort()", ignoreCase = false))
            assertTrue(response.contains("DELETE"))
        } finally {
            server.stop()
        }
    }

    private data class HttpResponse(val code: Int, val headers: Map<String, String>, val body: ByteArray)

    private fun httpCall(uri: URI, raw: String): HttpResponse {
        val bytes = Socket(uri.host, uri.port).use { socket ->
            socket.getOutputStream().write(raw.toByteArray(Charsets.UTF_8))
            socket.getOutputStream().flush()
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            val input = socket.getInputStream()
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
            }
            out.toByteArray()
        }
        val marker = "\r\n\r\n".toByteArray(Charsets.ISO_8859_1)
        var splitAt = -1
        for (i in 0..(bytes.size - marker.size)) {
            if (bytes[i] == marker[0] && bytes[i + 1] == marker[1] && bytes[i + 2] == marker[2] && bytes[i + 3] == marker[3]) {
                splitAt = i
                break
            }
        }
        assertTrue("HTTP response must contain header terminator", splitAt > 0)
        val headerLines = String(bytes, 0, splitAt, Charsets.ISO_8859_1).split("\r\n")
        val code = headerLines.first().split(' ').getOrNull(1)?.toInt() ?: -1
        val headers = headerLines.drop(1).mapNotNull { line ->
            val idx = line.indexOf(':')
            if (idx <= 0) null else line.substring(0, idx).trim().lowercase() to line.substring(idx + 1).trim()
        }.toMap()
        val body = bytes.copyOfRange(splitAt + marker.size, bytes.size)
        return HttpResponse(code, headers, body)
    }

    private fun start(server: HttpTransferServer): TransferState {
        var state = TransferState()
        server.start { state = it }
        assertTrue("server should publish a reachable address", state.address != null)
        return state
    }

    private fun request(state: TransferState): String {
        val uri = URI(state.address)
        val pathWithQuery = buildString {
            append(uri.rawPath.ifEmpty { "/" })
            if (!uri.rawQuery.isNullOrEmpty()) append("?").append(uri.rawQuery)
        }
        return rawRequest(uri, "GET $pathWithQuery HTTP/1.1\r\nHost: localhost\r\n\r\n")
    }

    private fun upload(state: TransferState, filename: String, body: String): String {
        val uri = URI(state.address)
        val pathWithQuery = buildString {
            append(uri.rawPath.ifEmpty { "/" })
            if (!uri.rawQuery.isNullOrEmpty()) append("?").append(uri.rawQuery)
        }
        return Socket(uri.host, uri.port).use { socket ->
            val bytes = body.toByteArray()
            socket.getOutputStream().write(
                "POST $pathWithQuery HTTP/1.1\r\nHost: localhost\r\nX-Filename: $filename\r\nContent-Length: ${bytes.size}\r\n\r\n".toByteArray()
            )
            socket.getOutputStream().write(bytes)
            socket.getOutputStream().flush()
            socket.getInputStream().bufferedReader().readText()
        }
    }

    private fun rawRequest(uri: URI, raw: String): String {
        return Socket(uri.host, uri.port).use { socket ->
            socket.getOutputStream().write(raw.toByteArray())
            socket.getOutputStream().flush()
            socket.getInputStream().bufferedReader().readText()
        }
    }

    private class TestLifecycleOwner : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this)
        override val lifecycle: Lifecycle get() = registry
    }
}
