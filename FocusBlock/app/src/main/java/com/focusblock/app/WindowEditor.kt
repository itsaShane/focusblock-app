package com.focusblock.app

import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.widget.ToggleButton
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import java.util.UUID

/** Shared time-window editor dialog and summary formatting. */
object WindowEditor {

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

    fun summary(activity: AppCompatActivity, store: ScheduleStore, w: BlockWindow): String {
        val days = if (w.days.size == 7) {
            activity.getString(R.string.every_day)
        } else {
            w.days.sorted().joinToString("") { activity.getString(dayLabels.getValue(it)) }
        }
        return "${store.timeLabel(w.startMinutes)}–${store.timeLabel(w.endMinutes)}  $days"
    }

    fun show(
        activity: AppCompatActivity,
        store: ScheduleStore,
        existing: BlockWindow?,
        onSaved: () -> Unit
    ) {
        var start = existing?.startMinutes ?: 22 * 60
        var end = existing?.endMinutes ?: 7 * 60
        val selectedDays = (existing?.days ?: setOf(1, 2, 3, 4, 5, 6, 7)).toMutableSet()

        val density = activity.resources.displayMetrics.density
        val pad = (20 * density).toInt()
        val layout = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, (pad / 2).toInt())
        }

        val timesRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        val startBtn = Button(activity).apply { text = store.timeLabel(start) }
        val dash = TextView(activity).apply {
            text = " – "
            textSize = 15f
            setPadding((8 * density).toInt(), 0, (8 * density).toInt(), 0)
        }
        val endBtn = Button(activity).apply { text = store.timeLabel(end) }
        startBtn.setOnClickListener {
            showTimePicker(activity, start) { picked ->
                start = picked
                startBtn.text = store.timeLabel(picked)
            }
        }
        endBtn.setOnClickListener {
            showTimePicker(activity, end) { picked ->
                end = picked
                endBtn.text = store.timeLabel(picked)
            }
        }
        timesRow.addView(startBtn)
        timesRow.addView(dash)
        timesRow.addView(endBtn)
        layout.addView(timesRow)

        val daysLabel = TextView(activity).apply {
            setText(R.string.days_label)
            textSize = 14f
            setPadding(0, (16 * density).toInt(), 0, (8 * density).toInt())
        }
        layout.addView(daysLabel)

        val daysRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        val textColors = ContextCompat.getColorStateList(activity, R.color.day_toggle_text)
        val margin = (3 * density).toInt()
        val heightPx = (40 * density).toInt()
        dayLabels.forEach { (day, labelRes) ->
            val button = ToggleButton(activity).apply {
                textOn = activity.getString(labelRes)
                textOff = activity.getString(labelRes)
                text = activity.getString(labelRes)
                contentDescription = activity.getString(dayNames.getValue(day))
                background = ContextCompat.getDrawable(activity, R.drawable.bg_day_toggle)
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

        AlertDialog.Builder(activity)
            .setTitle(if (existing == null) R.string.add_window else R.string.edit_window_title)
            .setView(layout)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                if (selectedDays.isEmpty()) {
                    Toast.makeText(activity, R.string.pick_a_day, Toast.LENGTH_SHORT).show()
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
                onSaved()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showTimePicker(activity: AppCompatActivity, currentMinutes: Int, onPicked: (Int) -> Unit) {
        val picker = MaterialTimePicker.Builder()
            .setTimeFormat(TimeFormat.CLOCK_24H)
            .setHour(currentMinutes / 60)
            .setMinute(currentMinutes % 60)
            .setTitleText(R.string.block_times)
            .build()
        picker.addOnPositiveButtonClickListener {
            onPicked(picker.hour * 60 + picker.minute)
        }
        picker.show(activity.supportFragmentManager, "time_picker")
    }
}
