package com.focusblock.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.materialswitch.MaterialSwitch

class SettingsActivity : AppCompatActivity() {

    private lateinit var store: ScheduleStore
    private lateinit var blockingStatusText: TextView
    private lateinit var homeStatusText: TextView
    private lateinit var setHomeButton: Button
    private lateinit var accessibilityStatusText: TextView
    private lateinit var themeToggleGroup: MaterialButtonToggleGroup
    private lateinit var enableSwitch: MaterialSwitch
    private lateinit var veryPermanentSwitch: MaterialSwitch
    private lateinit var veryPermanentBanner: TextView
    private lateinit var hideSelfSwitch: MaterialSwitch
    private lateinit var redirectSwitch: MaterialSwitch
    private lateinit var normalLauncherText: TextView
    private lateinit var changeLauncherButton: Button
    private lateinit var windowsContainer: LinearLayout
    private lateinit var addWindowButton: Button
    private lateinit var blockedAppsSummary: TextView
    private var updatingUi = false
    private var pendingLockAction: Int = ACTION_NONE

    private val patternSetupLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK && store.hasPattern) {
            when (pendingLockAction) {
                ACTION_VERY_PERMANENT -> confirmVeryPermanent()
            }
        }
        pendingLockAction = ACTION_NONE
        refreshUi()
    }

    private val homeRoleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        refreshSystemStatus()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        store = ScheduleStore(this)

        val root = findViewById<View>(R.id.settingsRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }

        val toolbar = findViewById<MaterialToolbar>(R.id.settingsToolbar)
        toolbar.setNavigationIcon(R.drawable.ic_back)
        toolbar.setNavigationOnClickListener { finish() }

        blockingStatusText = findViewById(R.id.blockingStatusText)
        homeStatusText = findViewById(R.id.homeStatusText)
        setHomeButton = findViewById(R.id.setHomeButton)
        accessibilityStatusText = findViewById(R.id.accessibilityStatusText)
        themeToggleGroup = findViewById(R.id.themeToggleGroup)
        enableSwitch = findViewById(R.id.enableSwitch)
        veryPermanentSwitch = findViewById(R.id.veryPermanentSwitch)
        veryPermanentBanner = findViewById(R.id.veryPermanentBanner)
        hideSelfSwitch = findViewById(R.id.hideSelfSwitch)
        redirectSwitch = findViewById(R.id.redirectSwitch)
        normalLauncherText = findViewById(R.id.normalLauncherText)
        changeLauncherButton = findViewById(R.id.changeLauncherButton)
        windowsContainer = findViewById(R.id.windowsContainer)
        addWindowButton = findViewById(R.id.addWindowButton)
        blockedAppsSummary = findViewById(R.id.blockedAppsSummary)
        val chooseAppsButton = findViewById<Button>(R.id.chooseAppsButton)
        val accessibilityButton = findViewById<Button>(R.id.accessibilityButton)

        setHomeButton.setOnClickListener {
            homeRoleLauncher.launch(SetupHelper.defaultHomeIntent(this))
        }

        themeToggleGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (updatingUi || !isChecked) return@addOnButtonCheckedListener
            val mode = when (checkedId) {
                R.id.themeLightButton -> ScheduleStore.THEME_LIGHT
                R.id.themeDarkButton -> ScheduleStore.THEME_DARK
                else -> ScheduleStore.THEME_SYSTEM
            }
            if (store.themeMode != mode) {
                store.themeMode = mode
                store.applyThemeMode()
            }
        }

        enableSwitch.setOnCheckedChangeListener { _, checked ->
            if (!updatingUi) {
                store.enabled = checked
                refreshSystemStatus()
            }
        }

        veryPermanentSwitch.setOnCheckedChangeListener { _, checked ->
            if (updatingUi) return@setOnCheckedChangeListener
            if (store.veryPermanentEnabled) {
                Toast.makeText(this, R.string.very_permanent_locked, Toast.LENGTH_LONG).show()
                refreshUi()
                return@setOnCheckedChangeListener
            }
            if (checked) confirmVeryPermanent() else {
                store.veryPermanentEnabled = false
                refreshSystemStatus()
            }
        }

        addWindowButton.setOnClickListener { showWindowEditor(null) }

        chooseAppsButton.setOnClickListener {
            startActivity(Intent(this, AppPickerActivity::class.java))
        }

        hideSelfSwitch.setOnCheckedChangeListener { _, checked ->
            if (!updatingUi) store.hideSelfFromMenu = checked
        }

        redirectSwitch.setOnCheckedChangeListener { _, checked ->
            if (updatingUi) return@setOnCheckedChangeListener
            store.redirectEnabled = checked
            if (checked && store.normalLauncherPackage == null) {
                showLauncherPicker()
            }
        }

        changeLauncherButton.setOnClickListener { showLauncherPicker() }

        accessibilityButton.setOnClickListener {
            AppLog.d("tap: open accessibility settings")
            Toast.makeText(this, R.string.accessibility_toast_hint, Toast.LENGTH_LONG).show()
            SetupHelper.showAccessibilityDisclosure(this) {
                SetupHelper.openAccessibilitySettings(this)
            }
        }

        findViewById<Button>(R.id.logButton).setOnClickListener { showLogDialog() }
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
    }

    private fun showLogDialog() {
        AppLog.d("view diagnostic log")
        val text = TextView(this).apply {
            setTextIsSelectable(true)
            textSize = 11f
            typeface = android.graphics.Typeface.MONOSPACE
            text = AppLog.readTail()
        }
        val scroll = android.widget.ScrollView(this).apply {
            addView(text)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.diagnostic_log_title)
            .setView(scroll)
            .setPositiveButton(R.string.copy_log) { _, _ ->
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("FocusBlock log", AppLog.readTail()))
                Toast.makeText(this, R.string.log_copied, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun refreshUi() {
        updatingUi = true
        val themeBtnId = when (store.themeMode) {
            ScheduleStore.THEME_LIGHT -> R.id.themeLightButton
            ScheduleStore.THEME_DARK -> R.id.themeDarkButton
            else -> R.id.themeSystemButton
        }
        themeToggleGroup.check(themeBtnId)
        enableSwitch.isChecked = store.enabled
        veryPermanentSwitch.isChecked = store.veryPermanentEnabled
        hideSelfSwitch.isChecked = store.hideSelfFromMenu
        if (store.normalLauncherPackage == null) {
            SetupHelper.suggestedNormalLauncher(this)?.let {
                store.normalLauncherPackage = it
            }
        }
        redirectSwitch.isChecked = store.redirectEnabled
        val isHome = SetupHelper.isDefaultHome(this)
        redirectSwitch.isEnabled = isHome
        changeLauncherButton.isEnabled = isHome
        normalLauncherText.text = store.normalLauncherPackage?.let { pkg ->
            runCatching {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
            }.getOrDefault(pkg)
        } ?: getString(R.string.not_set)
        val locked = store.veryPermanentEnabled
        veryPermanentBanner.visibility = if (locked) View.VISIBLE else View.GONE
        enableSwitch.isEnabled = !locked
        veryPermanentSwitch.isEnabled = !locked
        addWindowButton.isEnabled = !locked
        findViewById<Button>(R.id.chooseAppsButton).apply {
            isEnabled = true
            setText(if (locked) R.string.add_apps_to_block else R.string.choose_apps)
        }
        updatingUi = false
        refreshWindows()
        refreshBlockedSummary()
        refreshSystemStatus()
    }

    private fun refreshSystemStatus() {
        val baseStatus = when {
            store.veryPermanentEnabled -> getString(R.string.status_active_very_permanent)
            store.isActiveNow() -> getString(R.string.status_active_scheduled, store.blockedUntilLabel())
            store.enabled -> {
                val next = store.nextTransitionLabel()
                if (next != null) getString(R.string.status_inactive_next, next)
                else getString(R.string.status_disabled)
            }
            else -> getString(R.string.status_disabled)
        }
        var status = baseStatus
        val permanentCount = store.permanentlyBlockedPackages.size
        if (!store.veryPermanentEnabled && permanentCount > 0) {
            status += if (permanentCount == 1) {
                getString(R.string.status_one_permanent_app_suffix)
            } else {
                getString(R.string.status_permanent_apps_suffix, permanentCount)
            }
        }
        blockingStatusText.text = if (store.blockedPackages.isEmpty()) {
            status + getString(R.string.status_no_apps)
        } else {
            status
        }

        val isHome = SetupHelper.isDefaultHome(this)
        homeStatusText.setText(
            if (isHome) R.string.home_status_active else R.string.home_status_inactive
        )
        homeStatusText.setTextColor(
            ContextCompat.getColor(this, if (isHome) R.color.status_active else R.color.accent)
        )
        setHomeButton.visibility = if (isHome) View.GONE else View.VISIBLE

        val hasAccessibility = SetupHelper.isAccessibilityServiceEnabled(this)
        accessibilityStatusText.text =
            if (hasAccessibility) {
                getString(R.string.accessibility_status_active)
            } else {
                getString(R.string.accessibility_status_inactive) +
                    if (Build.VERSION.SDK_INT >= 33) "\n" + getString(R.string.restricted_settings_hint) else ""
            }
        accessibilityStatusText.setTextColor(
            ContextCompat.getColor(
                this,
                if (hasAccessibility) R.color.status_active else R.color.accent
            )
        )
    }

    private fun confirmVeryPermanent() {
        if (!store.hasPattern) {
            pendingLockAction = ACTION_VERY_PERMANENT
            patternSetupLauncher.launch(Intent(this, PatternSetupActivity::class.java))
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.very_permanent_mode)
            .setMessage(R.string.very_permanent_warning)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                store.veryPermanentEnabled = true
                refreshUi()
            }
            .setNegativeButton(android.R.string.cancel) { _, _ -> refreshUi() }
            .show()
    }

    private fun refreshWindows() {
        windowsContainer.removeAllViews()
        val locked = store.veryPermanentEnabled
        if (store.windows.isEmpty()) {
            val hint = TextView(this).apply {
                setText(R.string.no_windows)
                setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.text_secondary))
                textSize = 13f
            }
            windowsContainer.addView(hint)
        }
        store.windows.forEach { w -> windowsContainer.addView(windowRow(w, locked)) }
    }

    private fun windowRow(w: BlockWindow, locked: Boolean): View {
        val density = resources.displayMetrics.density
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, (8 * density).toInt(), 0, (8 * density).toInt())
        }
        val summary = TextView(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            text = windowSummary(w)
            textSize = 15f
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.text_primary))
        }
        val edit = Button(this).apply {
            text = getString(R.string.edit_window)
            isEnabled = !locked
            setOnClickListener { showWindowEditor(w) }
        }
        val delete = Button(this).apply {
            text = getString(R.string.delete_window)
            isEnabled = !locked
            setOnClickListener { deleteWindow(w) }
        }
        row.addView(summary)
        row.addView(edit)
        row.addView(delete)
        return row
    }

    private fun windowSummary(w: BlockWindow): String = WindowEditor.summary(this, store, w)
    private fun deleteWindow(w: BlockWindow) {
        store.windows = store.windows.filter { it.id != w.id }
        refreshWindows()
        refreshSystemStatus()
    }

    private fun showWindowEditor(existing: BlockWindow?) {
        WindowEditor.show(this, store, existing) {
            refreshWindows()
            refreshSystemStatus()
        }
    }
    private fun showLauncherPicker() {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val pkgs = packageManager.queryIntentActivities(intent, 0)
            .mapNotNull { it.activityInfo?.packageName }
            .filter { it != packageName }
            .distinct()
        if (pkgs.isEmpty()) {
            Toast.makeText(this, R.string.no_other_launchers, Toast.LENGTH_SHORT).show()
            return
        }
        val labels = pkgs.map { pkg ->
            runCatching {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
            }.getOrDefault(pkg)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.normal_launcher_label)
            .setItems(labels.toTypedArray()) { _, which ->
                store.normalLauncherPackage = pkgs[which]
                refreshUi()
            }
            .show()
    }

    private fun refreshBlockedSummary() {
        val pm = packageManager
        fun label(pkg: String): String = runCatching {
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg)

        val timedLabels = (store.blockedPackages - store.permanentlyBlockedPackages)
            .map { label(it) }
        val permanentLabels = store.permanentlyBlockedPackages.map { label(it) }

        blockedAppsSummary.text = buildString {
            if (timedLabels.isEmpty() && permanentLabels.isEmpty()) {
                append(getString(R.string.none_selected))
                return@buildString
            }
            if (timedLabels.isNotEmpty()) {
                append(getString(R.string.blocked_summary_timed, timedLabels.joinToString(", ")))
            }
            if (permanentLabels.isNotEmpty()) {
                if (timedLabels.isNotEmpty()) append("\n")
                append(getString(R.string.blocked_summary_always, permanentLabels.joinToString(", ")))
            }
        }
    }

    private companion object {
        const val ACTION_NONE = 0
        const val ACTION_VERY_PERMANENT = 2
    }
}
