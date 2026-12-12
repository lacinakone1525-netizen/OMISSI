package com.example.ui.vault

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.AllInclusive
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pin
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.Backspace
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.BuildConfig
import com.example.R
import com.example.data.VaultCategory
import com.example.data.VaultItem
import com.example.ui.theme.AmberGold
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.WarmCoral

@Composable
fun VaultScreen(
  initialTab: VaultTab = VaultTab.FILES,
  onBackToWeb: () -> Unit,
  onShowMessage: (String) -> Unit,
  onShowDownloadSaved: (message: String, uri: Uri, mimeType: String) -> Unit,
  modifier: Modifier = Modifier,
  viewModel: VaultViewModel = viewModel(),
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  var pendingSafExportItem by remember { mutableStateOf<VaultItem?>(null) }
  var pendingDeleteItem by remember { mutableStateOf<VaultItem?>(null) }
  var cloudUsedBytes by remember { mutableStateOf(0L) }
  var biometricAvailable by remember(context) { mutableStateOf(canUseBiometricUnlock(context)) }

  LaunchedEffect(initialTab) {
    viewModel.selectTab(initialTab)
  }

  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
    biometricAvailable = canUseBiometricUnlock(context)
  }

  val triggerBiometricUnlock: () -> Unit = {
    val activity = context.findFragmentActivity()
    if (activity != null && canUseBiometricUnlock(context)) {
      launchBiometricPrompt(
        activity = activity,
        title = context.getString(R.string.vault_biometric_title),
        subtitle = context.getString(R.string.vault_biometric_subtitle),
        negativeButtonText = context.getString(R.string.vault_biometric_negative),
        onSuccess = { viewModel.unlockWithBiometric() },
        onError = { err -> onShowMessage(err) },
      )
    } else {
      onShowMessage(context.getString(R.string.vault_biometric_unavailable_message))
    }
  }

  val importUrisSafe: (List<Uri>) -> Unit = { uris ->
    if (uris.isNotEmpty()) {
      viewModel.importUris(uris) { imported, total, failureReason ->
        val msg =
          when {
            imported > 0 -> context.getString(R.string.vault_imported_count_format, imported)
            total > 0 && !failureReason.isNullOrBlank() ->
              "${context.getString(R.string.vault_import_error)} ($failureReason)"
            total > 0 -> context.getString(R.string.vault_import_error)
            else -> ""
          }
        if (msg.isNotBlank()) onShowMessage(msg)
      }
    }
  }

  val mediaPickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
      importUrisSafe(uris)
    }

  val filePickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
      importUrisSafe(uris)
    }

  val chooserPickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
      if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
      val data = result.data ?: return@rememberLauncherForActivityResult
      val picked = buildList {
        val clip = data.clipData
        if (clip != null && clip.itemCount > 0) {
          for (i in 0 until clip.itemCount) {
            clip.getItemAt(i).uri?.let { add(it) }
          }
        }
        data.data?.let { singleUri ->
          if (!contains(singleUri)) add(singleUri)
        }
        data.dataString?.let { raw ->
          runCatching { Uri.parse(raw) }.getOrNull()?.let { parsed ->
            if (!contains(parsed)) add(parsed)
          }
        }
      }
      importUrisSafe(picked)
    }

  val fallbackContentPickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
      importUrisSafe(uris)
    }

  val exportSafLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { targetUri ->
      val item = pendingSafExportItem
      pendingSafExportItem = null
      if (targetUri != null && item != null) {
        viewModel.copyItemToUri(item, targetUri) { ok ->
          if (ok) {
            onShowDownloadSaved(
              context.getString(R.string.download_saved_message, item.displayName),
              targetUri,
              item.mimeType,
            )
          } else {
            onShowMessage(context.getString(R.string.download_failed_message))
          }
        }
      }
    }

  BackHandler {
    if (uiState.activeMediaItem != null) {
      viewModel.closeActiveItem()
    } else if (uiState.isChangingPin) {
      viewModel.cancelPinChangeIfUnlocked()
    } else {
      onBackToWeb()
    }
  }

  val activeItem = uiState.activeMediaItem
  if (activeItem != null) {
    VaultMediaViewerDialog(
      item = activeItem,
      file = viewModel.resolveFile(activeItem),
      onExport = {
        viewModel.exportItemToDownloads(
          item = activeItem,
          onMediaStoreSaved = { uri ->
            onShowDownloadSaved(
              context.getString(R.string.download_saved_message, activeItem.displayName),
              uri,
              activeItem.mimeType,
            )
          },
          onNeedSafFallback = { item ->
            pendingSafExportItem = item
            runCatching { exportSafLauncher.launch(item.displayName) }
              .onFailure {
                pendingSafExportItem = null
                onShowMessage(context.getString(R.string.download_failed_message))
              }
          },
        )
      },
      onOpenExternalFailed = { onShowMessage(context.getString(R.string.no_browser_message)) },
      onDismiss = viewModel::closeActiveItem,
    )
    return
  }

  if (!uiState.isUnlocked) {
    val canBiometricNow =
      biometricAvailable &&
        uiState.isBiometricEnabled &&
        uiState.pinStage == PinStage.UNLOCK &&
        !uiState.isChangingPin
    VaultPinGate(
      uiState = uiState,
      canUseBiometric = canBiometricNow,
      onBiometricUnlock = triggerBiometricUnlock,
      onDigit = { digit ->
        viewModel.onPinDigit(digit) {
          onShowMessage(context.getString(R.string.vault_pin_changed_message))
        }
      },
      onBackspace = viewModel::onPinBackspace,
      onBack = {
        if (uiState.isChangingPin) viewModel.cancelPinChangeIfUnlocked() else onBackToWeb()
      },
      modifier = modifier,
    )
    return
  }

  val filteredItems =
    remember(uiState.items, uiState.selectedCategory) {
      val cat = uiState.selectedCategory
      if (cat == null) uiState.items else uiState.items.filter { it.category == cat }
    }

  Column(
    modifier =
      modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background),
  ) {
    Surface(
      color = MidnightNavy,
      contentColor = Color.White,
      shape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp),
      shadowElevation = 6.dp,
    ) {
      Column(
        modifier =
          Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout))
            .padding(horizontal = 12.dp, vertical = 12.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          IconButton(
            onClick = onBackToWeb,
            modifier = Modifier.size(48.dp).testTag("vault_back_to_web_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.vault_back_to_web),
              tint = Color.White,
            )
          }

          Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Text(
              text = stringResource(R.string.vault_title),
              style = MaterialTheme.typography.titleLarge,
              color = Color.White,
            )
            val headerSubtitle =
              if (uiState.selectedTab == VaultTab.CLOUD) {
                stringResource(R.string.cloud_subtitle)
              } else {
                stringResource(R.string.vault_subtitle)
              }
            Text(
              text = "$headerSubtitle · v${BuildConfig.VERSION_NAME}",
              style = MaterialTheme.typography.labelMedium,
              color = Color.White.copy(alpha = 0.72f),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }

          IconButton(
            onClick = {
              if (!biometricAvailable) {
                onShowMessage(context.getString(R.string.vault_biometric_unavailable_message))
              } else {
                val enabled = viewModel.toggleBiometricUnlock()
                val msgRes =
                  if (enabled) R.string.vault_biometric_enabled_message
                  else R.string.vault_biometric_disabled_message
                onShowMessage(context.getString(msgRes))
              }
            },
            modifier = Modifier.size(48.dp).testTag("vault_biometric_toggle_button"),
          ) {
            val active = biometricAvailable && uiState.isBiometricEnabled
            Icon(
              imageVector = Icons.Filled.Fingerprint,
              contentDescription =
                stringResource(
                  if (active) R.string.vault_biometric_toggle_disable
                  else R.string.vault_biometric_toggle_enable
                ),
              tint = if (active) AmberGold else Color.White.copy(alpha = 0.45f),
            )
          }

          IconButton(
            onClick = viewModel::startPinChange,
            modifier = Modifier.size(48.dp).testTag("vault_change_pin_button"),
          ) {
            Icon(
              imageVector = Icons.Filled.Pin,
              contentDescription = stringResource(R.string.vault_pin_change_action),
              tint = AmberGold,
            )
          }

          IconButton(
            onClick = viewModel::lockVault,
            modifier = Modifier.size(48.dp).testTag("vault_lock_button"),
          ) {
            Icon(
              imageVector = Icons.Filled.Lock,
              contentDescription = stringResource(R.string.vault_lock_action),
              tint = Color.White,
            )
          }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Surface(
          color = Color.White.copy(alpha = 0.10f),
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector =
                if (uiState.selectedTab == VaultTab.CLOUD) Icons.Filled.Cloud
                else Icons.Filled.AllInclusive,
              contentDescription = null,
              tint = AmberGold,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text =
                if (uiState.selectedTab == VaultTab.CLOUD) {
                  stringResource(
                    R.string.cloud_storage_banner,
                    Formatter.formatShortFileSize(context, cloudUsedBytes),
                  )
                } else {
                  stringResource(
                    R.string.vault_storage_used_format,
                    Formatter.formatShortFileSize(context, uiState.storageStats.vaultUsedBytes),
                    Formatter.formatShortFileSize(context, uiState.storageStats.deviceAvailableBytes),
                  )
                },
              style = MaterialTheme.typography.labelMedium,
              color = Color.White,
            )
          }
        }
        Spacer(modifier = Modifier.height(10.dp))

        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          VaultHeaderTabPill(
            icon = Icons.Filled.Cloud,
            label = stringResource(R.string.vault_tab_cloud),
            selected = uiState.selectedTab == VaultTab.CLOUD,
            onClick = { viewModel.selectTab(VaultTab.CLOUD) },
            testTag = "vault_tab_cloud",
            modifier = Modifier.weight(1f),
          )
          VaultHeaderTabPill(
            icon = Icons.Filled.Folder,
            label = stringResource(R.string.vault_tab_files),
            selected = uiState.selectedTab == VaultTab.FILES,
            onClick = { viewModel.selectTab(VaultTab.FILES) },
            testTag = "vault_tab_files",
            modifier = Modifier.weight(1f),
          )
          VaultHeaderTabPill(
            icon = Icons.Filled.Apps,
            label = stringResource(R.string.vault_tab_apps),
            selected = uiState.selectedTab == VaultTab.APPS,
            onClick = { viewModel.selectTab(VaultTab.APPS) },
            testTag = "vault_tab_apps",
            modifier = Modifier.weight(1f),
          )
        }
      }
    }

    if (uiState.selectedTab == VaultTab.CLOUD) {
      CloudVaultSection(
        onShowMessage = onShowMessage,
        onCloudUsageChanged = { cloudUsedBytes = it },
        modifier = Modifier.weight(1f).fillMaxWidth(),
      )
    } else if (uiState.selectedTab == VaultTab.APPS) {
      VaultAppsSection(
        apps = uiState.installedApps,
        pinnedPackages = uiState.pinnedPackages,
        searchQuery = uiState.appSearchQuery,
        isLoading = uiState.isLoadingApps,
        onSearchQueryChange = viewModel::updateAppSearchQuery,
        onTogglePin = viewModel::togglePinApp,
        onLaunchFailed = { onShowMessage(context.getString(R.string.vault_app_launch_error)) },
        modifier = Modifier.weight(1f).fillMaxWidth(),
      )
    } else {
      if (uiState.isImporting) {
        LinearProgressIndicator(
          color = AmberGold,
          modifier = Modifier.fillMaxWidth().height(3.dp),
        )
      }

      LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
      val categories =
        listOf(
          null to R.string.vault_filter_all,
          VaultCategory.IMAGE to R.string.vault_filter_images,
          VaultCategory.AUDIO to R.string.vault_filter_audio,
          VaultCategory.VIDEO to R.string.vault_filter_video,
          VaultCategory.DOCUMENT to R.string.vault_filter_docs,
        )
      items(categories) { (category, labelRes) ->
        val selected = uiState.selectedCategory == category
        FilterChip(
          selected = selected,
          onClick = { viewModel.selectCategory(category) },
          label = { Text(text = stringResource(labelRes)) },
          colors =
            FilterChipDefaults.filterChipColors(
              selectedContainerColor = MidnightNavy,
              selectedLabelColor = Color.White,
            ),
        )
      }
    }

    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
      if (filteredItems.isEmpty()) {
        VaultEmptyState(modifier = Modifier.align(Alignment.Center))
      } else {
        LazyColumn(
          contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier.fillMaxSize(),
        ) {
          items(filteredItems, key = { it.id }) { item ->
            VaultItemCard(
              item = item,
              onOpen = { viewModel.openItem(item) },
              onExport = {
                viewModel.exportItemToDownloads(
                  item = item,
                  onMediaStoreSaved = { uri ->
                    onShowDownloadSaved(
                      context.getString(R.string.download_saved_message, item.displayName),
                      uri,
                      item.mimeType,
                    )
                  },
                  onNeedSafFallback = { pendingItem ->
                    pendingSafExportItem = pendingItem
                    runCatching { exportSafLauncher.launch(pendingItem.displayName) }
                      .onFailure {
                        pendingSafExportItem = null
                        onShowMessage(context.getString(R.string.download_failed_message))
                      }
                  },
                )
              },
              onDelete = { pendingDeleteItem = item },
            )
          }
        }
      }
    }

    val chooserTitle = context.getString(R.string.file_chooser_title)
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Button(
        onClick = {
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ||
            ActivityResultContracts.PickVisualMedia.isPhotoPickerAvailable(context)
          ) {
            runCatching {
              mediaPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
              )
            }.onFailure {
              runCatching { filePickerLauncher.launch(arrayOf("image/*", "video/*")) }
                .onFailure { onShowMessage(context.getString(R.string.vault_import_error)) }
            }
          } else {
            val openedSaf =
              runCatching {
                filePickerLauncher.launch(arrayOf("image/*", "video/*"))
                true
              }.getOrDefault(false)
            if (!openedSaf) {
              val mediaIntent =
                Intent(Intent.ACTION_GET_CONTENT).apply {
                  addCategory(Intent.CATEGORY_OPENABLE)
                  type = "image/*"
                  putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*"))
                  putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                }
              val openedChooser =
                runCatching {
                  chooserPickerLauncher.launch(Intent.createChooser(mediaIntent, chooserTitle))
                  true
                }.getOrDefault(false)
              if (!openedChooser) {
                runCatching { fallbackContentPickerLauncher.launch("image/*") }
                  .onFailure { onShowMessage(context.getString(R.string.vault_import_error)) }
              }
            }
          }
        },
        enabled = !uiState.isImporting,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = MidnightNavy,
            contentColor = Color.White,
          ),
        modifier = Modifier.weight(1f).height(50.dp).testTag("vault_add_media_button"),
      ) {
        Icon(imageVector = Icons.Outlined.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text = stringResource(R.string.vault_add_media),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      OutlinedButton(
        onClick = {
          val openedSaf =
            runCatching {
              filePickerLauncher.launch(arrayOf("*/*"))
              true
            }.getOrDefault(false)
          if (!openedSaf) {
            val allFilesIntent =
              Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
              }
            val openedChooser =
              runCatching {
                chooserPickerLauncher.launch(Intent.createChooser(allFilesIntent, chooserTitle))
                true
              }.getOrDefault(false)
            if (!openedChooser) {
              runCatching { fallbackContentPickerLauncher.launch("*/*") }
                .onFailure { onShowMessage(context.getString(R.string.vault_import_error)) }
            }
          }
        },
        enabled = !uiState.isImporting,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        modifier = Modifier.weight(1f).height(50.dp).testTag("vault_add_files_button"),
      ) {
        Icon(imageVector = Icons.Outlined.LibraryMusic, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text = stringResource(R.string.vault_add_files),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    }
  }

  pendingDeleteItem?.let { itemToDelete ->
    AlertDialog(
      onDismissRequest = { pendingDeleteItem = null },
      title = { Text(text = stringResource(R.string.vault_delete_confirm_title)) },
      text = {
        Text(text = stringResource(R.string.vault_delete_confirm_message, itemToDelete.displayName))
      },
      confirmButton = {
        TextButton(
          onClick = {
            pendingDeleteItem = null
            viewModel.deleteItem(itemToDelete) {
              onShowMessage(context.getString(R.string.vault_deleted_message))
            }
          },
        ) {
          Text(text = stringResource(R.string.vault_delete_action), color = WarmCoral)
        }
      },
      dismissButton = {
        TextButton(onClick = { pendingDeleteItem = null }) {
          Text(text = stringResource(R.string.action_cancel))
        }
      },
    )
  }
}

