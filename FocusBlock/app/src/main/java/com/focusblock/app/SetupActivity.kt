package com.focusblock.app

import android.content.Intent
import android.os.Bundle
import android.view.View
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
import com.google.android.material.button.MaterialButton

/**
 * First-run checklist. Steps can be done in any order; required steps are
 * checked live, and the accessibility row flips to done when the user returns
 * from system settings.
 */
class SetupActivity : AppCompatActivity() {

    private lateinit var store: ScheduleStore
    private lateinit var appsSubtitle: TextView
    private lateinit var appsStatus: TextView
    private lateinit var whenSubtitle: TextView
    private lateinit var whenStatus: TextView
    private lateinit var serviceSubtitle: TextView
    private lateinit var serviceStatus: TextView
    private lateinit var launcherSubtitle: TextView
    private lateinit var launcherStatus: TextView
    private lateinit var startBlockingButton: MaterialButton

    private val pickerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        refresh()
    }

    private val homeRoleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        refresh()
        if (SetupHelper.isDefaultHome(this) && store.normalLauncherPackage == null) {
            showLauncherPicker()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_setup)
        store = ScheduleStore(this)

        val root = findViewById<View>(R.id.setupRoot)
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }

        val toolbar = findViewById<MaterialToolbar>(R.id.setupToolbar)
        toolbar.setNavigationIcon(R.drawable.ic_back)
        toolbar.setNavigationOnClickListener {
            store.setupCompleted = true
            finish()
        }

        appsSubtitle = findViewById(R.id.appsSubtitle)
        appsStatus = findViewById(R.id.appsStatus)
        whenSubtitle = findViewById(R.id.whenSubtitle)
        whenStatus = findViewById(R.id.whenStatus)
        serviceSubtitle = findViewById(R.id.serviceSubtitle)
        serviceStatus = findViewById(R.id.serviceStatus)
        launcherSubtitle = findViewById(R.id.launcherSubtitle)
        launcherStatus = findViewById(R.id.launcherStatus)
        startBlockingButton = findViewById(R.id.startBlockingButton)
        val skipButton = findViewById<MaterialButton>(R.id.skipButton)

        findViewById<LinearLayout>(R.id.rowApps).setOnClickListener {
            pickerLauncher.launch(Intent(this, AppPickerActivity::class.java))
        }
        findViewById<LinearLayout>(R.id.rowWhen).setOnClickListener {
            WindowEditor.show(this, store, store.windows.firstOrNull()) { refresh() }
        }
        findViewById<LinearLayout>(R.id.rowService).setOnClickListener {
            AppLog.d("setup: tap service row")
            SetupHelper.showAccessibilityDisclosure(this) {
                SetupHelper.openAccessibilitySettings(this)
            }
        }
        findViewById<LinearLayout>(R.id.rowLauncher).setOnClickListener {
            if (!SetupHelper.isDefaultHome(this)) {
                homeRoleLauncher.launch(SetupHelper.defaultHomeIntent(this))
            } else if (store.normalLauncherPackage == null) {
                showLauncherPicker()
            } else {
                Toast.makeText(this, R.string.setup_launcher_done, Toast.LENGTH_SHORT).show()
            }
        }

        startBlockingButton.setOnClickListener {
            store.enabled = true
            store.setupCompleted = true
            Toast.makeText(this, R.string.setup_done_toast, Toast.LENGTH_SHORT).show()
            finish()
        }
        skipButton.setOnClickListener {
            store.setupCompleted = true
            finish()
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val appCount = store.blockedPackages.size
        appsSubtitle.text = if (appCount == 0) {
            getString(R.string.setup_apps_none)
        } else {
            resources.getQuantityString(R.plurals.setup_apps_count, appCount, appCount)
        }
        setStatus(appsStatus, appCount > 0, required = true)

        whenSubtitle.text = if (store.windows.isEmpty()) {
            getString(R.string.setup_when_default, store.timeLabel(22 * 60), store.timeLabel(7 * 60))
        } else {
            store.windows.joinToString("\n") { WindowEditor.summary(this, store, it) }
        }
        whenStatus.text = getString(R.string.status_done)
        whenStatus.setTextColor(ContextCompat.getColor(this, R.color.status_active))

        val serviceOn = SetupHelper.isAccessibilityServiceEnabled(this)
        serviceSubtitle.setText(
            if (serviceOn) R.string.setup_service_on else R.string.setup_service_hint
        )
        setStatus(serviceStatus, serviceOn, required = true)

        val isHome = SetupHelper.isDefaultHome(this)
        launcherSubtitle.text = if (isHome && store.normalLauncherPackage != null) {
            val target = store.normalLauncherPackage!!
            getString(
                R.string.setup_launcher_set,
                runCatching {
                    packageManager.getApplicationLabel(
                        packageManager.getApplicationInfo(target, 0)
                    ).toString()
                }.getOrDefault(target)
            )
        } else {
            getString(R.string.setup_launcher_hint)
        }
        launcherStatus.text = if (isHome) getString(R.string.status_done) else getString(R.string.status_optional)
        launcherStatus.setTextColor(
            ContextCompat.getColor(this, if (isHome) R.color.status_active else R.color.text_secondary)
        )

        startBlockingButton.isEnabled = appCount > 0 && serviceOn
    }

    private fun setStatus(view: TextView, done: Boolean, required: Boolean) {
        view.text = getString(if (done) R.string.status_done else if (required) R.string.status_required else R.string.status_optional)
        view.setTextColor(
            ContextCompat.getColor(
                this,
                if (done) R.color.status_active else if (required) R.color.accent else R.color.text_secondary
            )
        )
    }

    private fun showLauncherPicker() {
        val pkgs = SetupHelper.otherHomeHolders(this)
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
                refresh()
            }
            .show()
    }
}
