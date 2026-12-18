package com.watchreader.transfer

import com.watchreader.core.SizeLimitExceeded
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
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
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
        const val PROGRESS_MIN_BYTES = 64L * 1024
        const val PROGRESS_MIN_INTERVAL_MS = 100L
        const val TOKEN_BYTES = 16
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
        try {
            if (executor.isShutdown || executor.isTerminated) {
                executor = newExecutor()
            }
            val socket = listOf(8888, 8080, 8989, 9090, 0).asSequence().mapNotNull { runCatching { ServerSocket(it) }.getOrNull() }.first()
            server = socket
            val token = generateToken()
            accessToken = token
            val workers = executor
            val address = localAddress()?.let { "http://$it:${socket.localPort}/?token=$token" }
            onState(TransferState(true, address))
            val acceptor = Thread({ accept(socket, workers, address, token, onState) }, "watchreader-transfer-accept").apply { isDaemon = true }
            acceptThread = acceptor
            acceptor.start()
        } catch (error: Throwable) {
            active.set(false)
            accessToken = null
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
        accessToken = null
        runCatching { server?.close() }
        server = null
        acceptThread = null
        clients.forEach { runCatching { it.close() } }
        clients.clear()
        executor.shutdownNow()
    }

    private fun accept(socket: ServerSocket, workers: ExecutorService, address: String?, token: String, onState: (TransferState) -> Unit) {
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
            it.soTimeout = 20_000
            val input = BufferedInputStream(it.getInputStream())
            val output = BufferedOutputStream(it.getOutputStream())
            val request = readHeaders(input)
            if (request.method.isEmpty()) {
                respond(output, 400, "bad request")
                return
            }
            if (!active.get() || accessToken != expectedToken || !isValidToken(request.token, expectedToken)) {
                respond(output, 401, "unauthorized")
                return
            }
            if (request.path != "/") {
                respond(output, 404, "not found")
                return
            }
            if (request.method == "GET") {
                respond(output, 200, page(expectedToken), "text/html; charset=utf-8")
                return
            }
            if (request.method != "POST") {
                respond(output, 405, "method not allowed")
                return
            }
            if (request.length > BookStorage.MAX_BYTES) {
                respond(output, 413, "payload too large")
                return
            }
            if (request.length <= 0L || request.name.isNullOrBlank()) {
                respond(output, 400, "bad request")
                return
            }
            val tmp = File(staging, "upload-${System.nanoTime()}.tmp").apply { parentFile?.mkdirs() }
            try {
                var lastReportedBytes = 0L
                var lastReportedAt = System.currentTimeMillis()
                tmp.outputStream().use { file ->
                    copyExactly(input, file, request.length) { total ->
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
                tmp.inputStream().use { file -> kotlinx.coroutines.runBlocking { onFile(request.name, file) } }
                respond(output, 201, "uploaded")
            } catch (error: SizeLimitExceeded) {
                respond(output, 413, error.message ?: "payload too large")
            } catch (error: IllegalArgumentException) {
                respond(output, 400, error.message ?: "bad request")
            } catch (error: Exception) {
                respond(output, 500, error.message ?: "upload failed")
            } finally {
                tmp.delete()
            }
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
        if (!complete) return Request("", "", null, -1, null)
        val lines = String(bytes.toByteArray(), Charsets.ISO_8859_1).split("\r\n")
        val first = lines.firstOrNull()?.split(' ').orEmpty()
        val rawTarget = first.getOrNull(1).orEmpty()
        val qIndex = rawTarget.indexOf('?')
        val path = if (qIndex >= 0) rawTarget.substring(0, qIndex) else rawTarget
        val query = if (qIndex >= 0) rawTarget.substring(qIndex + 1) else ""
        val queryToken = query.split('&')
            .mapNotNull { part ->
                val eq = part.indexOf('=')
                if (eq <= 0) null
                else part.substring(0, eq) to runCatching { URLDecoder.decode(part.substring(eq + 1), "UTF-8") }.getOrNull()
            }
            .firstOrNull { it.first == "token" }
            ?.second
        val headers = lines.drop(1).mapNotNull { line -> line.indexOf(':').takeIf { it > 0 }?.let { line.substring(0, it).lowercase() to line.substring(it + 1).trim() } }.toMap()
        val headerToken = headers["x-transfer-token"]
            ?: headers["authorization"]?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }?.substring(7)?.trim()
        val name = headers["x-filename"]
            ?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }
            ?.takeIf { it.length in 1..160 && it != "." && it != ".." && it.none { char -> char == '/' || char == '\\' || char.isISOControl() } }
        return Request(
            method = first.getOrNull(0).orEmpty(),
            path = path,
            token = queryToken ?: headerToken,
            length = headers["content-length"]?.toLongOrNull() ?: -1,
            name = name
        )
    }

    private fun isValidToken(provided: String?, expected: String): Boolean {
        if (provided.isNullOrEmpty()) return false
        return MessageDigest.isEqual(
            provided.toByteArray(Charsets.UTF_8),
            expected.toByteArray(Charsets.UTF_8)
        )
    }

    private val HEADER_TERMINATOR = intArrayOf(13, 10, 13, 10)

    private fun copyExactly(input: java.io.InputStream, output: java.io.OutputStream, length: Long, progress: (Long) -> Unit) {
        val buffer = ByteArray(32 * 1024); var total = 0L
        while (total < length) { val n = input.read(buffer, 0, minOf(buffer.size.toLong(), length - total).toInt()); require(n > 0) { "request truncated" }; output.write(buffer, 0, n); total += n; progress(total) }
    }

    private fun respond(output: BufferedOutputStream, code: Int, body: String, contentType: String = "text/plain; charset=utf-8") {
        val bytes = body.toByteArray(Charsets.UTF_8)
        output.write("HTTP/1.1 $code ${reasonPhrase(code)}\r\nContent-Type: $contentType\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
        output.write(bytes)
        output.flush()
    }

    private fun reasonPhrase(code: Int): String = when (code) {
        200 -> "OK"
        201 -> "Created"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        404 -> "Not Found"
        405 -> "Method Not Allowed"
        413 -> "Payload Too Large"
        500 -> "Internal Server Error"
        else -> "Error"
    }

    private fun page(token: String) = """<!doctype html>
<html lang="zh-CN">
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>WatchReader 无线传书</title>
<style>
  :root { color-scheme: light dark; font-family: system-ui, -apple-system, sans-serif; }
  * { box-sizing: border-box; }
  body { margin: 0; padding: 16px; background: Canvas; color: CanvasText; }
  main { max-width: 480px; margin: 0 auto; display: flex; flex-direction: column; gap: 12px; }
  h1 { font-size: 1.2rem; margin: 0; }
  p { margin: 0; font-size: 0.9rem; opacity: 0.85; }
  input[type="file"] { width: 100%; padding: 10px; border: 1px solid GrayText; border-radius: 10px; }
  button { min-height: 44px; padding: 10px 16px; border: 0; border-radius: 999px; font-size: 1rem; font-weight: 600; background: AccentColor; color: AccentColorText; cursor: pointer; }
  button:disabled { opacity: 0.5; cursor: not-allowed; }
  .bar { display: flex; align-items: center; gap: 10px; }
  progress { flex: 1; height: 10px; }
  ul { list-style: none; padding: 0; margin: 0; display: flex; flex-direction: column; gap: 6px; font-size: 0.9rem; }
  li { padding: 8px 10px; border: 1px solid GrayText; border-radius: 8px; display: flex; justify-content: space-between; gap: 8px; }
</style>
<main>
  <h1>WatchReader 无线传书</h1>
  <p>支持格式：TXT、EPUB、MD、HTML、FB2、MOBI、PRC、AZW（单本不超过 64 MB）</p>
  <input id="file" type="file" multiple accept=".txt,.epub,.md,.markdown,.html,.htm,.xhtml,.fb2,.mobi,.prc,.azw">
  <button id="upload" type="button">开始上传</button>
  <div class="bar"><progress id="progress" value="0" max="100"></progress><span id="percent">0%</span></div>
  <output id="status"></output>
  <ul id="queue"></ul>
</main>
<script>
const TOKEN = "$token";
const fileInput = document.getElementById("file");
const uploadBtn = document.getElementById("upload");
const progressEl = document.getElementById("progress");
const percentEl = document.getElementById("percent");
const statusEl = document.getElementById("status");
const queueEl = document.getElementById("queue");

function uploadOne(file, onProgress) {
  return new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest();
    xhr.open("POST", "/?token=" + encodeURIComponent(TOKEN));
    xhr.setRequestHeader("X-Filename", encodeURIComponent(file.name));
    xhr.setRequestHeader("X-Transfer-Token", TOKEN);
    xhr.upload.onprogress = (e) => {
      if (e.lengthComputable && e.total > 0) onProgress(Math.round((e.loaded / e.total) * 100));
    };
    xhr.onload = () => {
      if (xhr.status >= 200 && xhr.status < 300) resolve();
      else reject(new Error(xhr.responseText || ("HTTP " + xhr.status)));
    };
    xhr.onerror = () => reject(new Error("网络异常"));
    xhr.send(file);
  });
}

uploadBtn.addEventListener("click", async () => {
  const files = Array.from(fileInput.files || []);
  if (!files.length) { statusEl.textContent = "请选择文件"; return; }
  uploadBtn.disabled = true;
  queueEl.innerHTML = "";
  const rows = files.map((f) => {
    const li = document.createElement("li");
    const name = document.createElement("span");
    name.textContent = f.name;
    const state = document.createElement("span");
    state.textContent = "等待中";
    li.append(name, state);
    queueEl.appendChild(li);
    return state;
  });
  let failed = 0;
  for (let i = 0; i < files.length; i++) {
    statusEl.textContent = "正在上传 (" + (i + 1) + "/" + files.length + ")";
    progressEl.value = 0;
    percentEl.textContent = "0%";
    try {
      await uploadOne(files[i], (pct) => {
        progressEl.value = pct;
        percentEl.textContent = pct + "%";
        rows[i].textContent = pct + "%";
      });
      progressEl.value = 100;
      percentEl.textContent = "100%";
      rows[i].textContent = "已完成";
    } catch (err) {
      failed++;
      rows[i].textContent = "失败: " + (err && err.message ? err.message : "上传失败");
    }
  }
  statusEl.textContent = failed === 0 ? "全部上传完成" : ("完成，失败 " + failed + " 个");
  uploadBtn.disabled = false;
});
</script>
</html>"""
    private fun localAddress(): String? = runCatching { NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }?.hostAddress }.getOrNull()
    private data class Request(val method: String, val path: String, val token: String?, val length: Long, val name: String?)
}
