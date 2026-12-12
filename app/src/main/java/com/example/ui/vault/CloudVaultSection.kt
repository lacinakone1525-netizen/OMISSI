package com.example.ui.vault

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.data.CloudItem
import com.example.data.CloudItemType
import com.example.data.CloudVaultRepository
import com.example.ui.components.openExternalUri
import com.example.ui.theme.AmberGold
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.WarmCoral
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

@Composable
fun CloudVaultSection(
  onShowMessage: (String) -> Unit,
  onCloudUsageChanged: (Long) -> Unit,
  modifier: Modifier = Modifier,
) {
  val auth = remember { Firebase.auth }
  val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
  val user = currentUser

  if (user == null) {
    LaunchedEffect(Unit) { onCloudUsageChanged(0L) }
    CloudAuthGateCard(
      onShowMessage = onShowMessage,
      modifier = modifier,
    )
  } else {
    key(user.uid) {
      val cloudViewModel: CloudVaultViewModel =
        viewModel(
          key = user.uid,
          factory =
            viewModelFactory {
              initializer {
                val app =
                  checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                  }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                CloudVaultViewModel(CloudVaultRepository(db), user.uid)
              }
            },
        )
      CloudVaultSignedInContent(
        userEmail = user.email.orEmpty(),
        viewModel = cloudViewModel,
        onShowMessage = onShowMessage,
        onCloudUsageChanged = onCloudUsageChanged,
        modifier = modifier,
      )
    }
  }
}

@Composable
private fun CloudAuthGateCard(
  onShowMessage: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember(context) { CredentialManager.create(context) }
  var isSigningIn by remember { mutableStateOf(false) }

  LaunchedEffect(Unit) {
    attemptAutoSignIn(
      context = context,
      credentialManager = credentialManager,
      onAuthSuccess = {},
      onUnauthenticated = {},
      scope = scope,
    )
  }

  Box(
    modifier = modifier.fillMaxSize().padding(24.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth(),
    ) {
      Surface(
        shape = CircleShape,
        color = MidnightNavy.copy(alpha = 0.08f),
        modifier = Modifier.size(84.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = Icons.Filled.Cloud,
            contentDescription = null,
            tint = MidnightNavy,
            modifier = Modifier.size(42.dp),
          )
        }
      }
      Spacer(modifier = Modifier.height(16.dp))
      Text(
        text = stringResource(R.string.cloud_auth_title),
        style = MaterialTheme.typography.titleLarge,
        textAlign = TextAlign.Center,
      )
      Spacer(modifier = Modifier.height(8.dp))
      Text(
        text = stringResource(R.string.cloud_auth_subtitle),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
      Spacer(modifier = Modifier.height(24.dp))
      Button(
        onClick = {
          isSigningIn = true
          onGoogleSignInClicked(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = { isSigningIn = false },
            onAuthError = { msg ->
              isSigningIn = false
              onShowMessage(msg)
            },
            scope = scope,
            onAuthCancelled = { isSigningIn = false },
          )
        },
        enabled = !isSigningIn,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = MidnightNavy,
            contentColor = Color.White,
          ),
        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("cloud_google_signin_button"),
      ) {
        if (isSigningIn) {
          CircularProgressIndicator(
            modifier = Modifier.size(22.dp),
            color = AmberGold,
            strokeWidth = 2.dp,
          )
        } else {
          Icon(imageVector = Icons.Filled.CloudDone, contentDescription = null, tint = AmberGold)
          Spacer(modifier = Modifier.width(8.dp))
          Text(text = stringResource(R.string.cloud_sign_in_google))
        }
      }
    }
  }
}

