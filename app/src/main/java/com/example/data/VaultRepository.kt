package com.example.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.os.StatFs
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import android.util.Log
import com.example.ui.components.resolveMimeType
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

enum class VaultCategory {
  IMAGE,
  AUDIO,
  VIDEO,
  DOCUMENT,
}

data class VaultItem(
  val id: String,
  val displayName: String,
  val storedFileName: String,
  val mimeType: String,
  val category: VaultCategory,
  val sizeBytes: Long,
  val addedAtMillis: Long,
)

data class VaultStorageStats(
  val vaultUsedBytes: Long,
  val deviceAvailableBytes: Long,
)

data class InstalledAppInfo(
  val packageName: String,
  val label: String,
)

data class VaultImportResult(
  val items: List<VaultItem>,
  val importedCount: Int,
  val failureReason: String? = null,
)

class VaultRepository(context: Context) {
  private val appContext = context.applicationContext
  private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
  private val vaultDir =
    File(appContext.filesDir, VAULT_DIR_NAME).apply {
      if (!exists()) mkdirs()
      val noMedia = File(this, ".nomedia")
      if (!noMedia.exists()) runCatching { noMedia.createNewFile() }
    }
  private val indexFile = File(vaultDir, INDEX_FILE_NAME)
  private val mutex = Mutex()

  fun hasPin(): Boolean {
    return !prefs.getString(KEY_PIN_HASH, null).isNullOrBlank()
  }

  fun setPin(pin: String) {
    val saltBytes = ByteArray(16)
    SecureRandom().nextBytes(saltBytes)
    val salt = Base64.encodeToString(saltBytes, Base64.NO_WRAP)
    val hash = hashPin(salt, pin)
    prefs.edit()
      .putString(KEY_PIN_SALT, salt)
      .putString(KEY_PIN_HASH, hash)
      .apply()
  }

  fun verifyPin(pin: String): Boolean {
    val salt = prefs.getString(KEY_PIN_SALT, null) ?: return false
    val expectedHash = prefs.getString(KEY_PIN_HASH, null) ?: return false
    val candidate = hashPin(salt, pin)
    return MessageDigest.isEqual(
      candidate.toByteArray(Charsets.UTF_8),
      expectedHash.toByteArray(Charsets.UTF_8),
    )
  }

  fun isBiometricEnabled(): Boolean {
    return prefs.getBoolean(KEY_BIOMETRIC_ENABLED, true)
  }

  fun setBiometricEnabled(enabled: Boolean) {
    prefs.edit().putBoolean(KEY_BIOMETRIC_ENABLED, enabled).apply()
  }

  private fun hashPin(salt: String, pin: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val bytes = digest.digest("$salt:$pin".toByteArray(Charsets.UTF_8))
    return Base64.encodeToString(bytes, Base64.NO_WRAP)
  }

  private fun availableVaultRoots(): List<File> {
    val roots = mutableListOf(vaultDir)
    runCatching {
      appContext.getExternalFilesDirs(null).forEach { externalRoot ->
        if (externalRoot != null && externalRoot.canWrite()) {
          val extVault = File(externalRoot, VAULT_DIR_NAME)
          if (extVault.exists() || extVault.mkdirs()) {
            val noMedia = File(extVault, ".nomedia")
            if (!noMedia.exists()) runCatching { noMedia.createNewFile() }
            if (roots.none { it.absolutePath == extVault.absolutePath }) {
              roots.add(extVault)
            }
          }
        }
      }
    }
    return roots
  }

  private fun pickBestVaultRoot(): File {
    val internalFree = runCatching { StatFs(vaultDir.absolutePath).availableBytes }.getOrDefault(0L)
    if (internalFree >= 50L * 1024L * 1024L) {
      return vaultDir
    }
    val roots = availableVaultRoots()
    return roots.maxByOrNull { root ->
      runCatching { StatFs(root.absolutePath).availableBytes }.getOrDefault(0L)
    } ?: vaultDir
  }

