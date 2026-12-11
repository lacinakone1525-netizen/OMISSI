package com.example.ui.vault

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.text.format.Formatter
import android.view.ViewGroup
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.VaultCategory
import com.example.data.VaultItem
import com.example.ui.theme.AmberGold
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.WarmCoral
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun VaultMediaViewerDialog(
  item: VaultItem,
  file: File,
  onExport: () -> Unit,
  onOpenExternalFailed: () -> Unit,
  onDismiss: () -> Unit,
) {
  BackHandler(onBack = onDismiss)

  Surface(
    color = MidnightNavy,
    contentColor = Color.White,
    modifier = Modifier.fillMaxSize(),
  ) {
    Column(
      modifier =
        Modifier
          .fillMaxSize()
          .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = onDismiss,
          modifier = Modifier.size(48.dp).testTag("viewer_close_button"),
        ) {
          Icon(
            imageVector = Icons.Filled.Close,
            contentDescription = stringResource(R.string.vault_player_close),
            tint = Color.White,
          )
        }

        Column(modifier = Modifier.weight(1f).padding(horizontal = 8.dp)) {
          Text(
            text = item.displayName,
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = Formatter.formatShortFileSize(LocalContext.current, item.sizeBytes),
            style = MaterialTheme.typography.labelMedium,
            color = Color.White.copy(alpha = 0.72f),
          )
        }

        IconButton(
          onClick = onExport,
          modifier = Modifier.size(48.dp).testTag("viewer_export_button"),
        ) {
          Icon(
            imageVector = Icons.Outlined.Download,
            contentDescription = stringResource(R.string.vault_export_action),
            tint = AmberGold,
          )
        }
      }

      Box(
        modifier = Modifier.weight(1f).fillMaxWidth(),
        contentAlignment = Alignment.Center,
      ) {
        when (item.category) {
          VaultCategory.IMAGE -> ZoomableImageContent(file = file, title = item.displayName)
          VaultCategory.AUDIO -> BuiltInAudioPlayer(file = file, title = item.displayName)
          VaultCategory.VIDEO -> BuiltInVideoPlayer(file = file)
          VaultCategory.DOCUMENT ->
            DocumentViewerContent(
              item = item,
              file = file,
              onOpenExternalFailed = onOpenExternalFailed,
            )
        }
      }
    }
  }
}

@Composable
private fun ZoomableImageContent(file: File, title: String) {
  val bitmap by
    produceState<Bitmap?>(initialValue = null, key1 = file.absolutePath) {
      value = withContext(Dispatchers.IO) { decodeSampledBitmap(file, maxDimension = 2048) }
    }
  var scale by remember { mutableFloatStateOf(1f) }
  var offset by remember { mutableStateOf(Offset.Zero) }

  if (bitmap == null) {
    CircularProgressIndicator(color = AmberGold)
  } else {
    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .pointerInput(Unit) {
            detectTransformGestures { _, pan, zoom, _ ->
              val nextScale = (scale * zoom).coerceIn(1f, 4f)
              scale = nextScale
              offset = if (nextScale > 1f) offset + pan else Offset.Zero
            }
          },
      contentAlignment = Alignment.Center,
    ) {
      Image(
        bitmap = bitmap!!.asImageBitmap(),
        contentDescription = title,
        contentScale = ContentScale.Fit,
        modifier =
          Modifier
            .fillMaxSize()
            .graphicsLayer(
              scaleX = scale,
              scaleY = scale,
              translationX = offset.x,
              translationY = offset.y,
            ),
      )
    }
  }
}

