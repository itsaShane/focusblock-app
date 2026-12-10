package com.focusblock.app

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

class MainActivity : AppCompatActivity() {

    private lateinit var store: ScheduleStore
    private lateinit var adapter: AppAdapter
    private lateinit var searchInput: EditText
    private lateinit var focusStatusPill: TextView
    private lateinit var setupBanner: View
    private lateinit var setupBannerMessage: TextView
    private lateinit var setHomeButton: Button
    private lateinit var enableBlockerButton: Button

    private var allApps: List<AppInfo> = emptyList()
    private var query: String = ""
    private var pendingApp: AppInfo? = null
    private var homePromptShown = false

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

    private val homeRoleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        updateSetupBanner()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        store = ScheduleStore(this)
        savedInstanceState?.getString(KEY_PENDING_APP)?.let { pkg ->
            pendingApp = AppInfo(pkg, pkg, packageManager.defaultActivityIcon)
        }

        val root = findViewById<View>(R.id.mainRoot)
        val horizontalPad = root.paddingLeft
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(horizontalPad, bars.top, horizontalPad, bars.bottom)
            insets
        }

        searchInput = findViewById(R.id.searchInput)
        val settingsButton = findViewById<View>(R.id.settingsButton)
        val grid = findViewById<RecyclerView>(R.id.appsGrid)
        focusStatusPill = findViewById(R.id.focusStatusPill)
        setupBanner = findViewById(R.id.setupBanner)
        setupBannerMessage = findViewById(R.id.setupBannerMessage)
        setHomeButton = findViewById(R.id.setHomeButton)
        enableBlockerButton = findViewById(R.id.enableBlockerButton)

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
            if (!store.veryPermanentEnabled &&
                store.permanentlyBlockedPackages.isNotEmpty() &&
                store.hasPattern
            ) {
                settingsLauncher.launch(Intent(this, UnlockActivity::class.java))
            } else {
                startActivity(Intent(this, SettingsActivity::class.java))
            }
        }

        setHomeButton.setOnClickListener {
            requestDefaultHome()
        }

        enableBlockerButton.setOnClickListener {
            Toast.makeText(this, R.string.accessibility_toast_hint, Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (searchInput.text.isNotEmpty()) {
                    searchInput.setText("")
                } else if (!SetupHelper.isDefaultHome(this@MainActivity)) {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    override fun onResume() {
        super.onResume()
        loadAppsAsync()
        updateSetupBanner()
        updateFocusPill()
        if (!homePromptShown && !SetupHelper.isDefaultHome(this)) {
            homePromptShown = true
            AlertDialog.Builder(this)
                .setTitle(R.string.home_prompt_title)
                .setMessage(R.string.home_prompt_message)
                .setPositiveButton(R.string.home_prompt_button) { _, _ ->
                    requestDefaultHome()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }

    private fun requestDefaultHome() {
        homeRoleLauncher.launch(SetupHelper.defaultHomeIntent(this))
    }

    private fun updateFocusPill() {
        val blockedCount = store.blockedPackages.size
        if (!store.isBlockingActiveNow() || blockedCount == 0) {
            focusStatusPill.visibility = View.GONE
            return
        }
        focusStatusPill.visibility = View.VISIBLE
        focusStatusPill.text = when {
            store.veryPermanentEnabled || store.permanentlyBlockedPackages.isNotEmpty() -> {
                if (blockedCount == 1) getString(R.string.focus_pill_single_permanent)
                else getString(R.string.focus_pill_permanent, blockedCount)
            }
            else -> {
                if (blockedCount == 1) getString(R.string.focus_pill_single_scheduled, store.endTimeLabel())
                else getString(R.string.focus_pill_scheduled, store.endTimeLabel(), blockedCount)
            }
        }
    }

    private fun updateSetupBanner() {
        val isHome = SetupHelper.isDefaultHome(this)
        val hasAccessibility = SetupHelper.isAccessibilityServiceEnabled(this)
        if (isHome && hasAccessibility) {
            setupBanner.visibility = View.GONE
            return
        }
        setupBanner.visibility = View.VISIBLE
        setHomeButton.visibility = if (isHome) View.GONE else View.VISIBLE
        enableBlockerButton.visibility = if (hasAccessibility) View.GONE else View.VISIBLE
        (enableBlockerButton.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
            lp.marginStart = if (isHome) 0 else (8 * resources.displayMetrics.density).toInt()
            enableBlockerButton.layoutParams = lp
        }
        setupBannerMessage.setText(
            when {
                !isHome && !hasAccessibility -> R.string.setup_missing_both
                !isHome -> R.string.setup_missing_home
                else -> R.string.setup_missing_accessibility
            }
        )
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
        val visible = allApps.filter { app ->
            val hidden = store.isBlockingActiveFor(app.packageName)
            val matches = query.isEmpty() || app.label.lowercase().contains(query)
            !hidden && matches
        }
        adapter.submitList(visible)
    }

    private fun onAppClicked(app: AppInfo) {
        if (store.isBlockingActiveFor(app.packageName)) {
            if (store.veryPermanentEnabled) {
                Toast.makeText(this, R.string.very_permanent_locked, Toast.LENGTH_LONG).show()
            } else if (store.hasPattern) {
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
