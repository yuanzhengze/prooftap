(function () {
  if (window.ProofTap && window.ProofTap._ready) return;

  var SKIP = "script,style,textarea,noscript,template";
  var tracked = [];

  function parentIsHead(node) {
    var el = node.parentElement;
    while (el) {
      if (el.tagName === "HEAD") return true;
      el = el.parentElement;
    }
    return false;
  }

  function collectTextNodes(doc) {
    var nodes = [];
    var walker = doc.createTreeWalker(doc.documentElement, NodeFilter.SHOW_TEXT);
    var node;
    while ((node = walker.nextNode())) {
      var parent = node.parentElement;
      if (!parent || parent.closest(SKIP)) continue;
      nodes.push(node);
    }
    return nodes;
  }

  function currentTexts() {
    return tracked
      .filter(function (item) { return item.editable; })
      .map(function (item) {
        if (item.span && item.span.isConnected) return item.span.textContent || "";
        if (item.node && item.node.isConnected) return item.node.nodeValue || "";
        return null;
      });
  }

  function cleanedHtml(doc) {
    var clone = doc.documentElement.cloneNode(true);
    var style = clone.querySelector("#pt-style");
    if (style) style.remove();
    clone.querySelectorAll(".gg-edit").forEach(function (span) {
      var parent = span.parentNode;
      while (span.firstChild) parent.insertBefore(span.firstChild, span);
      parent.removeChild(span);
    });
    var doctype = doc.doctype ? "<!DOCTYPE " + doc.doctype.name + ">\n" : "";
    return doctype + clone.outerHTML;
  }

  function markDirty() {
    if (window.ProofTapHost) ProofTapHost.onDirty();
  }

  function inject(doc) {
    var old = doc.getElementById("pt-style");
    if (old) old.remove();
    doc.querySelectorAll(".gg-edit").forEach(function (span) {
      var parent = span.parentNode;
      while (span.firstChild) parent.insertBefore(span.firstChild, span);
      parent.removeChild(span);
    });

    var style = doc.createElement("style");
    style.id = "pt-style";
    style.textContent = [
      ".gg-edit{outline:none;border-radius:2px;white-space:pre-wrap;",
      "padding:6px 2px;margin:0 -2px;min-height:1.4em;}",
      ".gg-edit:focus{background:rgba(180,51,42,.12);box-shadow:0 0 0 2px #b4332a;}",
      "a,button{cursor:text;}",
      "img{max-width:100%;height:auto;}"
    ].join("");
    (doc.head || doc.documentElement).appendChild(style);

    tracked = [];
    collectTextNodes(doc).forEach(function (textNode) {
      var value = textNode.nodeValue || "";
      var record = { node: textNode, span: null, editable: Boolean(value.trim()) };
      if (record.editable && !parentIsHead(textNode)) {
        var span = doc.createElement("span");
        span.className = "gg-edit";
        span.contentEditable = "true";
        span.spellcheck = false;
        span.setAttribute("enterkeyhint", "done");
        textNode.parentNode.insertBefore(span, textNode);
        span.appendChild(textNode);
        record.span = span;
        span.addEventListener("input", markDirty);
        span.addEventListener("paste", function (e) {
          e.preventDefault();
          var text = (e.clipboardData || window.clipboardData).getData("text/plain");
          doc.execCommand("insertText", false, text);
          markDirty();
        });
        span.addEventListener("keydown", function (e) {
          if (e.key === "Enter") {
            e.preventDefault();
            doc.execCommand("insertHTML", false, "<br>");
            markDirty();
          }
        });
      }
      tracked.push(record);
    });

    doc.addEventListener("click", function (e) {
      var hit = e.target.closest("a,button");
      if (hit) e.preventDefault();
    }, true);
    doc.addEventListener("submit", function (e) { e.preventDefault(); }, true);
  }

  window.ProofTap = {
    _ready: true,
    start: function () {
      inject(document);
      var live = currentTexts().filter(function (t) { return t !== null; });
      if (window.ProofTapHost) ProofTapHost.onReady(live.length);
    },
    collect: function () {
      var texts = currentTexts();
      var broken = texts.some(function (t) { return t === null; });
      return JSON.stringify({
        texts: texts,
        broken: broken,
        html: cleanedHtml(document)
      });
    }
  };
})();
