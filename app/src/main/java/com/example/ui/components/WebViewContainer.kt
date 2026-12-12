package com.example.ui.components

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Message
import android.util.Log
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.MimeTypeMap
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.example.R
import com.example.ui.WebAppUiState
import java.lang.ref.WeakReference

private const val DESKTOP_USER_AGENT =
  "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

private sealed interface PendingJsDialog {
  data class Alert(val message: String, val result: JsResult) : PendingJsDialog

  data class Confirm(val message: String, val result: JsResult) : PendingJsDialog

  data class Prompt(
    val message: String,
    val defaultValue: String,
    val result: JsPromptResult,
  ) : PendingJsDialog
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebViewContainer(
  url: String,
  isDesktopMode: Boolean,
  canGoBack: Boolean,
  isPaused: Boolean = false,
  webViewGeneration: Int = 0,
  onWebViewReady: (WebView) -> Unit,
  onProgressChanged: (Int) -> Unit,
  onPageStarted: (url: String?, canGoBack: Boolean, canGoForward: Boolean) -> Unit,
  onPageFinished: (url: String?, title: String?, canGoBack: Boolean, canGoForward: Boolean) -> Unit,
  onNavigationStateChanged: (canGoBack: Boolean, canGoForward: Boolean) -> Unit,
  onTitleReceived: (String?) -> Unit,
  onMainFrameError: (errorCode: Int, description: String, failingUrl: String) -> Unit,
  onRendererProcessGone: (failingUrl: String) -> Unit,
  onExternalNavigationFailed: () -> Unit,
  onDownloadTriggered: (message: String, savedUri: Uri?, mimeType: String?) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  var webViewRef by remember { mutableStateOf<WebView?>(null) }
  var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
  var pendingSaveBytes by remember { mutableStateOf<ByteArray?>(null) }
  var pendingSaveMime by remember { mutableStateOf("application/octet-stream") }
  var pendingJsDialog by remember { mutableStateOf<PendingJsDialog?>(null) }
  var mobileUserAgent by remember { mutableStateOf<String?>(null) }
  var appliedDesktopMode by remember(webViewGeneration) { mutableStateOf<Boolean?>(null) }

  val latestOnProgressChanged by rememberUpdatedState(onProgressChanged)
  val latestOnPageStarted by rememberUpdatedState(onPageStarted)
  val latestOnPageFinished by rememberUpdatedState(onPageFinished)
  val latestOnNavigationStateChanged by rememberUpdatedState(onNavigationStateChanged)
  val latestOnTitleReceived by rememberUpdatedState(onTitleReceived)
  val latestOnMainFrameError by rememberUpdatedState(onMainFrameError)
  val latestOnRendererProcessGone by rememberUpdatedState(onRendererProcessGone)
  val latestOnExternalNavigationFailed by rememberUpdatedState(onExternalNavigationFailed)
  val latestOnDownloadTriggered by rememberUpdatedState(onDownloadTriggered)

  val singleFileLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      val cb = pendingFileCallback
      pendingFileCallback = null
      runCatching { cb?.onReceiveValue(if (uri != null) arrayOf(uri) else null) }
    }

