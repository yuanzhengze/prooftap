package app.prooftap.editor

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.text.DateFormat
import java.util.Date

class MainActivity : AppCompatActivity() {
    private lateinit var io: DocumentIo
    private lateinit var recents: RecentStore
    private lateinit var recentList: RecyclerView
    private lateinit var recentEmpty: TextView
    private lateinit var folderFiles: RecyclerView
    private lateinit var folderBlock: View
    private val adapter = RecentAdapter { openRecent(it) }
    private val folderAdapter = FolderAdapter { openTreeFile(it) }
    private var currentTree: Uri? = null

    private val openFile = registerForActivityResult(OpenWritableHtml()) { picked ->
        if (picked == null) return@registerForActivityResult
        io.takePersistable(picked.uri, picked.flags)
        val writable = io.isWritable(picked.uri, picked.flags)
        launchEditor(
            uri = picked.uri,
            writable = writable,
            treeUri = null,
            relativePath = null,
            kind = RecentStore.KIND_FILE,
        )
    }

    private val openTree = registerForActivityResult(OpenWritableTree()) { picked ->
        if (picked == null) return@registerForActivityResult
        io.takePersistable(picked.uri, picked.flags)
        currentTree = picked.uri
        getSharedPreferences("prooftap_recent", MODE_PRIVATE)
            .edit()
            .putString("last_tree", picked.uri.toString())
            .apply()
        showTree(picked.uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        HtmlPatcher.selfCheck()
        io = DocumentIo(this)
        recents = RecentStore(this)

        recentList = findViewById(R.id.recent_list)
        recentEmpty = findViewById(R.id.recent_empty)
        folderFiles = findViewById(R.id.folder_list)
        folderBlock = findViewById(R.id.folder_block)

        recentList.layoutManager = LinearLayoutManager(this)
        recentList.adapter = adapter
        folderFiles.layoutManager = LinearLayoutManager(this)
        folderFiles.adapter = folderAdapter

        findViewById<View>(R.id.btn_open).setOnClickListener { openFile.launch(Unit) }
        findViewById<View>(R.id.btn_sample).setOnClickListener { openSample() }
        findViewById<View>(R.id.btn_folder).setOnClickListener { openTree.launch(Unit) }

        val lastTree = getSharedPreferences("prooftap_recent", MODE_PRIVATE).getString("last_tree", null)
        if (!lastTree.isNullOrBlank()) {
            val uri = Uri.parse(lastTree)
            if (io.canRead(uri) || contentResolver.persistedUriPermissions.any { it.uri == uri }) {
                currentTree = uri
            }
        }
        handleIncoming(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncoming(intent)
    }

    override fun onResume() {
        super.onResume()
        renderRecents()
        currentTree?.let { showTree(it) }
    }

    private fun renderRecents() {
        val items = recents.list()
        adapter.submit(items)
        recentEmpty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        recentList.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun showTree(treeUri: Uri) {
        try {
            val files = io.listHtmlInTree(treeUri)
            folderBlock.visibility = View.VISIBLE
            folderAdapter.submit(files)
            findViewById<TextView>(R.id.folder_count).text =
                if (files.isEmpty()) getString(R.string.folder_empty) else getString(R.string.folder_count, files.size)
        } catch (err: Exception) {
            Toast.makeText(this, getString(R.string.folder_unreadable), Toast.LENGTH_LONG).show()
        }
    }

    private fun openSample() {
        recents.remember(
            RecentItem(
                uri = SAMPLE_URI,
                name = "sample.html",
                title = getString(R.string.sample_name),
                openedAt = System.currentTimeMillis(),
                writable = true,
                kind = RecentStore.KIND_SAMPLE,
            ),
        )
        startActivity(Intent(this, EditorActivity::class.java).putExtra(EditorActivity.EXTRA_KIND, RecentStore.KIND_SAMPLE))
    }

    private fun openRecent(item: RecentItem) {
        if (item.kind == RecentStore.KIND_SAMPLE) {
            openSample()
            return
        }
        val uri = Uri.parse(item.uri)
        if (!io.canRead(uri)) {
            Toast.makeText(this, getString(R.string.recent_permission_lost), Toast.LENGTH_LONG).show()
            return
        }
        launchEditor(
            uri = uri,
            writable = item.writable || io.isWritable(uri, 0),
            treeUri = item.treeUri?.let { Uri.parse(it) },
            relativePath = item.relativePath,
            kind = item.kind,
        )
    }

    private fun openTreeFile(file: TreeHtmlFile) {
        val tree = currentTree ?: return
        launchEditor(
            uri = file.uri,
            writable = true,
            treeUri = tree,
            relativePath = file.relativePath,
            kind = RecentStore.KIND_TREE_FILE,
        )
    }

    private fun handleIncoming(intent: Intent?) {
        val incoming = IncomingOpen.from(intent) ?: return
        try {
            io.takePersistable(incoming.uri, incoming.grantFlags)
            if (!io.canRead(incoming.uri)) {
                Toast.makeText(this, getString(R.string.incoming_unreadable), Toast.LENGTH_LONG).show()
                return
            }
            val mime = intent?.type ?: io.queryMime(incoming.uri)
            if (!io.acceptsIncoming(incoming.uri, mime)) {
                Toast.makeText(this, getString(R.string.incoming_not_html), Toast.LENGTH_LONG).show()
                return
            }
            val writable = io.isWritable(incoming.uri, incoming.grantFlags)
            val opened = io.importIncoming(incoming.uri, writable)
            launchEditor(
                uri = opened,
                writable = writable,
                treeUri = null,
                relativePath = null,
                kind = RecentStore.KIND_FILE,
            )
        } catch (err: Exception) {
            Toast.makeText(this, err.message ?: getString(R.string.open_failed), Toast.LENGTH_LONG).show()
        } finally {
            intent?.action = Intent.ACTION_MAIN
            intent?.data = null
        }
    }

    private fun launchEditor(
        uri: Uri,
        writable: Boolean,
        treeUri: Uri?,
        relativePath: String?,
        kind: String,
    ) {
        startActivity(
            Intent(this, EditorActivity::class.java)
                .putExtra(EditorActivity.EXTRA_KIND, kind)
                .putExtra(EditorActivity.EXTRA_URI, uri.toString())
                .putExtra(EditorActivity.EXTRA_WRITABLE, writable)
                .putExtra(EditorActivity.EXTRA_TREE, treeUri?.toString())
                .putExtra(EditorActivity.EXTRA_RELATIVE, relativePath),
        )
    }

    companion object {
        const val SAMPLE_URI = "prooftap://sample"
    }
}

private class RecentAdapter(
    private val onClick: (RecentItem) -> Unit,
) : RecyclerView.Adapter<RecentAdapter.Holder>() {
    private val items = mutableListOf<RecentItem>()

    fun submit(next: List<RecentItem>) {
        items.clear()
        items.addAll(next)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_recent, parent, false)
        return Holder(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.bind(items[position], onClick)
    }

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        private val title: TextView = view.findViewById(R.id.item_title)
        private val meta: TextView = view.findViewById(R.id.item_meta)

        fun bind(item: RecentItem, onClick: (RecentItem) -> Unit) {
            title.text = item.title.ifBlank { item.name }
            val time = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(item.openedAt))
            meta.text = item.name + "  ·  " + time
            itemView.setOnClickListener { onClick(item) }
        }
    }
}

private class FolderAdapter(
    private val onClick: (TreeHtmlFile) -> Unit,
) : RecyclerView.Adapter<FolderAdapter.Holder>() {
    private val items = mutableListOf<TreeHtmlFile>()

    fun submit(next: List<TreeHtmlFile>) {
        items.clear()
        items.addAll(next)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_recent, parent, false)
        return Holder(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.bind(items[position], onClick)
    }

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        private val title: TextView = view.findViewById(R.id.item_title)
        private val meta: TextView = view.findViewById(R.id.item_meta)

        fun bind(item: TreeHtmlFile, onClick: (TreeHtmlFile) -> Unit) {
            title.text = item.name
            meta.text = item.relativePath
            itemView.setOnClickListener { onClick(item) }
        }
    }
}
