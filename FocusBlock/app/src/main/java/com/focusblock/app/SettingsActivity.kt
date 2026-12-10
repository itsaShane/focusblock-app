package com.focusblock.app

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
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
    private lateinit var startTimeButton: Button
    private lateinit var endTimeButton: Button
    private lateinit var daysRow: LinearLayout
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

    private val dayButtons = mutableMapOf<Int, ToggleButton>()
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
        startTimeButton = findViewById(R.id.startTimeButton)
        endTimeButton = findViewById(R.id.endTimeButton)
        daysRow = findViewById(R.id.daysRow)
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

        startTimeButton.setOnClickListener { showTimePicker(store.startMinutes) { minutes ->
            store.startMinutes = minutes
            refreshTimes()
            refreshSystemStatus()
        } }
        endTimeButton.setOnClickListener { showTimePicker(store.endMinutes) { minutes ->
            store.endMinutes = minutes
            refreshTimes()
            refreshSystemStatus()
        } }

        buildDayButtons()

        chooseAppsButton.setOnClickListener {
            startActivity(Intent(this, AppPickerActivity::class.java))
        }

        hideSelfSwitch.setOnCheckedChangeListener { _, checked ->
            if (!updatingUi) store.hideSelfFromMenu = checked
        }

        accessibilityButton.setOnClickListener {
            Toast.makeText(this, R.string.accessibility_toast_hint, Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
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
        val locked = store.veryPermanentEnabled
        veryPermanentBanner.visibility = if (locked) View.VISIBLE else View.GONE
        enableSwitch.isEnabled = !locked
        veryPermanentSwitch.isEnabled = !locked
        startTimeButton.isEnabled = !locked
        endTimeButton.isEnabled = !locked
        dayButtons.values.forEach { it.isEnabled = !locked }
        findViewById<Button>(R.id.chooseAppsButton).apply {
            isEnabled = true
            setText(if (locked) R.string.add_apps_to_block else R.string.choose_apps)
        }
        updatingUi = false
        refreshTimes()
        refreshDays()
        refreshBlockedSummary()
        refreshSystemStatus()
    }

    private fun refreshSystemStatus() {
        val baseStatus = when {
            store.veryPermanentEnabled -> getString(R.string.status_active_very_permanent)
            store.isActiveNow() -> getString(R.string.status_active_scheduled, store.endTimeLabel())
            store.enabled -> getString(
                R.string.status_inactive_scheduled,
                store.timeLabel(store.startMinutes),
                store.endTimeLabel()
            )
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

    private fun refreshTimes() {
        startTimeButton.text = store.timeLabel(store.startMinutes)
        endTimeButton.text = store.timeLabel(store.endMinutes)
    }

    private fun buildDayButtons() {
        val density = resources.displayMetrics.density
        val margin = (3 * density).toInt()
        val heightPx = (40 * density).toInt()
        val textColors = ContextCompat.getColorStateList(this, R.color.day_toggle_text)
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
                setOnCheckedChangeListener { _, checked ->
                    if (updatingUi) return@setOnCheckedChangeListener
                    val current = store.days.toMutableSet()
                    if (checked) current.add(day) else current.remove(day)
                    store.days = current
                    refreshSystemStatus()
                }
            }
            dayButtons[day] = button
            daysRow.addView(
                button,
                LinearLayout.LayoutParams(0, heightPx, 1f).apply {
                    marginStart = margin
                    marginEnd = margin
                }
            )
        }
    }

    private fun refreshDays() {
        updatingUi = true
        val selected = store.days
        dayButtons.forEach { (day, button) -> button.isChecked = selected.contains(day) }
        updatingUi = false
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
