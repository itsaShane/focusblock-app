package com.focusblock.app

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageButton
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
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Calendar
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    private lateinit var store: ScheduleStore
    private lateinit var clockText: TextView
    private lateinit var dateText: TextView
    private lateinit var focusStatusPill: TextView
    private lateinit var setupBanner: View
    private lateinit var setupBannerMessage: TextView
    private lateinit var setHomeButton: Button
    private lateinit var enableBlockerButton: Button
    private lateinit var mainRoot: View
    
    private val handler = Handler(Looper.getMainLooper())
    private val clockTick = object : Runnable {
        override fun run() {
            if (!uiReady) return
            if (homeLaunch && store.shouldDelegateHome() && redirectToNormalLauncher()) return
            updateClock()
            updateFocusPill()
            handler.postDelayed(this, CLOCK_UPDATE_MS)
        }
    }
    private lateinit var gestureDetector: GestureDetector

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
        if (uiReady) updateSetupBanner()
    }

    private val wallpaperPickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) applyWallpaper(uri)
    }

    private var fallbackMode = false
    private var uiReady = false
    private var redirecting = false
    private var homeLaunch = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        store = ScheduleStore(this)
        AppLog.d("onCreate enter, setupCompleted=${store.setupCompleted}")
        if (!store.setupCompleted) {
            AppLog.d("onCreate: setup not done, opening SetupActivity")
            startActivity(Intent(this, SetupActivity::class.java))
            finish()
            return
        }
        homeLaunch = intent.hasCategory(Intent.CATEGORY_HOME)
        AppLog.d("onCreate: homeLaunch=$homeLaunch")
        rememberNormalLauncher()
        if (homeLaunch && redirectToNormalLauncher()) {
            AppLog.d("onCreate: handed off to normal launcher")
            return
        }
        try {
            setContentView(R.layout.activity_main)
            initHome()
        } catch (t: Throwable) {
            // A crashing home screen would leave the user without a launcher,
            // so fall back to a minimal screen that can still reach Settings.
            AppLog.e("home screen init failed, showing fallback UI", t)
            fallbackMode = true
            installFallbackUi()
        }
    }

    private fun initHome() {
        mainRoot = findViewById(R.id.mainRoot)
        ViewCompat.setOnApplyWindowInsetsListener(mainRoot) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }

        clockText = findViewById(R.id.clockText)
        dateText = findViewById(R.id.dateText)
        focusStatusPill = findViewById(R.id.focusStatusPill)
        setupBanner = findViewById(R.id.setupBanner)
        setupBannerMessage = findViewById(R.id.setupBannerMessage)
        setHomeButton = findViewById(R.id.setHomeButton)
        enableBlockerButton = findViewById(R.id.enableBlockerButton)
        val settingsButton = findViewById<ImageButton>(R.id.settingsButton)
        val drawerHint = findViewById<View>(R.id.drawerHint)

        gestureDetector = GestureDetector(
            this,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                    if (vy < -SWIPE_MIN_VELOCITY && abs(vy) > abs(vx)) {
                        openDrawer()
                        return true
                    }
                    return false
                }

                override fun onLongPress(e: MotionEvent) {
                    showHomeMenu()
                }
            }
        )
        mainRoot.setOnTouchListener { _, event ->
            gestureDetector.onTouchEvent(event)
            true
        }

        settingsButton.setOnClickListener {
            openSettings()
        }

        drawerHint.setOnClickListener { openDrawer() }

        setHomeButton.setOnClickListener {
            requestDefaultHome()
        }

        enableBlockerButton.setOnClickListener {
            AppLog.d("tap: enable blocker")
            Toast.makeText(this, R.string.accessibility_toast_hint, Toast.LENGTH_LONG).show()
            SetupHelper.showAccessibilityDisclosure(this) {
                AppLog.d("disclosure: continue -> accessibility settings")
                SetupHelper.openAccessibilitySettings(this)
            }
        }
        uiReady = true
    }

    override fun onStart() {
        super.onStart()
        AppLog.d("onStart: uiReady=$uiReady fallback=$fallbackMode homeLaunch=$homeLaunch")
        if (!fallbackMode && uiReady) handler.post(clockTick)
    }

    override fun onStop() {
        handler.removeCallbacks(clockTick)
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        homeLaunch = intent.hasCategory(Intent.CATEGORY_HOME)
        AppLog.d("onNewIntent: homeLaunch=$homeLaunch")
        if (homeLaunch && redirectToNormalLauncher()) {
            AppLog.d("onNewIntent: handed off to normal launcher")
            return
        }
    }

    override fun onResume() {
        super.onResume()
        AppLog.d("onResume: homeLaunch=$homeLaunch uiReady=$uiReady")
        rememberNormalLauncher()
        if (homeLaunch && redirectToNormalLauncher()) return
        if (!fallbackMode && uiReady) {
            updateSetupBanner()
            updateFocusPill()
        }
    }

    private fun openDrawer() {
        AppLog.d("open drawer")
        startActivity(Intent(this, AppDrawerActivity::class.java))
        overridePendingTransition(R.anim.drawer_in, 0)
    }

    private fun openSettings() {
        AppLog.d("open settings")
        if (!store.veryPermanentEnabled &&
            store.permanentlyBlockedPackages.isNotEmpty() &&
            store.hasPattern
        ) {
            settingsLauncher.launch(Intent(this, UnlockActivity::class.java))
        } else {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
    }

    private fun showHomeMenu() {
        val options = arrayOf(
            getString(R.string.change_wallpaper),
            getString(R.string.system_wallpaper_picker),
            getString(R.string.settings_button)
        )
        AlertDialog.Builder(this)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> openWallpaperPicker()
                    1 -> openSystemWallpaperPicker()
                    2 -> openSettings()
                }
            }
            .show()
    }

    private fun openWallpaperPicker() {
        runCatching {
            wallpaperPickerLauncher.launch(arrayOf("image/*"))
        }.onFailure {
            Toast.makeText(this, R.string.wallpaper_picker_unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    private fun applyWallpaper(uri: Uri) {
        lifecycleScope.launch {
            val applied = withContext(Dispatchers.IO) {
                runCatching {
                    val input = contentResolver.openInputStream(uri) ?: return@runCatching false
                    input.use {
                        WallpaperManager.getInstance(this@MainActivity)
                            .setStream(it, null, true, WallpaperManager.FLAG_SYSTEM)
                    }
                    true
                }.getOrDefault(false)
            }
            Toast.makeText(
                this@MainActivity,
                if (applied) R.string.wallpaper_set_ok else R.string.wallpaper_set_failed,
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun openSystemWallpaperPicker() {
        runCatching {
            val intent = Intent(Intent.ACTION_SET_WALLPAPER)
            startActivity(Intent.createChooser(intent, getString(R.string.set_wallpaper_title)))
        }.onFailure {
            Toast.makeText(this, R.string.wallpaper_picker_unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    private fun updateClock() {
        val now = Calendar.getInstance()
        clockText.text = DateFormat.getTimeInstance(DateFormat.SHORT).format(now.time)
        dateText.text = DateFormat.getDateInstance(DateFormat.FULL).format(now.time)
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
                if (blockedCount == 1) getString(R.string.focus_pill_single_scheduled, store.blockedUntilLabel())
                else getString(R.string.focus_pill_scheduled, store.blockedUntilLabel(), blockedCount)
            }
        }
    }

    private fun requestDefaultHome() {
        AppLog.d("tap: set as home")
        rememberNormalLauncher()
        homeRoleLauncher.launch(SetupHelper.defaultHomeIntent(this))
    }

    /**
     * Remember the user's normal launcher. Works both before the role is
     * granted (current default home) and after (the only other home app), so the
     * handoff is not silently disabled by an empty setting.
     */
    private fun rememberNormalLauncher() {
        if (store.normalLauncherPackage != null) return
        SetupHelper.suggestedNormalLauncher(this)?.let {
            store.normalLauncherPackage = it
        }
    }

    /**
     * Outside focus windows, hand the home press to the user's normal launcher.
     * FocusBlock stays the system Home app (that cannot be time-boxed), so this
     * is a transparent delegation: no UI is drawn before finish().
     */
    private fun redirectToNormalLauncher(): Boolean {
        if (redirecting) return false
        val target = store.normalLauncherPackage
        AppLog.d(
            "redirect check: target=$target redirectEnabled=${store.redirectEnabled} " +
                "defaultHome=${SetupHelper.isDefaultHome(this)} delegate=${store.shouldDelegateHome()}"
        )
        if (target == null) return false
        if (!store.redirectEnabled) return false
        if (target == packageName) return false
        if (!SetupHelper.isDefaultHome(this)) return false
        if (!store.shouldDelegateHome()) return false
        val installed = runCatching { packageManager.getPackageInfo(target, 0) }.isSuccess
        if (!installed) {
            AppLog.d("redirect: normal launcher $target not installed, clearing it")
            store.normalLauncherPackage = null
            return false
        }
        val intent = launcherIntentFor(target)
        if (intent == null) {
            AppLog.d("redirect: no launch intent found for $target")
            return false
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        redirecting = true
        runCatching { startActivity(intent) }.onFailure { t ->
            AppLog.e("redirect: startActivity failed for $target", t)
            redirecting = false
            return false
        }
        AppLog.d("redirect: handing home to $target")
        finish()
        overridePendingTransition(0, 0)
        return true
    }

    /**
     * Most launchers only declare CATEGORY_HOME, not CATEGORY_LAUNCHER, so
     * getLaunchIntentForPackage returns null for them. Resolve their home
     * activity and launch it explicitly.
     */
    private fun launcherIntentFor(pkg: String): Intent? {
        packageManager.getLaunchIntentForPackage(pkg)?.let { return it }
        val probe = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .setPackage(pkg)
        val activity = runCatching {
            packageManager.queryIntentActivities(probe, 0).firstOrNull()?.activityInfo
        }.getOrNull() ?: return null
        // Explicit component, no HOME category, so the system cannot re-route
        // this back to the default home (which would loop).
        return Intent(Intent.ACTION_MAIN)
            .setComponent(ComponentName(activity.packageName, activity.name))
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
        val base = when {
            !isHome && !hasAccessibility -> getString(R.string.setup_missing_both)
            !isHome -> getString(R.string.setup_missing_home)
            else -> getString(R.string.setup_missing_accessibility)
        }
        setupBannerMessage.text =
            if (!hasAccessibility && Build.VERSION.SDK_INT >= 33) {
                base + "\n\n" + getString(R.string.restricted_settings_hint)
            } else {
                base
            }
    }

    private fun installFallbackUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
            setBackgroundColor(ContextCompat.getColor(this@MainActivity, R.color.background))
        }
        val title = TextView(this).apply {
            text = getString(R.string.fallback_title)
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
        }
        val settings = Button(this).apply {
            text = getString(R.string.settings_button)
            setOnClickListener { startActivity(Intent(this@MainActivity, SettingsActivity::class.java)) }
        }
        val drawer = Button(this).apply {
            text = getString(R.string.all_apps)
            setOnClickListener { startActivity(Intent(this@MainActivity, AppDrawerActivity::class.java)) }
        }
        root.addView(title)
        root.addView(settings)
        root.addView(drawer)
        setContentView(root)
    }

    private companion object {
        const val CLOCK_UPDATE_MS = 30_000L
        const val SWIPE_MIN_VELOCITY = 1200f
    }
}
