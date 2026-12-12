package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.ui.WebPageLoadState
import com.example.ui.theme.AmberGold
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.WarmCoral
import kotlin.math.roundToInt

@Composable
fun TopStatusStrip(
  isLoading: Boolean,
  progress: Int,
  isOnline: Boolean,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier.fillMaxWidth()) {
    AnimatedVisibility(visible = !isOnline) {
      Surface(
        color = WarmCoral,
        contentColor = Color.White,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.Center,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Outlined.CloudOff,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = stringResource(R.string.offline_banner_label),
            style = MaterialTheme.typography.labelMedium,
          )
        }
      }
    }

    AnimatedVisibility(visible = isLoading, enter = fadeIn(), exit = fadeOut()) {
      LinearProgressIndicator(
        progress = { (progress.coerceIn(5, 100)) / 100f },
        color = AmberGold,
        trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth().height(3.dp),
      )
    }
  }
}

@Composable
fun BottomControlBar(
  canGoBack: Boolean,
  isLoading: Boolean,
  onBack: () -> Unit,
  onRefreshOrStop: () -> Unit,
  onOpenVault: () -> Unit,
  onOpenApps: () -> Unit,
  onOpenOptions: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier =
      modifier
        .fillMaxWidth()
        .windowInsetsPadding(WindowInsets.navigationBars)
        .padding(horizontal = 12.dp, vertical = 8.dp),
    contentAlignment = Alignment.Center,
  ) {
    Surface(
      shape = RoundedCornerShape(28.dp),
      tonalElevation = 6.dp,
      shadowElevation = 8.dp,
      color = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
      modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = onBack,
          enabled = canGoBack,
          modifier = Modifier.size(48.dp).testTag("nav_back_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = stringResource(R.string.cd_back),
          )
        }

        IconButton(
          onClick = onRefreshOrStop,
          modifier = Modifier.size(48.dp).testTag("nav_refresh_button"),
        ) {
          Icon(
            imageVector = if (isLoading) Icons.Filled.Close else Icons.Filled.Refresh,
            contentDescription =
              stringResource(
                if (isLoading) R.string.cd_stop_loading else R.string.cd_refresh
              ),
          )
        }

        Surface(
          shape = RoundedCornerShape(22.dp),
          color = MidnightNavy,
          contentColor = Color.White,
          modifier =
            Modifier
              .height(44.dp)
              .clip(RoundedCornerShape(22.dp))
              .clickable(onClick = onOpenVault)
              .testTag("nav_vault_button"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Filled.Lock,
              tint = AmberGold,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = stringResource(R.string.nav_vault_short),
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
            )
          }
        }

        Surface(
          shape = RoundedCornerShape(22.dp),
          color = AmberGold.copy(alpha = 0.22f),
          contentColor = MidnightNavy,
          modifier =
            Modifier
              .height(48.dp)
              .clip(RoundedCornerShape(22.dp))
              .clickable(onClick = onOpenApps)
              .testTag("nav_apps_button"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Filled.Apps,
              tint = MidnightNavy,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = stringResource(R.string.nav_apps_short),
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.SemiBold,
            )
          }
        }

        IconButton(
          onClick = onOpenOptions,
          modifier = Modifier.size(48.dp).testTag("more_options_button"),
        ) {
          Icon(
            imageVector = Icons.Filled.MoreHoriz,
            contentDescription = stringResource(R.string.cd_more_options),
          )
        }
      }
    }
  }
}

@Composable
fun FloatingRestoreBarPill(
  visible: Boolean,
  onRestore: () -> Unit,
  onOpenVault: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var offsetX by remember { mutableFloatStateOf(0f) }
  var offsetY by remember { mutableFloatStateOf(0f) }

  AnimatedVisibility(
    visible = visible,
    enter = fadeIn() + slideInVertically { it / 2 },
    exit = fadeOut() + slideOutVertically { it / 2 },
    modifier =
      modifier
        .windowInsetsPadding(WindowInsets.navigationBars)
        .imePadding()
        .padding(end = 16.dp, bottom = 16.dp)
        .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
        .pointerInput(Unit) {
          detectDragGestures { change, dragAmount ->
            change.consume()
            offsetX += dragAmount.x
            offsetY += dragAmount.y
          }
        },
  ) {
    Surface(
      shape = RoundedCornerShape(28.dp),
      color = MidnightNavy.copy(alpha = 0.90f),
      contentColor = Color.White,
      shadowElevation = 6.dp,
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(
          onClick = onOpenVault,
          modifier = Modifier.size(48.dp).testTag("floating_vault_button"),
        ) {
          Icon(
            imageVector = Icons.Filled.Lock,
            tint = AmberGold,
            contentDescription = stringResource(R.string.cd_private_vault),
          )
        }
        IconButton(
          onClick = onRestore,
          modifier = Modifier.size(48.dp).testTag("exit_immersive_button"),
        ) {
          Icon(
            imageVector = Icons.Filled.FullscreenExit,
            contentDescription = stringResource(R.string.cd_immersive_exit),
          )
        }
      }
    }
  }
}