  val multiFileLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
      val cb = pendingFileCallback
      pendingFileCallback = null
      runCatching { cb?.onReceiveValue(if (uris.isNotEmpty()) uris.toTypedArray() else null) }
    }

  val fallbackWebFileLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
      val callback = pendingFileCallback
      pendingFileCallback = null
      if (callback == null) return@rememberLauncherForActivityResult
      val data = result.data
      val uris =
        if (result.resultCode == Activity.RESULT_OK && data != null) {
          val clip = data.clipData
          if (clip != null && clip.itemCount > 0) {
            Array(clip.itemCount) { idx -> clip.getItemAt(idx).uri }
          } else {
            WebChromeClient.FileChooserParams.parseResult(result.resultCode, data)
              ?: data.data?.let { arrayOf(it) }
          }
        } else {
          null
        }
      runCatching { callback.onReceiveValue(uris) }
    }

  val saveDocumentLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
      val bytes = pendingSaveBytes
      val mime = pendingSaveMime
      pendingSaveBytes = null
      if (uri != null && bytes != null) {
        val saved =
          runCatching {
            context.contentResolver.openOutputStream(uri)?.use { stream ->
              stream.write(bytes)
              stream.flush()
            }
            true
          }.getOrDefault(false)
        val name = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
        if (saved) {
          latestOnDownloadTriggered(
            context.getString(R.string.download_saved_message, name),
            uri,
            resolveMimeType(name, mime),
          )
        } else {
          latestOnDownloadTriggered(
            context.getString(R.string.download_failed_message),
            null,
            null,
          )
        }
      }
    }

  BackHandler(enabled = canGoBack) {
    webViewRef?.let { webView ->
      if (webView.canGoBack()) {
        webView.goBack()
      }
    }
  }

  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
    if (!isPaused) {
      webViewRef?.apply {
        onResume()
        resumeTimers()
      }
    }
  }

  LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
    if (pendingFileCallback == null) {
      webViewRef?.onPause()
    }
  }

  LaunchedEffect(isPaused, webViewRef) {
    val webView = webViewRef ?: return@LaunchedEffect
    if (isPaused) {
      webView.onPause()
    } else {
      webView.onResume()
      webView.resumeTimers()
    }
  }

  LaunchedEffect(isDesktopMode, webViewRef) {
    val webView = webViewRef ?: return@LaunchedEffect
    if (appliedDesktopMode == null) {
      appliedDesktopMode = isDesktopMode
      val baseUa = mobileUserAgent ?: webView.settings.userAgentString
      mobileUserAgent = baseUa
      webView.settings.userAgentString = if (isDesktopMode) DESKTOP_USER_AGENT else baseUa
    } else if (appliedDesktopMode != isDesktopMode) {
      appliedDesktopMode = isDesktopMode
      val baseUa = mobileUserAgent ?: webView.settings.userAgentString
      webView.settings.userAgentString = if (isDesktopMode) DESKTOP_USER_AGENT else baseUa
      webView.reload()
    }
  }

  DisposableEffect(webViewGeneration) {
    onDispose {
      pendingFileCallback?.onReceiveValue(null)
      pendingFileCallback = null
      pendingSaveBytes = null
      when (val dialog = pendingJsDialog) {
        is PendingJsDialog.Alert -> dialog.result.cancel()
        is PendingJsDialog.Confirm -> dialog.result.cancel()
        is PendingJsDialog.Prompt -> dialog.result.cancel()
        null -> Unit
      }
      pendingJsDialog = null
      webViewRef?.apply {
        runCatching { removeJavascriptInterface("AndroidDownloadBridge") }
        runCatching { stopLoading() }
        runCatching { (parent as? ViewGroup)?.removeView(this) }
        runCatching { destroy() }
      }
      webViewRef = null
    }
  }

  key(webViewGeneration) {
    AndroidView(
      modifier = modifier,
      factory = { viewContext ->
        val weakRef = WeakReference(viewContext)
        val saveBytesHandler: (String, String, ByteArray) -> Unit = { fileName, resolvedMime, bytes ->
          val ctx = weakRef.get() ?: context
          val finalMime = resolveMimeType(fileName, resolvedMime)
          val savedUri = saveBytesToMediaStoreDownloads(ctx, fileName, finalMime, bytes)
          if (savedUri != null) {
            latestOnDownloadTriggered(
              ctx.getString(R.string.download_saved_message, fileName),
              savedUri,
              finalMime,
            )
          } else {
            pendingSaveBytes = bytes
            pendingSaveMime = finalMime
            runCatching { saveDocumentLauncher.launch(fileName) }
              .onFailure {
                pendingSaveBytes = null
                latestOnDownloadTriggered(ctx.getString(R.string.download_failed_message), null, null)
              }
          }
        }

        val createdWebView =
          WebView(viewContext).apply {
            val webView = this
            layoutParams =
              FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
              )
          mobileUserAgent = settings.userAgentString
          configureWebSettings(webView, isDesktopMode)
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false) }
          }
          CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
          }
          addJavascriptInterface(
            BlobDownloadBridge(
              onDecoded = { fileName, mimeType, bytes ->
                post { saveBytesHandler(fileName, mimeType, bytes) }
              },
              onError = {
                post {
                  latestOnDownloadTriggered(
                    context.getString(R.string.download_failed_message),
                    null,
                    null,
                  )
                }
              },
            ),
            "AndroidDownloadBridge",
          )

          webViewClient =
            object : WebViewClient() {
              override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest,
              ): Boolean {
                val targetUri = request.url ?: return false
                return handleUriNavigation(
                  context = context,
                  webView = view,
                  targetUri = targetUri,
                  isForMainFrame = request.isForMainFrame,
                  loadDirectlyInWebView = false,
                  onExternalFailed = latestOnExternalNavigationFailed,
                )
              }

              override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                latestOnPageStarted(url, view.canGoBack(), view.canGoForward())
              }

              override fun onPageFinished(view: WebView, url: String?) {
                super.onPageFinished(view, url)
                latestOnPageFinished(url, view.title, view.canGoBack(), view.canGoForward())
              }

              override fun doUpdateVisitedHistory(
                view: WebView,
                url: String?,
                isReload: Boolean,
              ) {
                super.doUpdateVisitedHistory(view, url, isReload)
                latestOnNavigationStateChanged(view.canGoBack(), view.canGoForward())
              }

              override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError,
              ) {
                super.onReceivedError(view, request, error)
                if (!request.isForMainFrame) return
                if (error.errorCode == ERROR_UNKNOWN) return
                val desc = error.description?.toString().orEmpty()
                if (desc.contains("ERR_ABORTED", ignoreCase = true)) return
                latestOnMainFrameError(
                  error.errorCode,
                  desc.ifBlank { "Network error" },
                  request.url?.toString().orEmpty(),
                )
              }

              override fun onRenderProcessGone(
                view: WebView,
                detail: RenderProcessGoneDetail,
              ): Boolean {
                val crashed =
                  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) detail.didCrash() else false
                Log.w("WebViewContainer", "WebView renderer gone (didCrash=$crashed); recovering")
                val lastUrl = view.url.orEmpty()
                runCatching { (view.parent as? ViewGroup)?.removeView(view) }
                runCatching { view.destroy() }
                if (webViewRef === view) {
                  webViewRef = null
                }
                latestOnRendererProcessGone(lastUrl)
                return true
              }
            }

          webChromeClient =
            object : WebChromeClient() {
              override fun onProgressChanged(view: WebView, newProgress: Int) {
                latestOnProgressChanged(newProgress)
              }

              override fun onReceivedTitle(view: WebView, title: String?) {
                latestOnTitleReceived(title)
              }

              override fun onCreateWindow(
                view: WebView,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?,
              ): Boolean {
                val hitResult = view.hitTestResult
                val hitExtra = hitResult.extra
                val isAnchorHit =
                  hitResult.type == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
                    hitResult.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
                if (isAnchorHit && !hitExtra.isNullOrBlank()) {
                  val parsed = Uri.parse(hitExtra)
                  handleUriNavigation(
                    context = context,
                    webView = view,
                    targetUri = parsed,
                    isForMainFrame = true,
                    loadDirectlyInWebView = true,
                    onExternalFailed = latestOnExternalNavigationFailed,
                  )
                  return false
                }

                val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                val popupBridge = WebView(context)
                popupBridge.webViewClient =
                  object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                      popupView: WebView,
                      request: WebResourceRequest,
                    ): Boolean {
                      request.url?.let { targetUri ->
                        handleUriNavigation(
                          context = context,
                          webView = view,
                          targetUri = targetUri,
                          isForMainFrame = true,
                          loadDirectlyInWebView = true,
                          onExternalFailed = latestOnExternalNavigationFailed,
                        )
                      }
                      popupBridge.destroy()
                      return true
                    }
                  }
                transport.webView = popupBridge
                resultMsg.sendToTarget()
                return true
              }

              override fun onJsAlert(
                view: WebView,
                url: String?,
                message: String?,
                result: JsResult,
              ): Boolean {
                pendingJsDialog = PendingJsDialog.Alert(message.orEmpty(), result)
                return true
              }

              override fun onJsConfirm(
                view: WebView,
                url: String?,
                message: String?,
                result: JsResult,
              ): Boolean {
                pendingJsDialog = PendingJsDialog.Confirm(message.orEmpty(), result)
                return true
              }

              override fun onJsPrompt(
                view: WebView,
                url: String?,
                message: String?,
                defaultValue: String?,
                result: JsPromptResult,
              ): Boolean {
                pendingJsDialog =
                  PendingJsDialog.Prompt(
                    message = message.orEmpty(),
                    defaultValue = defaultValue.orEmpty(),
                    result = result,
                  )
                return true
              }

              override fun onPermissionRequest(request: PermissionRequest) {
                val allowed =
                  request.resources.filter { res ->
                    res == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID ||
                      res == PermissionRequest.RESOURCE_MIDI_SYSEX
                  }
                if (allowed.isNotEmpty()) {
                  request.grant(allowed.toTypedArray())
                } else {
                  request.deny()
                }
              }

              override fun onShowFileChooser(
                webView: WebView,
                filePathCallback: ValueCallback<Array<Uri>>,
                fileChooserParams: FileChooserParams,
              ): Boolean {
                runCatching { pendingFileCallback?.onReceiveValue(null) }
                pendingFileCallback = filePathCallback
                val mimeTypes = normalizeAcceptTypes(fileChooserParams.acceptTypes)
                val isMultiple =
                  fileChooserParams.mode == FileChooserParams.MODE_OPEN_MULTIPLE

                val openedDocumentPicker =
                  runCatching {
                    if (isMultiple) {
                      multiFileLauncher.launch(mimeTypes)
                    } else {
                      singleFileLauncher.launch(mimeTypes)
                    }
                    true
                  }.getOrDefault(false)
                if (openedDocumentPicker) return true

                val getContentIntent =
                  Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = if (mimeTypes.size == 1) mimeTypes[0] else "*/*"
                    if (mimeTypes.size > 1 && !mimeTypes.contains("*/*")) {
                      putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes)
                    }
                    if (isMultiple) {
                      putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    }
                  }

                val chooserTitle = context.getString(R.string.file_chooser_title)
                val openedChooser =
                  runCatching {
                    fallbackWebFileLauncher.launch(Intent.createChooser(getContentIntent, chooserTitle))
                    true
                  }.getOrDefault(false)
                if (openedChooser) return true

                val openedDirectGetContent =
                  runCatching {
                    fallbackWebFileLauncher.launch(getContentIntent)
                    true
                  }.getOrDefault(false)
                if (openedDirectGetContent) return true

                runCatching { pendingFileCallback?.onReceiveValue(null) }
                pendingFileCallback = null
                return false
              }
            }

          setDownloadListener { downloadUrl, userAgent, contentDisposition, mimeType, _ ->
            if (downloadUrl.isNullOrBlank()) return@setDownloadListener
            val scheme = Uri.parse(downloadUrl).scheme?.lowercase().orEmpty()
            val guessedName = URLUtil.guessFileName(downloadUrl, contentDisposition, mimeType)
            when (scheme) {
              "http", "https" -> {
                val enqueuedName =
                  enqueueHttpDownload(viewContext, downloadUrl, userAgent, contentDisposition, mimeType)
                if (enqueuedName != null) {
                  latestOnDownloadTriggered(
                    viewContext.getString(R.string.download_saved_message, enqueuedName),
                    null,
                    null,
                  )
                } else {
                  openExternalUri(viewContext, Uri.parse(downloadUrl), latestOnExternalNavigationFailed)
                  latestOnDownloadTriggered(
                    viewContext.getString(R.string.download_started_message),
                    null,
                    null,
                  )
                }
              }
              "data" -> {
                val decoded =
                  decodeDataUrl(downloadUrl, mimeType?.ifBlank { "application/octet-stream" } ?: "application/octet-stream")
                if (decoded != null) {
                  val (rawMime, bytes) = decoded
                  val resolvedMime = resolveMimeType(guessedName, rawMime)
                  val safeName = ensureFileExtension(guessedName, resolvedMime)
                  saveBytesHandler(safeName, resolvedMime, bytes)
                } else {
                  latestOnDownloadTriggered(
                    viewContext.getString(R.string.download_failed_message),
                    null,
                    null,
                  )
                }
              }
              "blob" -> {
                evaluateJavascript(
                  buildBlobFetchScript(
                    blobUrl = downloadUrl,
                    suggestedName = guessedName,
                    mimeType = mimeType ?: "application/octet-stream",
                  ),
                  null,
                )
              }
            }
          }

          webViewRef = this
          onWebViewReady(this)
          loadUrl(url)
        }
        FrameLayout(viewContext).apply {
          layoutParams =
            ViewGroup.LayoutParams(
              ViewGroup.LayoutParams.MATCH_PARENT,
              ViewGroup.LayoutParams.MATCH_PARENT,
            )
          addView(createdWebView)
        }
      },
    )
  }

  when (val dialog = pendingJsDialog) {
    is PendingJsDialog.Alert -> {
      AlertDialog(
        onDismissRequest = {
          dialog.result.confirm()
          pendingJsDialog = null
        },
        text = { Text(text = dialog.message) },
        confirmButton = {
          TextButton(
            onClick = {
              dialog.result.confirm()
              pendingJsDialog = null
            },
            modifier = Modifier.testTag("js_alert_confirm_button"),
          ) {
            Text(text = stringResource(R.string.action_ok))
          }
        },
      )
    }

    is PendingJsDialog.Confirm -> {
      AlertDialog(
        onDismissRequest = {
          dialog.result.cancel()
          pendingJsDialog = null
        },
        text = { Text(text = dialog.message) },
        confirmButton = {
          TextButton(
            onClick = {
              dialog.result.confirm()
              pendingJsDialog = null
            },
            modifier = Modifier.testTag("js_confirm_ok_button"),
          ) {
            Text(text = stringResource(R.string.action_ok))
          }
        },
        dismissButton = {
          TextButton(
            onClick = {
              dialog.result.cancel()
              pendingJsDialog = null
            },
            modifier = Modifier.testTag("js_confirm_cancel_button"),
          ) {
            Text(text = stringResource(R.string.action_cancel))
          }
        },
      )
    }

    is PendingJsDialog.Prompt -> {
      var inputText by remember(dialog) { mutableStateOf(dialog.defaultValue) }
      AlertDialog(
        onDismissRequest = {
          dialog.result.cancel()
          pendingJsDialog = null
        },
        title = { if (dialog.message.isNotBlank()) Text(text = dialog.message) },
        text = {
          OutlinedTextField(
            value = inputText,
            onValueChange = { inputText = it },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("js_prompt_input"),
          )
        },
        confirmButton = {
          TextButton(
            onClick = {
              dialog.result.confirm(inputText)
              pendingJsDialog = null
            },
            modifier = Modifier.testTag("js_prompt_ok_button"),
          ) {
            Text(text = stringResource(R.string.action_ok))
          }
        },
        dismissButton = {
          TextButton(
            onClick = {
              dialog.result.cancel()
              pendingJsDialog = null
            },
            modifier = Modifier.testTag("js_prompt_cancel_button"),
          ) {
            Text(text = stringResource(R.string.action_cancel))
          }
        },
      )
    }

    null -> Unit
  }
}

