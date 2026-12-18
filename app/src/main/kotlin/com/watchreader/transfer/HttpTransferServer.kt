package com.watchreader.transfer

import com.watchreader.core.SizeLimitExceeded
import com.watchreader.library.BookStorage
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 局域网传书书架摘要模型，用于向远端浏览器展示与导出/删除控制。
 */
data class TransferBookSummary(
    val id: String,
    val title: String,
    val author: String,
    val format: String,
    val bytes: Long,
    val percent: Int,
    val pinned: Boolean,
    val finished: Boolean
)

/**
 * 局域网双向传书的书架操作抽象，由宿主视图模型挂载实现。
 */
interface TransferLibraryOps {
    fun listBooks(): List<TransferBookSummary> = emptyList()
    fun openBookSource(bookId: String): Pair<String, File>? = null
    suspend fun deleteBook(bookId: String): Boolean = false
}

data class TransferState(val running: Boolean = false, val address: String? = null, val received: Long = 0L, val error: String? = null)

/**
 * 局域网 HTTP 传书服务：支持 128-bit Token 常量时间鉴权、零二次拷贝暂存上传、书架列表/下载/远程删除。
 */
class HttpTransferServer(
    private val staging: File,
    private val libraryOps: TransferLibraryOps = object : TransferLibraryOps {},
    private val onStagedFile: (suspend (String, File) -> Unit)? = null,
    private val onFile: suspend (String, InputStream) -> Unit = { _, _ -> }
) {
    constructor(
        staging: File,
        onFile: suspend (String, InputStream) -> Unit
    ) : this(staging, object : TransferLibraryOps {}, null, onFile)

    private companion object {
        const val MAX_REQUEST_WORKERS = 4
        const val MAX_QUEUED_REQUESTS = 8
        const val PROGRESS_MIN_BYTES = 64L * 1024
        const val PROGRESS_MIN_INTERVAL_MS = 100L
        const val TOKEN_BYTES = 16
        const val IO_BUFFER_SIZE = 32 * 1024
        val bookIdPattern = Regex("[A-Za-z0-9_-]{1,80}")
        val random = SecureRandom()

        fun generateToken(): String {
            val bytes = ByteArray(TOKEN_BYTES)
            random.nextBytes(bytes)
            return bytes.joinToString("") { "%02x".format(it) }
        }

        fun newExecutor(): ExecutorService = ThreadPoolExecutor(
            MAX_REQUEST_WORKERS,
            MAX_REQUEST_WORKERS,
            60L,
            TimeUnit.SECONDS,
            ArrayBlockingQueue(MAX_QUEUED_REQUESTS)
        )
    }

    private val active = AtomicBoolean(false)
    @Volatile
    private var accessToken: String? = null
    private var executor: ExecutorService = newExecutor()
    private var server: ServerSocket? = null
    private var acceptThread: Thread? = null
    private val clients = ConcurrentHashMap.newKeySet<Socket>()

    @Synchronized
    fun start(onState: (TransferState) -> Unit = {}) {
        if (!active.compareAndSet(false, true)) return
        cleanupStagingUploads()
        try {
            if (executor.isShutdown || executor.isTerminated) {
                executor = newExecutor()
            }
            val socket = listOf(8888, 8080, 8989, 9090, 0).asSequence()
                .mapNotNull { runCatching { ServerSocket(it) }.getOrNull() }
                .first()
            server = socket
            val token = generateToken()
            accessToken = token
            val workers = executor
            val address = localAddress()?.let { "http://$it:${socket.localPort}/?token=$token" }
            onState(TransferState(true, address))
            val acceptor = Thread({ accept(socket, workers, address, token, onState) }, "watchreader-transfer-accept")
                .apply { isDaemon = true }
            acceptThread = acceptor
            acceptor.start()
        } catch (error: Throwable) {
            active.set(false)
            accessToken = null
            runCatching { server?.close() }
            server = null
            acceptThread = null
            executor.shutdownNow()
            cleanupStagingUploads()
            throw error
        }
    }

    @Synchronized
    fun stop() {
        active.set(false)
        accessToken = null
        runCatching { server?.close() }
        server = null
        acceptThread = null
        clients.forEach { runCatching { it.close() } }
        clients.clear()
        executor.shutdownNow()
        runCatching { executor.awaitTermination(200, TimeUnit.MILLISECONDS) }
        cleanupStagingUploads()
    }

    private fun accept(
        socket: ServerSocket,
        workers: ExecutorService,
        address: String?,
        token: String,
        onState: (TransferState) -> Unit
    ) {
        while (active.get() && !socket.isClosed) {
            val client = try {
                socket.accept()
            } catch (error: IOException) {
                if (active.get() && !socket.isClosed) onState(TransferState(error = error.message ?: "listener failed"))
                break
            }
            val submitted = synchronized(this) {
                if (!active.get() || server !== socket) {
                    false
                } else {
                    clients.add(client)
                    try {
                        workers.execute {
                            try {
                                handle(client, address, token, onState)
                            } finally {
                                clients.remove(client)
                            }
                        }
                        true
                    } catch (_: RejectedExecutionException) {
                        clients.remove(client)
                        false
                    }
                }
            }
            if (!submitted) {
                runCatching { client.close() }
            }
        }
    }

    private fun handle(socket: Socket, address: String?, expectedToken: String, onState: (TransferState) -> Unit) {
        socket.use {
            try {
                it.soTimeout = 20_000
                val input = BufferedInputStream(it.getInputStream())
                val output = BufferedOutputStream(it.getOutputStream())
                val request = TransferHttpCodec.readHeaders(input)
                if (request.method.isEmpty()) {
                    TransferHttpCodec.respond(output, 400, "bad request")
                    return
                }
                if (!active.get() || accessToken != expectedToken || !TransferHttpCodec.isValidToken(request.token, expectedToken)) {
                    TransferHttpCodec.respond(output, 401, "unauthorized")
                    return
                }
                route(request, input, output, address, expectedToken, onState)
            } catch (_: IOException) {
                // 客户端断开或服务端 stop() 关闭连接时安全结束当前工作线程。
                runCatching { it.close() }
            }
        }
    }

    private fun route(
        request: TransferHttpCodec.Request,
        input: BufferedInputStream,
        output: BufferedOutputStream,
        address: String?,
        expectedToken: String,
        onState: (TransferState) -> Unit
    ) {
        when (request.path) {
            "/" -> when (request.method) {
                "GET" -> TransferHttpCodec.respond(output, 200, TransferWebPage.render(expectedToken), "text/html; charset=utf-8")
                "POST" -> handleUpload(request, input, output, address, onState)
                else -> TransferHttpCodec.respond(output, 405, "method not allowed")
            }
            "/api/books" -> when (request.method) {
                "GET" -> handleListBooks(output)
                "DELETE" -> handleDeleteBook(request, output)
                else -> TransferHttpCodec.respond(output, 405, "method not allowed")
            }
            "/api/books/delete" -> when (request.method) {
                "POST" -> handleDeleteBook(request, output)
                else -> TransferHttpCodec.respond(output, 405, "method not allowed")
            }
            "/api/books/download" -> when (request.method) {
                "GET" -> handleDownloadBook(request, output)
                else -> TransferHttpCodec.respond(output, 405, "method not allowed")
            }
            else -> TransferHttpCodec.respond(output, 404, "not found")
        }
    }

    private fun handleListBooks(output: BufferedOutputStream) {
        val array = JSONArray()
        libraryOps.listBooks().forEach { book ->
            array.put(
                JSONObject().apply {
                    put("id", book.id)
                    put("title", book.title)
                    put("author", book.author)
                    put("format", book.format)
                    put("bytes", book.bytes)
                    put("percent", book.percent)
                    put("pinned", book.pinned)
                    put("finished", book.finished)
                }
            )
        }
        TransferHttpCodec.respond(output, 200, array.toString(), "application/json; charset=utf-8")
    }

    private fun handleDeleteBook(request: TransferHttpCodec.Request, output: BufferedOutputStream) {
        val bookId = request.queryParams["id"]
        if (bookId == null || !bookId.matches(bookIdPattern)) {
            TransferHttpCodec.respond(
                output,
                400,
                JSONObject().put("error", "invalid book id").toString(),
                "application/json; charset=utf-8"
            )
            return
        }
        val deleted = try {
            runBlocking { libraryOps.deleteBook(bookId) }
        } catch (error: Exception) {
            TransferHttpCodec.respond(
                output,
                500,
                JSONObject().put("error", error.message ?: "delete failed").toString(),
                "application/json; charset=utf-8"
            )
            return
        }
        if (deleted) {
            TransferHttpCodec.respond(
                output,
                200,
                JSONObject().put("deleted", true).toString(),
                "application/json; charset=utf-8"
            )
        } else {
            TransferHttpCodec.respond(
                output,
                404,
                JSONObject().put("error", "not found").toString(),
                "application/json; charset=utf-8"
            )
        }
    }

    private fun handleDownloadBook(request: TransferHttpCodec.Request, output: BufferedOutputStream) {
        val bookId = request.queryParams["id"]
        if (bookId == null || !bookId.matches(bookIdPattern)) {
            TransferHttpCodec.respond(output, 400, "invalid book id")
            return
        }
        val resolved = libraryOps.openBookSource(bookId)
        val file = resolved?.second
        if (resolved == null || file == null || !file.isFile) {
            TransferHttpCodec.respond(output, 404, "not found")
            return
        }
        val safeName = TransferHttpCodec.sanitizeDownloadName(resolved.first)
        val disposition = TransferHttpCodec.buildContentDisposition(safeName)
        file.inputStream().buffered().use { source ->
            val headers = "HTTP/1.1 200 OK\r\n" +
                "Content-Type: application/octet-stream\r\n" +
                "Content-Disposition: $disposition\r\n" +
                "Content-Length: ${file.length()}\r\n" +
                "Connection: close\r\n\r\n"
            output.write(headers.toByteArray(Charsets.ISO_8859_1))
            val buffer = ByteArray(IO_BUFFER_SIZE)
            while (true) {
                val read = source.read(buffer)
                if (read < 0) break
                output.write(buffer, 0, read)
            }
            output.flush()
        }
    }

    private fun handleUpload(
        request: TransferHttpCodec.Request,
        input: BufferedInputStream,
        output: BufferedOutputStream,
        address: String?,
        onState: (TransferState) -> Unit
    ) {
        if (request.length > BookStorage.MAX_BYTES) {
            TransferHttpCodec.respond(output, 413, "payload too large")
            return
        }
        val name = request.name
        if (request.length <= 0L || name.isNullOrBlank()) {
            TransferHttpCodec.respond(output, 400, "bad request")
            return
        }
        val tmp = File(staging, "upload-${System.nanoTime()}.tmp").apply { parentFile?.mkdirs() }
        try {
            var lastReportedBytes = 0L
            var lastReportedAt = System.currentTimeMillis()
            tmp.outputStream().use { file ->
                TransferHttpCodec.copyExactly(input, file, request.length) { total ->
                    val now = System.currentTimeMillis()
                    val shouldReport = total == request.length ||
                        (total - lastReportedBytes >= PROGRESS_MIN_BYTES) ||
                        (now - lastReportedAt >= PROGRESS_MIN_INTERVAL_MS)
                    if (shouldReport) {
                        lastReportedBytes = total
                        lastReportedAt = now
                        onState(TransferState(true, address, received = total))
                    }
                }
            }
            val stagedHandler = onStagedFile
            if (stagedHandler != null) {
                runBlocking { stagedHandler(name, tmp) }
            } else {
                tmp.inputStream().use { file -> runBlocking { onFile(name, file) } }
            }
            TransferHttpCodec.respond(output, 201, "uploaded")
        } catch (error: SizeLimitExceeded) {
            TransferHttpCodec.respond(output, 413, error.message ?: "payload too large")
        } catch (error: IllegalArgumentException) {
            TransferHttpCodec.respond(output, 400, error.message ?: "bad request")
        } catch (error: Exception) {
            TransferHttpCodec.respond(output, 500, error.message ?: "upload failed")
        } finally {
            if (tmp.exists()) {
                tmp.delete()
            }
        }
    }

    private fun cleanupStagingUploads() {
        if (!staging.isDirectory) return
        staging.listFiles()?.forEach { file ->
            if (file.isFile && file.name.startsWith("upload-") && (file.name.endsWith(".tmp") || file.name.endsWith(".pending"))) {
                file.delete()
            }
        }
    }

    private fun localAddress(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?.hostAddress
    }.getOrNull()
}
