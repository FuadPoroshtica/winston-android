package lo.cafe.winston.ui.media

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import lo.cafe.winston.appContainer
import lo.cafe.winston.data.net.await
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * Lightbox "save" and "share" (port of iOS `saveMedia` and `downloadAndSaveImage`): downloads with the app's OkHttp
 * client and writes to the gallery (`Pictures/Winston`) or to `cacheDir/shared/` for the share sheet.
 */
internal object MediaFiles {
    private const val ALBUM = "Winston"
    private const val SHARED_DIR = "shared"
    private const val SHARED_PREFIX = "media_"
    private const val SHARED_MAX_AGE_MS = 24L * 60 * 60 * 1000

    /**
     * Saves [url] to the gallery. API 29+ goes through MediaStore (no permission); API 26–28 writes to the public
     * Pictures folder, which needs WRITE_EXTERNAL_STORAGE to have been granted by the caller.
     */
    suspend fun saveToGallery(context: Context, url: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            download(url) { input, mime ->
                val name = fileName(url, mime, prefix = "winston_")
                if (Build.VERSION.SDK_INT >= 29) insertIntoMediaStore(context, input, name, mime) else writeLegacy(context, input, name, mime)
            }
        }.getOrDefault(false)
    }

    /** Downloads [url] into `cacheDir/shared/` and opens the share sheet with it. Returns false if the download failed. */
    suspend fun share(context: Context, url: String): Boolean {
        val file = withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(context.cacheDir, SHARED_DIR).apply { mkdirs() }
                val now = System.currentTimeMillis()
                dir.listFiles()
                    ?.filter { it.name.startsWith(SHARED_PREFIX) && now - it.lastModified() > SHARED_MAX_AGE_MS }
                    ?.forEach { it.delete() }
                download(url) { input, mime ->
                    File(dir, fileName(url, mime, prefix = SHARED_PREFIX)).also { file -> file.outputStream().use { input.copyTo(it) } }
                }
            }.getOrNull()
        } ?: return false
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(null, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, null))
        return true
    }

    private suspend fun <T> download(url: String, write: (InputStream, String) -> T): T {
        val response = appContainer.okHttp.newCall(Request.Builder().url(url).build()).await()
        response.use {
            if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
            val body = it.body ?: throw IOException("Empty response")
            val mime = body.contentType()
                ?.let { type -> "${type.type}/${type.subtype}" }
                ?.takeIf { type -> type.startsWith("image/") || type.startsWith("video/") }
                ?: mimeFromUrl(url)
            return body.byteStream().use { input -> write(input, mime) }
        }
    }

    @RequiresApi(29)
    private fun insertIntoMediaStore(context: Context, input: InputStream, name: String, mime: String): Boolean {
        val resolver = context.contentResolver
        val video = mime.startsWith("video/")
        val collection = if (video) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES}/$ALBUM")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri: Uri = resolver.insert(collection, values) ?: return false
        return try {
            resolver.openOutputStream(uri)?.use { input.copyTo(it) } ?: throw IOException("No output stream")
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            true
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            false
        }
    }

    @Suppress("DEPRECATION")
    private fun writeLegacy(context: Context, input: InputStream, name: String, mime: String): Boolean {
        val type = if (mime.startsWith("video/")) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
        val dir = File(Environment.getExternalStoragePublicDirectory(type), ALBUM).apply { mkdirs() }
        val file = File(dir, name)
        file.outputStream().use { input.copyTo(it) }
        MediaScannerConnection.scanFile(context.applicationContext, arrayOf(file.absolutePath), arrayOf(mime), null)
        return true
    }

    private fun mimeFromUrl(url: String): String = when (url.substringBefore('?').substringAfterLast('.', "").lowercase()) {
        "png" -> "image/png"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "mp4" -> "video/mp4"
        else -> "image/jpeg"
    }

    private fun extension(mime: String): String = when (mime.lowercase()) {
        "image/png" -> "png"
        "image/gif" -> "gif"
        "image/webp" -> "webp"
        "video/mp4" -> "mp4"
        else -> "jpg"
    }

    /** `<prefix><original name>.<ext>`, falling back to a timestamp when the URL has no usable name. */
    private fun fileName(url: String, mime: String, prefix: String): String {
        val base = url.substringBefore('?').substringAfterLast('/').substringBeforeLast('.')
            .filter { it.isLetterOrDigit() || it == '-' || it == '_' }
            .take(64)
            .ifEmpty { System.currentTimeMillis().toString() }
        return "$prefix$base.${extension(mime)}"
    }
}
