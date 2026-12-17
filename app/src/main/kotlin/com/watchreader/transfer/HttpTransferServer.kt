package com.watchreader.transfer

import com.watchreader.library.BookStorage
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

data class TransferState(val running: Boolean = false, val address: String? = null, val received: Long = 0L, val error: String? = null)

class HttpTransferServer(private val staging: File, private val onFile: suspend (String, java.io.InputStream) -> Unit) {
    private companion object {
        const val MAX_HEADER_BYTES = 16 * 1024
        const val MAX_REQUEST_WORKERS = 4
        const val MAX_QUEUED_REQUESTS = 8

        fun newExecutor(): ExecutorService = ThreadPoolExecutor(
            MAX_REQUEST_WORKERS,
            MAX_REQUEST_WORKERS,
            60L,
            TimeUnit.SECONDS,
            ArrayBlockingQueue(MAX_QUEUED_REQUESTS)
        )
    }

    private val active = AtomicBoolean(false)
    private var executor: ExecutorService = newExecutor()
    private var server: ServerSocket? = null
    private var acceptThread: Thread? = null
    private val clients = ConcurrentHashMap.newKeySet<Socket>()

    @Synchronized
    fun start(onState: (TransferState) -> Unit = {}) {
        if (!active.compareAndSet(false, true)) return
        try {
            if (executor.isShutdown || executor.isTerminated) {
                executor = newExecutor()
            }
            val socket = listOf(8888, 8080, 8989, 9090, 0).asSequence().mapNotNull { runCatching { ServerSocket(it) }.getOrNull() }.first()
            server = socket
            val workers = executor
            val address = localAddress()?.let { "http://$it:${socket.localPort}" }
            onState(TransferState(true, address))
            val acceptor = Thread({ accept(socket, workers, address, onState) }, "watchreader-transfer-accept").apply { isDaemon = true }
            acceptThread = acceptor
            acceptor.start()
        } catch (error: Throwable) {
            active.set(false)
            runCatching { server?.close() }
            server = null
            acceptThread = null
            executor.shutdownNow()
            throw error
        }
    }

    @Synchronized
    fun stop() {
        active.set(false)
        runCatching { server?.close() }
        server = null
        acceptThread = null
        clients.forEach { runCatching { it.close() } }
        clients.clear()
        executor.shutdownNow()
    }

    private fun accept(socket: ServerSocket, workers: ExecutorService, address: String?, onState: (TransferState) -> Unit) {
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
                                handle(client, address, onState)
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

    private fun handle(socket: Socket, address: String?, onState: (TransferState) -> Unit) {
        socket.use {
            it.soTimeout = 20_000
            val input = BufferedInputStream(it.getInputStream())
            val output = BufferedOutputStream(it.getOutputStream())
            val request = readHeaders(input)
            if (request.method == "GET") { respond(output, 200, page(), "text/html; charset=utf-8"); return }
            if (request.method != "POST" || request.length !in 1..BookStorage.MAX_BYTES || request.name.isNullOrBlank()) { respond(output, 400, "bad request"); return }
            val tmp = File(staging, "upload-${System.nanoTime()}.tmp").apply { parentFile?.mkdirs() }
            try {
                tmp.outputStream().use { file -> copyExactly(input, file, request.length) { onState(TransferState(true, address, received = it)) } }
                tmp.inputStream().use { file -> kotlinx.coroutines.runBlocking { onFile(request.name, file) } }
                respond(output, 201, "uploaded")
            } catch (error: Exception) { tmp.delete(); respond(output, 400, error.message ?: "upload failed") } finally { tmp.delete() }
        }
    }

    private fun readHeaders(input: BufferedInputStream): Request {
        val bytes = java.io.ByteArrayOutputStream()
        var terminatorMatched = 0
        var complete = false
        while (bytes.size() < MAX_HEADER_BYTES) {
            val value = input.read()
            if (value < 0) break
            bytes.write(value)
            terminatorMatched = when {
                value == HEADER_TERMINATOR[terminatorMatched] -> terminatorMatched + 1
                value == HEADER_TERMINATOR[0] -> 1
                else -> 0
            }
            if (terminatorMatched == HEADER_TERMINATOR.size) {
                complete = true
                break
            }
        }
        if (!complete) return Request("", -1, null)
        val lines = bytes.toString(Charsets.ISO_8859_1).split("\r\n")
        val first = lines.firstOrNull()?.split(' ').orEmpty()
        val headers = lines.drop(1).mapNotNull { line -> line.indexOf(':').takeIf { it > 0 }?.let { line.substring(0, it).lowercase() to line.substring(it + 1).trim() } }.toMap()
        val name = headers["x-filename"]
            ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }
            ?.takeIf { it.length in 1..160 && it != "." && it != ".." && it.none { char -> char == '/' || char == '\\' || char.isISOControl() } }
        return Request(first.getOrNull(0).orEmpty(), headers["content-length"]?.toLongOrNull() ?: -1, name)
    }

    private val HEADER_TERMINATOR = intArrayOf(13, 10, 13, 10)

    private fun copyExactly(input: java.io.InputStream, output: java.io.OutputStream, length: Long, progress: (Long) -> Unit) {
        val buffer = ByteArray(32 * 1024); var total = 0L
        while (total < length) { val n = input.read(buffer, 0, minOf(buffer.size.toLong(), length - total).toInt()); require(n > 0) { "request truncated" }; output.write(buffer, 0, n); total += n; progress(total) }
    }

    private fun respond(output: BufferedOutputStream, code: Int, body: String, contentType: String = "text/plain; charset=utf-8") {
        val bytes = body.toByteArray(Charsets.UTF_8)
        output.write("HTTP/1.1 $code OK\r\nContent-Type: $contentType\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
        output.write(bytes)
        output.flush()
    }

    private fun page() = """<!doctype html>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width">
<title>WatchReader</title>
<input id="file" type="file">
<button id="upload" type="button">上传</button>
<output id="status"></output>
<script>
const fileInput = document.getElementById("file");
const status = document.getElementById("status");
document.getElementById("upload").addEventListener("click", async () => {
  const file = fileInput.files[0];
  if (!file) { status.textContent = "请选择文件"; return; }
  status.textContent = "正在上传";
  try {
    const response = await fetch("/", {
      method: "POST",
      headers: { "X-Filename": encodeURIComponent(file.name) },
      body: file
    });
    status.textContent = response.ok ? "上传完成" : await response.text();
  } catch (_) {
    status.textContent = "上传失败";
  }
});
</script>"""
    private fun localAddress(): String? = runCatching { NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }?.hostAddress }.getOrNull()
    private data class Request(val method: String, val length: Long, val name: String?)
}
