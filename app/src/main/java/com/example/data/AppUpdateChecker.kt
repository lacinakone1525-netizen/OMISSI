package com.example.data

import android.content.Context
import com.example.BuildConfig
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

sealed interface AppUpdateResult {
  data class Available(
    val versionLabel: String,
    val downloadUrl: String,
    val releasePageUrl: String,
  ) : AppUpdateResult

  data class UpToDate(
    val currentVersion: String,
  ) : AppUpdateResult

  data class PrivateOrUnavailable(
    val releasePageUrl: String,
    val currentVersion: String,
  ) : AppUpdateResult
}

data class WebChangeCheckResult(
  val hasChanged: Boolean,
  val latestTag: String?,
)

object AppUpdateChecker {
  const val GITHUB_RELEASES_WEB_URL =
    "https://github.com/lacinakone1525-netizen/OMISSI/releases/latest"
  private const val GITHUB_RELEASES_API_URL =
    "https://api.github.com/repos/lacinakone1525-netizen/OMISSI/releases/tags/latest"
  private const val PREFS_NAME = "omissi_update_prefs"
  private const val KEY_WEB_ETAG = "web_etag_marker"

  fun getStoredWebMarker(context: Context): String? {
    return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .getString(KEY_WEB_ETAG, null)
  }

  fun storeWebMarker(context: Context, marker: String) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putString(KEY_WEB_ETAG, marker)
      .apply()
  }

  suspend fun checkWebSiteChanged(context: Context, siteUrl: String): WebChangeCheckResult =
    withContext(Dispatchers.IO) {
      runCatching {
        val conn =
          (URL(siteUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "HEAD"
            connectTimeout = 5000
            readTimeout = 5000
            instanceFollowRedirects = true
            useCaches = false
            setRequestProperty("Cache-Control", "no-cache")
          }
        try {
          val code = conn.responseCode
          if (code !in 200..399) {
            return@withContext WebChangeCheckResult(hasChanged = false, latestTag = null)
          }
          val etag = conn.getHeaderField("ETag")?.trim().orEmpty()
          val lastModified = conn.getHeaderField("Last-Modified")?.trim().orEmpty()
          val marker =
            listOf(etag, lastModified).filter { it.isNotBlank() }.joinToString("|")
          if (marker.isBlank()) {
            return@withContext WebChangeCheckResult(hasChanged = false, latestTag = null)
          }
          val previous = getStoredWebMarker(context)
          storeWebMarker(context, marker)
          val changed = previous != null && previous != marker
          WebChangeCheckResult(hasChanged = changed, latestTag = marker)
        } finally {
          conn.disconnect()
        }
      }.getOrDefault(WebChangeCheckResult(hasChanged = false, latestTag = null))
    }

  suspend fun checkAppReleaseUpdate(context: Context): AppUpdateResult =
    withContext(Dispatchers.IO) {
      val currentVersion = BuildConfig.VERSION_NAME
      val installedEpochSec = resolveInstalledBuildEpochSeconds(context)
      val responseJson = fetchReleaseJson(GITHUB_RELEASES_API_URL)
        ?: return@withContext AppUpdateResult.PrivateOrUnavailable(
          releasePageUrl = GITHUB_RELEASES_WEB_URL,
          currentVersion = currentVersion,
        )

      evaluateReleaseJson(
        rawJson = responseJson,
        currentCiRunNumber = BuildConfig.CI_RUN_NUMBER,
        installedEpochSeconds = installedEpochSec,
        currentVersionName = currentVersion,
      )
    }

  internal fun evaluateReleaseJson(
    rawJson: String,
    currentCiRunNumber: Int,
    installedEpochSeconds: Long,
    currentVersionName: String,
  ): AppUpdateResult {
    return runCatching {
      val json = JSONObject(rawJson)
      val htmlUrl = json.optString("html_url").ifBlank { GITHUB_RELEASES_WEB_URL }
      val body = json.optString("body")
      val remoteBuildNumber = parseBuildNumberFromNotes(body)

      var apkUrl = htmlUrl
      var remoteUpdatedEpoch = parseIsoUtcSeconds(json.optString("published_at")) ?: 0L
      val assets = json.optJSONArray("assets")
      if (assets != null) {
        for (i in 0 until assets.length()) {
          val asset = assets.optJSONObject(i) ?: continue
          val name = asset.optString("name")
          if (name.endsWith(".apk", ignoreCase = true)) {
            apkUrl = asset.optString("browser_download_url").ifBlank { htmlUrl }
            val assetUpdated = parseIsoUtcSeconds(asset.optString("updated_at"))
            if (assetUpdated != null && assetUpdated > remoteUpdatedEpoch) {
              remoteUpdatedEpoch = assetUpdated
            }
            break
          }
        }
      }

      val isNewerByBuildNumber =
        remoteBuildNumber != null &&
          currentCiRunNumber > 0 &&
          remoteBuildNumber > currentCiRunNumber

      val isNewerByTimestamp =
        (remoteBuildNumber == null || currentCiRunNumber == 0) &&
          remoteUpdatedEpoch > installedEpochSeconds + 120L

      if (isNewerByBuildNumber || isNewerByTimestamp) {
        val versionLabel =
          if (remoteBuildNumber != null) "v1.0.$remoteBuildNumber" else "Nouvelle build"
        AppUpdateResult.Available(
          versionLabel = versionLabel,
          downloadUrl = apkUrl,
          releasePageUrl = htmlUrl,
        )
      } else {
        AppUpdateResult.UpToDate(currentVersion = currentVersionName)
      }
    }.getOrDefault(
      AppUpdateResult.PrivateOrUnavailable(
        releasePageUrl = GITHUB_RELEASES_WEB_URL,
        currentVersion = currentVersionName,
      )
    )
  }

  internal fun parseBuildNumberFromNotes(body: String): Int? {
    val match = Regex("""\[build:(\d+)]""").find(body) ?: return null
    return match.groupValues[1].toIntOrNull()
  }

  internal fun parseIsoUtcSeconds(iso: String): Long? {
    if (iso.isBlank()) return null
    return runCatching {
      val sdf =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
          timeZone = TimeZone.getTimeZone("UTC")
        }
      sdf.parse(iso.trim())?.time?.div(1000L)
    }.getOrNull()
  }

  private fun resolveInstalledBuildEpochSeconds(context: Context): Long {
    if (BuildConfig.BUILD_EPOCH_SECONDS > 0L) {
      return BuildConfig.BUILD_EPOCH_SECONDS
    }
    return runCatching {
      val info = context.packageManager.getPackageInfo(context.packageName, 0)
      info.lastUpdateTime / 1000L
    }.getOrDefault(0L)
  }

  private fun fetchReleaseJson(apiUrl: String): String? {
    return runCatching {
      val conn =
        (URL(apiUrl).openConnection() as HttpURLConnection).apply {
          requestMethod = "GET"
          connectTimeout = 6000
          readTimeout = 6000
          useCaches = false
          setRequestProperty("Cache-Control", "no-cache")
          setRequestProperty("Accept", "application/vnd.github+json")
          setRequestProperty("User-Agent", "OMISSI-Android")
        }
      try {
        if (conn.responseCode != HttpURLConnection.HTTP_OK) return@runCatching null
        conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
      } finally {
        conn.disconnect()
      }
    }.getOrNull()
  }
}
