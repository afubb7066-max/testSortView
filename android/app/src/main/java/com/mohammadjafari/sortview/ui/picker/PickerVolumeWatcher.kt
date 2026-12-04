package com.mohammadjafari.sortview.ui.picker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/**
 * Watches storage mount/unmount/eject events so the picker's volume cards
 * refresh live when an SD card or USB-OTG drive appears or leaves.
 *
 * Uses `StorageManager.registerStorageVolumeCallback` on API 30+ and a
 * `file://`-schemed `BroadcastReceiver` on API 26–29 (protected media
 * broadcasts carry `file://` URIs and do not match without `addDataScheme`).
 */
@Composable
internal fun StorageVolumeWatcherEffect(onVolumeChange: () -> Unit) {
    val context = LocalContext.current
    val latestOnChange = rememberUpdatedState(onVolumeChange)

    DisposableEffect(context) {
        val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
        var api30Callback: StorageManager.StorageVolumeCallback? = null
        var receiver: BroadcastReceiver? = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && sm != null) {
            api30Callback = object : StorageManager.StorageVolumeCallback() {
                override fun onStateChanged(volume: StorageVolume) {
                    latestOnChange.value()
                }
            }
            try {
                sm.registerStorageVolumeCallback(
                    ContextCompat.getMainExecutor(context),
                    api30Callback,
                )
            } catch (_: Exception) {
                api30Callback = null
            }
        }
        if (api30Callback == null) {
            receiver = object : BroadcastReceiver() {
                override fun onReceive(c: Context?, i: Intent?) {
                    latestOnChange.value()
                }
            }
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_MEDIA_MOUNTED)
                addAction(Intent.ACTION_MEDIA_UNMOUNTED)
                addAction(Intent.ACTION_MEDIA_EJECT)
                addDataScheme("file")
            }
            try {
                ContextCompat.registerReceiver(
                    context,
                    receiver,
                    filter,
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )
            } catch (_: Exception) {
                receiver = null
            }
        }
        onDispose {
            if (api30Callback != null && sm != null) {
                try {
                    sm.unregisterStorageVolumeCallback(api30Callback)
                } catch (_: Exception) {
                }
            }
            if (receiver != null) {
                try {
                    context.unregisterReceiver(receiver)
                } catch (_: Exception) {
                }
            }
        }
    }
}