@Composable
private fun CloudVaultSignedInContent(
  userEmail: String,
  viewModel: CloudVaultViewModel,
  onShowMessage: (String) -> Unit,
  onCloudUsageChanged: (Long) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember(context) { CredentialManager.create(context) }
  val itemsState by viewModel.itemsState.collectAsStateWithLifecycle()
  val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
  val isUploading by viewModel.isUploading.collectAsStateWithLifecycle()

  var showNoteDialog by remember { mutableStateOf(false) }
  var editingItem by remember { mutableStateOf<CloudItem?>(null) }
  var viewingItem by remember { mutableStateOf<CloudItem?>(null) }
  var pendingDeleteItem by remember { mutableStateOf<CloudItem?>(null) }

  val uploadUrisSafe: (List<Uri>) -> Unit = { uris ->
    if (uris.isNotEmpty()) {
      viewModel.uploadUris(context, uris) { count, err ->
        when {
          count > 0 -> onShowMessage(context.getString(R.string.cloud_saved_message))
          viewModel.isTooLargeError(err) ->
            onShowMessage(context.getString(R.string.cloud_file_too_large_error))
          else ->
            onShowMessage(
              err?.localizedMessage ?: context.getString(R.string.cloud_upload_error)
            )
        }
      }
    }
  }

  val mediaPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
      uri?.let { uploadUrisSafe(listOf(it)) }
    }
  val docPicker =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      uri?.let { uploadUrisSafe(listOf(it)) }
    }

  val itemsList = (itemsState as? CloudUiState.Success)?.data.orEmpty()
  LaunchedEffect(itemsList) {
    onCloudUsageChanged(itemsList.sumOf { it.byteSize })
  }

  Column(modifier = modifier.fillMaxSize()) {
    if (isUploading) {
      LinearProgressIndicator(
        color = AmberGold,
        modifier = Modifier.fillMaxWidth().height(3.dp),
      )
    }

    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = stringResource(R.string.cloud_connected_as, userEmail.ifBlank { "Google" }),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      TextButton(
        onClick = { signOutFromCloud(credentialManager, scope) },
        modifier = Modifier.testTag("cloud_sign_out_button"),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Outlined.Logout,
          contentDescription = null,
          modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(text = stringResource(R.string.cloud_sign_out))
      }
    }

    LazyRow(
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      val filters =
        listOf(
          null to R.string.cloud_filter_all,
          CloudItemType.NOTE to R.string.cloud_filter_notes,
          CloudItemType.LINK to R.string.cloud_filter_links,
          CloudItemType.IMAGE to R.string.cloud_filter_images,
          CloudItemType.DOCUMENT to R.string.cloud_filter_docs,
        )
      items(filters) { (type, labelRes) ->
        FilterChip(
          selected = selectedFilter == type,
          onClick = { viewModel.selectFilter(type) },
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
      when (val state = itemsState) {
        is CloudUiState.Loading -> {
          CircularProgressIndicator(
            color = AmberGold,
            modifier = Modifier.align(Alignment.Center),
          )
        }
        is CloudUiState.Error -> {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.align(Alignment.Center).padding(24.dp),
          ) {
            Text(
              text =
                if (state.isQuotaExceeded) stringResource(R.string.cloud_quota_exceeded_error)
                else state.message,
              style = MaterialTheme.typography.bodyMedium,
              color = WarmCoral,
              textAlign = TextAlign.Center,
            )
          }
        }
        is CloudUiState.Success -> {
          val filtered =
            remember(state.data, selectedFilter) {
              if (selectedFilter == null) state.data
              else state.data.filter { it.safeType() == selectedFilter }
            }
          if (filtered.isEmpty()) {
            CloudEmptyState(modifier = Modifier.align(Alignment.Center))
          } else {
            LazyColumn(
              contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
              modifier = Modifier.fillMaxSize(),
            ) {
              items(filtered, key = { it.id }) { item ->
                CloudItemCard(
                  item = item,
                  onOpen = { viewingItem = item },
                  onDelete = { pendingDeleteItem = item },
                )
              }
            }
          }
        }
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Button(
        onClick = {
          editingItem = null
          showNoteDialog = true
        },
        enabled = !isUploading,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = MidnightNavy,
            contentColor = Color.White,
          ),
        modifier = Modifier.weight(1f).height(50.dp).testTag("cloud_add_note_button"),
      ) {
        Icon(imageVector = Icons.Outlined.NoteAdd, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(text = stringResource(R.string.cloud_add_note_button), maxLines = 1, overflow = TextOverflow.Ellipsis)
      }

      OutlinedButton(
        onClick = {
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ||
            ActivityResultContracts.PickVisualMedia.isPhotoPickerAvailable(context)
          ) {
            runCatching {
              mediaPicker.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
              )
            }.onFailure {
              runCatching { docPicker.launch(arrayOf("*/*")) }
                .onFailure { onShowMessage(context.getString(R.string.cloud_upload_error)) }
            }
          } else {
            runCatching { docPicker.launch(arrayOf("*/*")) }
              .onFailure { onShowMessage(context.getString(R.string.cloud_upload_error)) }
          }
        },
        enabled = !isUploading,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        modifier = Modifier.weight(1f).height(50.dp).testTag("cloud_add_file_button"),
      ) {
        Icon(imageVector = Icons.Outlined.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(text = stringResource(R.string.cloud_add_file_button), maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }
  }

  if (showNoteDialog) {
    val existing = editingItem
    CloudNoteEditorDialog(
      initialItem = existing,
      onDismiss = {
        showNoteDialog = false
        editingItem = null
      },
      onSave = { title, type, content ->
        showNoteDialog = false
        editingItem = null
        if (existing != null) {
          viewModel.updateNoteOrLink(existing.id, title, content) { res ->
            if (res.isSuccess) onShowMessage(context.getString(R.string.cloud_saved_message))
            else onShowMessage(res.exceptionOrNull()?.localizedMessage ?: context.getString(R.string.cloud_upload_error))
          }
        } else {
          viewModel.saveNoteOrLink(title, type, content) { res ->
            if (res.isSuccess) onShowMessage(context.getString(R.string.cloud_saved_message))
            else onShowMessage(res.exceptionOrNull()?.localizedMessage ?: context.getString(R.string.cloud_upload_error))
          }
        }
      },
    )
  }

  viewingItem?.let { item ->
    CloudItemViewerDialog(
      item = item,
      onEdit = {
        viewingItem = null
        editingItem = item
        showNoteDialog = true
      },
      onCopy = {
        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val textToCopy = item.textContent.ifBlank { item.title }
        cb.setPrimaryClip(ClipData.newPlainText(item.title, textToCopy))
        onShowMessage(context.getString(R.string.cloud_copied_message))
      },
      onOpenLink = { url ->
        openExternalUri(context, Uri.parse(url)) {
          onShowMessage(context.getString(R.string.no_browser_message))
        }
      },
      onDismiss = { viewingItem = null },
    )
  }

  pendingDeleteItem?.let { itemToDelete ->
    AlertDialog(
      onDismissRequest = { pendingDeleteItem = null },
      title = { Text(text = stringResource(R.string.vault_delete_confirm_title)) },
      text = { Text(text = stringResource(R.string.vault_delete_confirm_message, itemToDelete.title)) },
      confirmButton = {
        TextButton(
          onClick = {
            pendingDeleteItem = null
            viewModel.deleteItem(itemToDelete.id) { res ->
              if (res.isSuccess) onShowMessage(context.getString(R.string.cloud_deleted_message))
              else onShowMessage(res.exceptionOrNull()?.localizedMessage ?: context.getString(R.string.cloud_upload_error))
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
private fun CloudItemCard(
  item: CloudItem,
  onOpen: () -> Unit,
  onDelete: () -> Unit,
) {
  val context = LocalContext.current
  Surface(
    shape = RoundedCornerShape(16.dp),
    tonalElevation = 2.dp,
    shadowElevation = 1.dp,
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(16.dp))
        .clickable(onClick = onOpen)
        .testTag("cloud_item_${item.id}"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Surface(
        shape = RoundedCornerShape(12.dp),
        color = MidnightNavy.copy(alpha = 0.10f),
        modifier = Modifier.size(46.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = cloudIconForType(item.safeType()),
            contentDescription = null,
            tint = MidnightNavy,
          )
        }
      }
      Spacer(modifier = Modifier.width(12.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = item.title,
          style = MaterialTheme.typography.titleMedium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(2.dp))
        val sub =
          if (item.textContent.isNotBlank()) item.textContent
          else Formatter.formatShortFileSize(context, item.byteSize)
        Text(
          text = sub,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      IconButton(
        onClick = onDelete,
        modifier = Modifier.size(48.dp),
      ) {
        Icon(
          imageVector = Icons.Filled.DeleteOutline,
          contentDescription = stringResource(R.string.vault_delete_action),
          tint = WarmCoral,
        )
      }
    }
  }
}

@Composable
private fun CloudEmptyState(modifier: Modifier = Modifier) {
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
          imageVector = Icons.Outlined.CloudUpload,
          contentDescription = null,
          tint = MidnightNavy,
          modifier = Modifier.size(40.dp),
        )
      }
    }
    Spacer(modifier = Modifier.height(16.dp))
    Text(
      text = stringResource(R.string.cloud_empty_title),
      style = MaterialTheme.typography.titleLarge,
      textAlign = TextAlign.Center,
    )
    Spacer(modifier = Modifier.height(8.dp))
    Text(
      text = stringResource(R.string.cloud_empty_subtitle),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
    )
  }
}

@Composable
private fun CloudNoteEditorDialog(
  initialItem: CloudItem?,
  onDismiss: () -> Unit,
  onSave: (title: String, type: CloudItemType, content: String) -> Unit,
) {
  var title by remember(initialItem) { mutableStateOf(initialItem?.title.orEmpty()) }
  var content by remember(initialItem) { mutableStateOf(initialItem?.textContent.orEmpty()) }
  var selectedType by remember(initialItem) {
    mutableStateOf(
      if (initialItem?.safeType() == CloudItemType.LINK) CloudItemType.LINK
      else CloudItemType.NOTE
    )
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(
        text =
          stringResource(
            if (initialItem != null) R.string.cloud_dialog_edit_title
            else R.string.cloud_dialog_new_title
          )
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (initialItem == null) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
              selected = selectedType == CloudItemType.NOTE,
              onClick = { selectedType = CloudItemType.NOTE },
              label = { Text(stringResource(R.string.cloud_type_note)) },
            )
            FilterChip(
              selected = selectedType == CloudItemType.LINK,
              onClick = { selectedType = CloudItemType.LINK },
              label = { Text(stringResource(R.string.cloud_type_link)) },
            )
          }
        }
        OutlinedTextField(
          value = title,
          onValueChange = { if (it.length <= 120) title = it },
          label = { Text(stringResource(R.string.cloud_field_title_label)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("cloud_note_title_input"),
        )
        OutlinedTextField(
          value = content,
          onValueChange = { if (it.length <= 50_000) content = it },
          label = { Text(stringResource(R.string.cloud_field_content_label)) },
          minLines = 3,
          maxLines = 6,
          modifier = Modifier.fillMaxWidth().testTag("cloud_note_content_input"),
        )
      }
    },
    confirmButton = {
      TextButton(
        onClick = { onSave(title, selectedType, content) },
        enabled = title.trim().isNotEmpty(),
        modifier = Modifier.testTag("cloud_save_note_confirm_button"),
      ) {
        Text(text = stringResource(R.string.cloud_save_action))
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(text = stringResource(R.string.action_cancel))
      }
    },
  )
}

@Composable
private fun CloudItemViewerDialog(
  item: CloudItem,
  onEdit: () -> Unit,
  onCopy: () -> Unit,
  onOpenLink: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val bitmap =
    remember(item.id, item.contentBase64) {
      if (item.safeType() == CloudItemType.IMAGE) {
        item.decodeBytesOrNull()?.let { bytes ->
          runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
            .getOrNull()
        }
      } else null
    }
  val type = item.safeType()

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(text = item.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
    text = {
      Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        if (bitmap != null) {
          Image(
            bitmap = bitmap,
            contentDescription = item.title,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(12.dp)),
          )
        }
        if (item.textContent.isNotBlank()) {
          Text(text = item.textContent, style = MaterialTheme.typography.bodyMedium)
        }
      }
    },
    confirmButton = {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (type == CloudItemType.NOTE || type == CloudItemType.LINK) {
          TextButton(onClick = onEdit) {
            Text(text = stringResource(R.string.cloud_dialog_edit_title))
          }
        }
        if (type == CloudItemType.LINK && item.textContent.startsWith("http")) {
          TextButton(onClick = { onOpenLink(item.textContent.trim()) }) {
            Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(text = stringResource(R.string.cloud_open_link_action))
          }
        }
        if (item.textContent.isNotBlank()) {
          TextButton(onClick = onCopy) {
            Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text(text = stringResource(R.string.cloud_copy_action))
          }
        }
        TextButton(onClick = onDismiss) {
          Text(text = stringResource(R.string.vault_player_close))
        }
      }
    },
  )
}

private fun cloudIconForType(type: CloudItemType): ImageVector =
  when (type) {
    CloudItemType.NOTE -> Icons.Filled.EditNote
    CloudItemType.LINK -> Icons.Filled.Link
    CloudItemType.IMAGE -> Icons.Filled.Image
    CloudItemType.DOCUMENT -> Icons.AutoMirrored.Outlined.InsertDriveFile
  }
