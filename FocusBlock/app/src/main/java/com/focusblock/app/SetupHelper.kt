package com.focusblock.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

object SetupHelper {

    fun isDefaultHome(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java)
            if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_HOME)) {
                return roleManager.isRoleHeld(RoleManager.ROLE_HOME)
            }
        }
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val info = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        return info?.activityInfo?.packageName == context.packageName
    }

    fun defaultHomeIntent(context: Context): Intent {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(RoleManager::class.java)
            if (roleManager != null &&
                roleManager.isRoleAvailable(RoleManager.ROLE_HOME) &&
                !roleManager.isRoleHeld(RoleManager.ROLE_HOME)
            ) {
                return roleManager.createRequestRoleIntent(RoleManager.ROLE_HOME)
            }
        }
        return Intent(Settings.ACTION_HOME_SETTINGS)
    }

    /** Other installed home apps (potential "normal launcher" choices). */
    fun otherHomeHolders(context: Context): List<String> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return context.packageManager.queryIntentActivities(intent, 0)
            .mapNotNull { it.activityInfo?.packageName }
            .filter { it != context.packageName }
            .distinct()
    }

    /** Package currently holding the system Home role, if resolvable. */
    fun currentDefaultHomePackage(context: Context): String? {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val info = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        val pkg = info?.activityInfo?.packageName
        // With no default home set, resolveActivity returns the system chooser.
        return if (pkg == null || pkg == "android") null else pkg
    }

    /**
     * Best guess for the user's normal launcher: the current default home when
     * it is not FocusBlock, otherwise the only other home app on the device.
     */
    fun suggestedNormalLauncher(context: Context): String? {
        val current = currentDefaultHomePackage(context)
        if (current != null && current != context.packageName) return current
        return otherHomeHolders(context).singleOrNull()
    }

    /**
     * Opens the system page for our accessibility service directly, which on
     * Android 13+ is also where "Allow restricted settings" lives for sideloaded
     * apps. Falls back to the full accessibility list.
     */
    fun accessibilityDetailsIntent(context: Context): Intent {
        val component = ComponentName(context, BlockMonitorService::class.java)
        // ACTION_ACCESSIBILITY_DETAILS_SETTINGS is a hidden @SystemApi constant, so
        // use its stable literal value; EXTRA_COMPONENT_NAME is public. Fall back to
        // the full accessibility list on devices that don't handle the details page.
        val details = Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
            .putExtra(Intent.EXTRA_COMPONENT_NAME, component.flattenToString())
        return if (context.packageManager.resolveActivity(details, 0) != null) {
            details
        } else {
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        }
    }

    fun isAccessibilityServiceEnabled(context: Context): Boolean {        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        val expectedComponent = ComponentName(context, BlockMonitorService::class.java)
        val enabledServices = am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        if (enabledServices != null) {
            val found = enabledServices.any { info ->
                val serviceInfo = info.resolveInfo?.serviceInfo ?: return@any false
                serviceInfo.packageName == expectedComponent.packageName &&
                    serviceInfo.name == expectedComponent.className
            }
            if (found) return true
        }
        val setting = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val flattened = expectedComponent.flattenToString()
        val shortFlattened = expectedComponent.flattenToShortString()
        return setting.split(':').any { entry ->
            entry.equals(flattened, ignoreCase = true) ||
                entry.equals(shortFlattened, ignoreCase = true)
        }
    }

    /**
     * Prominent disclosure shown before sending the user to system accessibility
     * settings, as required for apps that use the Accessibility API.
     */
    fun showAccessibilityDisclosure(activity: AppCompatActivity, onContinue: () -> Unit) {
        AlertDialog.Builder(activity)
            .setTitle(R.string.a11y_disclosure_title)
            .setMessage(R.string.a11y_disclosure_message)
            .setPositiveButton(R.string.a11y_disclosure_continue) { _, _ -> onContinue() }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