@Composable
private fun VaultItemCard(
  item: VaultItem,
  onOpen: () -> Unit,
  onExport: () -> Unit,
  onDelete: () -> Unit,
) {
  val context = LocalContext.current
  var menuExpanded by remember { mutableStateOf(false) }

  Surface(
    shape = RoundedCornerShape(16.dp),
    tonalElevation = 2.dp,
    shadowElevation = 1.dp,
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(16.dp))
        .clickable(onClick = onOpen)
        .testTag("vault_item_${item.id}"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = categoryTint(item.category).copy(alpha = 0.14f),
        modifier = Modifier.size(46.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = categoryIcon(item.category),
            contentDescription = null,
            tint = categoryTint(item.category),
          )
        }
      }

      Spacer(modifier = Modifier.width(12.dp))

      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = item.displayName,
          style = MaterialTheme.typography.titleMedium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = Formatter.formatShortFileSize(context, item.sizeBytes),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Box {
        IconButton(
          onClick = { menuExpanded = true },
          modifier = Modifier.size(48.dp),
        ) {
          Icon(
            imageVector = Icons.Filled.MoreVert,
            contentDescription = stringResource(R.string.cd_more_options),
          )
        }
        DropdownMenu(
          expanded = menuExpanded,
          onDismissRequest = { menuExpanded = false },
        ) {
          DropdownMenuItem(
            text = { Text(text = stringResource(R.string.vault_open_action)) },
            onClick = {
              menuExpanded = false
              onOpen()
            },
          )
          DropdownMenuItem(
            text = { Text(text = stringResource(R.string.vault_export_action)) },
            leadingIcon = { Icon(Icons.Outlined.Download, contentDescription = null) },
            onClick = {
              menuExpanded = false
              onExport()
            },
          )
          DropdownMenuItem(
            text = {
              Text(text = stringResource(R.string.vault_delete_action), color = WarmCoral)
            },
            leadingIcon = {
              Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = WarmCoral)
            },
            onClick = {
              menuExpanded = false
              onDelete()
            },
          )
        }
      }
    }
  }
}