  fun resolveFile(item: VaultItem): File {
    val raw = item.storedFileName
    if (raw.startsWith(File.separator)) {
      val candidate = File(raw)
      if (candidate.exists()) return candidate
    }
    availableVaultRoots().forEach { root ->
      val candidate = File(root, File(raw).name)
      if (candidate.exists()) return candidate
    }
    return File(vaultDir, raw)
  }

  suspend fun loadItems(): List<VaultItem> =
    withContext(Dispatchers.IO) {
      mutex.withLock {
        readIndexLocked().filter { resolveFile(it).exists() }
      }
    }

  suspend fun getStorageStats(items: List<VaultItem>): VaultStorageStats =
    withContext(Dispatchers.IO) {
      val used = items.sumOf { it.sizeBytes }
      val distinctVolumesAvailable =
        availableVaultRoots()
          .mapNotNull { root ->
            runCatching {
              val stat = StatFs(root.absolutePath)
              stat.totalBytes to stat.availableBytes
            }.getOrNull()
          }
          .distinctBy { (total, _) -> total / (1024L * 1024L) }
          .sumOf { (_, avail) -> avail }
      VaultStorageStats(vaultUsedBytes = used, deviceAvailableBytes = distinctVolumesAvailable)
    }

  fun getPinnedAppPackages(): Set<String> {
    return prefs.getStringSet(KEY_PINNED_APPS, emptySet())?.toSet() ?: emptySet()
  }

  fun togglePinnedApp(packageName: String): Set<String> {
    val current = getPinnedAppPackages().toMutableSet()
    if (!current.add(packageName)) {
      current.remove(packageName)
    }
    prefs.edit().putStringSet(KEY_PINNED_APPS, current).apply()
    return current.toSet()
  }

