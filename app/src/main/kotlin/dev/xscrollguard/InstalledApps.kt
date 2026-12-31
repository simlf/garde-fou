package dev.xscrollguard

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.telecom.TelecomManager

/** What is installed, as far as the manifest's <queries> lets this app see. */
object InstalledApps {
    /** Apps that open any web link. */
    fun browsers(context: Context): Set<String> {
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        return packagesFor(context, web)
    }

    /** Every app with a launcher icon except this one. */
    fun launchable(context: Context): Set<String> =
        packagesFor(context, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)) - context.packageName

    /**
     * What the social budget can never close: the home screen, Settings, the phone, the system's own
     * windows and this app. Closing one of them could leave the user with no way out.
     */
    fun neverBudgeted(context: Context): Set<String> =
        packagesFor(context, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)) +
            packagesFor(context, Intent(Settings.ACTION_SETTINGS)) +
            listOfNotNull(context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage) +
            "com.android.systemui" + context.packageName

    fun label(context: Context, packageName: String): String {
        val manager = context.packageManager
        return runCatching { manager.getApplicationInfo(packageName, 0).loadLabel(manager).toString() }
            .getOrDefault(packageName)
    }

    private fun packagesFor(context: Context, intent: Intent): Set<String> =
        context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .mapTo(LinkedHashSet()) { it.activityInfo.packageName }
}
