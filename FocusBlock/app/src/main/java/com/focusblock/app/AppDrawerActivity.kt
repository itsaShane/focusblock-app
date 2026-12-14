package com.focusblock.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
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
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppDrawerActivity : AppCompatActivity() {

    private lateinit var store: ScheduleStore
    private lateinit var adapter: AppAdapter
    private lateinit var searchInput: EditText

    private var allApps: List<AppInfo> = emptyList()
    private var query: String = ""
    private var pendingApp: AppInfo? = null
    private var pendingMenuApp: AppInfo? = null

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

    private val systemActionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { _ ->
        // Back from the system app-info/uninstall screen: drop the app from the
        // block list if it was uninstalled. onResume reloads the grid anyway.
        pendingMenuApp?.let { app ->
            if (!isInstalled(app.packageName)) {
                AppLog.d("uninstall confirmed for ${app.packageName}, pruning block list")
                store.removePackage(app.packageName)
            } else {
                AppLog.d("app-info/uninstall returned without removing ${app.packageName}")
            }
        }
        pendingMenuApp = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_app_drawer)
        store = ScheduleStore(this)
        savedInstanceState?.getString(KEY_PENDING_APP)?.let { pkg ->
            pendingApp = AppInfo(pkg, pkg, packageManager.defaultActivityIcon)
        }
        savedInstanceState?.getString(KEY_PENDING_MENU_APP)?.let { pkg ->
            pendingMenuApp = AppInfo(pkg, pkg, packageManager.defaultActivityIcon)
        }

        val root = findViewById<View>(R.id.drawerRoot)
        val horizontalPad = root.paddingLeft
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(horizontalPad, bars.top, horizontalPad, bars.bottom)
            insets
        }

        searchInput = findViewById(R.id.searchInput)
        val grid = findViewById<RecyclerView>(R.id.appsGrid)

        adapter = AppAdapter(
            onClick = { app -> onAppClicked(app) },
            onLongClick = { app -> onAppLongPressed(app) }
        )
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

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finish()
                overridePendingTransition(0, R.anim.drawer_out)
            }
        })
    }

    override fun onResume() {
        super.onResume()
        loadAppsAsync()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        pendingApp?.let { outState.putString(KEY_PENDING_APP, it.packageName) }
        pendingMenuApp?.let { outState.putString(KEY_PENDING_MENU_APP, it.packageName) }
    }

    private fun loadAppsAsync() {
        val includeSelf = !store.hideSelfFromMenu
        lifecycleScope.launch {
            val apps = withContext(Dispatchers.IO) {
                InstalledApps.loadLaunchableApps(this@AppDrawerActivity, includeSelf = includeSelf)
            }
            if (isFinishing || isDestroyed) return@launch
            allApps = apps
            if (::adapter.isInitialized) applyFilter()
        }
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

    private fun onAppLongPressed(app: AppInfo) {
        AppLog.d("drawer long-press: ${app.packageName}")
        val options = arrayOf(
            getString(R.string.app_menu_app_info),
            getString(R.string.app_menu_uninstall)
        )
        AlertDialog.Builder(this)
            .setTitle(app.label)
            .setItems(options) { _, which ->
                AppLog.d("drawer menu: chose ${if (which == 0) "app info" else "uninstall"} for ${app.packageName}")
                pendingMenuApp = app
                val intent = when (which) {
                    0 -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    else -> Intent(Intent.ACTION_DELETE)
                }.apply {
                    data = Uri.fromParts("package", app.packageName, null)
                    // No FLAG_ACTIVITY_NEW_TASK: the result must be delivered when
                    // the system dialog closes, so uninstalls can be pruned.
                }
                try {
                    systemActionLauncher.launch(intent)
                } catch (e: ActivityNotFoundException) {
                    pendingMenuApp = null
                    Toast.makeText(this, R.string.system_action_unavailable, Toast.LENGTH_SHORT).show()
                }
            }
            .show()
    }

    private fun isInstalled(packageName: String): Boolean = runCatching {
        packageManager.getApplicationInfo(packageName, 0)
    }.isSuccess

    private fun launch(app: AppInfo) {
        val intent = InstalledApps.launchIntent(packageManager, app.packageName)
        if (intent != null) {
            startActivity(intent)
        } else {
            Toast.makeText(this, app.label, Toast.LENGTH_SHORT).show()
        }
    }

    private companion object {
        const val KEY_PENDING_APP = "pending_app"
        const val KEY_PENDING_MENU_APP = "pending_menu_app"
    }
}
