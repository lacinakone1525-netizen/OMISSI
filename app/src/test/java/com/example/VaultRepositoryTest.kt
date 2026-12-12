package com.example

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.VaultCategory
import com.example.data.VaultRepository
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VaultRepositoryTest {

  @Test
  fun `pin setup and verification works with salted hash`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = VaultRepository(context)
    assertFalse(repo.hasPin())

    repo.setPin("2580")
    assertTrue(repo.hasPin())
    assertTrue(repo.verifyPin("2580"))
    assertFalse(repo.verifyPin("1234"))
  }

  @Test
  fun `import and delete audio file updates storage index`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = VaultRepository(context)
    val tempAudio = File(context.cacheDir, "track_test.mp3").apply {
      writeBytes(ByteArray(2048) { 1 })
    }

    val (items, count) = repo.importUris(listOf(Uri.fromFile(tempAudio)))
    assertEquals(1, count)
    assertEquals(1, items.size)
    assertEquals(VaultCategory.AUDIO, items.first().category)
    assertEquals(2048L, items.first().sizeBytes)
    assertTrue(repo.resolveFile(items.first()).exists())

    val remaining = repo.deleteItem(items.first())
    assertTrue(remaining.isEmpty())
    assertFalse(repo.resolveFile(items.first()).exists())
  }

  @Test
  fun `togglePinnedApp persists pinned package names`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = VaultRepository(context)
    assertTrue(repo.getPinnedAppPackages().isEmpty())

    val afterAdd = repo.togglePinnedApp("com.whatsapp")
    assertTrue("com.whatsapp" in afterAdd)
    assertTrue("com.whatsapp" in repo.getPinnedAppPackages())

    val afterRemove = repo.togglePinnedApp("com.whatsapp")
    assertFalse("com.whatsapp" in afterRemove)
  }

  @Test
  fun `biometric preference defaults enabled and persists updates`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = VaultRepository(context)
    assertTrue(repo.isBiometricEnabled())

    repo.setBiometricEnabled(false)
    assertFalse(repo.isBiometricEnabled())

    repo.setBiometricEnabled(true)
    assertTrue(repo.isBiometricEnabled())
  }

  @Test
  fun `importUrisDetailed sanitizes filenames and reports failure reason on missing file`() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = VaultRepository(context)
    val weirdDoc = File(context.cacheDir, "facture.v1.pdf").apply {
      writeBytes(ByteArray(512) { 7 })
    }
    val okResult = repo.importUrisDetailed(listOf(Uri.fromFile(weirdDoc)))
    assertEquals(1, okResult.importedCount)
    assertEquals(null, okResult.failureReason)
    assertTrue(repo.resolveFile(okResult.items.first()).exists())

    val missingUri = Uri.parse("content://com.example.missing/nope/test.bin")
    val failResult = repo.importUrisDetailed(listOf(missingUri))
    assertEquals(0, failResult.importedCount)
    assertTrue(!failResult.failureReason.isNullOrBlank())
  }
}