@Composable
private fun BuiltInAudioPlayer(file: File, title: String) {
  var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
  var isReady by remember { mutableStateOf(false) }
  var isPlaying by remember { mutableStateOf(false) }
  var durationMs by remember { mutableIntStateOf(0) }
  var positionMs by remember { mutableIntStateOf(0) }
  var loadError by remember { mutableStateOf(false) }

  DisposableEffect(file.absolutePath) {
    val player =
      MediaPlayer().apply {
        runCatching {
          setDataSource(file.absolutePath)
          setOnPreparedListener { mp ->
            durationMs = mp.duration.coerceAtLeast(0)
            isReady = true
            mp.start()
            isPlaying = true
          }
          setOnCompletionListener {
            isPlaying = false
            positionMs = durationMs
          }
          setOnErrorListener { _, _, _ ->
            loadError = true
            isPlaying = false
            true
          }
          prepareAsync()
        }.onFailure { loadError = true }
      }
    mediaPlayer = player

    onDispose {
      runCatching {
        if (player.isPlaying) player.stop()
        player.release()
      }
      mediaPlayer = null
    }
  }

  LaunchedEffect(isPlaying, isReady) {
    while (isPlaying && isReady) {
      positionMs = runCatching { mediaPlayer?.currentPosition ?: positionMs }.getOrDefault(positionMs)
      delay(250L)
    }
  }

  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
    modifier =
      Modifier
        .widthIn(max = 420.dp)
        .fillMaxWidth()
        .padding(24.dp),
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier =
        Modifier
          .size(168.dp)
          .drawBehind {
            drawCircle(
              brush =
                Brush.radialGradient(
                  colors = listOf(AmberGold.copy(alpha = 0.28f), WarmCoral.copy(alpha = 0.12f), Color.Transparent),
                ),
            )
          },
    ) {
      Surface(
        shape = CircleShape,
        color = Color.White.copy(alpha = 0.10f),
        modifier = Modifier.size(112.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = Icons.Filled.MusicNote,
            contentDescription = null,
            tint = AmberGold,
            modifier = Modifier.size(56.dp),
          )
        }
      }
    }

    Spacer(modifier = Modifier.height(24.dp))

    Text(
      text = title,
      style = MaterialTheme.typography.titleLarge,
      color = Color.White,
      textAlign = TextAlign.Center,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )

    Spacer(modifier = Modifier.height(24.dp))

    if (loadError) {
      Text(
        text = stringResource(R.string.download_failed_message),
        style = MaterialTheme.typography.bodyMedium,
        color = WarmCoral,
      )
    } else if (!isReady) {
      CircularProgressIndicator(color = AmberGold)
    } else {
      val maxVal = durationMs.coerceAtLeast(1).toFloat()
      Slider(
        value = positionMs.coerceIn(0, durationMs).toFloat(),
        onValueChange = { newPos ->
          val target = newPos.toInt()
          positionMs = target
          runCatching { mediaPlayer?.seekTo(target) }
        },
        valueRange = 0f..maxVal,
        colors =
          SliderDefaults.colors(
            thumbColor = AmberGold,
            activeTrackColor = AmberGold,
            inactiveTrackColor = Color.White.copy(alpha = 0.24f),
          ),
        modifier = Modifier.fillMaxWidth().testTag("audio_seek_slider"),
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = formatMillis(positionMs),
          style = MaterialTheme.typography.labelMedium,
          color = Color.White.copy(alpha = 0.78f),
        )
        Text(
          text = formatMillis(durationMs),
          style = MaterialTheme.typography.labelMedium,
          color = Color.White.copy(alpha = 0.78f),
        )
      }

      Spacer(modifier = Modifier.height(20.dp))

      FilledIconButton(
        onClick = {
          val mp = mediaPlayer ?: return@FilledIconButton
          if (mp.isPlaying) {
            mp.pause()
            isPlaying = false
          } else {
            mp.start()
            isPlaying = true
          }
        },
        colors =
          IconButtonDefaults.filledIconButtonColors(
            containerColor = AmberGold,
            contentColor = MidnightNavy,
          ),
        modifier = Modifier.size(64.dp).testTag("audio_play_pause_button"),
      ) {
        Icon(
          imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
          contentDescription =
            stringResource(
              if (isPlaying) R.string.vault_player_pause else R.string.vault_player_play
            ),
          modifier = Modifier.size(34.dp),
        )
      }
    }
  }
}