private fun isAllowedHost(host: String): Boolean {
  val normalized = host.lowercase()
  return normalized == WebAppUiState.ALLOWED_HOST ||
    normalized.endsWith(".${WebAppUiState.ALLOWED_HOST}")
}

private fun handleUriNavigation(
  context: Context,
  webView: WebView,
  targetUri: Uri,
  isForMainFrame: Boolean,
  loadDirectlyInWebView: Boolean,
  onExternalFailed: () -> Unit,
): Boolean {
  val scheme = targetUri.scheme?.lowercase().orEmpty()
  when (scheme) {
    "about", "javascript" -> return false
    "blob", "data" -> {
      if (loadDirectlyInWebView) {
        webView.loadUrl(targetUri.toString())
      }
      return false
    }
    "http", "https" -> {
      val host = targetUri.host.orEmpty()
      if (isAllowedHost(host)) {
        if (loadDirectlyInWebView) {
          webView.loadUrl(targetUri.toString())
        }
        return false
      }
      if (isForMainFrame) {
        openExternalUri(context, targetUri, onExternalFailed)
        return true
      }
      return false
    }
    "intent" -> {
      try {
        val intent = Intent.parseUri(targetUri.toString(), Intent.URI_INTENT_SCHEME)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
          context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
          val fallbackUrl = intent.getStringExtra("browser_fallback_url")
          if (!fallbackUrl.isNullOrBlank()) {
            val fallbackUri = Uri.parse(fallbackUrl)
            if (isAllowedHost(fallbackUri.host.orEmpty())) {
              webView.loadUrl(fallbackUrl)
            } else {
              openExternalUri(context, fallbackUri, onExternalFailed)
            }
          } else {
            onExternalFailed()
          }
        }
      } catch (_: Exception) {
        onExternalFailed()
      }
      return true
    }
    else -> {
      openExternalUri(context, targetUri, onExternalFailed)
      return true
    }
  }
}

