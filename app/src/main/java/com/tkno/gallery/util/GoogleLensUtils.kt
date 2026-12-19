package com.tkno.gallery.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

object GoogleLensUtils {

    /**
     * Launches Google Lens to seamlessly scan, extract, and copy text from any image.
     * Supports 100+ languages including Arabic, English, Persian, Urdu, Chinese, and all scripts
     * with state-of-the-art AI accuracy.
     */
    fun launchLens(context: Context, imageUri: Uri) {
        // 1. Try standalone Google Lens app via ACTION_SEND
        val lensSendIntent = Intent(Intent.ACTION_SEND).apply {
            setPackage("com.google.ar.lens")
            type = "image/*"
            putExtra(Intent.EXTRA_STREAM, imageUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        try {
            context.startActivity(lensSendIntent)
            return
        } catch (_: ActivityNotFoundException) {}

        // 2. Try Google App (which includes Google Lens built-in on almost all Android devices)
        val googleAppIntent = Intent(Intent.ACTION_SEND).apply {
            setPackage("com.google.android.googlequicksearchbox")
            type = "image/*"
            putExtra(Intent.EXTRA_STREAM, imageUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        try {
            context.startActivity(googleAppIntent)
            return
        } catch (_: ActivityNotFoundException) {}

        // 3. Try ACTION_VIEW with Google Lens
        val lensViewIntent = Intent(Intent.ACTION_VIEW).apply {
            setPackage("com.google.ar.lens")
            setDataAndType(imageUri, "image/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        try {
            context.startActivity(lensViewIntent)
            return
        } catch (_: ActivityNotFoundException) {}

        // 4. Try ACTION_VIEW with googlelens:// deep link
        try {
            val deepLinkIntent = Intent(Intent.ACTION_VIEW, Uri.parse("googlelens://v1/style_search?image_uri=$imageUri")).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(deepLinkIntent)
            return
        } catch (_: ActivityNotFoundException) {}

        // 5. Fallback: Prompt user to install Google Lens from Google Play Store
        try {
            val playStoreIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("market://details?id=com.google.ar.lens")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(playStoreIntent)
        } catch (_: Exception) {
            val webPlayStoreIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://play.google.com/store/apps/details?id=com.google.ar.lens")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(webPlayStoreIntent)
        }
    }
}
