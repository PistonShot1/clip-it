package co.quantyr.clipit.service

import android.app.Activity
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import co.quantyr.clipit.core.SyncEngine

/**
 * Invisible activity used by the Quick Settings tile, the notification action and
 * the Android share sheet.
 *
 * Why an activity? Since Android 10 only the focused app (or the default keyboard)
 * may read the clipboard. Briefly showing this transparent activity gives us focus,
 * we read the clipboard in onWindowFocusChanged, send it, and close.
 */
class SendClipboardActivity : Activity() {
    companion object {
        /** Where the send came from, for analytics: "tile" or "notification". */
        const val EXTRA_SOURCE = "co.quantyr.clipit.SOURCE"
    }

    private var handled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SyncEngine.init(this)
        SyncService.start(this) // make sure the engine is running

        // Shared text from another app ("Share → Clipward") doesn't need clipboard access.
        if (intent?.action == Intent.ACTION_SEND) {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT)
            handled = true
            send(text)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || handled) return
        handled = true
        val cm = getSystemService(ClipboardManager::class.java)
        val text = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
        send(text)
    }

    private fun send(text: String?) {
        if (text.isNullOrEmpty()) {
            toast("Clipboard is empty"); finish(); return
        }
        if (SyncEngine.readyPeerCount() == 0) {
            toast("No paired device connected"); finish(); return
        }
        val source = if (intent?.action == Intent.ACTION_SEND) "share" else intent?.getStringExtra(EXTRA_SOURCE) ?: "tile"
        SyncEngine.broadcast(text, source) { count ->
            toast(if (count > 0) "Sent to $count device${if (count > 1) "s" else ""}" else "No paired device connected")
            finish()
        }
    }

    private fun toast(msg: String) = Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show()
}