private fun normalizeAcceptTypes(acceptTypes: Array<String>?): Array<String> {
  if (acceptTypes.isNullOrEmpty()) return arrayOf("*/*")
  val mimeMap = MimeTypeMap.getSingleton()
  val resolved =
    acceptTypes
      .flatMap { it.split(",") }
      .map { it.substringBefore(";").trim() }
      .filter { it.isNotEmpty() }
      .mapNotNull { token ->
        when {
          token.contains("/") -> token
          token.startsWith(".") ->
            mimeMap.getMimeTypeFromExtension(token.removePrefix(".").lowercase())
          else -> null
        }
      }
      .distinct()
  if (resolved.isEmpty() || resolved.contains("*/*")) return arrayOf("*/*")
  return resolved.toTypedArray()
}

@SuppressLint("SetJavaScriptEnabled")
private fun configureWebSettings(webView: WebView, isDesktopMode: Boolean) {
  webView.settings.apply {
    javaScriptEnabled = true
    domStorageEnabled = true
    databaseEnabled = true
    javaScriptCanOpenWindowsAutomatically = true
    setSupportMultipleWindows(false)
    useWideViewPort = true
    loadWithOverviewMode = true
    setSupportZoom(true)
    builtInZoomControls = true
    displayZoomControls = false
    mediaPlaybackRequiresUserGesture = false
    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
    allowFileAccess = false
    allowContentAccess = true
    cacheMode = WebSettings.LOAD_DEFAULT
    if (isDesktopMode) {
      userAgentString = DESKTOP_USER_AGENT
    }
  }
}

fun openExternalUri(
  context: Context,
  uri: Uri,
  onFailed: () -> Unit,
) {
  val intent =
    Intent(Intent.ACTION_VIEW, uri).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
  try {
    context.startActivity(intent)
  } catch (_: ActivityNotFoundException) {
    onFailed()
  }
}
