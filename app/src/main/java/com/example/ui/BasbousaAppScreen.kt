package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.WebView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.ui.components.BottomControlBar
import com.example.ui.components.FloatingRestoreBarPill
import com.example.ui.components.OfflineOrErrorOverlay
import com.example.ui.components.SiteOptionsSheet
import com.example.ui.components.SplashOverlay
import com.example.ui.components.TopStatusStrip
import com.example.ui.components.WebViewContainer
import com.example.ui.components.openExternalUri
import kotlinx.coroutines.launch

@Composable
fun BasbousaAppScreen(
  viewModel: WebAppViewModel = viewModel(),
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()

  var webView by remember { mutableStateOf<WebView?>(null) }
  var showOptionsSheet by remember { mutableStateOf(false) }

  val noBrowserMsg = context.getString(R.string.no_browser_message)
  val cacheClearedMsg = context.getString(R.string.cache_cleared_message)
  val urlCopiedMsg = context.getString(R.string.url_copied_message)
  val downloadStartedMsg = context.getString(R.string.download_started_message)
  val shareTitle = context.getString(R.string.share_chooser_title)

  LaunchedEffect(uiState.showInitialSplash) {
    if (uiState.showInitialSplash) {
      kotlinx.coroutines.delay(2500L)
      viewModel.dismissSplash()
    }
  }

  Scaffold(
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    bottomBar = {
      AnimatedVisibility(
        visible = !uiState.isImmersiveMode,
        enter = fadeIn() + slideInVertically { it },
        exit = fadeOut() + slideOutVertically { it },
      ) {
        BottomControlBar(
          canGoBack = uiState.canGoBack,
          canGoForward = uiState.canGoForward,
          isLoading = uiState.isLoading,
          onBack = { webView?.takeIf { it.canGoBack() }?.goBack() },
          onForward = { webView?.takeIf { it.canGoForward() }?.goForward() },
          onHome = {
            viewModel.onRetryRequested()
            webView?.loadUrl(uiState.homeUrl)
          },
          onRefreshOrStop = {
            val view = webView ?: return@BottomControlBar
            if (uiState.isLoading) {
              view.stopLoading()
            } else {
              viewModel.onRetryRequested()
              view.reload()
            }
          },
          onOpenOptions = { showOptionsSheet = true },
        )
      }
    },
  ) { innerPadding ->
    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .padding(innerPadding)
          .consumeWindowInsets(innerPadding),
    ) {
      val bottomInsetsModifier =
        if (uiState.isImmersiveMode) {
          Modifier.windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
        } else {
          Modifier.imePadding()
        }

      Column(
        modifier =
          Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))
            .then(bottomInsetsModifier),
      ) {
        TopStatusStrip(
          isLoading = uiState.isLoading,
          progress = uiState.progress,
          isOnline = uiState.isOnline,
        )

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
          WebViewContainer(
            url = uiState.currentUrl.ifBlank { uiState.homeUrl },
            isDesktopMode = uiState.isDesktopMode,
            canGoBack = uiState.canGoBack,
            webViewGeneration = uiState.webViewGeneration,
            onWebViewReady = { webView = it },
            onProgressChanged = viewModel::onProgressChanged,
            onPageStarted = viewModel::onPageStarted,
            onPageFinished = viewModel::onPageFinished,
            onNavigationStateChanged = viewModel::onNavigationStateChanged,
            onTitleReceived = viewModel::onTitleReceived,
            onMainFrameError = viewModel::onMainFrameError,
            onExternalNavigationFailed = {
              scope.launch { snackbarHostState.showSnackbar(noBrowserMsg) }
            },
            onDownloadTriggered = {
              scope.launch { snackbarHostState.showSnackbar(downloadStartedMsg) }
            },
            modifier = Modifier.fillMaxSize(),
          )

          val errorState = uiState.loadState
          if (errorState is WebPageLoadState.Error) {
            OfflineOrErrorOverlay(
              error = errorState,
              isOnline = uiState.isOnline,
              onRetry = {
                viewModel.onRetryRequested()
                if (errorState.errorCode != -1) {
                  val target = errorState.failingUrl.ifBlank { uiState.homeUrl }
                  webView?.loadUrl(target)
                }
              },
              onOpenInBrowser = {
                val target = errorState.failingUrl.ifBlank { uiState.currentUrl }
                openExternalUri(context, Uri.parse(target)) {
                  scope.launch { snackbarHostState.showSnackbar(noBrowserMsg) }
                }
              },
            )
          }
        }
      }

      FloatingRestoreBarPill(
        visible = uiState.isImmersiveMode && !uiState.showInitialSplash,
        onRestore = { viewModel.setImmersiveMode(false) },
        modifier = Modifier.align(Alignment.BottomEnd),
      )

      SplashOverlay(visible = uiState.showInitialSplash)
    }
  }

  if (showOptionsSheet) {
    SiteOptionsSheet(
      pageTitle = uiState.pageTitle,
      currentUrl = uiState.currentUrl,
      isImmersiveMode = uiState.isImmersiveMode,
      isDesktopMode = uiState.isDesktopMode,
      onToggleImmersive = viewModel::toggleImmersiveMode,
      onToggleDesktop = viewModel::toggleDesktopMode,
      onCopyUrl = {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("URL", uiState.currentUrl))
        scope.launch { snackbarHostState.showSnackbar(urlCopiedMsg) }
      },
      onShare = {
        val shareIntent =
          Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, uiState.pageTitle)
            putExtra(Intent.EXTRA_TEXT, uiState.currentUrl)
          }
        context.startActivity(Intent.createChooser(shareIntent, shareTitle))
      },
      onOpenInBrowser = {
        openExternalUri(context, Uri.parse(uiState.currentUrl)) {
          scope.launch { snackbarHostState.showSnackbar(noBrowserMsg) }
        }
      },
      onClearCache = {
        webView?.clearCache(true)
        viewModel.onRetryRequested()
        webView?.reload()
        scope.launch { snackbarHostState.showSnackbar(cacheClearedMsg) }
      },
      onDismiss = { showOptionsSheet = false },
    )
  }
}
