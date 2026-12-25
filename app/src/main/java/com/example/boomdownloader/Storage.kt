package com.example.boomdownloader

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume

/** yt-dlp/FFmpeg write to the app folder; finished files are published to Downloads/BoomDownloader. */
object Storage {
  const val FOLDER = "BoomDownloader"

  val permission: String? =
    if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) Manifest.permission.WRITE_EXTERNAL_STORAGE else null

  fun hasPermission(context: Context): Boolean =
    permission == null || ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

  fun newWorkDir(context: Context): File {
    val root = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
    return File(root, "job-${System.currentTimeMillis()}-${(Math.random() * 10000).toInt()}").apply { mkdirs() }
  }

  suspend fun publish(context: Context, file: File): Uri? {
    val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase())
      ?: "application/octet-stream"
    return try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val values = ContentValues().apply {
          put(MediaStore.Downloads.DISPLAY_NAME, file.name)
          put(MediaStore.Downloads.MIME_TYPE, mime)
          put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$FOLDER")
          put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
        resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        uri
      } else {
        @Suppress("DEPRECATION")
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), FOLDER)
        dir.mkdirs()
        val target = uniqueFile(dir, file.name)
        file.copyTo(target)
        scan(context, target, mime)
      }
    } finally {
      file.delete()
    }
  }

  fun open(context: Context, uri: Uri) {
    val intent = android.content.Intent(android.content.Intent.ACTION_VIEW)
      .setDataAndType(uri, context.contentResolver.getType(uri))
      .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
      context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
      android.widget.Toast.makeText(context, "এই ফাইল খোলার অ্যাপ নেই", android.widget.Toast.LENGTH_SHORT).show()
    }
  }

  private fun uniqueFile(dir: File, name: String): File {
    var target = File(dir, name)
    var n = 1
    while (target.exists()) {
      target = File(dir, "${name.substringBeforeLast('.')} ($n).${name.substringAfterLast('.')}")
      n++
    }
    return target
  }

  private suspend fun scan(context: Context, file: File, mime: String): Uri? =
    suspendCancellableCoroutine { cont ->
      MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf(mime)) { _, uri ->
        if (cont.isActive) cont.resume(uri)
      }
    }
}
