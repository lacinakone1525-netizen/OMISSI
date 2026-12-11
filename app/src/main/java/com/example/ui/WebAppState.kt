package com.example.ui

import com.example.ui.vault.VaultTab

sealed interface WebPageLoadState {
  data object InitialLoading : WebPageLoadState

  data object Ready : WebPageLoadState

  data class Error(
    val errorCode: Int,
    val description: String,
    val failingUrl: String,
  ) : WebPageLoadState
}

data class WebAppUiState(
  val homeUrl: String = BASE_URL,
  val currentUrl: String = BASE_URL,
  val pageTitle: String = "",
  val progress: Int = 0,
  val isLoading: Boolean = true,
  val canGoBack: Boolean = false,
  val canGoForward: Boolean = false,
  val isOnline: Boolean = true,
  val isImmersiveMode: Boolean = false,
  val isDesktopMode: Boolean = false,
  val loadState: WebPageLoadState = WebPageLoadState.InitialLoading,
  val showInitialSplash: Boolean = true,
  val webViewGeneration: Int = 0,
  val isVaultMode: Boolean = false,
  val requestedVaultTab: VaultTab = VaultTab.FILES,
) {
  companion object {
    const val BASE_URL = "https://funny-basbousa-07e6fd.netlify.app/"
    const val ALLOWED_HOST = "funny-basbousa-07e6fd.netlify.app"
  }
}
