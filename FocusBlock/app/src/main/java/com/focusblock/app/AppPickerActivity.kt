package com.focusblock.app

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppPickerActivity : AppCompatActivity() {

    private lateinit var store: ScheduleStore
    private val selectedTimed = mutableSetOf<String>()
    private val selectedPermanent = mutableSetOf<String>()
    private var lockedPackages: Set<String> = emptySet()
    private var allApps: List<AppInfo> = emptyList()
    private var adapter: PickerAdapter? = null
    private var savePending = false

    private val patternSetupLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (savePending) {
            savePending = false
            if (result.resultCode == RESULT_OK && store.hasPattern) {
                saveAndFinish()
            } else {
                Toast.makeText(
                    this,
                    R.string.pattern_needed_permanent,
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_app_picker)
        store = ScheduleStore(this)
        val initialPermanent = store.permanentlyBlockedPackages
        selectedTimed.addAll(store.blockedPackages - initialPermanent)
        selectedPermanent.addAll(initialPermanent)
        lockedPackages = if (store.veryPermanentEnabled) initialPermanent else emptySet()
        savedInstanceState?.let { state ->
            selectedTimed.clear()
            selectedTimed.addAll(state.getStringArrayList(KEY_TIMED) ?: emptyList())
            selectedPermanent.clear()
            selectedPermanent.addAll(state.getStringArrayList(KEY_PERMANENT) ?: emptyList())
            savePending = state.getBoolean(KEY_SAVE_PENDING, false)
        }

        val root = findViewById<View>(R.id.pickerRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }

        val toolbar = findViewById<MaterialToolbar>(R.id.pickerToolbar)
        toolbar.setNavigationIcon(R.drawable.ic_back)
        toolbar.setNavigationOnClickListener { finish() }
        if (store.veryPermanentEnabled) {
            toolbar.setTitle(R.string.add_apps_to_block)
            findViewById<View>(R.id.pickerPermanentNotice).visibility = View.VISIBLE
        }

        val searchInput = findViewById<EditText>(R.id.pickerSearchInput)
        val list = findViewById<RecyclerView>(R.id.pickerList)
        val doneButton = findViewById<Button>(R.id.doneButton)

        list.layoutManager = LinearLayoutManager(this)
        lifecycleScope.launch {
            val apps = withContext(Dispatchers.IO) {
                InstalledApps.loadLaunchableApps(this@AppPickerActivity)
            }
            if (isFinishing || isDestroyed) return@launch
            allApps = apps
            adapter = PickerAdapter(
                apps,
                selectedTimed,
                selectedPermanent,
                lockedPackages
            ) { showAlwaysNoticeOnce() }
            list.adapter = adapter
            filterList(searchInput.text?.toString().orEmpty())
        }

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                filterList(s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        doneButton.setOnClickListener {
            if (selectedPermanent.isNotEmpty() && !store.hasPattern) {
                savePending = true
                patternSetupLauncher.launch(Intent(this, PatternSetupActivity::class.java))
            } else {
                saveAndFinish()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putStringArrayList(KEY_TIMED, ArrayList(selectedTimed))
        outState.putStringArrayList(KEY_PERMANENT, ArrayList(selectedPermanent))
        outState.putBoolean(KEY_SAVE_PENDING, savePending)
    }

    private fun saveAndFinish() {
        store.setAppLocks(selectedTimed, selectedPermanent)
        finish()
    }

    private fun showAlwaysNoticeOnce() {
        if (store.alwaysModeExplained) return
        store.alwaysModeExplained = true
        AlertDialog.Builder(this)
            .setTitle(R.string.always_notice_title)
            .setMessage(R.string.always_notice_message)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun filterList(rawQuery: String) {
        val q = rawQuery.trim().lowercase()
        val filtered = if (q.isEmpty()) allApps else allApps.filter { it.label.lowercase().contains(q) }
        adapter?.updateApps(filtered)
    }

    private companion object {
        const val KEY_TIMED = "selected_timed"
        const val KEY_PERMANENT = "selected_permanent"
        const val KEY_SAVE_PENDING = "save_pending"
    }

    private class PickerAdapter(
        private var apps: List<AppInfo>,
        private val timed: MutableSet<String>,
        private val permanent: MutableSet<String>,
        private val locked: Set<String>,
        private val onAlwaysSelected: () -> Unit
    ) : RecyclerView.Adapter<PickerAdapter.Holder>() {

        fun updateApps(newApps: List<AppInfo>) {
            apps = newApps
            notifyDataSetChanged()
        }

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
            private val timedCheck: CheckBox = itemView.findViewById(R.id.pickerTimedCheck)
            private val permCheck: CheckBox = itemView.findViewById(R.id.pickerPermCheck)

            fun bind(app: AppInfo) {
                val pkg = app.packageName
                val isLocked = locked.contains(pkg)
                icon.setImageDrawable(app.icon)
                label.text = app.label

                timedCheck.setOnCheckedChangeListener(null)
                permCheck.setOnCheckedChangeListener(null)
                timedCheck.isChecked = timed.contains(pkg)
                permCheck.isChecked = isLocked || permanent.contains(pkg)
                timedCheck.isEnabled = !isLocked
                permCheck.isEnabled = !isLocked
                itemView.alpha = if (isLocked) 0.65f else 1.0f

                timedCheck.setOnCheckedChangeListener { _, checked ->
                    if (checked) {
                        timed.add(pkg)
                        permanent.remove(pkg)
                        permCheck.isChecked = false
                    } else {
                        timed.remove(pkg)
                    }
                }

                permCheck.setOnCheckedChangeListener { _, checked ->
                    if (checked) {
                        permanent.add(pkg)
                        timed.remove(pkg)
                        timedCheck.isChecked = false
                        onAlwaysSelected()
                    } else {
                        permanent.remove(pkg)
                    }
                }

                itemView.setOnClickListener {
                    if (isLocked) {
                        Toast.makeText(
                            itemView.context,
                            R.string.very_permanent_app_locked,
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        timedCheck.isChecked = !timedCheck.isChecked
                    }
                }
            }
        }
    }
}
