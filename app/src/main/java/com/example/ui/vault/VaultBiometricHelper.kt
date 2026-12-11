package com.example.ui.vault

import android.content.Context
import android.content.ContextWrapper
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

private const val ALLOWED_AUTHENTICATORS =
  BiometricManager.Authenticators.BIOMETRIC_STRONG or
    BiometricManager.Authenticators.BIOMETRIC_WEAK

fun canUseBiometricUnlock(context: Context): Boolean {
  return runCatching {
    BiometricManager.from(context).canAuthenticate(ALLOWED_AUTHENTICATORS) ==
      BiometricManager.BIOMETRIC_SUCCESS
  }.getOrDefault(false)
}

tailrec fun Context.findFragmentActivity(): FragmentActivity? =
  when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
  }

fun launchBiometricPrompt(
  activity: FragmentActivity,
  title: String,
  subtitle: String,
  negativeButtonText: String,
  onSuccess: () -> Unit,
  onError: (String) -> Unit,
) {
  val executor = ContextCompat.getMainExecutor(activity)
  val callback =
    object : BiometricPrompt.AuthenticationCallback() {
      override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
        super.onAuthenticationSucceeded(result)
        onSuccess()
      }

      override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
        super.onAuthenticationError(errorCode, errString)
        val ignoredCodes =
          setOf(
            BiometricPrompt.ERROR_CANCELED,
            BiometricPrompt.ERROR_USER_CANCELED,
            BiometricPrompt.ERROR_NEGATIVE_BUTTON,
          )
        if (errorCode !in ignoredCodes && errString.isNotBlank()) {
          onError(errString.toString())
        }
      }
    }

  val promptInfo =
    BiometricPrompt.PromptInfo.Builder()
      .setTitle(title)
      .setSubtitle(subtitle)
      .setNegativeButtonText(negativeButtonText)
      .setAllowedAuthenticators(ALLOWED_AUTHENTICATORS)
      .setConfirmationRequired(false)
      .build()

  runCatching {
    BiometricPrompt(activity, executor, callback).authenticate(promptInfo)
  }.onFailure { err ->
    onError(err.localizedMessage ?: "Biometric unavailable")
  }
}
