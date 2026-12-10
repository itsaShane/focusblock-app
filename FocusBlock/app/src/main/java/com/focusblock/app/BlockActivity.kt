package com.focusblock.app

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

class BlockActivity : AppCompatActivity() {

    private lateinit var store: ScheduleStore
    private val handler = Handler(Looper.getMainLooper())

    private val unblockCheck = object : Runnable {
        override fun run() {
            if (!store.isBlockingActiveNow()) {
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
            val intent = InstalledApps.launchIntent(packageManager, packageName)
            if (intent != null) startActivity(intent)
            finish()
        }
    }

    private var packageName: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
        )
        setContentView(R.layout.activity_block)

        store = ScheduleStore(this)

        packageName = intent.getStringExtra(EXTRA_PACKAGE).orEmpty()
        val appName = runCatching {
            val info = packageManager.getApplicationInfo(packageName, 0)
            packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(packageName)

        findViewById<TextView>(R.id.blockAppName).text =
            getString(R.string.blocked_message, appName)
        findViewById<TextView>(R.id.blockUntil).text =
            getString(R.string.blocked_until, store.endTimeLabel())

        val homeButton = findViewById<Button>(R.id.homeButton)
        if (store.permanentEnabled && !store.veryPermanentEnabled && store.hasPattern) {
            homeButton.text = getString(R.string.unlock_with_pattern)
            homeButton.setOnClickListener {
                unlockLauncher.launch(Intent(this, UnlockActivity::class.java))
            }
        } else {
            homeButton.setOnClickListener {
                val home = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                startActivity(home)
                finish()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        handler.postDelayed(unblockCheck, CHECK_INTERVAL_MS)
    }

    override fun onStop() {
        super.onStop()
        handler.removeCallbacks(unblockCheck)
    }

    override fun onBackPressed() {
        val home = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        startActivity(home)
    }

    companion object {
        const val EXTRA_PACKAGE = "extra_package"
        private const val CHECK_INTERVAL_MS = 30_000L
    }
}
