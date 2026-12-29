package app.prooftap.editor

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.Charset
import java.security.MessageDigest

data class PreparedDocument(
    val html: String,
    val displayName: String,
    val title: String,
    val workspaceDir: File,
    val loadUrl: String,
    val missingImages: List<String>,
    val referencedImages: List<String>,
    val canWriteOriginal: Boolean,
    val sourceUri: Uri?,
    val treeUri: Uri?,
    val relativePath: String?,
    val kind: String,
)

class DocumentIo(private val context: Context) {
    private val resolver: ContentResolver = context.contentResolver

    fun prepareSample(): PreparedDocument {
        val html = context.assets.open("sample.html").bufferedReader(Charsets.UTF_8).use { it.readText() }
        val dir = File(context.filesDir, "sample-workspace").apply { mkdirs() }
        val file = File(dir, "sample.html")
        if (!file.exists()) {
            file.writeText(html, Charsets.UTF_8)
        }
        val live = file.readText(Charsets.UTF_8)
        return PreparedDocument(
            html = live,
            displayName = "sample.html",
            title = RecentStore.displayTitle(live, context.getString(R.string.sample_name)),
            workspaceDir = dir,
            loadUrl = file.toURI().toString(),
            missingImages = emptyList(),
            referencedImages = emptyList(),
            canWriteOriginal = true,
            sourceUri = null,
            treeUri = null,
            relativePath = "sample.html",
            kind = RecentStore.KIND_SAMPLE,
        )
    }

    fun prepareFile(uri: Uri, writable: Boolean, treeUri: Uri? = null, relativePath: String? = null): PreparedDocument {
        val name = queryDisplayName(uri) ?: relativePath?.substringAfterLast('/') ?: "document.html"
        val html = readText(uri)
        val dir = workspaceFor(uri.toString())
        dir.deleteRecursively()
        dir.mkdirs()
        val htmlFile = File(dir, "index.html")
        htmlFile.writeText(html, Charsets.UTF_8)

        val refs = referencedLocalImages(html)
        val missing = mutableListOf<String>()
        for (ref in refs) {
            val copied = copySibling(uri, treeUri, relativePath, ref, dir)
            if (!copied) missing.add(ref)
        }

        return PreparedDocument(
            html = html,
            displayName = name,
            title = RecentStore.displayTitle(html, name),
            workspaceDir = dir,
            loadUrl = htmlFile.toURI().toString(),
            missingImages = missing,
            referencedImages = refs,
            canWriteOriginal = writable,
            sourceUri = uri,
            treeUri = treeUri,
            relativePath = relativePath,
            kind = if (treeUri != null) RecentStore.KIND_TREE_FILE else RecentStore.KIND_FILE,
        )
    }

    fun listHtmlInTree(treeUri: Uri): List<TreeHtmlFile> {
        val rootId = DocumentsContract.getTreeDocumentId(treeUri)
        val out = mutableListOf<TreeHtmlFile>()
        walkTree(treeUri, rootId, "", out)
        return out.sortedBy { it.relativePath.lowercase() }
    }

    fun writeOriginal(doc: PreparedDocument, content: String): Boolean {
        return when (doc.kind) {
            RecentStore.KIND_SAMPLE -> {
                File(doc.workspaceDir, "sample.html").writeText(content, Charsets.UTF_8)
                true
            }
            else -> {
                val uri = doc.sourceUri ?: return false
                try {
                    resolver.openOutputStream(uri, "wt")?.use { stream ->
                        stream.write(content.toByteArray(Charsets.UTF_8))
                        stream.flush()
                    } ?: return false
                    true
                } catch (_: Exception) {
                    try {
                        resolver.openOutputStream(uri, "rwt")?.use { stream ->
                            stream.write(content.toByteArray(Charsets.UTF_8))
                            stream.flush()
                        } ?: return false
                        true
                    } catch (_: Exception) {
                        false
                    }
                }
            }
        }
    }

    fun writeCopy(uri: Uri, content: String) {
        resolver.openOutputStream(uri, "wt")?.use { stream ->
            stream.write(content.toByteArray(Charsets.UTF_8))
            stream.flush()
        } ?: throw IllegalStateException("cannot write copy")
    }

    fun backupPrevious(doc: PreparedDocument, previous: String): String {
        val stamp = System.currentTimeMillis()
        val safe = doc.displayName.replace(Regex("[^A-Za-z0-9._\\u4e00-\\u9fff-]"), "_")
        val backupDir = File(context.filesDir, "backups").apply { mkdirs() }
        val appBackup = File(backupDir, "$safe.$stamp.bak")
        appBackup.writeText(previous, Charsets.UTF_8)

        val sidecarWritten = tryWriteSidecar(doc, previous)
        return if (sidecarWritten) {
            context.getString(R.string.backup_sidecar, doc.displayName + ".bak")
        } else {
            context.getString(R.string.backup_app, appBackup.name)
        }
    }