@Composable
private fun BuiltInVideoPlayer(file: File) {
  var videoViewRef by remember { mutableStateOf<VideoView?>(null) }

  DisposableEffect(file.absolutePath) {
    onDispose {
      runCatching { videoViewRef?.stopPlayback() }
      videoViewRef = null
    }
  }

  Box(
    modifier = Modifier.fillMaxSize().background(Color.Black),
    contentAlignment = Alignment.Center,
  ) {
    AndroidView(
      modifier = Modifier.fillMaxSize(),
      factory = { context ->
        VideoView(context).apply {
          layoutParams =
            ViewGroup.LayoutParams(
              ViewGroup.LayoutParams.MATCH_PARENT,
              ViewGroup.LayoutParams.MATCH_PARENT,
            )
          val controller = MediaController(context)
          controller.setAnchorView(this)
          setMediaController(controller)
          setVideoPath(file.absolutePath)
          setOnPreparedListener { mp ->
            mp.isLooping = false
            start()
          }
          videoViewRef = this
        }
      },
    )
  }
}

@Composable
private fun DocumentViewerContent(
  item: VaultItem,
  file: File,
  onOpenExternalFailed: () -> Unit,
) {
  val context = LocalContext.current
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
    modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth().padding(24.dp),
  ) {
    Surface(
      shape = RoundedCornerShape(24.dp),
      color = Color.White.copy(alpha = 0.10f),
      modifier = Modifier.size(96.dp),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = Icons.Outlined.Description,
          contentDescription = null,
          tint = AmberGold,
          modifier = Modifier.size(48.dp),
        )
      }
    }

    Spacer(modifier = Modifier.height(20.dp))

    Text(
      text = item.displayName,
      style = MaterialTheme.typography.titleLarge,
      color = Color.White,
      textAlign = TextAlign.Center,
    )

    Spacer(modifier = Modifier.height(10.dp))

    Text(
      text = stringResource(R.string.vault_doc_hint),
      style = MaterialTheme.typography.bodyMedium,
      color = Color.White.copy(alpha = 0.78f),
      textAlign = TextAlign.Center,
    )

    Spacer(modifier = Modifier.height(24.dp))

    Button(
      onClick = { openVaultFileExternally(context, file, item.mimeType, onOpenExternalFailed) },
      colors =
        ButtonDefaults.buttonColors(
          containerColor = AmberGold,
          contentColor = MidnightNavy,
        ),
      modifier = Modifier.fillMaxWidth().height(52.dp).testTag("open_external_doc_button"),
    ) {
      Icon(imageVector = Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null)
      Spacer(modifier = Modifier.width(8.dp))
      Text(text = stringResource(R.string.vault_open_external))
    }
  }
}

private fun openVaultFileExternally(
  context: Context,
  file: File,
  mimeType: String,
  onFailed: () -> Unit,
) {
  val uri =
    runCatching {
      FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }.getOrNull()
  if (uri == null) {
    onFailed()
    return
  }
  val intent =
    Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(uri, mimeType.ifBlank { "*/*" })
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
  try {
    context.startActivity(intent)
  } catch (_: ActivityNotFoundException) {
    onFailed()
  }
}

private fun decodeSampledBitmap(file: File, maxDimension: Int): Bitmap? {
  val bounds =
    BitmapFactory.Options().apply {
      inJustDecodeBounds = true
    }
  BitmapFactory.decodeFile(file.absolutePath, bounds)
  if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
  var sampleSize = 1
  while (bounds.outWidth / sampleSize > maxDimension || bounds.outHeight / sampleSize > maxDimension) {
    sampleSize *= 2
  }
  val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
  return BitmapFactory.decodeFile(file.absolutePath, opts)
}

private fun formatMillis(millis: Int): String {
  val totalSeconds = (millis / 1000).coerceAtLeast(0)
  val minutes = totalSeconds / 60
  val seconds = totalSeconds % 60
  return "%02d:%02d".format(minutes, seconds)
}
