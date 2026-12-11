package com.example

import com.example.data.AppUpdateChecker
import com.example.data.AppUpdateResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppUpdateCheckerTest {

  @Test
  fun `evaluateReleaseJson detects newer CI build number`() {
    val json =
      """
      {
        "html_url": "https://github.com/lacinakone1525-netizen/OMISSI/releases/tag/latest",
        "published_at": "2026-12-11T16:00:00Z",
        "body": "Application Android OMISSI prête à installer. [build:12]",
        "assets": [
          {
            "name": "OMISSI.apk",
            "browser_download_url": "https://github.com/lacinakone1525-netizen/OMISSI/releases/download/latest/OMISSI.apk",
            "updated_at": "2026-12-11T16:05:00Z"
          }
        ]
      }
      """.trimIndent()

    val result =
      AppUpdateChecker.evaluateReleaseJson(
        rawJson = json,
        currentCiRunNumber = 10,
        installedEpochSeconds = 1_796_900_000L,
        currentVersionName = "1.0.10",
      )

    assertTrue(result is AppUpdateResult.Available)
    val available = result as AppUpdateResult.Available
    assertEquals("v1.0.12", available.versionLabel)
    assertTrue(available.downloadUrl.endsWith("OMISSI.apk"))
  }

  @Test
  fun `evaluateReleaseJson reports up to date when build number matches`() {
    val json =
      """
      {
        "html_url": "https://github.com/lacinakone1525-netizen/OMISSI/releases/tag/latest",
        "published_at": "2026-12-11T16:00:00Z",
        "body": "Application Android OMISSI prête à installer. [build:12]",
        "assets": []
      }
      """.trimIndent()

    val result =
      AppUpdateChecker.evaluateReleaseJson(
        rawJson = json,
        currentCiRunNumber = 12,
        installedEpochSeconds = 1_796_900_000L,
        currentVersionName = "1.0.12",
      )

    assertTrue(result is AppUpdateResult.UpToDate)
  }

  @Test
  fun `evaluateReleaseJson handles invalid json safely`() {
    val result =
      AppUpdateChecker.evaluateReleaseJson(
        rawJson = "not-json",
        currentCiRunNumber = 1,
        installedEpochSeconds = 1_796_900_000L,
        currentVersionName = "1.0.1",
      )

    assertTrue(result is AppUpdateResult.PrivateOrUnavailable)
  }
}
