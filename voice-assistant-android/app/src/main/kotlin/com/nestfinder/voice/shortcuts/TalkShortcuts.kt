package com.nestfinder.voice.shortcuts

import android.annotation.SuppressLint
import android.app.Activity
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.quicksettings.TileService
import android.widget.RemoteViews
import com.nestfinder.voice.MainActivity
import com.nestfinder.voice.R
import com.nestfinder.voice.VoiceApp

private fun talkIntent(context: Context) = Intent(context, TalkActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

private fun talkPendingIntent(context: Context) =
    PendingIntent.getActivity(context, 10, talkIntent(context), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

/**
 * Invisible hop from the widget/tile to the main screen. Not exported, so other apps can't use it to
 * switch the microphone on.
 */
class TalkActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        (application as VoiceApp).talkRequested = true
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}

/** Home-screen "tap to talk" widget. */
class TalkWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val views = RemoteViews(context.packageName, R.layout.widget_talk)
        views.setOnClickPendingIntent(R.id.widget_root, talkPendingIntent(context))
        manager.updateAppWidget(ids, views)
    }
}

/** Quick-settings "tap to talk" tile. */
class TalkTileService : TileService() {
    override fun onClick() {
        if (isLocked) unlockAndRun(::open) else open()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    private fun open() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) startActivityAndCollapse(talkPendingIntent(this))
        else startActivityAndCollapse(talkIntent(this))
    }
}
