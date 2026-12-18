package local.photoframe.kiosk

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import local.photoframe.core.log.LogEvents
import local.photoframe.core.log.LogField
import local.photoframe.core.log.Logger

/** The device-admin receiver; `dpm set-device-owner` names it (design D7). */
class FrameAdmin : DeviceAdminReceiver()

/**
 * Kiosk mode through device owner (kiosk spec, design D7), as proven by the
 * spike in task 2.3. Every call does nothing when the app isn't device owner,
 * so an unprovisioned install is an ordinary app.
 */
object Kiosk {
    /** The manifest's disabled HOME alias; enabled only while provisioned. */
    private const val HOME_ALIAS = "local.photoframe.HomeAlias"

    fun isOwner(context: Context): Boolean = dpm(context).isDeviceOwnerApp(context.packageName)

    /**
     * Applies D7 at every start: storage permission, lock task allowed, status
     * bar and keyguard off, the HOME alias enabled and preferred. Each call is
     * idempotent.
     */
    fun provision(
        context: Context,
        logger: Logger,
    ) {
        if (!isOwner(context)) return
        val dpm = dpm(context)
        val admin = admin(context)
        val granted =
            dpm.setPermissionGrantState(
                admin,
                context.packageName,
                Manifest.permission.READ_EXTERNAL_STORAGE,
                DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED,
            )
        dpm.setLockTaskPackages(admin, arrayOf(context.packageName))
        val keyguardOff = dpm.setKeyguardDisabled(admin, true)
        val statusBarOff = dpm.setStatusBarDisabled(admin, true)
        val alias = ComponentName(context.packageName, HOME_ALIAS)
        context.packageManager.setComponentEnabledSetting(
            alias,
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )
        val home =
            IntentFilter(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addCategory(Intent.CATEGORY_DEFAULT)
            }
        dpm.addPersistentPreferredActivity(admin, home, alias)
        logger.info(
            LogEvents.KIOSK_STATE,
            LogField.string("state", "provisioned"),
            LogField.bool("storageGranted", granted),
            LogField.bool("keyguardDisabled", keyguardOff),
            LogField.bool("statusBarDisabled", statusBarOff),
        )
    }

    /** Pins [activity] with lock task when device owner. */
    fun lock(activity: Activity) {
        if (!isOwner(activity)) return
        val dpm = dpm(activity)
        val admin = admin(activity)
        if (dpm.getLockTaskPackages(admin).toList() != listOf(activity.packageName)) {
            // Back from "Open Android settings" (D-023): only the frame stays allowed in lock task.
            dpm.setLockTaskPackages(admin, arrayOf(activity.packageName))
        }
        if (!isLocked(activity)) activity.startLockTask()
    }

    fun isLocked(context: Context): Boolean =
        context.getSystemService(ActivityManager::class.java).lockTaskModeState != ActivityManager.LOCK_TASK_MODE_NONE

    /**
     * Opens Android's Settings inside lock task (decision D-023): Settings is
     * an allowed lock task package while it is open, so the tablet stays
     * pinned. Back out of Settings ends its task and shows the frame, whose
     * [lock] takes Settings off the list again. Home also shows the frame, but
     * leaves the Settings task behind (D-023), so the button says Back.
     */
    fun openSettings(
        activity: Activity,
        logger: Logger,
    ) {
        val settings = settingsPackage(activity) ?: return
        // Settings always starts its own task; it may do so in lock task only while it is
        // open: lock() takes it off the list again when the frame is back.
        dpm(activity).setLockTaskPackages(admin(activity), arrayOf(activity.packageName, settings))
        logger.info(
            LogEvents.KIOSK_STATE,
            LogField.string("state", "settings"),
            LogField.bool("locked", isLocked(activity)),
        )
        activity.startActivity(
            Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    /** The package of Android's Settings app on this device, or null if there is none. */
    private fun settingsPackage(context: Context): String? =
        context.packageManager
            .resolveActivity(Intent(android.provider.Settings.ACTION_SETTINGS), 0)
            ?.activityInfo
            ?.packageName

    /**
     * Gives the tablet back, in the D7 order: preferred HOME cleared, HOME
     * alias disabled, lock task stopped, status bar and keyguard restored,
     * device owner cleared. The app stays installed.
     */
    fun release(
        activity: Activity,
        logger: Logger,
    ) {
        if (!isOwner(activity)) return
        val dpm = dpm(activity)
        val admin = admin(activity)
        dpm.clearPackagePersistentPreferredActivities(admin, activity.packageName)
        activity.packageManager.setComponentEnabledSetting(
            ComponentName(activity.packageName, HOME_ALIAS),
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
        if (isLocked(activity)) activity.stopLockTask()
        dpm.setStatusBarDisabled(admin, false)
        dpm.setKeyguardDisabled(admin, false)
        dpm.clearDeviceOwnerApp(activity.packageName)
        logger.info(
            LogEvents.KIOSK_STATE,
            LogField.string("state", "released"),
            LogField.bool("owner", isOwner(activity)),
        )
    }

    /** Turns the screen off (D8); false when not device owner. */
    fun screenOff(context: Context): Boolean {
        if (!isOwner(context)) return false
        dpm(context).lockNow()
        return true
    }

    private fun admin(context: Context) = ComponentName(context, FrameAdmin::class.java)

    private fun dpm(context: Context) = context.getSystemService(DevicePolicyManager::class.java)
}
