package com.example.ui.vault

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CloudFileTooLargeException
import com.example.data.CloudItem
import com.example.data.CloudItemType
import com.example.data.CloudVaultRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface CloudUiState<out T> {
  data object Loading : CloudUiState<Nothing>

  data class Success<T>(val data: T) : CloudUiState<T>

  data class Error(val message: String, val isQuotaExceeded: Boolean = false) :
    CloudUiState<Nothing>
}

class CloudVaultViewModel(
  private val repository: CloudVaultRepository,
  private val currentUserId: String,
) : ViewModel() {

  val itemsState: StateFlow<CloudUiState<List<CloudItem>>> =
    repository
      .observeCloudItems(currentUserId)
      .map<List<CloudItem>, CloudUiState<List<CloudItem>>> { CloudUiState.Success(it) }
      .catch { error ->
        val firestoreError =
          generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        val rawMsg = rootError.message.orEmpty()
        Log.w(TAG, "Error observing cloud items", rootError)
        val isQuota = rawMsg.contains("Quota exceeded", ignoreCase = true)
        emit(
          CloudUiState.Error(
            message = rawMsg.ifBlank { "Impossible de charger l'espace Cloud" },
            isQuotaExceeded = isQuota,
          )
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = CloudUiState.Loading,
      )

  private val _selectedFilter = MutableStateFlow<CloudItemType?>(null)
  val selectedFilter: StateFlow<CloudItemType?> = _selectedFilter.asStateFlow()

  private val _isUploading = MutableStateFlow(false)
  val isUploading: StateFlow<Boolean> = _isUploading.asStateFlow()

  fun selectFilter(type: CloudItemType?) {
    _selectedFilter.value = type
  }

  fun saveNoteOrLink(
    title: String,
    type: CloudItemType,
    content: String,
    onResult: (Result<Unit>) -> Unit,
  ) {
    viewModelScope.launch {
      _isUploading.update { true }
      val result = repository.saveCloudNote(currentUserId, title, type, content)
      _isUploading.update { false }
      onResult(result)
    }
  }

  fun updateNoteOrLink(
    itemId: String,
    title: String,
    content: String,
    onResult: (Result<Unit>) -> Unit,
  ) {
    viewModelScope.launch {
      _isUploading.update { true }
      val result = repository.updateCloudNote(currentUserId, itemId, title, content)
      _isUploading.update { false }
      onResult(result)
    }
  }

  fun uploadUris(
    context: Context,
    uris: List<Uri>,
    onResult: (uploadedCount: Int, error: Throwable?) -> Unit,
  ) {
    if (uris.isEmpty()) return
    viewModelScope.launch {
      _isUploading.update { true }
      var uploaded = 0
      var lastError: Throwable? = null
      try {
        for (uri in uris) {
          val prepared = repository.prepareCloudAttachment(context, uri)
          val attachment = prepared.getOrElse { err ->
            lastError = err
            continue
          }
          val saved = repository.saveCloudAttachment(currentUserId, attachment)
          if (saved.isSuccess) {
            uploaded++
          } else {
            lastError = saved.exceptionOrNull()
          }
        }
      } catch (e: CancellationException) {
        _isUploading.update { false }
        throw e
      } catch (e: Exception) {
        lastError = e
      }
      _isUploading.update { false }
      onResult(uploaded, lastError)
    }
  }

  fun deleteItem(itemId: String, onResult: (Result<Unit>) -> Unit) {
    viewModelScope.launch {
      val result = repository.deleteCloudItem(currentUserId, itemId)
      onResult(result)
    }
  }

  fun isTooLargeError(error: Throwable?): Boolean = error is CloudFileTooLargeException

  private companion object {
    const val TAG = "CloudVaultVM"
    const val STOP_TIMEOUT_MILLIS = 5000L
  }
}