@Composable
private fun VaultEmptyState(modifier: Modifier = Modifier) {
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    modifier = modifier.widthIn(max = 360.dp).padding(24.dp),
  ) {
    Surface(
      shape = CircleShape,
      color = MidnightNavy.copy(alpha = 0.08f),
      modifier = Modifier.size(84.dp),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = Icons.Filled.LockOpen,
          contentDescription = null,
          tint = MidnightNavy,
          modifier = Modifier.size(40.dp),
        )
      }
    }
    Spacer(modifier = Modifier.height(16.dp))
    Text(
      text = stringResource(R.string.vault_empty_title),
      style = MaterialTheme.typography.titleLarge,
      textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(8.dp))
    Text(
      text = stringResource(R.string.vault_empty_subtitle),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
    )
  }
}

@Composable
private fun VaultPinGate(
  uiState: VaultUiState,
  canUseBiometric: Boolean,
  onBiometricUnlock: () -> Unit,
  onDigit: (Char) -> Unit,
  onBackspace: () -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var hasAutoPrompted by remember { mutableStateOf(false) }

  LaunchedEffect(canUseBiometric) {
    if (canUseBiometric && !hasAutoPrompted) {
      hasAutoPrompted = true
      onBiometricUnlock()
    }
  }

  val titleRes =
    when (uiState.pinStage) {
      PinStage.CREATE_FIRST -> R.string.vault_pin_create_title
      PinStage.CREATE_CONFIRM -> R.string.vault_pin_confirm_title
      PinStage.UNLOCK -> R.string.vault_pin_unlock_title
    }
  val subtitleRes =
    when (uiState.pinStage) {
      PinStage.CREATE_FIRST -> R.string.vault_pin_create_subtitle
      PinStage.CREATE_CONFIRM -> R.string.vault_pin_confirm_subtitle
      PinStage.UNLOCK ->
        if (canUseBiometric) R.string.vault_pin_unlock_biometric_subtitle
        else R.string.vault_pin_unlock_subtitle
    }

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .drawBehind {
          drawRect(MidnightNavy)
          drawCircle(
            brush =
              Brush.radialGradient(
                colors =
                  listOf(
                    AmberGold.copy(alpha = 0.20f),
                    WarmCoral.copy(alpha = 0.08f),
                    Color.Transparent,
                  ),
                center = Offset(size.width * 0.5f, size.height * 0.25f),
                radius = size.minDimension * 0.7f,
              ),
          )
        }
        .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout)),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      TextButton(
        onClick = onBack,
        modifier = Modifier.testTag("pin_back_button"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Filled.ArrowBack,
          contentDescription = null,
          tint = Color.White,
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(text = stringResource(R.string.vault_back_to_web), color = Color.White)
      }
    }

    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
      modifier =
        Modifier
          .align(Alignment.Center)
          .widthIn(max = 360.dp)
          .fillMaxWidth()
          .padding(horizontal = 24.dp),
    ) {
      Surface(
        shape = CircleShape,
        color = Color.White.copy(alpha = 0.12f),
        modifier = Modifier.size(72.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = Icons.Filled.Lock,
            contentDescription = null,
            tint = AmberGold,
            modifier = Modifier.size(34.dp),
          )
        }
      }

      Spacer(modifier = Modifier.height(18.dp))

      Text(
        text = stringResource(titleRes),
        style = MaterialTheme.typography.headlineMedium,
        color = Color.White,
        textAlign = TextAlign.Center,
      )

      Spacer(modifier = Modifier.height(6.dp))

      Text(
        text = stringResource(subtitleRes),
        style = MaterialTheme.typography.bodyMedium,
        color = Color.White.copy(alpha = 0.76f),
        textAlign = TextAlign.Center,
      )

      Spacer(modifier = Modifier.height(24.dp))

      Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        for (i in 0 until 4) {
          val filled = i < uiState.enteredPin.length
          Box(
            modifier =
              Modifier
                .size(16.dp)
                .clip(CircleShape)
                .background(if (filled) AmberGold else Color.White.copy(alpha = 0.25f)),
          )
        }
      }

      Spacer(modifier = Modifier.height(14.dp))

      val errorText =
        when (uiState.pinError) {
          PinError.WRONG_PIN -> stringResource(R.string.vault_pin_wrong_error)
          PinError.MISMATCH -> stringResource(R.string.vault_pin_mismatch_error)
          PinError.NONE -> ""
        }
      Text(
        text = errorText,
        style = MaterialTheme.typography.labelMedium,
        color = WarmCoral,
        textAlign = TextAlign.Center,
        modifier = Modifier.height(20.dp),
      )

      Spacer(modifier = Modifier.height(12.dp))

      val rows =
        listOf(
          listOf("1", "2", "3"),
          listOf("4", "5", "6"),
          listOf("7", "8", "9"),
          listOf(if (canUseBiometric) "BIO" else "", "0", "BACK"),
        )
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        rows.forEach { row ->
          Row(
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            row.forEach { key ->
              when (key) {
                "" -> Spacer(modifier = Modifier.size(64.dp))
                "BIO" -> {
                  Surface(
                    shape = CircleShape,
                    color = AmberGold.copy(alpha = 0.20f),
                    modifier =
                      Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onBiometricUnlock)
                        .testTag("pin_fingerprint_button"),
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      Icon(
                        imageVector = Icons.Filled.Fingerprint,
                        contentDescription = stringResource(R.string.cd_fingerprint_unlock),
                        tint = AmberGold,
                        modifier = Modifier.size(30.dp),
                      )
                    }
                  }
                }
                "BACK" -> {
                  Surface(
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.10f),
                    modifier =
                      Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onBackspace)
                        .testTag("pin_backspace"),
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      Icon(
                        imageVector = Icons.Outlined.Backspace,
                        contentDescription = stringResource(R.string.cd_backspace),
                        tint = Color.White,
                      )
                    }
                  }
                }
                else -> {
                  Surface(
                    shape = CircleShape,
                    color = Color.White.copy(alpha = 0.14f),
                    modifier =
                      Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .clickable { onDigit(key[0]) }
                        .testTag("pin_key_$key"),
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      Text(
                        text = key,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun VaultHeaderTabPill(
  icon: ImageVector,
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  testTag: String,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = if (selected) AmberGold else Color.White.copy(alpha = 0.10f),
    contentColor = if (selected) MidnightNavy else Color.White,
    modifier =
      modifier
        .height(48.dp)
        .clip(RoundedCornerShape(14.dp))
        .clickable(onClick = onClick)
        .testTag(testTag),
  ) {
    Row(
      modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp),
      horizontalArrangement = Arrangement.Center,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(16.dp))
      Spacer(modifier = Modifier.width(4.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

private fun categoryIcon(category: VaultCategory): ImageVector {
  return when (category) {
    VaultCategory.IMAGE -> Icons.Filled.Image
    VaultCategory.AUDIO -> Icons.Filled.AudioFile
    VaultCategory.VIDEO -> Icons.Filled.VideoFile
    VaultCategory.DOCUMENT -> Icons.AutoMirrored.Outlined.InsertDriveFile
  }
}

private fun categoryTint(category: VaultCategory): Color {
  return when (category) {
    VaultCategory.IMAGE -> AmberGold
    VaultCategory.AUDIO -> WarmCoral
    VaultCategory.VIDEO -> MidnightNavy
    VaultCategory.DOCUMENT -> Color(0xFF4A6572)
  }
}
