package com.watchreader.transfer

/**
 * 无线传书浏览器端控制面板模板：支持多文件队列上传、取消上传、书架列表展示、原件导出与远程删除。
 */
internal object TransferWebPage {
    fun render(token: String): String = """<!doctype html>
<html lang="zh-CN">
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>WatchReader 无线传书</title>
<style>
  :root { color-scheme: light dark; font-family: system-ui, -apple-system, sans-serif; }
  * { box-sizing: border-box; }
  body { margin: 0; padding: 16px; background: Canvas; color: CanvasText; }
  main { max-width: 520px; margin: 0 auto; display: flex; flex-direction: column; gap: 14px; }
  section { display: flex; flex-direction: column; gap: 10px; padding: 12px; border: 1px solid GrayText; border-radius: 12px; }
  h1, h2 { margin: 0; font-size: 1.15rem; }
  h2 { font-size: 1rem; }
  p { margin: 0; font-size: 0.88rem; opacity: 0.85; }
  input[type="file"] { width: 100%; padding: 10px; border: 1px solid GrayText; border-radius: 10px; }
  .actions { display: flex; gap: 8px; flex-wrap: wrap; }
  button, a.btn {
    min-height: 44px; padding: 10px 14px; border: 0; border-radius: 999px;
    font-size: 0.92rem; font-weight: 600; background: AccentColor; color: AccentColorText;
    cursor: pointer; text-decoration: none; display: inline-flex; align-items: center; justify-content: center;
  }
  button.secondary, a.btn.secondary { background: transparent; color: CanvasText; border: 1px solid GrayText; }
  button.danger { background: #b3261e; color: #ffffff; }
  button:disabled { opacity: 0.45; cursor: not-allowed; }
  .bar { display: flex; align-items: center; gap: 10px; }
  progress { flex: 1; height: 10px; }
  ul { list-style: none; padding: 0; margin: 0; display: flex; flex-direction: column; gap: 8px; font-size: 0.9rem; }
  li { padding: 10px; border: 1px solid GrayText; border-radius: 8px; display: flex; justify-content: space-between; align-items: center; gap: 10px; flex-wrap: wrap; }
  .meta { display: flex; flex-direction: column; gap: 4px; min-width: 180px; flex: 1; }
  .title-row { display: flex; align-items: center; gap: 6px; flex-wrap: wrap; font-weight: 600; }
  .badge { font-size: 0.75rem; padding: 2px 6px; border: 1px solid GrayText; border-radius: 6px; opacity: 0.9; }
  .sub { font-size: 0.8rem; opacity: 0.8; }
  .section-head { display: flex; justify-content: space-between; align-items: center; gap: 8px; }
</style>
<main>
  <h1>WatchReader 无线传书</h1>
  <section>
    <h2>推送到手表</h2>
    <p>支持格式：TXT、EPUB、MD、HTML、FB2、MOBI、PRC、AZW（单本不超过 64 MB）</p>
    <input id="file" type="file" multiple accept=".txt,.epub,.md,.markdown,.html,.htm,.xhtml,.fb2,.mobi,.prc,.azw">
    <div class="actions">
      <button id="upload" type="button">开始上传</button>
      <button id="cancel" type="button" class="secondary" disabled>取消上传</button>
    </div>
    <div class="bar"><progress id="progress" value="0" max="100"></progress><span id="percent">0%</span></div>
    <output id="status"></output>
    <ul id="queue"></ul>
  </section>
  <section>
    <div class="section-head">
      <h2>手表书架管理</h2>
      <button id="refresh-books" type="button" class="secondary">刷新</button>
    </div>
    <output id="shelf-status"></output>
    <ul id="books"></ul>
  </section>
</main>
<script>
const TOKEN = "$token";
const fileInput = document.getElementById("file");
const uploadBtn = document.getElementById("upload");
const cancelBtn = document.getElementById("cancel");
const progressEl = document.getElementById("progress");
const percentEl = document.getElementById("percent");
const statusEl = document.getElementById("status");
const queueEl = document.getElementById("queue");
const refreshBtn = document.getElementById("refresh-books");
const shelfStatusEl = document.getElementById("shelf-status");
const booksEl = document.getElementById("books");

let activeXhr = null;
let uploadAborted = false;

function formatBytes(bytes) {
  if (bytes >= 1024 * 1024) return (bytes / (1024 * 1024)).toFixed(1) + " MB";
  if (bytes >= 1024) return Math.round(bytes / 1024) + " KB";
  return bytes + " B";
}

function uploadOne(file, onProgress) {
  return new Promise((resolve, reject) => {
    const xhr = new XMLHttpRequest();
    activeXhr = xhr;
    xhr.open("POST", "/?token=" + encodeURIComponent(TOKEN));
    xhr.setRequestHeader("X-Filename", encodeURIComponent(file.name));
    xhr.setRequestHeader("X-Transfer-Token", TOKEN);
    xhr.upload.onprogress = (e) => {
      if (e.lengthComputable && e.total > 0) onProgress(Math.round((e.loaded / e.total) * 100));
    };
    xhr.onload = () => {
      activeXhr = null;
      if (xhr.status >= 200 && xhr.status < 300) resolve();
      else reject(new Error(xhr.responseText || ("HTTP " + xhr.status)));
    };
    xhr.onabort = () => {
      activeXhr = null;
      reject(new Error("已取消上传"));
    };
    xhr.onerror = () => {
      activeXhr = null;
      reject(new Error("网络异常"));
    };
    xhr.send(file);
  });
}

async function loadBooks() {
  shelfStatusEl.textContent = "正在加载手表书架...";
  try {
    const res = await fetch("/api/books?token=" + encodeURIComponent(TOKEN), {
      headers: { "X-Transfer-Token": TOKEN }
    });
    if (!res.ok) throw new Error("HTTP " + res.status);
    const items = await res.json();
    booksEl.innerHTML = "";
    if (!Array.isArray(items) || items.length === 0) {
      shelfStatusEl.textContent = "手表书架暂无书籍";
      return;
    }
    shelfStatusEl.textContent = "共 " + items.length + " 本书";
    items.forEach((book) => {
      const li = document.createElement("li");
      const meta = document.createElement("div");
      meta.className = "meta";

      const titleRow = document.createElement("div");
      titleRow.className = "title-row";
      const titleSpan = document.createElement("span");
      titleSpan.textContent = book.title || book.id;
      const badge = document.createElement("span");
      badge.className = "badge";
      badge.textContent = book.format || "BOOK";
      titleRow.append(titleSpan, badge);
      if (book.pinned) {
        const pin = document.createElement("span");
        pin.className = "badge";
        pin.textContent = "置顶";
        titleRow.append(pin);
      }
      if (book.finished) {
        const done = document.createElement("span");
        done.className = "badge";
        done.textContent = "已读完";
        titleRow.append(done);
      }

      const sub = document.createElement("div");
      sub.className = "sub";
      const authorText = book.author ? (book.author + " · ") : "";
      sub.textContent = authorText + formatBytes(book.bytes || 0) + " · 进度 " + (book.percent || 0) + "%";
      meta.append(titleRow, sub);

      const actions = document.createElement("div");
      actions.className = "actions";

      const downloadLink = document.createElement("a");
      downloadLink.className = "btn secondary";
      downloadLink.href = "/api/books/download?id=" + encodeURIComponent(book.id) + "&token=" + encodeURIComponent(TOKEN);
      downloadLink.setAttribute("download", "");
      downloadLink.textContent = "导出下载";

      const deleteBtn = document.createElement("button");
      deleteBtn.type = "button";
      deleteBtn.className = "danger";
      deleteBtn.textContent = "远程删除";
      deleteBtn.addEventListener("click", async () => {
        if (!window.confirm("确定从手表永久删除《" + (book.title || book.id) + "》吗？")) return;
        deleteBtn.disabled = true;
        try {
          const delRes = await fetch("/api/books?id=" + encodeURIComponent(book.id) + "&token=" + encodeURIComponent(TOKEN), {
            method: "DELETE",
            headers: { "X-Transfer-Token": TOKEN }
          });
          if (!delRes.ok) throw new Error("HTTP " + delRes.status);
          await loadBooks();
        } catch (err) {
          deleteBtn.disabled = false;
          shelfStatusEl.textContent = "删除失败: " + (err && err.message ? err.message : "未知错误");
        }
      });

      actions.append(downloadLink, deleteBtn);
      li.append(meta, actions);
      booksEl.appendChild(li);
    });
  } catch (err) {
    shelfStatusEl.textContent = "加载失败: " + (err && err.message ? err.message : "网络异常");
  }
}

cancelBtn.addEventListener("click", () => {
  uploadAborted = true;
  if (activeXhr) activeXhr.abort();
});

uploadBtn.addEventListener("click", async () => {
  const files = Array.from(fileInput.files || []);
  if (!files.length) { statusEl.textContent = "请选择文件"; return; }
  uploadBtn.disabled = true;
  cancelBtn.disabled = false;
  uploadAborted = false;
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
  let succeeded = 0;
  for (let i = 0; i < files.length; i++) {
    if (uploadAborted) {
      rows[i].textContent = "已取消";
      continue;
    }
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
      succeeded++;
    } catch (err) {
      failed++;
      rows[i].textContent = uploadAborted ? "已取消" : ("失败: " + (err && err.message ? err.message : "上传失败"));
      if (uploadAborted) break;
    }
  }
  statusEl.textContent = uploadAborted
    ? "上传已取消"
    : (failed === 0 ? "全部上传完成" : ("完成，失败 " + failed + " 个"));
  uploadBtn.disabled = false;
  cancelBtn.disabled = true;
  if (succeeded > 0) await loadBooks();
});

refreshBtn.addEventListener("click", loadBooks);
loadBooks();
</script>
</html>"""
}
