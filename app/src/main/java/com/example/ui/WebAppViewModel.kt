package com.example.ui

import android.app.Application
import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.example.data.NetworkMonitor
import com.example.ui.vault.VaultTab
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class WebAppViewModel(
  application: Application,
  private val savedStateHandle: SavedStateHandle,
) : AndroidViewModel(application) {
  private val prefs =
    application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
  private val networkMonitor = NetworkMonitor(application)
  private var lastRendererCrashTimeMillis = 0L
  private var recentRendererCrashCount = 0

  private val restoredUrl =
    savedStateHandle.get<String>(STATE_CURRENT_URL)?.takeIf { it.isNotBlank() } ?: WebAppUiState.BASE_URL
  private val restoredVaultMode = savedStateHandle.get<Boolean>(STATE_VAULT_MODE) ?: false
  private val restoredVaultTab =
    savedStateHandle.get<String>(STATE_VAULT_TAB)?.let { name ->
      runCatching { VaultTab.valueOf(name) }.getOrNull()
    } ?: VaultTab.FILES

  private val _uiState =
    MutableStateFlow(
      WebAppUiState(
        currentUrl = restoredUrl,
        isOnline = networkMonitor.isOnline.value,
        isImmersiveMode = prefs.getBoolean(KEY_IMMERSIVE_MODE, false),
        isDesktopMode = prefs.getBoolean(KEY_DESKTOP_MODE, false),
        isVaultMode = restoredVaultMode,
        requestedVaultTab = restoredVaultTab,
      )
    )
  val uiState: StateFlow<WebAppUiState> = _uiState.asStateFlow()

  init {
    viewModelScope.launch {
      networkMonitor.isOnline.collect { online ->
        _uiState.update { state -> state.copy(isOnline = online) }
      }
    }
  }

  fun onProgressChanged(newProgress: Int) {
    _uiState.update { state ->
      val shouldHideSplash = state.showInitialSplash && newProgress >= 85
      val nextLoadState =
        if (newProgress >= 100 && state.loadState is WebPageLoadState.InitialLoading) {
          WebPageLoadState.Ready
        } else {
          state.loadState
        }
      state.copy(
        progress = newProgress,
        isLoading = newProgress < 100,
        showInitialSplash = if (shouldHideSplash) false else state.showInitialSplash,
        loadState = nextLoadState,
      )
    }
  }

  fun dismissSplash() {
    _uiState.update { state ->
      if (state.showInitialSplash) state.copy(showInitialSplash = false) else state
    }
  }

  fun onPageStarted(url: String?, canGoBack: Boolean, canGoForward: Boolean) {
    if (!url.isNullOrBlank()) {
      savedStateHandle[STATE_CURRENT_URL] = url
    }
    _uiState.update { state ->
      state.copy(
        currentUrl = url ?: state.currentUrl,
        isLoading = true,
        canGoBack = canGoBack,
        canGoForward = canGoForward,
        loadState =
          if (state.loadState is WebPageLoadState.Error) {
            WebPageLoadState.InitialLoading
          } else {
            state.loadState
          },
      )
    }
  }

  fun onPageFinished(
    url: String?,
    title: String?,
    canGoBack: Boolean,
    canGoForward: Boolean,
  ) {
    if (!url.isNullOrBlank()) {
      savedStateHandle[STATE_CURRENT_URL] = url
    }
    _uiState.update { state ->
      state.copy(
        currentUrl = url ?: state.currentUrl,
        pageTitle = title?.takeIf { it.isNotBlank() && it != "about:blank" } ?: state.pageTitle,
        progress = 100,
        isLoading = false,
        canGoBack = canGoBack,
        canGoForward = canGoForward,
        showInitialSplash = false,
        loadState =
          if (state.loadState is WebPageLoadState.Error) {
            state.loadState
          } else {
            WebPageLoadState.Ready
          },
      )
    }
  }

  fun onNavigationStateChanged(canGoBack: Boolean, canGoForward: Boolean) {
    _uiState.update { state ->
      state.copy(canGoBack = canGoBack, canGoForward = canGoForward)
    }
  }

  fun onTitleReceived(title: String?) {
    if (!title.isNullOrBlank() && title != "about:blank") {
      _uiState.update { state -> state.copy(pageTitle = title) }
    }
  }

  fun onMainFrameError(errorCode: Int, description: String, failingUrl: String) {
    _uiState.update { state ->
      state.copy(
        isLoading = false,
        showInitialSplash = false,
        loadState = WebPageLoadState.Error(errorCode, description, failingUrl),
      )
    }
  }

  fun onRendererProcessGone(failingUrl: String) {
    val now = SystemClock.elapsedRealtime()
    if (now - lastRendererCrashTimeMillis < 15_000L) {
      recentRendererCrashCount++
    } else {
      recentRendererCrashCount = 1
    }
    lastRendererCrashTimeMillis = now

    if (recentRendererCrashCount <= 2) {
      _uiState.update { state ->
        state.copy(
          currentUrl = failingUrl.ifBlank { state.currentUrl },
          isLoading = true,
          progress = 10,
          loadState = WebPageLoadState.InitialLoading,
          webViewGeneration = state.webViewGeneration + 1,
        )
      }
    } else {
      _uiState.update { state ->
        state.copy(
          isLoading = false,
          showInitialSplash = false,
          loadState = WebPageLoadState.Error(-1, "Renderer restarted", failingUrl),
        )
      }
    }
  }

  fun onRetryRequested() {
    val onlineNow = networkMonitor.checkCurrentConnectivity()
    _uiState.update { state ->
      val needsRecreation =
        state.loadState is WebPageLoadState.Error && state.loadState.errorCode == -1
      state.copy(
        isOnline = onlineNow,
        isLoading = true,
        progress = 10,
        loadState = WebPageLoadState.InitialLoading,
        webViewGeneration =
          if (needsRecreation) state.webViewGeneration + 1 else state.webViewGeneration,
      )
    }
  }

  fun toggleImmersiveMode() {
    val next = !_uiState.value.isImmersiveMode
    prefs.edit().putBoolean(KEY_IMMERSIVE_MODE, next).apply()
    _uiState.update { state -> state.copy(isImmersiveMode = next) }
  }

  fun setImmersiveMode(enabled: Boolean) {
    prefs.edit().putBoolean(KEY_IMMERSIVE_MODE, enabled).apply()
    _uiState.update { state -> state.copy(isImmersiveMode = enabled) }
  }

  fun toggleDesktopMode() {
    val next = !_uiState.value.isDesktopMode
    prefs.edit().putBoolean(KEY_DESKTOP_MODE, next).apply()
    _uiState.update { state -> state.copy(isDesktopMode = next) }
  }

  fun openVaultMode(initialTab: VaultTab = VaultTab.FILES) {
    savedStateHandle[STATE_VAULT_MODE] = true
    savedStateHandle[STATE_VAULT_TAB] = initialTab.name
    _uiState.update { state -> state.copy(isVaultMode = true, requestedVaultTab = initialTab) }
  }

  fun closeVaultMode() {
    savedStateHandle[STATE_VAULT_MODE] = false
    _uiState.update { state -> state.copy(isVaultMode = false) }
  }

  override fun onCleared() {
    super.onCleared()
    networkMonitor.dispose()
  }

  private companion object {
    const val PREFS_NAME = "basbousa_prefs"
    const val KEY_IMMERSIVE_MODE = "immersive_mode_v2"
    const val KEY_DESKTOP_MODE = "desktop_mode"
    const val STATE_CURRENT_URL = "state_current_url"
    const val STATE_VAULT_MODE = "state_vault_mode"
    const val STATE_VAULT_TAB = "state_vault_tab"
  }
}
