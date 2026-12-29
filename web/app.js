(function () {
  const SKIP = "script,style,textarea,noscript,template";
  const home = document.getElementById("home");
  const editor = document.getElementById("editor");
  const fileList = document.getElementById("file-list");
  const empty = document.getElementById("empty");
  const fileCount = document.getElementById("file-count");
  const rootLabel = document.getElementById("root-label");
  const dropzone = document.getElementById("dropzone");
  const preview = document.getElementById("preview");
  const statusEl = document.getElementById("editor-status");
  const saveBtn = document.getElementById("btn-save");
  const editorName = document.getElementById("editor-name");
  const toastEl = document.getElementById("toast");

  let currentPath = "";
  let tracked = [];
  let dirty = false;
  let saving = false;
  let sourceTexts = [];

  function toast(msg) {
    toastEl.hidden = false;
    toastEl.textContent = msg;
    clearTimeout(toastEl._t);
    toastEl._t = setTimeout(() => { toastEl.hidden = true; }, 2600);
  }

  async function api(url, options) {
    const opts = options || {};
    const headers = Object.assign({ "X-Gaigao": "1" }, opts.headers || {});
    const res = await fetch(url, Object.assign({}, opts, { headers }));
    const data = await res.json();
    if (!res.ok || data.ok === false) {
      if (data.cancelled) return data;
      throw new Error(data.error || "请求失败");
    }
    return data;
  }

  function formatTime(ts) {
    const d = new Date(ts * 1000);
    const pad = (n) => String(n).padStart(2, "0");
    return d.getFullYear() + "-" + pad(d.getMonth() + 1) + "-" + pad(d.getDate()) + " " + pad(d.getHours()) + ":" + pad(d.getMinutes());
  }

  function renderFiles(payload) {
    rootLabel.textContent = "当前文件夹：" + payload.root;
    fileList.innerHTML = "";
    const files = payload.files || [];
    fileCount.textContent = files.length ? files.length + " 个文件" : "没有文件";
    empty.hidden = files.length > 0;
    files.forEach((item) => {
      const li = document.createElement("li");
      const btn = document.createElement("button");
      btn.type = "button";
      btn.innerHTML = "<span class=\"title\"></span><span class=\"time\"></span><span class=\"path\"></span>";
      btn.querySelector(".title").textContent = item.title;
      btn.querySelector(".time").textContent = formatTime(item.mtime);
      btn.querySelector(".path").textContent = item.path;
      btn.addEventListener("click", () => openFile(item));
      li.appendChild(btn);
      fileList.appendChild(li);
    });
  }

  async function refresh() {
    const data = await api("/api/list");
    renderFiles(data);
  }

  function setDirty(on) {
    dirty = on;
    saveBtn.disabled = !on || saving;
    statusEl.textContent = on ? "未保存" : "已保存";
    statusEl.classList.toggle("dirty", on);
  }

  function parentIsHead(node) {
    let el = node.parentElement;
    while (el) {
      if (el.tagName === "HEAD") return true;
      el = el.parentElement;
    }
    return false;
  }

  function collectTextNodes(doc) {
    const nodes = [];
    const walker = doc.createTreeWalker(doc.documentElement, NodeFilter.SHOW_TEXT);
    let node;
    while ((node = walker.nextNode())) {
      const parent = node.parentElement;
      if (!parent || parent.closest(SKIP)) continue;
      nodes.push(node);
    }
    return nodes;
  }

  function injectEditor(doc) {
    const style = doc.createElement("style");
    style.id = "gg-style";
    style.textContent = [
      ".gg-edit{outline:none;border-radius:2px;white-space:pre-wrap;}",
      ".gg-edit:hover{background:rgba(180,51,42,.08);}",
      ".gg-edit:focus{background:rgba(180,51,42,.12);box-shadow:0 0 0 1px #b4332a;}",
      "a,button{cursor:text;}",
    ].join("");
    (doc.head || doc.documentElement).appendChild(style);

    tracked = [];
    const nodes = collectTextNodes(doc);
    nodes.forEach((textNode) => {
      const value = textNode.nodeValue || "";
      const record = { node: textNode, span: null, editable: Boolean(value.trim()) };
      const inHead = parentIsHead(textNode);
      if (record.editable && !inHead) {
        const span = doc.createElement("span");
        span.className = "gg-edit";
        span.contentEditable = "true";
        span.spellcheck = false;
        textNode.parentNode.insertBefore(span, textNode);
        span.appendChild(textNode);
        record.span = span;
        span.addEventListener("input", () => setDirty(true));
        span.addEventListener("paste", (e) => {
          e.preventDefault();
          const text = (e.clipboardData || window.clipboardData).getData("text/plain");
          doc.execCommand("insertText", false, text);
          setDirty(true);
        });
        span.addEventListener("keydown", (e) => {
          if (e.key === "Enter") {
            e.preventDefault();
            doc.execCommand("insertHTML", false, "<br>");
            setDirty(true);
          }
        });
      }
      tracked.push(record);
    });

    doc.addEventListener("click", (e) => {
      const hit = e.target.closest("a,button");
      if (hit) e.preventDefault();
    }, true);
    doc.addEventListener("submit", (e) => e.preventDefault(), true);
  }

  function currentTexts() {
    return tracked
      .filter((item) => item.editable)
      .map((item) => {
        if (item.span && item.span.isConnected) return item.span.textContent || "";
        if (item.node && item.node.isConnected) return item.node.nodeValue || "";
        return null;
      });
  }

  function cleanedHtml(doc) {
    const clone = doc.documentElement.cloneNode(true);
    const style = clone.querySelector("#gg-style");
    if (style) style.remove();
    clone.querySelectorAll(".gg-edit").forEach((span) => {
      const parent = span.parentNode;
      while (span.firstChild) parent.insertBefore(span.firstChild, span);
      parent.removeChild(span);
    });
    const doctype = doc.doctype ? "<!DOCTYPE " + doc.doctype.name + ">\n" : "";
    return doctype + clone.outerHTML;
  }

  async function openFile(item) {
    currentPath = item.path;
    editorName.textContent = item.title || item.name;
    home.hidden = true;
    editor.hidden = false;
    setDirty(false);
    tracked = [];
    const meta = await api("/api/file?path=" + encodeURIComponent(item.path));
    sourceTexts = meta.texts || [];
    preview.onload = () => {
      const doc = preview.contentDocument;
      if (!doc || !doc.documentElement) {
        toast("这个文件打不开");
        return;
      }
      injectEditor(doc);
      const live = currentTexts().filter((t) => t !== null);
      if (live.length !== sourceTexts.length) {
        toast("这个页面结构和源文件不完全一致，保存时会整页写回，并留下备份");
      }
      setDirty(false);
    };
    preview.src = "/raw/" + item.path.split("/").map(encodeURIComponent).join("/") + "?t=" + Date.now();
  }

  async function save() {
    if (!currentPath || saving) return;
    saving = true;
    saveBtn.disabled = true;
    statusEl.textContent = "保存中";
    try {
      const texts = currentTexts();
      const broken = texts.some((t) => t === null);
      const doc = preview.contentDocument;
      const payload = { path: currentPath };
      if (!broken && texts.length === sourceTexts.length) {
        payload.texts = texts;
      } else {
        payload.html = cleanedHtml(doc);
      }
      let data;
      try {
        data = await api("/api/save", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify(payload),
        });
      } catch (err) {
        if (!payload.html) {
          payload.html = cleanedHtml(doc);
          delete payload.texts;
          data = await api("/api/save", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify(payload),
          });
        } else {
          throw err;
        }
      }
      sourceTexts = texts.filter((t) => t !== null);
      setDirty(false);
      toast(data.mode === "page" ? "已整页保存，原文件备份为 " + data.backup : "已写回 " + currentPath);
    } catch (err) {
      setDirty(true);
      toast(err.message || "保存失败");
    } finally {
      saving = false;
      saveBtn.disabled = !dirty;
    }
  }

  function backHome() {
    if (dirty && !confirm("还有没保存的修改，确定返回？")) return;
    editor.hidden = true;
    home.hidden = false;
    preview.src = "about:blank";
    currentPath = "";
    refresh().catch((err) => toast(err.message));
  }

  async function uploadFiles(fileListLike) {
    const files = Array.from(fileListLike || []);
    if (!files.length) return;
    const form = new FormData();
    files.forEach((file) => {
      const rel = file.webkitRelativePath || file.name;
      form.append("files", file, rel);
    });
    const res = await fetch("/api/upload", {
      method: "POST",
      headers: { "X-Gaigao": "1" },
      body: form,
    });
    const data = await res.json();
    if (!res.ok || !data.ok) throw new Error(data.error || "上传失败");
    renderFiles({ root: rootLabel.textContent.replace("当前文件夹：", ""), files: data.files });
    await refresh();
    toast("已放进当前文件夹");
  }

  document.getElementById("btn-folder").addEventListener("click", async () => {
    toast("请在弹出的窗口里选择文件夹");
    try {
      const data = await api("/api/choose-folder", { method: "POST" });
      if (data.cancelled) return;
      renderFiles(data);
    } catch (err) {
      toast(err.message);
    }
  });

  document.getElementById("btn-pick").addEventListener("click", () => {
    document.getElementById("file-input").click();
  });
  document.getElementById("file-input").addEventListener("change", (e) => {
    uploadFiles(e.target.files).catch((err) => toast(err.message));
    e.target.value = "";
  });

  document.getElementById("btn-back").addEventListener("click", backHome);
  saveBtn.addEventListener("click", save);

  document.addEventListener("keydown", (e) => {
    if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === "s") {
      if (!editor.hidden) {
        e.preventDefault();
        save();
      }
    }
  });

  window.addEventListener("beforeunload", (e) => {
    if (!dirty) return;
    e.preventDefault();
    e.returnValue = "";
  });

  ["dragenter", "dragover"].forEach((name) => {
    dropzone.addEventListener(name, (e) => {
      e.preventDefault();
      dropzone.classList.add("drag");
    });
  });
  ["dragleave", "drop"].forEach((name) => {
    dropzone.addEventListener(name, (e) => {
      e.preventDefault();
      if (name === "dragleave" && e.target !== dropzone) return;
      dropzone.classList.remove("drag");
    });
  });
  dropzone.addEventListener("drop", (e) => {
    uploadFiles(e.dataTransfer.files).catch((err) => toast(err.message));
  });

  refresh().catch((err) => {
    fileCount.textContent = "读不到文件";
    toast(err.message);
  });
})();
