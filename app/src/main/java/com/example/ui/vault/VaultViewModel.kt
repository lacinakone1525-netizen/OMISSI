package com.example.ui.vault

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.example.data.InstalledAppInfo
import com.example.data.VaultCategory
import com.example.data.VaultItem
import com.example.data.VaultRepository
import com.example.data.VaultStorageStats
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PinStage {
  UNLOCK,
  CREATE_FIRST,
  CREATE_CONFIRM,
}

enum class PinError {
  NONE,
  WRONG_PIN,
  MISMATCH,
}

enum class VaultTab {
  CLOUD,
  FILES,
  APPS,
}

data class VaultUiState(
  val isUnlocked: Boolean = false,
  val pinStage: PinStage = PinStage.UNLOCK,
  val enteredPin: String = "",
  val firstPinCandidate: String = "",
  val pinError: PinError = PinError.NONE,
  val isChangingPin: Boolean = false,
  val selectedTab: VaultTab = VaultTab.CLOUD,
  val items: List<VaultItem> = emptyList(),
  val selectedCategory: VaultCategory? = null,
  val storageStats: VaultStorageStats = VaultStorageStats(0L, 0L),
  val isImporting: Boolean = false,
  val activeMediaItem: VaultItem? = null,
  val installedApps: List<InstalledAppInfo> = emptyList(),
  val pinnedPackages: Set<String> = emptySet(),
  val appSearchQuery: String = "",
  val isLoadingApps: Boolean = false,
  val isBiometricEnabled: Boolean = true,
)

