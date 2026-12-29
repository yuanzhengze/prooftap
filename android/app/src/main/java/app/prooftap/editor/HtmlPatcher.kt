package app.prooftap.editor

/**
 * Patch only non-whitespace text nodes in the original HTML source so tags,
 * styles, and scripts stay put. Mirrors the desktop ProofTap scanner.
 */
object HtmlPatcher {
    private val skipTags = setOf("script", "style", "textarea", "noscript", "template")

    data class Span(val start: Int, val end: Int, val text: String)

    fun scanTextNodes(raw: String): List<Span> {
        val spans = mutableListOf<Span>()
        var i = 0
        val n = raw.length
        var skipTag: String? = null
        var skipDepth = 0
        while (i < n) {
            if (raw.startsWith("<!--", i)) {
                val end = raw.indexOf("-->", i + 4)
                i = if (end < 0) n else end + 3
                continue
            }
            if (raw[i] == '<') {
                val end = findTagEnd(raw, i)
                val tagSrc = raw.substring(i, end + 1)
                val (name, closing, selfClosing) = tagInfo(tagSrc)
                i = end + 1
                if (skipTag != null) {
                    if (name == skipTag) {
                        if (closing) {
                            skipDepth -= 1
                            if (skipDepth <= 0) {
                                skipTag = null
                                skipDepth = 0
                            }
                        } else if (!selfClosing) {
                            skipDepth += 1
                        }
                    }
                    continue
                }
                if (name in skipTags && !closing && !selfClosing) {
                    skipTag = name
                    skipDepth = 1
                }
                continue
            }
            var end = raw.indexOf('<', i)
            if (end < 0) end = n
            if (skipTag == null && end > i) {
                val rawText = raw.substring(i, end)
                spans.add(Span(i, end, unescape(rawText)))
            }
            i = end
        }
        return spans
    }

    fun editableSpans(raw: String): List<Span> =
        scanTextNodes(raw).filter { it.text.trim().isNotEmpty() }

    fun editableTexts(raw: String): List<String> = editableSpans(raw).map { it.text }

    fun applyTextEdits(raw: String, texts: List<String>): String {
        val spans = editableSpans(raw)
        if (spans.size != texts.size) {
            throw IllegalArgumentException("text node count mismatch")
        }
        val out = StringBuilder(raw)
        for (index in spans.indices.reversed()) {
            val span = spans[index]
            val next = texts[index]
            if (span.text == next) continue
            out.replace(span.start, span.end, escapeText(next))
        }
        return out.toString()
    }

    fun escapeText(text: String): String =
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    fun unescape(raw: String): String {
        if (!raw.contains('&')) return raw
        val out = StringBuilder()
        var i = 0
        while (i < raw.length) {
            if (raw[i] != '&') {
                out.append(raw[i])
                i += 1
                continue
            }
            val semi = raw.indexOf(';', i + 1)
            if (semi < 0 || semi - i > 32) {
                out.append('&')
                i += 1
                continue
            }
            val entity = raw.substring(i + 1, semi)
            val decoded = decodeEntity(entity)
            if (decoded == null) {
                out.append('&')
                i += 1
            } else {
                out.append(decoded)
                i = semi + 1
            }
        }
        return out.toString()
    }

    fun selfCheck() {
        val sample =
            "<!DOCTYPE html>\n<html><head><title>题 &amp; 目</title>" +
                "<style>p{color:red}</style></head>" +
                "<body><!--注--><p>你好 &amp; 世界</p>\n<p>第二段</p>" +
                "<script>var a = '<p>x</p>';</script></body></html>"
        val decoded = scanTextNodes(sample).map { it.text }
        check("题 & 目" in decoded) { decoded.toString() }
        check("你好 & 世界" in decoded) { decoded.toString() }
        check("第二段" in decoded) { decoded.toString() }
        check(decoded.none { "<p>x</p>" in it })
        val editable = editableTexts(sample).toMutableList()
        val at = editable.indexOf("你好 & 世界")
        editable[at] = "你好，世界"
        val updated = applyTextEdits(sample, editable)
        check("你好，世界" in updated)
        check("题 &amp; 目" in updated)
        check("var a = '<p>x</p>';" in updated)
        check("p{color:red}" in updated)
    }

    private fun findTagEnd(raw: String, start: Int): Int {
        var quote: Char? = null
        var i = start + 1
        val n = raw.length
        while (i < n) {
            val ch = raw[i]
            if (quote != null) {
                if (ch == quote) quote = null
            } else if (ch == '"' || ch == '\'') {
                quote = ch
            } else if (ch == '>') {
                return i
            }
            i += 1
        }
        return n - 1
    }

    private fun tagInfo(tagSrc: String): Triple<String, Boolean, Boolean> {
        var inner = tagSrc.substring(1, tagSrc.length - 1).trim()
        if (inner.isEmpty() || inner[0] == '!' || inner[0] == '?') {
            return Triple("", false, false)
        }
        val closing = inner.startsWith("/")
        if (closing) inner = inner.substring(1).trimStart()
        val name = StringBuilder()
        for (ch in inner) {
            if (ch.isLetterOrDigit() || ch == '-' || ch == ':') {
                name.append(ch.lowercaseChar())
            } else {
                break
            }
        }
        val selfClosing = inner.endsWith("/")
        return Triple(name.toString(), closing, selfClosing)
    }

    private fun decodeEntity(entity: String): String? {
        if (entity.startsWith("#x") || entity.startsWith("#X")) {
            val code = entity.substring(2).toIntOrNull(16) ?: return null
            return codePointToString(code)
        }
        if (entity.startsWith("#")) {
            val code = entity.substring(1).toIntOrNull() ?: return null
            return codePointToString(code)
        }
        return namedEntities[entity]
    }

    private fun codePointToString(code: Int): String? {
        if (code <= 0 || code > 0x10FFFF) return null
        return try {
            String(Character.toChars(code))
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    private val namedEntities = mapOf(
        "amp" to "&",
        "lt" to "<",
        "gt" to ">",
        "quot" to "\"",
        "apos" to "'",
        "nbsp" to "\u00A0",
        "ensp" to "\u2002",
        "emsp" to "\u2003",
        "thinsp" to "\u2009",
        "ndash" to "–",
        "mdash" to "—",
        "lsquo" to "‘",
        "rsquo" to "’",
        "ldquo" to "“",
        "rdquo" to "”",
        "hellip" to "…",
        "middot" to "·",
        "bull" to "•",
        "copy" to "©",
        "reg" to "®",
        "trade" to "™",
        "times" to "×",
        "divide" to "÷",
        "minus" to "−",
        "le" to "≤",
        "ge" to "≥",
        "ne" to "≠",
        "yen" to "¥",
        "euro" to "€",
        "pound" to "£",
        "cent" to "¢",
        "deg" to "°",
        "plusmn" to "±",
        "laquo" to "«",
        "raquo" to "»",
        "iexcl" to "¡",
        "iquest" to "¿",
        "shy" to "\u00AD",
    )
}
