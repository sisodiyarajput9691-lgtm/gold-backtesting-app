package com.example.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.util.Log

/**
 * Receives Android PackageInstaller session commit callbacks for in-place APK upgrades.
 * Never claims silent installation — STATUS_PENDING_USER_ACTION launches the official Android
 * confirmation sheet so the user explicitly approves the upgrade.
 */
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val systemMessage = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        val manager = UpdateManager.getInstance(context.applicationContext)

        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirmIntent != null) {
                    manager.onInstallPendingUserApproval()
                    try {
                        confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(confirmIntent)
                    } catch (e: Exception) {
                        Log.e("UpdateInstallReceiver", "Failed to launch installer prompt", e)
                        manager.onInstallFailed(
                            "Could not open Android's installer screen. Please tap Install Update again.",
                            isSignatureMismatch = false,
                        )
                    }
                } else {
                    manager.onInstallFailed(
                        "Android installer confirmation intent was missing. Tap Install Update to retry.",
                        isSignatureMismatch = false,
                    )
                }
            }

            PackageInstaller.STATUS_SUCCESS -> {
                manager.onInstallSucceeded()
            }

            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                manager.onInstallCancelled()
            }

            PackageInstaller.STATUS_FAILURE_CONFLICT -> {
                manager.onInstallFailed(
                    "Android rejected the upgrade because the APK signing certificate conflicts with the installed app. Do NOT uninstall GOLD EDGE — your existing trades, screenshots, and settings are safe.",
                    isSignatureMismatch = true,
                )
            }

            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> {
                manager.onInstallFailed(
                    "This update APK is incompatible with your device or installed version. Your existing app and data are untouched.",
                    isSignatureMismatch = false,
                )
            }

            PackageInstaller.STATUS_FAILURE_INVALID -> {
                manager.onInstallFailed(
                    "Android reported the downloaded APK package as invalid or corrupted. Tap Retry Download to fetch a fresh copy.",
                    isSignatureMismatch = false,
                )
            }

            PackageInstaller.STATUS_FAILURE_STORAGE -> {
                manager.onInstallFailed(
                    "Not enough storage space to install this update. Free some space and tap Install Update again — your data is safe.",
                    isSignatureMismatch = false,
                )
            }

            PackageInstaller.STATUS_FAILURE_BLOCKED -> {
                manager.onInstallFailed(
                    "Installation was blocked by Android security settings or Play Protect. Your existing app remains intact.",
                    isSignatureMismatch = false,
                )
            }

            else -> {
                val detail = systemMessage?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
                manager.onInstallFailed(
                    "Installation could not complete$detail. Your existing app, trades, and settings are safe.",
                    isSignatureMismatch = false,
                )
            }
        }
    }
}