class VaultViewModel(
  application: Application,
  private val savedStateHandle: SavedStateHandle,
) : AndroidViewModel(application) {
  private val repository = VaultRepository(application)

  private val restoredUnlocked = savedStateHandle.get<Boolean>(STATE_VAULT_UNLOCKED) ?: false
  private val restoredTab =
    savedStateHandle.get<String>(STATE_VAULT_SELECTED_TAB)?.let { name ->
      runCatching { VaultTab.valueOf(name) }.getOrNull()
    } ?: VaultTab.CLOUD

  private val _uiState =
    MutableStateFlow(
      VaultUiState(
        isUnlocked = restoredUnlocked && repository.hasPin(),
        pinStage = if (repository.hasPin()) PinStage.UNLOCK else PinStage.CREATE_FIRST,
        selectedTab = restoredTab,
        pinnedPackages = repository.getPinnedAppPackages(),
        isBiometricEnabled = repository.isBiometricEnabled(),
      )
    )
  val uiState: StateFlow<VaultUiState> = _uiState.asStateFlow()

  init {
    refreshItems()
    if (restoredTab == VaultTab.APPS) {
      refreshInstalledApps()
    }
  }

  fun refreshItems() {
    viewModelScope.launch {
      val items = repository.loadItems()
      val stats = repository.getStorageStats(items)
      _uiState.update { state -> state.copy(items = items, storageStats = stats) }
    }
  }

  fun selectTab(tab: VaultTab) {
    savedStateHandle[STATE_VAULT_SELECTED_TAB] = tab.name
    _uiState.update { it.copy(selectedTab = tab) }
    if (tab == VaultTab.APPS && _uiState.value.installedApps.isEmpty()) {
      refreshInstalledApps()
    }
  }

  fun refreshInstalledApps() {
    viewModelScope.launch {
      _uiState.update { it.copy(isLoadingApps = true) }
      val apps = repository.loadInstalledApps()
      val pinned = repository.getPinnedAppPackages()
      _uiState.update {
        it.copy(
          installedApps = apps,
          pinnedPackages = pinned,
          isLoadingApps = false,
        )
      }
    }
  }

  fun updateAppSearchQuery(query: String) {
    _uiState.update { it.copy(appSearchQuery = query) }
  }

  fun togglePinApp(packageName: String) {
    val updated = repository.togglePinnedApp(packageName)
    _uiState.update { it.copy(pinnedPackages = updated) }
  }

  fun onPinDigit(digit: Char, onPinChangedSuccess: () -> Unit = {}) {
    val current = _uiState.value
    if (current.enteredPin.length >= 4) return
    val nextPin = current.enteredPin + digit
    if (nextPin.length < 4) {
      _uiState.update { it.copy(enteredPin = nextPin, pinError = PinError.NONE) }
      return
    }

    when (current.pinStage) {
      PinStage.CREATE_FIRST -> {
        _uiState.update {
          it.copy(
            enteredPin = "",
            firstPinCandidate = nextPin,
            pinStage = PinStage.CREATE_CONFIRM,
            pinError = PinError.NONE,
          )
        }
      }
      PinStage.CREATE_CONFIRM -> {
        if (nextPin == current.firstPinCandidate) {
          val wasChanging = current.isChangingPin
          repository.setPin(nextPin)
          savedStateHandle[STATE_VAULT_UNLOCKED] = true
          _uiState.update {
            it.copy(
              isUnlocked = true,
              enteredPin = "",
              firstPinCandidate = "",
              pinStage = PinStage.UNLOCK,
              pinError = PinError.NONE,
              isChangingPin = false,
            )
          }
          if (wasChanging) onPinChangedSuccess()
        } else {
          _uiState.update {
            it.copy(
              enteredPin = "",
              firstPinCandidate = "",
              pinStage = PinStage.CREATE_FIRST,
              pinError = PinError.MISMATCH,
            )
          }
        }
      }
      PinStage.UNLOCK -> {
        if (repository.verifyPin(nextPin)) {
          savedStateHandle[STATE_VAULT_UNLOCKED] = true
          _uiState.update {
            it.copy(
              isUnlocked = true,
              enteredPin = "",
              pinError = PinError.NONE,
            )
          }
          refreshItems()
        } else {
          _uiState.update {
            it.copy(
              enteredPin = "",
              pinError = PinError.WRONG_PIN,
            )
          }
        }
      }
    }
  }

  fun onPinBackspace() {
    _uiState.update { state ->
      if (state.enteredPin.isEmpty()) state
      else state.copy(enteredPin = state.enteredPin.dropLast(1), pinError = PinError.NONE)
    }
  }

  fun unlockWithBiometric() {
    val current = _uiState.value
    if (current.pinStage != PinStage.UNLOCK || current.isChangingPin) return
    savedStateHandle[STATE_VAULT_UNLOCKED] = true
    _uiState.update {
      it.copy(
        isUnlocked = true,
        enteredPin = "",
        pinError = PinError.NONE,
      )
    }
    refreshItems()
  }

  fun toggleBiometricUnlock(): Boolean {
    val next = !_uiState.value.isBiometricEnabled
    repository.setBiometricEnabled(next)
    _uiState.update { it.copy(isBiometricEnabled = next) }
    return next
  }

  fun lockVault() {
    savedStateHandle[STATE_VAULT_UNLOCKED] = false
    _uiState.update { state ->
      state.copy(
        isUnlocked = false,
        enteredPin = "",
        firstPinCandidate = "",
        pinStage = if (repository.hasPin()) PinStage.UNLOCK else PinStage.CREATE_FIRST,
        pinError = PinError.NONE,
        isChangingPin = false,
        activeMediaItem = null,
      )
    }
  }

  fun startPinChange() {
    savedStateHandle[STATE_VAULT_UNLOCKED] = false
    _uiState.update {
      it.copy(
        isUnlocked = false,
        enteredPin = "",
        firstPinCandidate = "",
        pinStage = PinStage.CREATE_FIRST,
        pinError = PinError.NONE,
        isChangingPin = true,
        activeMediaItem = null,
      )
    }
  }

  fun cancelPinChangeIfUnlocked() {
    if (_uiState.value.isChangingPin && repository.hasPin()) {
      savedStateHandle[STATE_VAULT_UNLOCKED] = true
      _uiState.update {
        it.copy(
          isUnlocked = true,
          enteredPin = "",
          firstPinCandidate = "",
          pinStage = PinStage.UNLOCK,
          pinError = PinError.NONE,
          isChangingPin = false,
        )
      }
    }
  }

  fun selectCategory(category: VaultCategory?) {
    _uiState.update { it.copy(selectedCategory = category) }
  }

  fun openItem(item: VaultItem) {
    _uiState.update { it.copy(activeMediaItem = item) }
  }

  fun closeActiveItem() {
    _uiState.update { it.copy(activeMediaItem = null) }
  }

  fun resolveFile(item: VaultItem): File = repository.resolveFile(item)

  fun importUris(
    uris: List<Uri>,
    onCompleted: (importedCount: Int, totalCount: Int, failureReason: String?) -> Unit,
  ) {
    if (uris.isEmpty()) return
    viewModelScope.launch {
      _uiState.update { it.copy(isImporting = true) }
      try {
        val result = repository.importUrisDetailed(uris)
        val stats = repository.getStorageStats(result.items)
        _uiState.update {
          it.copy(
            items = result.items,
            storageStats = stats,
            isImporting = false,
          )
        }
        onCompleted(result.importedCount, uris.size, result.failureReason)
      } catch (e: Exception) {
        _uiState.update { it.copy(isImporting = false) }
        onCompleted(0, uris.size, "${e.javaClass.simpleName}: ${e.message}")
      }
    }
  }

  fun deleteItem(item: VaultItem, onDeleted: () -> Unit) {
    viewModelScope.launch {
      val updated = repository.deleteItem(item)
      val stats = repository.getStorageStats(updated)
      _uiState.update { state ->
        state.copy(
          items = updated,
          storageStats = stats,
          activeMediaItem = if (state.activeMediaItem?.id == item.id) null else state.activeMediaItem,
        )
      }
      onDeleted()
    }
  }

  fun exportItemToDownloads(
    item: VaultItem,
    onMediaStoreSaved: (Uri) -> Unit,
    onNeedSafFallback: (VaultItem) -> Unit,
  ) {
    viewModelScope.launch {
      val savedUri = repository.exportToMediaStoreDownloads(item)
      if (savedUri != null) {
        onMediaStoreSaved(savedUri)
      } else {
        onNeedSafFallback(item)
      }
    }
  }

  fun copyItemToUri(item: VaultItem, targetUri: Uri, onCompleted: (Boolean) -> Unit) {
    viewModelScope.launch {
      val ok = repository.copyItemToUri(item, targetUri)
      onCompleted(ok)
    }
  }

  private companion object {
    const val STATE_VAULT_UNLOCKED = "state_vault_unlocked"
    const val STATE_VAULT_SELECTED_TAB = "state_vault_selected_tab"
  }
}
