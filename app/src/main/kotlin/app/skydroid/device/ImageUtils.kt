package app.skydroid.device

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

object ImageUtils {
    // 1080px / q70 is still legible for UI grounding but roughly halves the
    // upload size and vision-token cost versus 1440px / q78, so every AI
    // round is faster and cheaper.
    const val MAX_EDGE = 1080
    const val JPEG_QUALITY = 70

    fun scaleForModel(bitmap: Bitmap): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        val longest = maxOf(width, height)
        if (longest <= MAX_EDGE) return bitmap
        val scale = MAX_EDGE.toFloat() / longest
        val newWidth = (width * scale).toInt().coerceAtLeast(1)
        val newHeight = (height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, newWidth, newHeight, true)
    }

    /** Smaller JPEG data URL for the model. Pictures are never saved here (SEE-4). */
    fun toDataUrl(bitmap: Bitmap): String? {
        return try {
            val scaled = scaleForModel(bitmap)
            try {
                val out = ByteArrayOutputStream()
                val ok = scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                if (!ok) return null
                val base64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                "data:image/jpeg;base64,$base64"
            } finally {
                // Free the scaled copy (and the source when it was scaled
                // away) so full-screen bitmaps do not pile up in memory.
                if (scaled !== bitmap) {
                    try {
                        scaled.recycle()
                    } catch (_: Exception) {
                    }
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    /** Encodes and then recycles [bitmap] so callers cannot leak screenshots. */
    fun toDataUrlAndRecycle(bitmap: Bitmap): String? {
        return try {
            toDataUrl(bitmap)
        } finally {
            try {
                if (!bitmap.isRecycled) bitmap.recycle()
            } catch (_: Exception) {
            }
        }
    }

    suspend fun saveScreenshot(context: Context, bitmap: Bitmap): String = withContext(Dispatchers.IO) {
        val stamp = System.currentTimeMillis()
        val name = "SkyDroid-$stamp.png"
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, name)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/SkyDroid")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return@withContext "Couldn't save the screenshot."
                resolver.openOutputStream(uri)?.use { stream ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                }
                val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
                "Saved to Pictures/SkyDroid/$name"
            } else {
                val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "SkyDroid")
                dir.mkdirs()
                val file = File(dir, name)
                file.outputStream().use { stream ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                }
                "Saved screenshot to ${file.absolutePath}"
            }
        } catch (_: Exception) {
            "Couldn't save the screenshot."
        }
    }
}
