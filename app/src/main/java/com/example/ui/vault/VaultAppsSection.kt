package com.example.ui.vault

import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.example.R
import com.example.data.InstalledAppInfo
import com.example.ui.theme.AmberGold
import com.example.ui.theme.MidnightNavy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun VaultAppsSection(
  apps: List<InstalledAppInfo>,
  pinnedPackages: Set<String>,
  searchQuery: String,
  isLoading: Boolean,
  onSearchQueryChange: (String) -> Unit,
  onTogglePin: (String) -> Unit,
  onLaunchFailed: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val filteredApps =
    remember(apps, searchQuery) {
      val q = searchQuery.trim().lowercase()
      if (q.isEmpty()) apps
      else apps.filter { it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q) }
    }
  val pinnedApps =
    remember(filteredApps, pinnedPackages) {
      filteredApps.filter { it.packageName in pinnedPackages }
    }
  val otherApps =
    remember(filteredApps, pinnedPackages) {
      filteredApps.filterNot { it.packageName in pinnedPackages }
    }

  Column(modifier = modifier.fillMaxSize()) {
    OutlinedTextField(
      value = searchQuery,
      onValueChange = onSearchQueryChange,
      placeholder = { Text(text = stringResource(R.string.vault_apps_search_hint)) },
      leadingIcon = { Icon(imageVector = Icons.Filled.Search, contentDescription = null) },
      trailingIcon = {
        if (searchQuery.isNotEmpty()) {
          IconButton(onClick = { onSearchQueryChange("") }) {
            Icon(imageVector = Icons.Filled.Close, contentDescription = stringResource(R.string.cd_backspace))
          }
        }
      },
      singleLine = true,
      shape = RoundedCornerShape(16.dp),
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 10.dp)
          .testTag("vault_apps_search_input"),
    )

    if (isLoading && apps.isEmpty()) {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = AmberGold)
      }
    } else if (filteredApps.isEmpty()) {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
          text = stringResource(R.string.vault_apps_empty),
          style = MaterialTheme.typography.bodyLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    } else {
      LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
      ) {
        if (pinnedApps.isNotEmpty()) {
          item(key = "header_pinned") {
            Text(
              text = stringResource(R.string.vault_apps_pinned_section),
              style = MaterialTheme.typography.labelLarge,
              color = MidnightNavy,
              modifier = Modifier.padding(vertical = 4.dp),
            )
          }
          items(pinnedApps, key = { "pinned_${it.packageName}" }) { app ->
            InstalledAppCard(
              app = app,
              isPinned = true,
              onLaunch = { launchInstalledApp(context, app.packageName, onLaunchFailed) },
              onTogglePin = { onTogglePin(app.packageName) },
            )
          }
        }

        if (otherApps.isNotEmpty()) {
          item(key = "header_all") {
            Text(
              text = stringResource(R.string.vault_apps_all_section, otherApps.size),
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(top = if (pinnedApps.isNotEmpty()) 10.dp else 4.dp, bottom = 4.dp),
            )
          }
          items(otherApps, key = { "app_${it.packageName}" }) { app ->
            InstalledAppCard(
              app = app,
              isPinned = false,
              onLaunch = { launchInstalledApp(context, app.packageName, onLaunchFailed) },
              onTogglePin = { onTogglePin(app.packageName) },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun InstalledAppCard(
  app: InstalledAppInfo,
  isPinned: Boolean,
  onLaunch: () -> Unit,
  onTogglePin: () -> Unit,
) {
  val context = LocalContext.current
  val iconBitmap by
    produceState<ImageBitmap?>(initialValue = null, key1 = app.packageName) {
      value =
        withContext(Dispatchers.IO) {
          runCatching {
            context.packageManager
              .getApplicationIcon(app.packageName)
              .toBitmap(width = 96, height = 96)
              .asImageBitmap()
          }.getOrNull()
        }
    }

  Surface(
    shape = RoundedCornerShape(16.dp),
    tonalElevation = if (isPinned) 3.dp else 1.dp,
    shadowElevation = 1.dp,
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(16.dp))
        .clickable(onClick = onLaunch)
        .testTag("vault_app_${app.packageName}"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (iconBitmap != null) {
        Image(
          bitmap = iconBitmap!!,
          contentDescription = app.label,
          modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)),
        )
      } else {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MidnightNavy.copy(alpha = 0.10f),
          modifier = Modifier.size(44.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(imageVector = Icons.Filled.Apps, contentDescription = null, tint = MidnightNavy)
          }
        }
      }

      Spacer(modifier = Modifier.width(12.dp))

      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = app.label,
          style = MaterialTheme.typography.titleMedium,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = app.packageName,
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      IconButton(
        onClick = onTogglePin,
        modifier = Modifier.size(48.dp).testTag("pin_app_${app.packageName}"),
      ) {
        Icon(
          imageVector = if (isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
          tint = if (isPinned) AmberGold else MaterialTheme.colorScheme.onSurfaceVariant,
          contentDescription =
            stringResource(if (isPinned) R.string.cd_unpin_app else R.string.cd_pin_app),
        )
      }
    }
  }
}

private fun launchInstalledApp(
  context: Context,
  packageName: String,
  onFailed: () -> Unit,
) {
  val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
  if (launchIntent == null) {
    onFailed()
    return
  }
  launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  runCatching { context.startActivity(launchIntent) }
    .onFailure { onFailed() }
}
