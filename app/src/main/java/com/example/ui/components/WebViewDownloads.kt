package com.example.ui.components

import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.MimeTypeMap
import android.webkit.URLUtil
import org.json.JSONObject

class BlobDownloadBridge(
  private val onDecoded: (fileName: String, mimeType: String, bytes: ByteArray) -> Unit,
  private val onError: () -> Unit,
) {
  @JavascriptInterface
  fun saveBase64(dataUrl: String, fileName: String, mimeType: String) {
    val decoded = decodeDataUrl(dataUrl, mimeType.ifBlank { "application/octet-stream" })
    if (decoded == null) {
      onError()
      return
    }
    val (rawMime, bytes) = decoded
    val sanitized = fileName.ifBlank { "download" }.replace(Regex("[/\\\\:*?\"<>|]"), "_")
    val resolvedMime = resolveMimeType(sanitized, rawMime)
    val safeName = ensureFileExtension(sanitized, resolvedMime)
    onDecoded(safeName, resolvedMime, bytes)
  }

  @JavascriptInterface
  fun onFetchError() {
    onError()
  }
}

fun buildBlobFetchScript(
  blobUrl: String,
  suggestedName: String,
  mimeType: String,
): String {
  val quotedUrl = JSONObject.quote(blobUrl)
  val quotedName = JSONObject.quote(suggestedName)
  val quotedMime = JSONObject.quote(mimeType)
  return """
    (function() {
      try {
        var targetName = $quotedName;
        var anchors = document.querySelectorAll('a[download]');
        for (var i = 0; i < anchors.length; i++) {
          if (anchors[i].href === $quotedUrl && anchors[i].getAttribute('download')) {
            targetName = anchors[i].getAttribute('download');
            break;
          }
        }
        fetch($quotedUrl)
          .then(function(resp) { return resp.blob(); })
          .then(function(blob) {
            var reader = new FileReader();
            reader.onloadend = function() {
              if (typeof reader.result === 'string' && window.AndroidDownloadBridge) {
                window.AndroidDownloadBridge.saveBase64(reader.result, targetName, blob.type || $quotedMime);
              } else if (window.AndroidDownloadBridge) {
                window.AndroidDownloadBridge.onFetchError();
              }
            };
            reader.onerror = function() {
              if (window.AndroidDownloadBridge) window.AndroidDownloadBridge.onFetchError();
            };
            reader.readAsDataURL(blob);
          })
          .catch(function() {
            if (window.AndroidDownloadBridge) window.AndroidDownloadBridge.onFetchError();
          });
      } catch (e) {
        if (window.AndroidDownloadBridge) window.AndroidDownloadBridge.onFetchError();
      }
    })();
  """.trimIndent()
}

fun decodeDataUrl(dataUrl: String, fallbackMime: String): Pair<String, ByteArray>? {
  if (!dataUrl.startsWith("data:", ignoreCase = true)) return null
  val commaIndex = dataUrl.indexOf(',')
  if (commaIndex <= 5) return null
  val header = dataUrl.substring(5, commaIndex)
  val payload = dataUrl.substring(commaIndex + 1)
  val isBase64 = header.endsWith(";base64", ignoreCase = true)
  val mimePart =
    header
      .substringBefore(';')
      .trim()
      .ifBlank { fallbackMime }
  val bytes =
    runCatching {
      if (isBase64) {
        Base64.decode(payload, Base64.DEFAULT)
      } else {
        Uri.decode(payload).toByteArray(Charsets.UTF_8)
      }
    }.getOrNull() ?: return null
  return mimePart to bytes
}

fun saveBytesToMediaStoreDownloads(
  context: Context,
  fileName: String,
  mimeType: String,
  bytes: ByteArray,
): Uri? {
  if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
  val resolvedMime = resolveMimeType(fileName, mimeType)
  val resolver = context.contentResolver
  val values =
    ContentValues().apply {
      put(MediaStore.Downloads.DISPLAY_NAME, fileName)
      put(MediaStore.Downloads.MIME_TYPE, resolvedMime)
      put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
      put(MediaStore.Downloads.IS_PENDING, 1)
    }
  val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
  return try {
    resolver.openOutputStream(uri)?.use { stream ->
      stream.write(bytes)
      stream.flush()
    } ?: return null
    values.clear()
    values.put(MediaStore.Downloads.IS_PENDING, 0)
    resolver.update(uri, values, null, null)
    uri
  } catch (_: Exception) {
    runCatching { resolver.delete(uri, null, null) }
    null
  }
}

fun enqueueHttpDownload(
  context: Context,
  url: String,
  userAgent: String,
  contentDisposition: String?,
  mimeType: String?,
): String? {
  if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
  val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
  val resolvedMime = resolveMimeType(fileName, mimeType ?: "application/octet-stream")
  val request =
    DownloadManager.Request(Uri.parse(url)).apply {
      setTitle(fileName)
      setDescription(url)
      setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
      setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
      setMimeType(resolvedMime)
      if (userAgent.isNotBlank()) {
        addRequestHeader("User-Agent", userAgent)
      }
      val cookies = CookieManager.getInstance().getCookie(url)
      if (!cookies.isNullOrBlank()) {
        addRequestHeader("Cookie", cookies)
      }
    }
  val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager ?: return null
  return runCatching {
    manager.enqueue(request)
    fileName
  }.getOrNull()
}

fun resolveMimeType(fileName: String, fallbackMime: String): String {
  val cleanFallback = fallbackMime.substringBefore(';').trim().lowercase()
  if (cleanFallback.isNotBlank() && cleanFallback != "application/octet-stream") {
    return if (cleanFallback == "audio/mp3") "audio/mpeg" else cleanFallback
  }
  val ext = fileName.substringAfterLast('.', "").lowercase()
  if (ext.isNotEmpty() && ext != "bin") {
    MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.let { return it }
    when (ext) {
      "mp3" -> return "audio/mpeg"
      "m4a" -> return "audio/mp4"
      "wav" -> return "audio/wav"
      "ogg" -> return "audio/ogg"
      "mp4" -> return "video/mp4"
      "webm" -> return "video/webm"
      "mkv" -> return "video/x-matroska"
    }
  }
  return "application/octet-stream"
}

fun ensureFileExtension(fileName: String, mimeType: String): String {
  val cleanMime = mimeType.substringBefore(';').trim().lowercase()
  val extFromMime =
    MimeTypeMap.getSingleton().getExtensionFromMimeType(cleanMime)
      ?: when (cleanMime) {
        "audio/mpeg", "audio/mp3" -> "mp3"
        "audio/mp4", "audio/x-m4a" -> "m4a"
        "audio/wav", "audio/x-wav" -> "wav"
        "audio/ogg" -> "ogg"
        "audio/aac" -> "aac"
        "video/mp4" -> "mp4"
        "video/webm" -> "webm"
        "video/3gpp" -> "3gp"
        "image/jpeg" -> "jpg"
        "image/png" -> "png"
        "image/webp" -> "webp"
        "application/pdf" -> "pdf"
        else -> null
      }

  val baseName =
    if (fileName.endsWith(".bin", ignoreCase = true)) {
      fileName.dropLast(4).ifBlank { "download" }
    } else {
      fileName
    }

  if (baseName.contains('.') && !baseName.endsWith(".")) {
    return baseName
  }
  return if (!extFromMime.isNullOrBlank()) "$baseName.$extFromMime" else fileName
}
