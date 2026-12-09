package com.mohammadjafari.sortview.media

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileNotFoundException
import java.net.URLConnection

/** User-actionable failure categories; UI layers map these to localized strings. */
enum class SystemPlayerError {
    FILE_NOT_FOUND,
    UNKNOWN_FILE_TYPE,
    NO_COMPATIBLE_APP,
    OPEN_FAILED,
}

/**
 * "Open with system player" — the Android port of the desktop
 * open_selected_with_system_player / open_file path. Shared files are exposed
 * through a FileProvider content URI with a read grant.
 *
 * Returns null on success, or an error category for the presentation layer.
 */
object SystemPlayer {

    private const val AUTHORITY_SUFFIX = ".files"

    fun openWithSystemApp(context: Context, path: String, ext: String): SystemPlayerError? {
        val file = File(path)
        if (!file.isFile) return SystemPlayerError.FILE_NOT_FOUND

        val extension = ext.trim().lowercase().removePrefix(".")
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
            ?: URLConnection.guessContentTypeFromName(file.name)
            ?: return SystemPlayerError.UNKNOWN_FILE_TYPE

        return try {
            val uri: Uri = FileProvider.getUriForFile(
                context,
                context.packageName + AUTHORITY_SUFFIX,
                file,
            )
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(intent)
            null
        } catch (_: ActivityNotFoundException) {
            SystemPlayerError.NO_COMPATIBLE_APP
        } catch (_: FileNotFoundException) {
            SystemPlayerError.FILE_NOT_FOUND
        } catch (_: Exception) {
            SystemPlayerError.OPEN_FAILED
        }
    }
}
