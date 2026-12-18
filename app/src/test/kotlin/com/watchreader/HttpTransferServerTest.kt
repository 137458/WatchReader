package com.watchreader

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.watchreader.app.ForegroundTransferBinding
import com.watchreader.library.BookStorage
import com.watchreader.transfer.HttpTransferServer
import com.watchreader.transfer.TransferState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.URI
import java.net.Socket
import java.net.InetSocketAddress
import java.util.Collections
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
