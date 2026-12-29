package app.prooftap.editor

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

data class RecentItem(
    val uri: String,
    val name: String,
    val title: String,
    val openedAt: Long,
    val writable: Boolean,
    val kind: String,
    val treeUri: String? = null,
    val relativePath: String? = null,
)

class RecentStore(context: Context) {
    private val prefs = context.getSharedPreferences("prooftap_recent", Context.MODE_PRIVATE)

    fun list(): List<RecentItem> {
        val raw = prefs.getString(KEY, "[]") ?: "[]"
        val array = JSONArray(raw)
        val items = mutableListOf<RecentItem>()
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            items.add(
                RecentItem(
                    uri = obj.getString("uri"),
                    name = obj.optString("name"),
                    title = obj.optString("title"),
                    openedAt = obj.optLong("openedAt"),
                    writable = obj.optBoolean("writable"),
                    kind = obj.optString("kind", KIND_FILE),
                    treeUri = obj.optString("treeUri").ifBlank { null },
                    relativePath = obj.optString("relativePath").ifBlank { null },
                ),
            )
        }
        return items.sortedByDescending { it.openedAt }
    }

    fun remember(item: RecentItem) {
        val next = list().filterNot { it.uri == item.uri }.toMutableList()
        next.add(0, item)
        val trimmed = next.take(20)
        val array = JSONArray()
        trimmed.forEach { entry ->
            array.put(
                JSONObject()
                    .put("uri", entry.uri)
                    .put("name", entry.name)
                    .put("title", entry.title)
                    .put("openedAt", entry.openedAt)
                    .put("writable", entry.writable)
                    .put("kind", entry.kind)
                    .put("treeUri", entry.treeUri ?: "")
                    .put("relativePath", entry.relativePath ?: ""),
            )
        }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    fun find(uri: String): RecentItem? = list().firstOrNull { it.uri == uri }

    companion object {
        const val KIND_FILE = "file"
        const val KIND_SAMPLE = "sample"
        const val KIND_TREE_FILE = "tree"
        private const val KEY = "items"

        fun displayTitle(html: String, fallback: String): String {
            val low = html.lowercase()
            val a = low.indexOf("<title")
            if (a >= 0) {
                val b = html.indexOf('>', a)
                val c = low.indexOf("</title>", if (b >= 0) b else a)
                if (b >= 0 && c > b) {
                    val title = HtmlPatcher.unescape(html.substring(b + 1, c)).trim()
                    if (title.isNotEmpty()) return title
                }
            }
            return fallback
        }

        fun persistableFlags(flags: Int): Int {
            var keep = 0
            if (flags and android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION != 0) {
                keep = keep or android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            }
            if (flags and android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION != 0) {
                keep = keep or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            }
            return keep
        }

        fun uriOf(item: RecentItem): Uri = Uri.parse(item.uri)
    }
}
