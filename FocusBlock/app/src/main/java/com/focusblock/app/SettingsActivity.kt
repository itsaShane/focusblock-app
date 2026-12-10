package com.focusblock.app

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.widget.ToggleButton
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
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import java.util.UUID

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

    private val dayLabels = mapOf(
        1 to R.string.day_mon,
        2 to R.string.day_tue,
        3 to R.string.day_wed,
        4 to R.string.day_thu,
        5 to R.string.day_fri,
        6 to R.string.day_sat,
        7 to R.string.day_sun
    )
    private val dayNames = mapOf(
        1 to R.string.day_name_mon,
        2 to R.string.day_name_tue,
        3 to R.string.day_name_wed,
        4 to R.string.day_name_thu,
        5 to R.string.day_name_fri,
        6 to R.string.day_name_sat,
        7 to R.string.day_name_sun
    )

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
            Toast.makeText(this, R.string.accessibility_toast_hint, Toast.LENGTH_LONG).show()
            SetupHelper.showAccessibilityDisclosure(this) {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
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
        accessibilityStatusText.setText(
            if (hasAccessibility) R.string.accessibility_status_active
            else R.string.accessibility_status_inactive
        )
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

    private fun windowSummary(w: BlockWindow): String {
        val days = if (w.days.size == 7) {
            getString(R.string.every_day)
        } else {
            w.days.sorted().joinToString("") { getString(dayLabels.getValue(it)) }
        }
        return "${store.timeLabel(w.startMinutes)}–${store.timeLabel(w.endMinutes)}  $days"
    }

    private fun deleteWindow(w: BlockWindow) {
        store.windows = store.windows.filter { it.id != w.id }
        refreshWindows()
        refreshSystemStatus()
    }

    private fun showWindowEditor(existing: BlockWindow?) {
        var start = existing?.startMinutes ?: 22 * 60
        var end = existing?.endMinutes ?: 7 * 60
        val selectedDays = (existing?.days ?: setOf(1, 2, 3, 4, 5, 6, 7)).toMutableSet()

        val density = resources.displayMetrics.density
        val pad = (20 * density).toInt()
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, (pad / 2).toInt())
        }

        val timesRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val startBtn = Button(this).apply { text = store.timeLabel(start) }
        val dash = TextView(this).apply {
            text = " – "
            textSize = 15f
            setPadding((8 * density).toInt(), 0, (8 * density).toInt(), 0)
        }
        val endBtn = Button(this).apply { text = store.timeLabel(end) }
        startBtn.setOnClickListener {
            showTimePicker(start) { picked ->
                start = picked
                startBtn.text = store.timeLabel(picked)
            }
        }
        endBtn.setOnClickListener {
            showTimePicker(end) { picked ->
                end = picked
                endBtn.text = store.timeLabel(picked)
            }
        }
        timesRow.addView(startBtn)
        timesRow.addView(dash)
        timesRow.addView(endBtn)
        layout.addView(timesRow)

        val daysLabel = TextView(this).apply {
            setText(R.string.days_label)
            textSize = 14f
            setPadding(0, (16 * density).toInt(), 0, (8 * density).toInt())
        }
        layout.addView(daysLabel)

        val daysRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val textColors = ContextCompat.getColorStateList(this, R.color.day_toggle_text)
        val margin = (3 * density).toInt()
        val heightPx = (40 * density).toInt()
        dayLabels.forEach { (day, labelRes) ->
            val button = ToggleButton(this).apply {
                textOn = getString(labelRes)
                textOff = getString(labelRes)
                text = getString(labelRes)
                contentDescription = getString(dayNames.getValue(day))
                background = ContextCompat.getDrawable(this@SettingsActivity, R.drawable.bg_day_toggle)
                setTextColor(textColors)
                textSize = 13f
                isAllCaps = false
                minWidth = 0
                minimumWidth = 0
                minHeight = 0
                minimumHeight = 0
                setPadding(0, 0, 0, 0)
                isChecked = selectedDays.contains(day)
                setOnCheckedChangeListener { _, checked ->
                    if (checked) selectedDays.add(day) else selectedDays.remove(day)
                }
            }
            daysRow.addView(
                button,
                LinearLayout.LayoutParams(0, heightPx, 1f).apply {
                    marginStart = margin
                    marginEnd = margin
                }
            )
        }
        layout.addView(daysRow)

        AlertDialog.Builder(this)
            .setTitle(if (existing == null) R.string.add_window else R.string.edit_window_title)
            .setView(layout)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                if (selectedDays.isEmpty()) {
                    Toast.makeText(this, R.string.pick_a_day, Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val updated = if (existing == null) {
                    store.windows + BlockWindow(
                        id = UUID.randomUUID().toString(),
                        days = selectedDays.toSet(),
                        startMinutes = start,
                        endMinutes = end
                    )
                } else {
                    store.windows.map {
                        if (it.id == existing.id) {
                            it.copy(days = selectedDays.toSet(), startMinutes = start, endMinutes = end)
                        } else {
                            it
                        }
                    }
                }
                store.windows = updated
                refreshWindows()
                refreshSystemStatus()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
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

    private fun showTimePicker(currentMinutes: Int, onPicked: (Int) -> Unit) {
        val picker = MaterialTimePicker.Builder()
            .setTimeFormat(TimeFormat.CLOCK_24H)
            .setHour(currentMinutes / 60)
            .setMinute(currentMinutes % 60)
            .setTitleText(R.string.block_times)
            .build()
        picker.addOnPositiveButtonClickListener {
            onPicked(picker.hour * 60 + picker.minute)
        }
        picker.show(supportFragmentManager, "time_picker")
    }

    private companion object {
        const val ACTION_NONE = 0
        const val ACTION_VERY_PERMANENT = 2
    }
}