    fun takePersistable(uri: Uri, flags: Int) {
        val keep = RecentStore.persistableFlags(flags)
        if (keep == 0) return
        try {
            resolver.takePersistableUriPermission(uri, keep)
        } catch (_: SecurityException) {
            try {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
            }
        }
    }

    fun canRead(uri: Uri): Boolean {
        return try {
            resolver.openInputStream(uri)?.use { true } ?: false
        } catch (_: Exception) {
            false
        }
    }

    fun queryMime(uri: Uri): String? {
        return try {
            resolver.getType(uri)
        } catch (_: Exception) {
            null
        }
    }

    fun acceptsIncoming(uri: Uri, mimeHint: String?): Boolean {
        val name = queryDisplayName(uri).orEmpty()
        if (isHtmlName(name)) return true
        val mime = (mimeHint ?: queryMime(uri) ?: "").lowercase()
        if (mime == "text/html" || mime == "application/xhtml+xml") return true
        if (name.contains('.') && !isHtmlName(name)) return false
        return try {
            resolver.openInputStream(uri)?.use { input ->
                val buf = ByteArray(800)
                val n = input.read(buf)
                if (n <= 0) return false
                val head = String(buf, 0, n, Charsets.UTF_8).lowercase()
                head.contains("<html") || head.contains("<!doctype html") || head.contains("<body")
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    fun importIncoming(uri: Uri, writable: Boolean): Uri {
        if (writable) return uri
        val name = queryDisplayName(uri)?.ifBlank { null } ?: "document.html"
        val safe = name.replace(Regex("[^A-Za-z0-9._\\u4e00-\\u9fff-]"), "_").ifBlank { "document.html" }
        val digest = MessageDigest.getInstance("SHA-256").digest(uri.toString().toByteArray())
        val folder = digest.joinToString("") { "%02x".format(it) }.take(12)
        val dir = File(context.filesDir, "incoming/$folder").apply { mkdirs() }
        val dest = File(dir, if (isHtmlName(safe)) safe else "$safe.html")
        resolver.openInputStream(uri)?.use { input ->
            FileOutputStream(dest).use { output -> input.copyTo(output) }
        } ?: throw IllegalStateException("cannot read $uri")
        return Uri.fromFile(dest)
    }

    fun queryDisplayName(uri: Uri): String? {
        var cursor: Cursor? = null
        return try {
            cursor = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            if (cursor != null && cursor.moveToFirst()) {
                cursor.getString(0)
            } else {
                uri.lastPathSegment
            }
        } catch (_: Exception) {
            uri.lastPathSegment
        } finally {
            cursor?.close()
        }
    }

    fun isWritable(uri: Uri, grantFlags: Int): Boolean {
        if (grantFlags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION != 0) return true
        return resolver.persistedUriPermissions.any { perm ->
            perm.uri == uri && perm.isWritePermission
        }
    }

    private fun tryWriteSidecar(doc: PreparedDocument, previous: String): Boolean {
        val tree = doc.treeUri ?: return false
        val rel = doc.relativePath ?: return false
        return try {
            val parentRel = rel.substringBeforeLast('/', missingDelimiterValue = "")
            val bakName = rel.substringAfterLast('/') + ".bak"
            val parentUri = if (parentRel.isEmpty()) {
                DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            } else {
                findChild(tree, parentRel) ?: return false
            }
            val existing = findChild(tree, if (parentRel.isEmpty()) bakName else "$parentRel/$bakName")
            if (existing != null) return true
            val created = DocumentsContract.createDocument(
                resolver,
                parentUri,
                "text/html",
                bakName,
            ) ?: return false
            resolver.openOutputStream(created, "wt")?.use { stream ->
                stream.write(previous.toByteArray(Charsets.UTF_8))
            } ?: return false
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun copySibling(
        fileUri: Uri,
        treeUri: Uri?,
        relativePath: String?,
        ref: String,
        destDir: File,
    ): Boolean {
        val cleaned = normalizeRef(ref) ?: return false
        val dest = File(destDir, cleaned)
        dest.parentFile?.mkdirs()

        if (treeUri != null && relativePath != null) {
            val base = relativePath.substringBeforeLast('/', missingDelimiterValue = "")
            val joined = resolveRelative(base, cleaned) ?: return false
            val child = findChild(treeUri, joined) ?: return false
            return copyUriToFile(child, dest)
        }

        val sibling = guessSiblingUri(fileUri, cleaned)
        if (sibling != null && copyUriToFile(sibling, dest)) return true
        return false
    }

    private fun guessSiblingUri(fileUri: Uri, relative: String): Uri? {
        return try {
            if (!DocumentsContract.isDocumentUri(context, fileUri)) return null
            val docId = DocumentsContract.getDocumentId(fileUri)
            val slash = docId.lastIndexOf('/')
            val parent = if (slash >= 0) docId.substring(0, slash) else return null
            val siblingId = "$parent/$relative"
            DocumentsContract.buildDocumentUri(fileUri.authority, siblingId)
        } catch (_: Exception) {
            null
        }
    }

    private fun copyUriToFile(uri: Uri, dest: File): Boolean {
        return try {
            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output -> input.copyTo(output) }
            } ?: return false
            dest.exists() && dest.length() > 0
        } catch (_: Exception) {
            false
        }
    }

    private fun findChild(treeUri: Uri, relativePath: String): Uri? {
        val parts = relativePath.split('/').filter { it.isNotEmpty() && it != "." }
        var currentId = DocumentsContract.getTreeDocumentId(treeUri)
        for (part in parts) {
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, currentId)
            var found: String? = null
            resolver.query(
                children,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                ),
                null,
                null,
                null,
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                while (cursor.moveToNext()) {
                    if (cursor.getString(nameIdx) == part) {
                        found = cursor.getString(idIdx)
                        break
                    }
                }
            }
            currentId = found ?: return null
        }
        return DocumentsContract.buildDocumentUriUsingTree(treeUri, currentId)
    }

    private fun walkTree(treeUri: Uri, documentId: String, prefix: String, out: MutableList<TreeHtmlFile>) {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
        resolver.query(
            children,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            ),
            null,
            null,
            null,
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val timeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            while (cursor.moveToNext()) {
                val id = cursor.getString(idIdx)
                val name = cursor.getString(nameIdx) ?: continue
                if (name.startsWith(".")) continue
                val mime = cursor.getString(mimeIdx) ?: ""
                val rel = if (prefix.isEmpty()) name else "$prefix/$name"
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    if (name != "node_modules") walkTree(treeUri, id, rel, out)
                } else if (isHtmlName(name) || mime == "text/html") {
                    val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
                    out.add(
                        TreeHtmlFile(
                            uri = uri,
                            name = name,
                            relativePath = rel,
                            mtime = if (timeIdx >= 0) cursor.getLong(timeIdx) else 0L,
                        ),
                    )
                }
            }
        }
    }

    private fun readText(uri: Uri): String {
        resolver.openInputStream(uri)?.use { input ->
            val bytes = input.readBytes()
            return decodeHtml(bytes)
        }
        throw IllegalStateException("cannot read $uri")
    }

    private fun decodeHtml(bytes: ByteArray): String {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        val utf8 = String(bytes, Charsets.UTF_8)
        val declared = charsetFromHtml(utf8)
        return if (declared != null && declared != Charsets.UTF_8) {
            String(bytes, declared)
        } else {
            utf8
        }
    }

    private fun charsetFromHtml(sample: String): Charset? {
        val head = sample.take(2000).lowercase()
        val match = Regex("charset\\s*=\\s*['\"]?([a-z0-9_\\-]+)").find(head) ?: return null
        return try {
            Charset.forName(match.groupValues[1])
        } catch (_: Exception) {
            null
        }
    }

    private fun workspaceFor(key: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
        val hex = digest.joinToString("") { "%02x".format(it) }.take(16)
        return File(context.cacheDir, "workspace/$hex")
    }

    companion object {
        fun isHtmlName(name: String): Boolean {
            val lower = name.lowercase()
            return lower.endsWith(".html") || lower.endsWith(".htm")
        }

        fun referencedLocalImages(html: String): List<String> {
            val found = linkedSetOf<String>()
            val regex = Regex(
                """(?i)(?:src|href)\s*=\s*['"]([^'"]+\.(?:png|jpe?g|gif|webp|svg|bmp))['"]""",
            )
            regex.findAll(html).forEach { match ->
                val value = match.groupValues[1].trim()
                if (value.startsWith("http://") || value.startsWith("https://") ||
                    value.startsWith("data:") || value.startsWith("//")
                ) {
                    return@forEach
                }
                found.add(value)
            }
            return found.toList()
        }

        fun normalizeRef(ref: String): String? {
            var value = ref.substringBefore('#').substringBefore('?').replace('\\', '/')
            if (value.startsWith("/")) return null
            while (value.startsWith("./")) value = value.substring(2)
            if (value.contains("://")) return null
            return value.ifBlank { null }
        }

        fun resolveRelative(baseDir: String, ref: String): String? {
            val stack = mutableListOf<String>()
            if (baseDir.isNotEmpty()) {
                stack.addAll(baseDir.split('/').filter { it.isNotEmpty() && it != "." })
            }
            for (part in ref.split('/')) {
                when (part) {
                    "", "." -> {}
                    ".." -> if (stack.isEmpty()) return null else stack.removeAt(stack.lastIndex)
                    else -> stack.add(part)
                }
            }
            return stack.joinToString("/")
        }

        fun mimeFromName(name: String): String {
            val ext = name.substringAfterLast('.', "")
            return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }
    }
}

data class TreeHtmlFile(
    val uri: Uri,
    val name: String,
    val relativePath: String,
    val mtime: Long,
)
