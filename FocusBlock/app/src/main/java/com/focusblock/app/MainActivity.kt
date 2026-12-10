package com.focusblock.app

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

class MainActivity : AppCompatActivity() {

    private lateinit var store: ScheduleStore
    private lateinit var adapter: AppAdapter
    private var allApps: List<AppInfo> = emptyList()
    private var query: String = ""
    private var pendingApp: AppInfo? = null

    private val unlockLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            pendingApp?.let {
                store.allowTemporarily(it.packageName)
                launch(it)
            }
            pendingApp = null
        }
    }

    private val settingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        store = ScheduleStore(this)
        savedInstanceState?.getString(KEY_PENDING_APP)?.let { pkg ->
            pendingApp = AppInfo(pkg, pkg, packageManager.defaultActivityIcon)
        }

        val searchInput = findViewById<EditText>(R.id.searchInput)
        val settingsButton = findViewById<Button>(R.id.settingsButton)
        val grid = findViewById<RecyclerView>(R.id.appsGrid)

        adapter = AppAdapter { app -> onAppClicked(app) }
        grid.layoutManager = GridLayoutManager(this, 4)
        grid.adapter = adapter

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                query = s?.toString()?.lowercase().orEmpty()
                applyFilter()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        settingsButton.setOnClickListener {
            if (store.veryPermanentEnabled) {
                Toast.makeText(this, R.string.very_permanent_locked, Toast.LENGTH_LONG).show()
            } else if (store.permanentEnabled && store.hasPattern) {
                settingsLauncher.launch(Intent(this, UnlockActivity::class.java))
            } else {
                startActivity(Intent(this, SettingsActivity::class.java))
            }
        }
    }

    override fun onResume() {
        super.onResume()
        loadAppsAsync()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingApp?.let { outState.putString(KEY_PENDING_APP, it.packageName) }
    }

    private fun loadAppsAsync() {
        val includeSelf = !store.hideSelfFromMenu
        Thread {
            val apps = InstalledApps.loadLaunchableApps(this, includeSelf = includeSelf)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                allApps = apps
                if (::adapter.isInitialized) applyFilter()
            }
        }.start()
    }

    private fun applyFilter() {
        val blockingActive = store.isBlockingActiveNow()
        val visible = allApps.filter { app ->
            val hidden = blockingActive && store.isBlocked(app.packageName)
            val matches = query.isEmpty() || app.label.lowercase().contains(query)
            !hidden && matches
        }
        adapter.submitList(visible)
    }

    private fun onAppClicked(app: AppInfo) {
        if (store.isBlockingActiveNow() && store.isBlocked(app.packageName)) {
            if (store.veryPermanentEnabled) {
                Toast.makeText(this, R.string.very_permanent_locked, Toast.LENGTH_LONG).show()
            } else if (store.permanentEnabled && store.hasPattern) {
                pendingApp = app
                unlockLauncher.launch(Intent(this, UnlockActivity::class.java))
            } else {
                Toast.makeText(this, getString(R.string.blocked_now_toast, app.label), Toast.LENGTH_SHORT).show()
            }
            return
        }
        launch(app)
    }

    private companion object {
        const val KEY_PENDING_APP = "pending_app"
    }

    private fun launch(app: AppInfo) {
        val intent = InstalledApps.launchIntent(packageManager, app.packageName)
        if (intent != null) {
            startActivity(intent)
        } else {
            Toast.makeText(this, app.label, Toast.LENGTH_SHORT).show()
        }
    }
}
