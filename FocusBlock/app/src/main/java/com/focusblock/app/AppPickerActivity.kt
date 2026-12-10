package com.focusblock.app

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class AppPickerActivity : AppCompatActivity() {

    private lateinit var store: ScheduleStore
    private val selected = mutableSetOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_app_picker)
        store = ScheduleStore(this)
        selected.addAll(store.blockedPackages)

        val list = findViewById<RecyclerView>(R.id.pickerList)
        val doneButton = findViewById<Button>(R.id.doneButton)

        list.layoutManager = LinearLayoutManager(this)
        Thread {
            val apps = InstalledApps.loadLaunchableApps(this)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                list.adapter = PickerAdapter(apps, selected) { pkg, checked ->
                    if (checked) selected.add(pkg) else selected.remove(pkg)
                }
            }
        }.start()

        doneButton.setOnClickListener {
            store.blockedPackages = selected.toSet()
            finish()
        }
    }

    private class PickerAdapter(
        private val apps: List<AppInfo>,
        private val selected: Set<String>,
        private val onToggle: (String, Boolean) -> Unit
    ) : RecyclerView.Adapter<PickerAdapter.Holder>() {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_picker_app, parent, false)
            return Holder(view)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            holder.bind(apps[position])
        }

        override fun getItemCount(): Int = apps.size

        inner class Holder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val icon: ImageView = itemView.findViewById(R.id.pickerIcon)
            private val label: TextView = itemView.findViewById(R.id.pickerLabel)
            private val check: CheckBox = itemView.findViewById(R.id.pickerCheck)

            fun bind(app: AppInfo) {
                icon.setImageDrawable(app.icon)
                label.text = app.label
                check.isChecked = selected.contains(app.packageName)
                itemView.setOnClickListener {
                    check.isChecked = !check.isChecked
                    onToggle(app.packageName, check.isChecked)
                }
            }
        }
    }
}
