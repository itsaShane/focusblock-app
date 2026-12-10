package com.focusblock.app

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import androidx.appcompat.app.AlertDialog
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ToggleButton
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat

class SettingsActivity : AppCompatActivity() {

    private lateinit var store: ScheduleStore
    private lateinit var enableSwitch: SwitchCompat
    private lateinit var permanentSwitch: SwitchCompat
    private lateinit var veryPermanentSwitch: SwitchCompat
    private lateinit var veryPermanentBanner: TextView
    private lateinit var hideSelfSwitch: SwitchCompat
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
                ACTION_PERMANENT -> store.permanentEnabled = true
                ACTION_VERY_PERMANENT -> confirmVeryPermanent()
            }
        }
        pendingLockAction = ACTION_NONE
        refreshUi()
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
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        store = ScheduleStore(this)

        enableSwitch = findViewById(R.id.enableSwitch)
        permanentSwitch = findViewById(R.id.permanentSwitch)
        veryPermanentSwitch = findViewById(R.id.veryPermanentSwitch)
        veryPermanentBanner = findViewById(R.id.veryPermanentBanner)
        hideSelfSwitch = findViewById(R.id.hideSelfSwitch)
        startTimeButton = findViewById(R.id.startTimeButton)
        endTimeButton = findViewById(R.id.endTimeButton)
        daysRow = findViewById(R.id.daysRow)
        blockedAppsSummary = findViewById(R.id.blockedAppsSummary)
        val chooseAppsButton = findViewById<Button>(R.id.chooseAppsButton)
        val accessibilityButton = findViewById<Button>(R.id.accessibilityButton)

        enableSwitch.setOnCheckedChangeListener { _, checked ->
            if (!updatingUi) store.enabled = checked
        }

        permanentSwitch.setOnCheckedChangeListener { _, checked ->
            if (updatingUi || store.veryPermanentEnabled) return@setOnCheckedChangeListener
            if (checked && !store.hasPattern) {
                pendingLockAction = ACTION_PERMANENT
                patternSetupLauncher.launch(Intent(this, PatternSetupActivity::class.java))
            } else {
                store.permanentEnabled = checked
            }
        }

        veryPermanentSwitch.setOnCheckedChangeListener { _, checked ->
            if (updatingUi) return@setOnCheckedChangeListener
            if (store.veryPermanentEnabled) {
                Toast.makeText(this, R.string.very_permanent_locked, Toast.LENGTH_LONG).show()
                refreshUi()
                return@setOnCheckedChangeListener
            }
            if (checked) confirmVeryPermanent() else store.veryPermanentEnabled = false
        }

        startTimeButton.setOnClickListener { showTimePicker(store.startMinutes) { minutes ->
            store.startMinutes = minutes
            refreshTimes()
        } }
        endTimeButton.setOnClickListener { showTimePicker(store.endMinutes) { minutes ->
            store.endMinutes = minutes
            refreshTimes()
        } }

        buildDayButtons()

        chooseAppsButton.setOnClickListener {
            startActivity(Intent(this, AppPickerActivity::class.java))
        }

        hideSelfSwitch.setOnCheckedChangeListener { _, checked ->
            if (!updatingUi) store.hideSelfFromMenu = checked
        }

        accessibilityButton.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
    }

    private fun refreshUi() {
        updatingUi = true
        enableSwitch.isChecked = store.enabled
        permanentSwitch.isChecked = store.permanentEnabled
        veryPermanentSwitch.isChecked = store.veryPermanentEnabled
        hideSelfSwitch.isChecked = store.hideSelfFromMenu
        val locked = store.veryPermanentEnabled
        veryPermanentBanner.visibility = if (locked) android.view.View.VISIBLE else android.view.View.GONE
        enableSwitch.isEnabled = !locked
        permanentSwitch.isEnabled = !locked
        startTimeButton.isEnabled = !locked
        endTimeButton.isEnabled = !locked
        dayButtons.values.forEach { it.isEnabled = !locked }
        findViewById<Button>(R.id.chooseAppsButton).isEnabled = !locked
        updatingUi = false
        refreshTimes()
        refreshDays()
        refreshBlockedSummary()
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
        dayLabels.forEach { (day, labelRes) ->
            val button = ToggleButton(this).apply {
                textOn = getString(labelRes)
                textOff = getString(labelRes)
                text = getString(labelRes)
                contentDescription = getString(dayNames.getValue(day))
                setOnCheckedChangeListener { _, checked ->
                    if (updatingUi) return@setOnCheckedChangeListener
                    val current = store.days.toMutableSet()
                    if (checked) current.add(day) else current.remove(day)
                    store.days = current
                }
            }
            dayButtons[day] = button
            val margin = (4 * resources.displayMetrics.density).toInt()
            daysRow.addView(button, LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            ).apply { marginStart = margin; marginEnd = margin })
        }
    }

    private fun refreshDays() {
        updatingUi = true
        val selected = store.days
        dayButtons.forEach { (day, button) -> button.isChecked = selected.contains(day) }
        updatingUi = false
    }

    private fun refreshBlockedSummary() {
        val packages = store.blockedPackages
        if (packages.isEmpty()) {
            blockedAppsSummary.text = getString(R.string.none_selected)
            return
        }
        val pm = packageManager
        val labels = packages.map { pkg ->
            runCatching {
                pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
            }.getOrDefault(pkg)
        }
        blockedAppsSummary.text = labels.joinToString(", ")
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
        const val ACTION_PERMANENT = 1
        const val ACTION_VERY_PERMANENT = 2
    }
}
