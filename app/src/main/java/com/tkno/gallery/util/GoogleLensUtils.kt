package com.tkno.gallery.util

import android.app.Activity
import android.content.ClipData
import android.content.ContentResolver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

object GoogleLensUtils {

    private fun Context.isActivityContext(): Boolean {
        var ctx: Context = this
        while (ctx is ContextWrapper) {
            if (ctx is Activity) return true
            ctx = ctx.baseContext
        }
        return false
    }

    private fun resolveShareableUri(context: Context, imageUri: Uri): Uri {
        if (imageUri.scheme == ContentResolver.SCHEME_FILE) {
            val path = imageUri.path
            if (!path.isNullOrBlank()) {
                return runCatching {
                    FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.provider",
                        File(path)
                    )
                }.getOrDefault(imageUri)
            }
        }
        return imageUri
    }

    private fun Intent.applyLaunchFlags(isActivity: Boolean) {
        if (!isActivity) {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /**
     * Launches Google Lens to seamlessly scan, extract, and copy text from any image.
     * Supports 100+ languages including Arabic, English, Persian, Urdu, Chinese, and all scripts
     * with state-of-the-art AI accuracy.
     */
    fun launchLens(context: Context, imageUri: Uri, mimeType: String? = null) {
        val safeUri = resolveShareableUri(context, imageUri)
        val effectiveMime = mimeType
            ?.takeIf { it.startsWith("image/", ignoreCase = true) && it != "image/*" }
            ?: "image/*"
        val isActivity = context.isActivityContext()
        val uriClipData = ClipData.newRawUri("", safeUri)

        // 1. Try standalone Google Lens app via ACTION_SEND
        val lensSendIntent = Intent(Intent.ACTION_SEND).apply {
            setPackage("com.google.ar.lens")
            type = effectiveMime
            putExtra(Intent.EXTRA_STREAM, safeUri)
            clipData = uriClipData
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            applyLaunchFlags(isActivity)
        }

        try {
            context.startActivity(lensSendIntent)
            return
        } catch (_: Exception) {}

        // 2. Try Google App (which includes Google Lens built-in on almost all Android devices)
        val googleAppIntent = Intent(Intent.ACTION_SEND).apply {
            setPackage("com.google.android.googlequicksearchbox")
            type = effectiveMime
            putExtra(Intent.EXTRA_STREAM, safeUri)
            clipData = uriClipData
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            applyLaunchFlags(isActivity)
        }

        try {
            context.startActivity(googleAppIntent)
            return
        } catch (_: Exception) {}

        // 3. Try ACTION_VIEW with Google Lens
        val lensViewIntent = Intent(Intent.ACTION_VIEW).apply {
            setPackage("com.google.ar.lens")
            setDataAndType(safeUri, effectiveMime)
            clipData = uriClipData
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            applyLaunchFlags(isActivity)
        }

        try {
            context.startActivity(lensViewIntent)
            return
        } catch (_: Exception) {}

        // 4. Try ACTION_VIEW with properly encoded googlelens:// deep link
        try {
            val encodedUri = Uri.encode(safeUri.toString())
            val deepLinkIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("googlelens://v1/style_search?image_uri=$encodedUri")
            ).apply {
                clipData = uriClipData
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                applyLaunchFlags(isActivity)
            }
            context.startActivity(deepLinkIntent)
            return
        } catch (_: Exception) {}

        // 5. Fallback: Prompt user to install Google Lens from Google Play Store
        try {
            val playStoreIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("market://details?id=com.google.ar.lens")
            ).apply {
                applyLaunchFlags(isActivity)
            }
            context.startActivity(playStoreIntent)
        } catch (_: Exception) {
            try {
                val webPlayStoreIntent = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://play.google.com/store/apps/details?id=com.google.ar.lens")
                ).apply {
                    applyLaunchFlags(isActivity)
                }
                context.startActivity(webPlayStoreIntent)
            } catch (_: Exception) {}
        }
    }
}
