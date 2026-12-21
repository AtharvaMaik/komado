package eu.kanade.tachiyomi.ui.deeplink

import android.app.Activity
import android.content.ClipData
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.core.content.IntentCompat
import eu.kanade.tachiyomi.ui.main.MainActivity
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat

private const val MAX_SHARED_FILES = 500

/**
 * Takes books that other apps open or share, and hands them to [MainActivity] in the app's own task. MainActivity
 * can't take them itself, as it finishes right away when started inside another app's task.
 */
class OpenEpubActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uris = sharedUris()
        if (uris.isNotEmpty()) forward(uris)
        finish()
    }

    private fun sharedUris(): List<Uri> {
        val uris = try {
            when (intent.action) {
                Intent.ACTION_VIEW -> listOfNotNull(intent.data)
                Intent.ACTION_SEND -> {
                    listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
                }
                Intent.ACTION_SEND_MULTIPLE -> {
                    IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                        .orEmpty()
                        .filterIsInstance<Uri>()
                }
                else -> emptyList()
            }
        } catch (e: RuntimeException) {
            // Extras of another app's own classes can't be read here
            logcat(LogPriority.WARN, e)
            emptyList()
        }
        return uris
            .filter { it.scheme == ContentResolver.SCHEME_CONTENT || it.scheme == ContentResolver.SCHEME_FILE }
            .take(MAX_SHARED_FILES)
    }

    private fun forward(uris: List<Uri>) {
        val forwarded = Intent(this, MainActivity::class.java)
            .setAction(MainActivity.INTENT_IMPORT_EPUB)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putStringArrayListExtra(MainActivity.INTENT_IMPORT_EPUB_URIS, ArrayList(uris.map(Uri::toString)))

        // The clip carries the permission to read along. File Uris can't be put in one
        val contentUris = uris.filter { it.scheme == ContentResolver.SCHEME_CONTENT }
        if (contentUris.isNotEmpty()) {
            val clip = ClipData.newRawUri(null, contentUris.first())
            contentUris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
            val withGrant = Intent(forwarded)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .apply { clipData = clip }
            try {
                startActivity(withGrant)
                return
            } catch (e: SecurityException) {
                // There's nothing to pass on for a provider that anyone may read
                logcat(LogPriority.WARN, e)
            }
        }
        startActivity(forwarded)
    }
}
