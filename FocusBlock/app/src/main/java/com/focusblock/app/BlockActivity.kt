package com.focusblock.app

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class BlockActivity : AppCompatActivity() {

    private lateinit var store: ScheduleStore
    private val handler = Handler(Looper.getMainLooper())
    private var blockedPackage: String = ""

    private val unblockCheck = object : Runnable {
        override fun run() {
            if (!store.isBlockingActiveFor(blockedPackage)) {
                finish()
            } else {
                handler.postDelayed(this, CHECK_INTERVAL_MS)
            }
        }
    }

    private val unlockLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            store.allowTemporarily(blockedPackage)
            val intent = InstalledApps.launchIntent(packageManager, blockedPackage)
            if (intent != null) startActivity(intent)
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_block)

        val root = findViewById<View>(R.id.blockRoot)
        val pad = root.paddingLeft
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(pad, pad + bars.top, pad, pad + bars.bottom)
            insets
        }

        store = ScheduleStore(this)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                goHome()
                finish()
            }
        })

        updateUi(intent.getStringExtra(EXTRA_PACKAGE).orEmpty())
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        updateUi(intent.getStringExtra(EXTRA_PACKAGE).orEmpty())
    }

    private fun updateUi(pkg: String) {
        blockedPackage = pkg
        activePackage = pkg
        val appName = runCatching {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(pkg)

        findViewById<TextView>(R.id.blockAppName).text =
            getString(R.string.blocked_message, appName)

        val untilView = findViewById<TextView>(R.id.blockUntil)
        if (store.isPermanentlyBlocked(pkg)) {
            untilView.text = getString(
                if (store.veryPermanentEnabled) R.string.blocked_very_permanent
                else R.string.blocked_permanently
            )
        } else {
            untilView.text = getString(R.string.blocked_until, store.endTimeLabel())
        }

        val homeButton = findViewById<Button>(R.id.homeButton)
        if (store.hasPattern && !store.veryPermanentEnabled) {
            homeButton.text = getString(R.string.unlock_with_pattern)
            homeButton.setOnClickListener {
                unlockLauncher.launch(Intent(this, UnlockActivity::class.java))
            }
        } else {
            homeButton.text = getString(R.string.back_home)
            homeButton.setOnClickListener {
                goHome()
                finish()
            }
        }
    }

    private fun goHome() {
        lastDismissedPackage = blockedPackage
        lastDismissedAt = System.currentTimeMillis()
        val home = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivity(home)
    }

    override fun onStart() {
        super.onStart()
        isVisible = true
        activePackage = blockedPackage
        handler.postDelayed(unblockCheck, CHECK_INTERVAL_MS)
    }

    override fun onResume() {
        super.onResume()
        if (!store.isBlockingActiveFor(blockedPackage)) {
            finish()
        }
    }

    override fun onStop() {
        super.onStop()
        isVisible = false
        if (activePackage == blockedPackage) {
            activePackage = null
        }
        handler.removeCallbacks(unblockCheck)
    }

    companion object {
        const val EXTRA_PACKAGE = "extra_package"
        private const val CHECK_INTERVAL_MS = 30_000L

        @Volatile
        var isVisible: Boolean = false

        @Volatile
        var activePackage: String? = null

        @Volatile
        var lastDismissedPackage: String? = null

        @Volatile
        var lastDismissedAt: Long = 0L

        fun clearDismissed() {
            lastDismissedPackage = null
            lastDismissedAt = 0L
        }
    }
}
