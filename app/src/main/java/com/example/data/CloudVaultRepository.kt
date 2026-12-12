package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import android.util.Log
import com.example.R
import com.example.ui.components.resolveMimeType
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.ServerTimestamp
import com.google.firebase.firestore.snapshots
import androidx.annotation.Keep
import java.io.ByteArrayOutputStream
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
  CREATE("create"),
  UPDATE("update"),
  DELETE("delete"),
  LIST("list"),
  GET("get"),
  WRITE("write"),
}

fun handleFirestoreError(
  exception: Throwable,
  operationType: OperationType,
  path: String?,
): String {
  val causes = generateSequence(exception) { it.cause }
  val rootError =
    causes.firstOrNull { it is FirebaseFirestoreException }
      ?: causes.firstOrNull { it !is CancellationException }
      ?: exception

  val currentUser = runCatching { Firebase.auth.currentUser }.getOrNull()
  val providerInfoList =
    currentUser?.providerData?.map { provider ->
      JSONObject().apply {
        put("providerId", provider.providerId)
        put("email", provider.email)
      }
    } ?: emptyList()

  val authInfoJson =
    JSONObject().apply {
      put("userId", currentUser?.uid)
      put("email", currentUser?.email)
      put("emailVerified", currentUser?.isEmailVerified)
      put("tenantId", currentUser?.tenantId)
      put("providerInfo", JSONArray(providerInfoList))
    }

  val errorInfoJson =
    JSONObject().apply {
      put("error", rootError.message ?: rootError.toString())
      put("operationType", operationType.value)
      put("path", path)
      put("authInfo", authInfoJson)
    }

  val jsonString = errorInfoJson.toString()
  Log.e("FirestoreError", "Firestore Error: $jsonString")
  return jsonString
}

enum class CloudItemType {
  NOTE,
  LINK,
  IMAGE,
  DOCUMENT,
}

@Keep
@IgnoreExtraProperties
data class CloudItem(
  @com.google.firebase.firestore.DocumentId val id: String = "",
  val userId: String = "",
  val title: String = "",
  val itemType: String = CloudItemType.NOTE.name,
  val textContent: String = "",
  val mimeType: String = "text/plain",
  val contentBase64: String? = null,
  val byteSize: Long = 0L,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  fun safeType(): CloudItemType =
    enumValues<CloudItemType>().firstOrNull { it.name == itemType } ?: CloudItemType.DOCUMENT

  fun decodeBytesOrNull(): ByteArray? {
    val encoded = contentBase64 ?: return null
    if (encoded.isBlank()) return null
    return runCatching { Base64.decode(encoded, Base64.DEFAULT) }.getOrNull()
  }
}

data class PreparedCloudAttachment(
  val title: String,
  val itemType: CloudItemType,
  val mimeType: String,
  val contentBase64: String,
  val byteSize: Long,
)

class CloudFileTooLargeException(message: String) : Exception(message)