  suspend fun loadInstalledApps(): List<InstalledAppInfo> =
    withContext(Dispatchers.IO) {
      val pm = appContext.packageManager
      val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
      val resolveInfos =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
          @Suppress("DEPRECATION")
          pm.queryIntentActivities(intent, 0)
        }
      resolveInfos
        .asSequence()
        .mapNotNull { info ->
          val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
          if (pkg == appContext.packageName) return@mapNotNull null
          val label = info.loadLabel(pm)?.toString()?.trim().orEmpty().ifBlank { pkg }
          InstalledAppInfo(packageName = pkg, label = label)
        }
        .distinctBy { it.packageName }
        .sortedBy { it.label.lowercase() }
        .toList()
    }

  suspend fun importUris(uris: List<Uri>): Pair<List<VaultItem>, Int> {
    val detailed = importUrisDetailed(uris)
    return detailed.items to detailed.importedCount
  }

  suspend fun importUrisDetailed(uris: List<Uri>): VaultImportResult =
    withContext(Dispatchers.IO) {
      val resolver = appContext.contentResolver
      var importedCount = 0
      var lastFailure: String? = null
      val updatedList =
        mutex.withLock {
          val current = readIndexLocked().toMutableList()
          val preferredRoot = pickBestVaultRoot()
          for (uri in uris) {
            val rawName = queryDisplayName(uri) ?: "fichier_${System.currentTimeMillis()}"
            val rawMime = runCatching { resolver.getType(uri) }.getOrNull().orEmpty()
            val resolvedMime = resolveMimeType(rawName, rawMime)
            val category = categoryForMime(resolvedMime, rawName)
            val id = UUID.randomUUID().toString()
            val rawExt =
              if (rawName.contains('.')) rawName.substringAfterLast('.', "") else ""
            val ext = rawExt.lowercase().filter { it.isLetterOrDigit() }.take(8)
            val baseFileName = if (ext.isNotBlank()) "$id.$ext" else id

            val targetRoot =
              if (preferredRoot.absolutePath != vaultDir.absolutePath) preferredRoot else vaultDir
            var destFile = File(targetRoot, baseFileName)
            var storedName =
              if (targetRoot.absolutePath == vaultDir.absolutePath) baseFileName
              else destFile.absolutePath

            var streamFailure: String? = null
            val copiedBytes =
              runCatching {
                val opened = openUriInputStreamWithReason(uri, resolvedMime)
                val input = opened.first
                if (input == null) {
                  streamFailure = opened.second ?: "flux nul (${uri.scheme}/${uri.authority})"
                  -1L
                } else {
                  input.use { src ->
                    val outStream =
                      runCatching { FileOutputStream(destFile) }.getOrElse {
                        destFile = File(vaultDir, baseFileName)
                        storedName = baseFileName
                        FileOutputStream(destFile)
                      }
                    outStream.use { output ->
                      src.copyTo(output, bufferSize = 65_536)
                    }
                  }
                }
              }.onFailure { err ->
                streamFailure = "${err.javaClass.simpleName}: ${err.message ?: uri.authority}"
                Log.w("VaultRepository", "Failed to import uri=$uri", err)
              }.getOrDefault(-1L)

            if (copiedBytes >= 0L && destFile.exists()) {
              val item =
                VaultItem(
                  id = id,
                  displayName = rawName,
                  storedFileName = storedName,
                  mimeType = resolvedMime,
                  category = category,
                  sizeBytes = destFile.length(),
                  addedAtMillis = System.currentTimeMillis(),
                )
              current.add(0, item)
              importedCount++
            } else {
              if (!streamFailure.isNullOrBlank()) {
                lastFailure = streamFailure
              }
              runCatching { destFile.delete() }
            }
          }
          runCatching { writeIndexLocked(current) }
          current.toList()
        }
      VaultImportResult(
        items = updatedList,
        importedCount = importedCount,
        failureReason = if (importedCount == 0) lastFailure else null,
      )
    }

  suspend fun deleteItem(item: VaultItem): List<VaultItem> =
    withContext(Dispatchers.IO) {
      mutex.withLock {
        runCatching { resolveFile(item).delete() }
        val updated = readIndexLocked().filterNot { it.id == item.id }
        writeIndexLocked(updated)
        updated
      }
    }

  suspend fun exportToMediaStoreDownloads(item: VaultItem): Uri? =
    withContext(Dispatchers.IO) {
      if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext null
      val srcFile = resolveFile(item)
      if (!srcFile.exists()) return@withContext null
      val resolver = appContext.contentResolver
      val values =
        ContentValues().apply {
          put(MediaStore.Downloads.DISPLAY_NAME, item.displayName)
          put(MediaStore.Downloads.MIME_TYPE, item.mimeType)
          put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
          put(MediaStore.Downloads.IS_PENDING, 1)
        }
      val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return@withContext null
      try {
        resolver.openOutputStream(uri)?.use { out ->
          FileInputStream(srcFile).use { input ->
            input.copyTo(out, bufferSize = 8192)
          }
          out.flush()
        } ?: return@withContext null
        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        uri
      } catch (_: Exception) {
        runCatching { resolver.delete(uri, null, null) }
        null
      }
    }

  suspend fun copyItemToUri(item: VaultItem, targetUri: Uri): Boolean =
    withContext(Dispatchers.IO) {
      val srcFile = resolveFile(item)
      if (!srcFile.exists()) return@withContext false
      runCatching {
        appContext.contentResolver.openOutputStream(targetUri)?.use { out ->
          FileInputStream(srcFile).use { input ->
            input.copyTo(out, bufferSize = 8192)
          }
          out.flush()
        } ?: return@withContext false
        true
      }.getOrDefault(false)
    }

  private fun openUriInputStreamWithReason(
    uri: Uri,
    mimeType: String,
  ): Pair<java.io.InputStream?, String?> {
    val resolver = appContext.contentResolver
    var lastErr: String? = null
    if (uri.scheme.equals("file", ignoreCase = true)) {
      val path = uri.path
      if (!path.isNullOrBlank()) {
        val file = File(path)
        if (file.exists() && file.canRead()) {
          val stream = runCatching { FileInputStream(file) }
            .onFailure { lastErr = "${it.javaClass.simpleName}: ${it.message}" }
            .getOrNull()
          if (stream != null) return stream to null
        } else {
          lastErr = "Accès fichier direct refusé (file://)"
        }
      }
    }
    runCatching { resolver.openInputStream(uri) }
      .onFailure { lastErr = "${it.javaClass.simpleName}: ${it.message}" }
      .getOrNull()?.let { return it to null }
    runCatching { resolver.openAssetFileDescriptor(uri, "r")?.createInputStream() }
      .onFailure { if (lastErr == null) lastErr = "${it.javaClass.simpleName}: ${it.message}" }
      .getOrNull()?.let { return it to null }
    runCatching {
      resolver.openFileDescriptor(uri, "r")?.let { ParcelFileDescriptor.AutoCloseInputStream(it) }
    }
      .onFailure { if (lastErr == null) lastErr = "${it.javaClass.simpleName}: ${it.message}" }
      .getOrNull()?.let { return it to null }
    runCatching {
      val targetMime = mimeType.ifBlank { "*/*" }
      resolver.openTypedAssetFileDescriptor(uri, targetMime, null)?.createInputStream()
    }
      .onFailure { if (lastErr == null) lastErr = "${it.javaClass.simpleName}: ${it.message}" }
      .getOrNull()?.let { return it to null }
    return null to (lastErr ?: "Flux inaccessible (${uri.scheme}/${uri.authority})")
  }

  private fun queryDisplayName(uri: Uri): String? {
    return runCatching {
      appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor ->
          if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) cursor.getString(idx) else null
          } else {
            null
          }
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
  }

  private fun categoryForMime(mimeType: String, fileName: String): VaultCategory {
    val lower = mimeType.lowercase()
    val ext = fileName.substringAfterLast('.', "").lowercase()
    return when {
      lower.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp") ->
        VaultCategory.IMAGE
      lower.startsWith("audio/") || ext in setOf("mp3", "m4a", "wav", "ogg", "aac", "flac") ->
        VaultCategory.AUDIO
      lower.startsWith("video/") || ext in setOf("mp4", "mkv", "webm", "3gp", "mov", "avi") ->
        VaultCategory.VIDEO
      else -> VaultCategory.DOCUMENT
    }
  }

  private fun readIndexLocked(): List<VaultItem> {
    if (!indexFile.exists()) return emptyList()
    val raw = runCatching { indexFile.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
    if (raw.isBlank()) return emptyList()
    return runCatching {
      val arr = JSONArray(raw)
      buildList {
        for (i in 0 until arr.length()) {
          val obj = arr.getJSONObject(i)
          val category =
            runCatching { VaultCategory.valueOf(obj.getString("category")) }
              .getOrDefault(VaultCategory.DOCUMENT)
          add(
            VaultItem(
              id = obj.getString("id"),
              displayName = obj.getString("displayName"),
              storedFileName = obj.getString("storedFileName"),
              mimeType = obj.optString("mimeType", "application/octet-stream"),
              category = category,
              sizeBytes = obj.optLong("sizeBytes", 0L),
              addedAtMillis = obj.optLong("addedAtMillis", 0L),
            )
          )
        }
      }
    }.getOrDefault(emptyList())
  }

  private fun writeIndexLocked(items: List<VaultItem>) {
    val arr = JSONArray()
    items.forEach { item ->
      arr.put(
        JSONObject().apply {
          put("id", item.id)
          put("displayName", item.displayName)
          put("storedFileName", item.storedFileName)
          put("mimeType", item.mimeType)
          put("category", item.category.name)
          put("sizeBytes", item.sizeBytes)
          put("addedAtMillis", item.addedAtMillis)
        }
      )
    }
    indexFile.writeText(arr.toString(), Charsets.UTF_8)
  }

  private companion object {
    const val PREFS_NAME = "omissi_vault_prefs"
    const val KEY_PIN_SALT = "pin_salt"
    const val KEY_PIN_HASH = "pin_hash"
    const val KEY_PINNED_APPS = "pinned_apps"
    const val KEY_BIOMETRIC_ENABLED = "biometric_enabled"
    const val VAULT_DIR_NAME = "private_vault"
    const val INDEX_FILE_NAME = "vault_index.json"
  }
}
