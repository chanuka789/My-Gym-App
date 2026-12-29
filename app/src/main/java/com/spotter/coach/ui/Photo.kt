package com.spotter.coach.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.core.content.FileProvider
import com.spotter.coach.SpotterApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class PhotoPicker(val camera: () -> Unit, val gallery: () -> Unit)

object Photos {
    /** Copies a picture into the app's own folder, small enough to send and store. The original file and its location data are not kept. */
    suspend fun import(c: Context, uri: Uri, max: Int = 1200): String? = withContext(Dispatchers.IO) {
        runCatching {
            val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(c.contentResolver, uri)) { d, info, _ -> val s = max.toFloat() / maxOf(info.size.width, info.size.height); if (s < 1) d.setTargetSize((info.size.width * s).toInt().coerceAtLeast(1), (info.size.height * s).toInt().coerceAtLeast(1)); d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE }
            val f = File(File(c.filesDir, "photos").apply { mkdirs() }, "p${System.currentTimeMillis()}.jpg"); f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 86, it) }; f.absolutePath
        }.getOrNull()
    }
}

@Composable fun rememberPhoto(app: SpotterApp, onPhoto: (String) -> Unit): PhotoPicker {
    val scope = rememberCoroutineScope(); var shot by rememberSaveable { mutableStateOf<String?>(null) }; val cb by rememberUpdatedState(onPhoto)
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) scope.launch { Photos.import(app, u)?.let { cb(it) } } }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> val p = shot; if (ok && p != null) scope.launch { Photos.import(app, Uri.fromFile(File(p)))?.let { cb(it) }; File(p).delete() } }
    return remember { PhotoPicker(camera = { val f = File(File(app.cacheDir, "camera").apply { mkdirs() }, "shot.jpg"); shot = f.absolutePath; runCatching { camera.launch(FileProvider.getUriForFile(app, app.packageName + ".files", f)) } }, gallery = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) }
}