@Composable
fun SplashOverlay(
  visible: Boolean,
  modifier: Modifier = Modifier,
) {
  AnimatedVisibility(
    visible = visible,
    enter = fadeIn(),
    exit = fadeOut(),
    modifier = modifier,
  ) {
    Box(
      modifier =
        Modifier.fillMaxSize().drawBehind {
          drawRect(MidnightNavy)
          drawCircle(
            brush =
              Brush.radialGradient(
                colors =
                  listOf(
                    AmberGold.copy(alpha = 0.24f),
                    WarmCoral.copy(alpha = 0.10f),
                    Color.Transparent,
                  ),
                center = Offset(size.width * 0.5f, size.height * 0.42f),
                radius = size.minDimension * 0.65f,
              ),
          )
        },
      contentAlignment = Alignment.Center,
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier.padding(32.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(28.dp),
          shadowElevation = 14.dp,
          color = MidnightNavy,
          modifier = Modifier.size(104.dp),
        ) {
          Image(
            painter = painterResource(id = R.drawable.img_launcher_icon_1796912336842),
            contentDescription = stringResource(R.string.cd_splash_emblem),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
          )
        }

        Spacer(modifier = Modifier.height(24.dp))

        Text(
          text = stringResource(R.string.app_name),
          style = MaterialTheme.typography.headlineMedium,
          color = Color.White,
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
          text = stringResource(R.string.loading_subtitle),
          style = MaterialTheme.typography.bodyMedium,
          color = Color.White.copy(alpha = 0.78f),
        )

        Spacer(modifier = Modifier.height(24.dp))

        CircularProgressIndicator(
          color = AmberGold,
          trackColor = Color.White.copy(alpha = 0.16f),
          strokeWidth = 3.dp,
          modifier = Modifier.size(28.dp),
        )
      }
    }
  }
}

