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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.data.AppUpdateChecker
import com.example.data.AppUpdateResult
import com.example.ui.components.BottomControlBar
import com.example.ui.components.FloatingRestoreBarPill
import com.example.ui.components.OfflineOrErrorOverlay
import com.example.ui.components.SiteOptionsSheet
import com.example.ui.components.SplashOverlay
import com.example.ui.components.TopStatusStrip
import com.example.ui.components.WebViewContainer
import com.example.ui.components.openExternalUri
import com.example.ui.vault.VaultScreen
import com.example.ui.vault.VaultTab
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
  var pendingUpdateDialog by remember { mutableStateOf<AppUpdateResult?>(null) }
  var hasCheckedAppUpdateOnLaunch by remember { mutableStateOf(false) }
  var lastReleaseCheckMillis by remember { mutableStateOf(0L) }

  val noBrowserMsg = context.getString(R.string.no_browser_message)
  val cacheClearedMsg = context.getString(R.string.cache_cleared_message)
  val urlCopiedMsg = context.getString(R.string.url_copied_message)
  val downloadStartedMsg = context.getString(R.string.download_started_message)
  val openFileLabel = context.getString(R.string.action_open_file)
  val shareTitle = context.getString(R.string.share_chooser_title)

  val showSavedFileSnackbar: (String, Uri?, String?) -> Unit = { message, savedUri, mimeType ->
    scope.launch {
      val result =
        snackbarHostState.showSnackbar(
          message = message.ifBlank { downloadStartedMsg },
          actionLabel = if (savedUri != null) openFileLabel else null,
          duration = SnackbarDuration.Long,
        )
      if (result == SnackbarResult.ActionPerformed && savedUri != null) {
        val viewIntent =
          Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(savedUri, mimeType ?: "*/*")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
          }
        runCatching { context.startActivity(viewIntent) }
          .onFailure { snackbarHostState.showSnackbar(noBrowserMsg) }
      }
    }
  }

  LaunchedEffect(uiState.showInitialSplash) {
    if (uiState.showInitialSplash) {
      kotlinx.coroutines.delay(2500L)
      viewModel.dismissSplash()
    }
  }

  LaunchedEffect(uiState.isOnline) {
    if (uiState.isOnline && !hasCheckedAppUpdateOnLaunch) {
      hasCheckedAppUpdateOnLaunch = true
      lastReleaseCheckMillis = android.os.SystemClock.elapsedRealtime()
      AppUpdateChecker.checkWebSiteChanged(context, uiState.homeUrl)
      val releaseResult = AppUpdateChecker.checkAppReleaseUpdate(context)
      if (releaseResult is AppUpdateResult.Available) {
        pendingUpdateDialog = releaseResult
      }
    }
  }

  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
    val now = android.os.SystemClock.elapsedRealtime()
    if (
      uiState.isOnline &&
        !uiState.isVaultMode &&
        pendingUpdateDialog == null &&
        now - lastReleaseCheckMillis >= 30_000L
    ) {
      lastReleaseCheckMillis = now
      scope.launch {
        val releaseResult = AppUpdateChecker.checkAppReleaseUpdate(context)
        if (releaseResult is AppUpdateResult.Available) {
          pendingUpdateDialog = releaseResult
        }
      }
    }
  }

  Scaffold(
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    bottomBar = {
      AnimatedVisibility(
        visible = !uiState.isImmersiveMode && !uiState.isVaultMode,
        enter = fadeIn() + slideInVertically { it },
        exit = fadeOut() + slideOutVertically { it },
      ) {
        BottomControlBar(
          canGoBack = uiState.canGoBack,
          isLoading = uiState.isLoading,
          onBack = { webView?.takeIf { it.canGoBack() }?.goBack() },
          onRefreshOrStop = {
            val view = webView ?: return@BottomControlBar
            if (uiState.isLoading) {
              view.stopLoading()
            } else {
              viewModel.onRetryRequested()
              view.reload()
            }
          },
          onOpenVault = { viewModel.openVaultMode(VaultTab.CLOUD) },
          onOpenApps = { viewModel.openVaultMode(VaultTab.APPS) },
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
            canGoBack = uiState.canGoBack && !uiState.isVaultMode,
            isPaused = uiState.isVaultMode,
            webViewGeneration = uiState.webViewGeneration,
            onWebViewReady = { webView = it },
            onProgressChanged = viewModel::onProgressChanged,
            onPageStarted = viewModel::onPageStarted,
            onPageFinished = viewModel::onPageFinished,
            onNavigationStateChanged = viewModel::onNavigationStateChanged,
            onTitleReceived = viewModel::onTitleReceived,
            onMainFrameError = viewModel::onMainFrameError,
            onRendererProcessGone = viewModel::onRendererProcessGone,
            onExternalNavigationFailed = {
              scope.launch { snackbarHostState.showSnackbar(noBrowserMsg) }
            },
            onDownloadTriggered = showSavedFileSnackbar,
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
        visible = uiState.isImmersiveMode && !uiState.showInitialSplash && !uiState.isVaultMode,
        onRestore = { viewModel.setImmersiveMode(false) },
        onOpenVault = { viewModel.openVaultMode(VaultTab.CLOUD) },
        modifier = Modifier.align(Alignment.BottomEnd),
      )

      AnimatedVisibility(
        visible = uiState.isVaultMode,
        enter = fadeIn() + slideInVertically { it / 6 },
        exit = fadeOut() + slideOutVertically { it / 6 },
      ) {
        VaultScreen(
          initialTab = uiState.requestedVaultTab,
          onBackToWeb = viewModel::closeVaultMode,
          onShowMessage = { msg ->
            scope.launch { snackbarHostState.showSnackbar(msg) }
          },
          onShowDownloadSaved = { message, uri, mimeType ->
            showSavedFileSnackbar(message, uri, mimeType)
          },
          modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
        )
      }

      SplashOverlay(visible = uiState.showInitialSplash)
    }
  }

  if (showOptionsSheet) {
    SiteOptionsSheet(
      pageTitle = uiState.pageTitle,
      currentUrl = uiState.currentUrl,
      isImmersiveMode = uiState.isImmersiveMode,
      isDesktopMode = uiState.isDesktopMode,
      onOpenCloud = { viewModel.openVaultMode(VaultTab.CLOUD) },
      onOpenVault = { viewModel.openVaultMode(VaultTab.FILES) },
      onCheckUpdates = {
        scope.launch {
          snackbarHostState.showSnackbar(
            message = context.getString(R.string.update_checking_message),
            duration = SnackbarDuration.Short,
          )
        }
        scope.launch {
          val webCheck = AppUpdateChecker.checkWebSiteChanged(context, uiState.homeUrl)
          if (webCheck.hasChanged) {
            webView?.let { view ->
              view.clearCache(false)
              view.reload()
            }
          }
          pendingUpdateDialog = AppUpdateChecker.checkAppReleaseUpdate(context)
        }
      },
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

  pendingUpdateDialog?.let { updateResult ->
    when (updateResult) {
      is AppUpdateResult.Available -> {
        AlertDialog(
          onDismissRequest = { pendingUpdateDialog = null },
          title = { Text(text = context.getString(R.string.update_available_title)) },
          text = {
            Text(
              text =
                context.getString(R.string.update_available_message, updateResult.versionLabel)
            )
          },
          confirmButton = {
            TextButton(
              onClick = {
                pendingUpdateDialog = null
                openExternalUri(context, Uri.parse(updateResult.downloadUrl)) {
                  scope.launch { snackbarHostState.showSnackbar(noBrowserMsg) }
                }
              },
              modifier = Modifier.testTag("update_dialog_confirm_button"),
            ) {
              Text(text = context.getString(R.string.update_download_action))
            }
          },
          dismissButton = {
            TextButton(
              onClick = { pendingUpdateDialog = null },
              modifier = Modifier.testTag("update_dialog_dismiss_button"),
            ) {
              Text(text = context.getString(R.string.action_cancel))
            }
          },
        )
      }

      is AppUpdateResult.UpToDate -> {
        AlertDialog(
          onDismissRequest = { pendingUpdateDialog = null },
          title = { Text(text = context.getString(R.string.update_up_to_date_title)) },
          text = {
            Text(
              text =
                context.getString(
                  R.string.update_up_to_date_message,
                  updateResult.currentVersion,
                )
            )
          },
          confirmButton = {
            TextButton(
              onClick = { pendingUpdateDialog = null },
              modifier = Modifier.testTag("update_dialog_confirm_button"),
            ) {
              Text(text = context.getString(R.string.action_ok))
            }
          },
        )
      }

      is AppUpdateResult.PrivateOrUnavailable -> {
        AlertDialog(
          onDismissRequest = { pendingUpdateDialog = null },
          title = {
            Text(
              text =
                context.getString(
                  R.string.update_open_github_title,
                  updateResult.currentVersion,
                )
            )
          },
          text = { Text(text = context.getString(R.string.update_open_github_message)) },
          confirmButton = {
            TextButton(
              onClick = {
                pendingUpdateDialog = null
                openExternalUri(context, Uri.parse(updateResult.releasePageUrl)) {
                  scope.launch { snackbarHostState.showSnackbar(noBrowserMsg) }
                }
              },
              modifier = Modifier.testTag("update_dialog_confirm_button"),
            ) {
              Text(text = context.getString(R.string.update_open_github_action))
            }
          },
          dismissButton = {
            TextButton(
              onClick = { pendingUpdateDialog = null },
              modifier = Modifier.testTag("update_dialog_dismiss_button"),
            ) {
              Text(text = context.getString(R.string.action_cancel))
            }
          },
        )
      }
    }
  }
}
