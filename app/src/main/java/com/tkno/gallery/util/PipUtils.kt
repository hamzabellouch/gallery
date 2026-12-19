package com.tkno.gallery.util

import android.app.Activity
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.util.Rational

object PipUtils {
    const val ACTION_PIP_CONTROL = "com.tkno.gallery.ACTION_PIP_CONTROL"
    const val EXTRA_CONTROL_TYPE = "control_type"
    const val CONTROL_TYPE_PLAY_PAUSE = 1

    fun findActivity(context: Context): Activity? {
        var ctx = context
        while (ctx is ContextWrapper) {
            if (ctx is Activity) return ctx
            ctx = ctx.baseContext
        }
        return null
    }

    fun buildPipParams(
        context: Context,
        isPlaying: Boolean,
        videoWidth: Int = 0,
        videoHeight: Int = 0
    ): PictureInPictureParams? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null

        val builder = PictureInPictureParams.Builder()

        // 1. Aspect Ratio Configuration
        if (videoWidth > 0 && videoHeight > 0) {
            val aspectRatio = Rational(videoWidth, videoHeight)
            val floatRatio = aspectRatio.toFloat()
            if (floatRatio in 0.418f..2.39f) {
                builder.setAspectRatio(aspectRatio)
            }
        }

        // 2. Seamless Auto-PiP on swipe to home (Android 12+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(isPlaying)
        }

        // 3. Center Media Play/Pause RemoteAction
        val iconRes = if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        val title = if (isPlaying) "Pause" else "Play"

        val intent = Intent(ACTION_PIP_CONTROL).apply {
            setPackage(context.packageName)
            putExtra(EXTRA_CONTROL_TYPE, CONTROL_TYPE_PLAY_PAUSE)
        }

        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            CONTROL_TYPE_PLAY_PAUSE,
            intent,
            flags
        )

        val action = RemoteAction(
            Icon.createWithResource(context, iconRes),
            title,
            title,
            pendingIntent
        )

        builder.setActions(listOf(action))
        return builder.build()
    }

    fun updatePipParams(
        context: Context,
        isPlaying: Boolean,
        videoWidth: Int = 0,
        videoHeight: Int = 0
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val activity = findActivity(context) ?: return
            try {
                val params = buildPipParams(context, isPlaying, videoWidth, videoHeight)
                if (params != null) {
                    activity.setPictureInPictureParams(params)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun enterPip(
        context: Context,
        isPlaying: Boolean,
        videoWidth: Int = 0,
        videoHeight: Int = 0
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val activity = findActivity(context) ?: return
            try {
                val params = buildPipParams(context, isPlaying, videoWidth, videoHeight)
                if (params != null) {
                    activity.enterPictureInPictureMode(params)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun disableAutoPip(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val activity = findActivity(context) ?: return
            try {
                val params = PictureInPictureParams.Builder()
                    .setAutoEnterEnabled(false)
                    .build()
                activity.setPictureInPictureParams(params)
            } catch (_: Exception) {}
        }
    }
}
