package com.nestfinder.voice.actions

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Lists launchable apps (visible via the <queries> LAUNCHER declaration) and builds their launch intents. */
class InstalledApps(private val context: Context) {

    suspend fun list(): List<InstalledApp> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .map { InstalledApp(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
            .distinctBy { it.packageName }
    }

    fun launchIntent(app: InstalledApp): Intent? = context.packageManager.getLaunchIntentForPackage(app.packageName)
}