@Composable
fun OfflineOrErrorOverlay(
  error: WebPageLoadState.Error,
  isOnline: Boolean,
  onRetry: () -> Unit,
  onOpenInBrowser: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .verticalScroll(rememberScrollState())
        .padding(24.dp),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
    ) {
      Image(
        painter = painterResource(id = R.drawable.img_offline_banner_1796912337349),
        contentDescription = stringResource(R.string.cd_offline_illustration),
        contentScale = ContentScale.Crop,
        modifier =
          Modifier
            .fillMaxWidth()
            .height(210.dp)
            .clip(RoundedCornerShape(24.dp)),
      )

      Spacer(modifier = Modifier.height(24.dp))

      Text(
        text =
          stringResource(
            if (!isOnline) R.string.offline_title else R.string.error_title
          ),
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onBackground,
        textAlign = TextAlign.Center,
      )

      Spacer(modifier = Modifier.height(10.dp))

      Text(
        text =
          if (!isOnline) {
            stringResource(R.string.offline_subtitle)
          } else {
            stringResource(R.string.error_subtitle_format, error.description)
          },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )

      Spacer(modifier = Modifier.height(24.dp))

      Button(
        onClick = onRetry,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
          ),
        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("retry_button"),
      ) {
        Icon(imageVector = Icons.Filled.Refresh, contentDescription = null)
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = stringResource(R.string.action_retry))
      }

      Spacer(modifier = Modifier.height(12.dp))

      OutlinedButton(
        onClick = onOpenInBrowser,
        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("open_browser_button"),
      ) {
        Icon(imageVector = Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null)
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = stringResource(R.string.action_open_browser))
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SiteOptionsSheet(
  pageTitle: String,
  currentUrl: String,
  isImmersiveMode: Boolean,
  isDesktopMode: Boolean,
  onOpenCloud: () -> Unit,
  onOpenVault: () -> Unit,
  onCheckUpdates: () -> Unit,
  onToggleImmersive: () -> Unit,
  onToggleDesktop: () -> Unit,
  onCopyUrl: () -> Unit,
  onShare: () -> Unit,
  onOpenInBrowser: () -> Unit,
  onClearCache: () -> Unit,
  onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
    Column(
      modifier =
        Modifier
          .fillMaxWidth()
          .padding(horizontal = 20.dp)
          .padding(bottom = 28.dp),
    ) {
      Text(
        text = pageTitle.ifBlank { stringResource(R.string.sheet_title) },
        style = MaterialTheme.typography.titleLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = currentUrl,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )

      Spacer(modifier = Modifier.height(16.dp))
      HorizontalDivider()
      Spacer(modifier = Modifier.height(8.dp))

      SheetActionItem(
        icon = Icons.Filled.Cloud,
        label = stringResource(R.string.cloud_sheet_open_cloud),
        onClick = {
          onDismiss()
          onOpenCloud()
        },
        testTag = "sheet_open_cloud_button",
      )

      SheetActionItem(
        icon = Icons.Filled.Lock,
        label = stringResource(R.string.vault_title),
        onClick = {
          onDismiss()
          onOpenVault()
        },
        testTag = "sheet_open_vault_button",
      )

      SheetActionItem(
        icon = Icons.Outlined.SystemUpdate,
        label = stringResource(R.string.action_check_updates),
        onClick = {
          onDismiss()
          onCheckUpdates()
        },
        testTag = "sheet_check_updates_button",
      )

      SheetToggleItem(
        icon = Icons.Outlined.Fullscreen,
        title = stringResource(R.string.immersive_mode_label),
        subtitle = stringResource(R.string.immersive_mode_subtitle),
        checked = isImmersiveMode,
        onCheckedChange = {
          onToggleImmersive()
          onDismiss()
        },
        testTag = "toggle_immersive_switch",
      )

      SheetToggleItem(
        icon = Icons.Outlined.DesktopWindows,
        title = stringResource(R.string.desktop_mode_label),
        subtitle = stringResource(R.string.desktop_mode_subtitle),
        checked = isDesktopMode,
        onCheckedChange = {
          onToggleDesktop()
          onDismiss()
        },
        testTag = "toggle_desktop_switch",
      )

      Spacer(modifier = Modifier.height(8.dp))
      HorizontalDivider()
      Spacer(modifier = Modifier.height(8.dp))

      SheetActionItem(
        icon = Icons.Outlined.Share,
        label = stringResource(R.string.action_share),
        onClick = {
          onDismiss()
          onShare()
        },
        testTag = "sheet_share_button",
      )
      SheetActionItem(
        icon = Icons.Outlined.ContentCopy,
        label = stringResource(R.string.action_copy_url),
        onClick = {
          onDismiss()
          onCopyUrl()
        },
        testTag = "sheet_copy_url_button",
      )
      SheetActionItem(
        icon = Icons.AutoMirrored.Outlined.OpenInNew,
        label = stringResource(R.string.action_open_browser),
        onClick = {
          onDismiss()
          onOpenInBrowser()
        },
        testTag = "sheet_open_browser_button",
      )
      SheetActionItem(
        icon = Icons.Outlined.DeleteSweep,
        label = stringResource(R.string.action_clear_cache),
        onClick = {
          onDismiss()
          onClearCache()
        },
        testTag = "sheet_clear_cache_button",
      )

      Spacer(modifier = Modifier.height(12.dp))
      Text(
        text = stringResource(R.string.app_version_footer, BuildConfig.VERSION_NAME),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
      )
    }
  }
}

@Composable
private fun SheetToggleItem(
  icon: ImageVector,
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String,
) {
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(12.dp))
        .clickable { onCheckedChange(!checked) }
        .padding(horizontal = 8.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.primary,
    )
    Spacer(modifier = Modifier.width(16.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(text = title, style = MaterialTheme.typography.bodyLarge)
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Spacer(modifier = Modifier.width(12.dp))
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      modifier = Modifier.testTag(testTag),
    )
  }
}

@Composable
private fun SheetActionItem(
  icon: ImageVector,
  label: String,
  onClick: () -> Unit,
  testTag: String,
) {
  Row(
    modifier =
      Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(12.dp))
        .clickable(onClick = onClick)
        .padding(horizontal = 8.dp, vertical = 14.dp)
        .testTag(testTag),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.width(16.dp))
    Text(text = label, style = MaterialTheme.typography.bodyLarge)
  }
}
