package com.mohammadjafari.sortview.media

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.mohammadjafari.sortview.R
import java.io.File
import java.io.FileNotFoundException
import java.net.URLConnection

/**
 * "Open with system player" — the Android port of the desktop
 * open_selected_with_system_player / open_file path. Shared files are exposed
 * through a FileProvider content URI with a read grant.
 *
 * Returns null on success, or a localized, user-readable error message.
 */
object SystemPlayer {

    private const val AUTHORITY_SUFFIX = ".files"

    fun openWithSystemApp(context: Context, path: String, ext: String): String? {
        val file = File(path)
        if (!file.isFile) return context.getString(R.string.err_file_not_found)

        val extension = ext.trim().lowercase().removePrefix(".")
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
            ?: URLConnection.guessContentTypeFromName(file.name)
            ?: return context.getString(R.string.err_unknown_file_type)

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
            context.getString(R.string.err_no_compatible_app)
        } catch (_: FileNotFoundException) {
            context.getString(R.string.err_file_not_found)
        } catch (e: Exception) {
            e.message?.takeIf { it.isNotBlank() } ?: context.getString(R.string.err_open_failed)
        }
    }
}
