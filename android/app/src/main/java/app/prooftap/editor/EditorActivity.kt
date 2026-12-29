package app.prooftap.editor

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class EditorActivity : AppCompatActivity() {
    private lateinit var io: DocumentIo
    private lateinit var recents: RecentStore
    private lateinit var webView: WebView
    private lateinit var saveBtn: Button
    private lateinit var statusEl: TextView
    private lateinit var titleEl: TextView
    private lateinit var imageNote: TextView

    private var prepared: PreparedDocument? = null
    private var sourceHtml: String = ""
    private var sourceTexts: List<String> = emptyList()
    private var dirty = false
    private var saving = false
    private var pendingCopy: String? = null

    private val saveCopy = registerForActivityResult(ActivityResultContracts.CreateDocument("text/html")) { uri ->
        val content = pendingCopy
        pendingCopy = null
        if (uri == null || content == null) return@registerForActivityResult
        try {
            io.writeCopy(uri, content)
            dirty = false
            renderStatus()
            Toast.makeText(this, getString(R.string.saved_copy), Toast.LENGTH_LONG).show()
        } catch (err: Exception) {
            Toast.makeText(this, err.message ?: getString(R.string.save_failed), Toast.LENGTH_LONG).show()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_editor)
        io = DocumentIo(this)
        recents = RecentStore(this)
        webView = findViewById(R.id.preview)
        saveBtn = findViewById(R.id.btn_save)
        statusEl = findViewById(R.id.editor_status)
        titleEl = findViewById(R.id.editor_name)
        imageNote = findViewById(R.id.image_note)

        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = false
        webView.settings.allowFileAccess = true
        webView.settings.allowContentAccess = false
        webView.settings.builtInZoomControls = true
        webView.settings.displayZoomControls = false
        webView.settings.useWideViewPort = true
        webView.settings.loadWithOverviewMode = true
        webView.addJavascriptInterface(Bridge(), "ProofTapHost")
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url.toString()
                return !url.startsWith("file:")
            }

            override fun onPageFinished(view: WebView, url: String) {
                injectEditor()
            }
        }

        findViewById<View>(R.id.btn_back).setOnClickListener { confirmLeave() }
        saveBtn.setOnClickListener { save() }
        saveBtn.isEnabled = false

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    confirmLeave()
                }
            },
        )

        loadFromIntent()
    }

    private fun loadFromIntent() {
        try {
            val kind = intent.getStringExtra(EXTRA_KIND) ?: RecentStore.KIND_FILE
            val doc = if (kind == RecentStore.KIND_SAMPLE) {
                io.prepareSample()
            } else {
                val uri = Uri.parse(intent.getStringExtra(EXTRA_URI) ?: error("missing uri"))
                val writable = intent.getBooleanExtra(EXTRA_WRITABLE, false)
                val tree = intent.getStringExtra(EXTRA_TREE)?.let { Uri.parse(it) }
                val relative = intent.getStringExtra(EXTRA_RELATIVE)
                io.prepareFile(uri, writable, tree, relative)
            }
            prepared = doc
            sourceHtml = doc.html
            sourceTexts = HtmlPatcher.editableTexts(doc.html)
            titleEl.text = doc.title
            recents.remember(
                RecentItem(
                    uri = if (doc.kind == RecentStore.KIND_SAMPLE) MainActivity.SAMPLE_URI else doc.sourceUri.toString(),
                    name = doc.displayName,
                    title = doc.title,
                    openedAt = System.currentTimeMillis(),
                    writable = doc.canWriteOriginal,
                    kind = doc.kind,
                    treeUri = doc.treeUri?.toString(),
                    relativePath = doc.relativePath,
                ),
            )
            if (doc.missingImages.isNotEmpty()) {
                imageNote.visibility = View.VISIBLE
                imageNote.text = getString(R.string.images_unreadable, doc.missingImages.joinToString("、"))
            } else if (doc.referencedImages.isNotEmpty()) {
                imageNote.visibility = View.VISIBLE
                imageNote.text = getString(R.string.images_loaded)
            } else {
                imageNote.visibility = View.GONE
            }
            if (!doc.canWriteOriginal && doc.kind != RecentStore.KIND_SAMPLE) {
                Toast.makeText(this, getString(R.string.write_not_granted), Toast.LENGTH_LONG).show()
            }
            dirty = false
            renderStatus()
            webView.loadUrl(doc.loadUrl)
        } catch (err: Exception) {
            Toast.makeText(this, err.message ?: getString(R.string.open_failed), Toast.LENGTH_LONG).show()
            finish()
        }
    }

    private fun injectEditor() {
        val js = assets.open("editor.js").bufferedReader(Charsets.UTF_8).use { it.readText() }
        webView.evaluateJavascript(js, null)
        val payload = JSONObject().put("sourceCount", sourceTexts.size).toString()
        webView.evaluateJavascript("window.ProofTap && ProofTap.start($payload);", null)
    }

    private fun save() {
        if (saving) return
        saving = true
        saveBtn.isEnabled = false
        statusEl.text = getString(R.string.status_saving)
        webView.evaluateJavascript("window.ProofTap ? ProofTap.collect() : '{}'") { raw ->
            runOnUiThread { finishSave(raw) }
        }
    }

    private fun finishSave(rawJs: String?) {
        try {
            val json = unwrapJs(rawJs)
            val obj = JSONObject(json)
            val textsJson = obj.optJSONArray("texts") ?: JSONArray()
            val texts = mutableListOf<String>()
            var broken = obj.optBoolean("broken")
            for (i in 0 until textsJson.length()) {
                if (textsJson.isNull(i)) {
                    broken = true
                } else {
                    texts.add(textsJson.getString(i))
                }
            }
            val cleaned = obj.optString("html")
            val previous = sourceHtml
            val (updated, mode) = if (!broken && texts.size == sourceTexts.size) {
                try {
                    HtmlPatcher.applyTextEdits(sourceHtml, texts) to "text"
                } catch (_: Exception) {
                    cleanedHtmlOrThrow(cleaned) to "page"
                }
            } else {
                cleanedHtmlOrThrow(cleaned) to "page"
            }
            if (updated.contains("gg-edit") || updated.contains("id=\"pt-style\"") || updated.contains("id='pt-style'")) {
                throw IllegalStateException(getString(R.string.save_failed))
            }
            val backupNote = io.backupPrevious(prepared!!, previous)
            val wrote = if (prepared!!.canWriteOriginal) io.writeOriginal(prepared!!, updated) else false
            if (wrote) {
                sourceHtml = updated
                sourceTexts = HtmlPatcher.editableTexts(updated)
                File(prepared!!.workspaceDir, if (prepared!!.kind == RecentStore.KIND_SAMPLE) "sample.html" else "index.html")
                    .writeText(updated, Charsets.UTF_8)
                dirty = false
                val message = if (mode == "page") {
                    getString(R.string.saved_page, backupNote)
                } else {
                    getString(R.string.saved_text, backupNote)
                }
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                webView.loadUrl(prepared!!.loadUrl)
            } else {
                pendingCopy = updated
                AlertDialog.Builder(this)
                    .setTitle(R.string.save_copy_title)
                    .setMessage(R.string.save_copy_message)
                    .setPositiveButton(R.string.save_copy_action) { _, _ ->
                        saveCopy.launch(prepared!!.displayName.ifBlank { "document.html" })
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            }
        } catch (err: Exception) {
            dirty = true
            Toast.makeText(this, err.message ?: getString(R.string.save_failed), Toast.LENGTH_LONG).show()
        } finally {
            saving = false
            renderStatus()
        }
    }

    private fun cleanedHtmlOrThrow(cleaned: String): String {
        if (cleaned.isBlank()) throw IllegalStateException(getString(R.string.save_failed))
        return cleaned
    }

    private fun unwrapJs(raw: String?): String {
        if (raw.isNullOrBlank() || raw == "null") return "{}"
        return if (raw.startsWith("\"")) {
            JSONArray("[$raw]").getString(0)
        } else {
            raw
        }
    }

    private fun confirmLeave() {
        if (!dirty) {
            finish()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.unsaved_title)
            .setMessage(R.string.unsaved_message)
            .setPositiveButton(R.string.unsaved_leave) { _, _ -> finish() }
            .setNegativeButton(R.string.unsaved_stay, null)
            .show()
    }

    private fun renderStatus() {
        statusEl.text = if (dirty) getString(R.string.status_unsaved) else getString(R.string.status_saved)
        statusEl.setTextColor(getColor(if (dirty) R.color.proof else R.color.muted))
        saveBtn.isEnabled = dirty && !saving
        if (!saving && dirty) {
            saveBtn.text = getString(R.string.save)
        }
    }

    inner class Bridge {
        @JavascriptInterface
        fun onDirty() {
            runOnUiThread {
                dirty = true
                renderStatus()
            }
        }

        @JavascriptInterface
        fun onReady(liveCount: Int) {
            runOnUiThread {
                if (liveCount != sourceTexts.size) {
                    Toast.makeText(this@EditorActivity, getString(R.string.structure_mismatch), Toast.LENGTH_LONG).show()
                }
                dirty = false
                renderStatus()
            }
        }
    }

    companion object {
        const val EXTRA_KIND = "kind"
        const val EXTRA_URI = "uri"
        const val EXTRA_WRITABLE = "writable"
        const val EXTRA_TREE = "tree"
        const val EXTRA_RELATIVE = "relative"
    }
}
