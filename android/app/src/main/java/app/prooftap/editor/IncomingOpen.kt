package app.prooftap.editor

import android.content.Intent
import android.net.Uri
import android.os.Build

data class IncomingFile(
    val uri: Uri,
    val grantFlags: Int,
)

object IncomingOpen {
    fun from(intent: Intent?): IncomingFile? {
        if (intent == null) return null
        val action = intent.action ?: return null
        if (action != Intent.ACTION_VIEW && action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) {
            return null
        }
        val uri = uriFrom(intent) ?: return null
        return IncomingFile(uri, intent.flags)
    }

    private fun uriFrom(intent: Intent): Uri? {
        intent.data?.let { return it }
        streamUri(intent)?.let { return it }
        val clip = intent.clipData
        if (clip != null && clip.itemCount > 0) {
            clip.getItemAt(0).uri?.let { return it }
        }
        return null
    }

    private fun streamUri(intent: Intent): Uri? {
        return if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }
    }
}