class CloudVaultRepository(
  private val db: FirebaseFirestore,
  private val auth: FirebaseAuth = Firebase.auth,
) {
  constructor(context: Context) : this(
    FirebaseFirestore.getInstance(
      context.applicationContext.getString(R.string.firestore_database_id)
    )
  )

  private fun requireUserId(): String {
    return auth.currentUser?.uid
      ?: throw IllegalStateException("User must be signed in with Google before accessing Cloud.")
  }

  fun observeCloudItems(userId: String): Flow<List<CloudItem>> = flow {
    val uid = requireUserId()
    check(uid == userId) { "Signed-in user changed; refusing cross-user query." }
    val path = "users/$userId/cloud_items"
    emitAll(
      db.collection("users")
        .document(userId)
        .collection("cloud_items")
        .orderBy("updatedAt", Query.Direction.DESCENDING)
        .snapshots()
        .map { snapshot ->
          snapshot.toObjects(
            CloudItem::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )
        }
        .catch { error ->
          val firestoreError =
            generateSequence(error) { it.cause }
              .filterIsInstance<FirebaseFirestoreException>()
              .firstOrNull()
          if (firestoreError == null && error is CancellationException) throw error
          val exceptionToLog = firestoreError ?: (error as? Exception)
          if (exceptionToLog != null && auth.currentUser?.uid == userId) {
            handleFirestoreError(exceptionToLog, OperationType.LIST, path)
          }
          throw error
        }
    )
  }

  suspend fun saveCloudNote(
    userId: String,
    title: String,
    itemType: CloudItemType,
    textContent: String,
  ): Result<Unit> {
    var docPath = "users/$userId/cloud_items"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
      val cleanTitle = title.trim().take(MAX_TITLE_LENGTH)
      require(cleanTitle.isNotEmpty()) { "Title must not be empty" }
      val cleanContent = textContent.trim().take(MAX_TEXT_LENGTH)
      val safeType =
        if (itemType == CloudItemType.LINK) CloudItemType.LINK else CloudItemType.NOTE
      val byteSize = cleanContent.toByteArray(Charsets.UTF_8).size.toLong().coerceAtMost(MAX_BYTE_SIZE)
      val docRef = db.collection("users").document(uid).collection("cloud_items").document()
      docPath = docRef.path
      val payload =
        mapOf<String, Any?>(
          "userId" to uid,
          "title" to cleanTitle,
          "itemType" to safeType.name,
          "textContent" to cleanContent,
          "mimeType" to "text/plain",
          "byteSize" to byteSize,
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        ).filterValues { it != null }
      docRef.set(payload).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun updateCloudNote(
    userId: String,
    itemId: String,
    title: String,
    textContent: String,
  ): Result<Unit> {
    var docPath = "users/$userId/cloud_items/$itemId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Signed-in user changed; refusing cross-user update." }
      require(itemId.isNotBlank()) { "Item ID must not be blank" }
      val cleanTitle = title.trim().take(MAX_TITLE_LENGTH)
      require(cleanTitle.isNotEmpty()) { "Title must not be empty" }
      val cleanContent = textContent.trim().take(MAX_TEXT_LENGTH)
      val docRef =
        db.collection("users").document(uid).collection("cloud_items").document(itemId)
      docPath = docRef.path
      docRef
        .update(
          mapOf(
            "title" to cleanTitle,
            "textContent" to cleanContent,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        .await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun saveCloudAttachment(
    userId: String,
    attachment: PreparedCloudAttachment,
  ): Result<Unit> {
    var docPath = "users/$userId/cloud_items"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Signed-in user changed; refusing cross-user write." }
      val cleanTitle = attachment.title.trim().take(MAX_TITLE_LENGTH).ifBlank { "Fichier Cloud" }
      require(attachment.contentBase64.length <= MAX_BASE64_LENGTH) {
        "Attachment exceeds Firestore document limit"
      }
      val docRef = db.collection("users").document(uid).collection("cloud_items").document()
      docPath = docRef.path
      val payload =
        mapOf<String, Any?>(
          "userId" to uid,
          "title" to cleanTitle,
          "itemType" to attachment.itemType.name,
          "textContent" to "",
          "mimeType" to attachment.mimeType.take(MAX_MIME_LENGTH),
          "contentBase64" to attachment.contentBase64,
          "byteSize" to attachment.byteSize.coerceIn(0L, MAX_BYTE_SIZE),
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        ).filterValues { it != null }
      docRef.set(payload).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun deleteCloudItem(userId: String, itemId: String): Result<Unit> {
    var docPath = "users/$userId/cloud_items/$itemId"
    return try {
      val uid = requireUserId()
      check(uid == userId) { "Signed-in user changed; refusing cross-user delete." }
      require(itemId.isNotBlank()) { "Item ID must not be blank" }
      val docRef =
        db.collection("users").document(uid).collection("cloud_items").document(itemId)
      docPath = docRef.path
      docRef.delete().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, docPath)
      Result.failure(e)
    }
  }

  suspend fun prepareCloudAttachment(
    context: Context,
    uri: Uri,
  ): Result<PreparedCloudAttachment> =
    withContext(Dispatchers.IO) {
      try {
        val resolver = context.applicationContext.contentResolver
        val displayName =
          runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
              if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) c.getString(idx) else null
              } else null
            }
          }.getOrNull()
            ?: uri.lastPathSegment?.substringAfterLast('/')
            ?: "fichier_${System.currentTimeMillis()}"

        val rawMime = runCatching { resolver.getType(uri) }.getOrNull().orEmpty()
        val mime = resolveMimeType(displayName, rawMime)
        val isImage = mime.startsWith("image/", ignoreCase = true)

        if (isImage) {
          val compressed = compressImageInMemory(resolver, uri)
          if (compressed == null || compressed.size > MAX_RAW_ATTACHMENT_BYTES) {
            return@withContext Result.failure(
              CloudFileTooLargeException("Image trop grande même après compression")
            )
          }
          val encoded = Base64.encodeToString(compressed, Base64.NO_WRAP)
          if (encoded.length > MAX_BASE64_LENGTH) {
            return@withContext Result.failure(
              CloudFileTooLargeException("Image dépasse la limite Firestore")
            )
          }
          Result.success(
            PreparedCloudAttachment(
              title = displayName.take(MAX_TITLE_LENGTH),
              itemType = CloudItemType.IMAGE,
              mimeType = "image/jpeg",
              contentBase64 = encoded,
              byteSize = compressed.size.toLong(),
            )
          )
        } else {
          val bytes = readBoundedBytes(resolver, uri, MAX_RAW_ATTACHMENT_BYTES)
            ?: return@withContext Result.failure(
              CloudFileTooLargeException("Fichier > 500 Ko")
            )
          val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
          if (encoded.length > MAX_BASE64_LENGTH) {
            return@withContext Result.failure(
              CloudFileTooLargeException("Fichier dépasse la limite Firestore")
            )
          }
          Result.success(
            PreparedCloudAttachment(
              title = displayName.take(MAX_TITLE_LENGTH),
              itemType = CloudItemType.DOCUMENT,
              mimeType = mime.ifBlank { "application/octet-stream" },
              contentBase64 = encoded,
              byteSize = bytes.size.toLong(),
            )
          )
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Result.failure(e)
      }
    }

  private fun readBoundedBytes(
    resolver: android.content.ContentResolver,
    uri: Uri,
    maxBytes: Int,
  ): ByteArray? {
    val stream =
      resolver.openInputStream(uri)
        ?: resolver.openAssetFileDescriptor(uri, "r")?.createInputStream()
        ?: return null
    return stream.use { input ->
      val out = ByteArrayOutputStream()
      val buf = ByteArray(8192)
      var total = 0
      while (true) {
        val read = input.read(buf)
        if (read <= 0) break
        total += read
        if (total > maxBytes) {
          return@use null
        }
        out.write(buf, 0, read)
      }
      out.toByteArray()
    }
  }

  private fun compressImageInMemory(
    resolver: android.content.ContentResolver,
    uri: Uri,
  ): ByteArray? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sampleSize = 1
    while (
      bounds.outWidth / sampleSize > 1280 || bounds.outHeight / sampleSize > 1280
    ) {
      sampleSize *= 2
    }
    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    val bitmap =
      resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
        ?: return null
    return try {
      var quality = 82
      var resultBytes = ByteArray(0)
      while (quality >= 35) {
        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, baos)
        resultBytes = baos.toByteArray()
        if (resultBytes.size <= MAX_RAW_ATTACHMENT_BYTES) {
          return resultBytes
        }
        quality -= 15
      }
      resultBytes.takeIf { it.isNotEmpty() && it.size <= MAX_RAW_ATTACHMENT_BYTES }
    } finally {
      bitmap.recycle()
    }
  }

  companion object {
    const val CLOUD_SPARK_QUOTA_BYTES = 1_073_741_824L
    const val MAX_TITLE_LENGTH = 120
    const val MAX_TEXT_LENGTH = 50_000
    const val MAX_MIME_LENGTH = 120
    const val MAX_RAW_ATTACHMENT_BYTES = 500_000
    const val MAX_BASE64_LENGTH = 750_000
    const val MAX_BYTE_SIZE = 1_048_576L
  }
}
