package com.focusblock.app

import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class PatternSetupActivity : AppCompatActivity() {

    private lateinit var store: ScheduleStore
    private lateinit var title: TextView
    private lateinit var message: TextView
    private lateinit var patternView: PatternLockView

    private var firstPattern: List<Int>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_pattern)
        val root = findViewById<View>(R.id.patternRoot)
        val pad = root.paddingLeft
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(pad, pad + bars.top, pad, pad + bars.bottom)
            insets
        }
        store = ScheduleStore(this)

        title = findViewById(R.id.patternTitle)
        message = findViewById(R.id.patternMessage)
        patternView = findViewById(R.id.patternView)

        title.setText(R.string.pattern_setup_title)
        message.setText(R.string.pattern_draw_first)
        savedInstanceState?.getIntegerArrayList(KEY_FIRST_PATTERN)?.let {
            firstPattern = it
            message.setText(R.string.pattern_draw_again)
        }

        patternView.onPatternComplete = { pattern -> onPatternDrawn(pattern) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        firstPattern?.let { outState.putIntegerArrayList(KEY_FIRST_PATTERN, ArrayList(it)) }
    }

    private fun onPatternDrawn(pattern: List<Int>) {
        val first = firstPattern
        if (first == null) {
            firstPattern = pattern
            message.setText(R.string.pattern_draw_again)
            patternView.clearWithDelay(400)
        } else if (first == pattern) {
            store.setPattern(pattern)
            Toast.makeText(this, R.string.pattern_set, Toast.LENGTH_SHORT).show()
            setResult(RESULT_OK)
            finish()
        } else {
            firstPattern = null
            message.setText(R.string.pattern_mismatch)
            patternView.showError()
            patternView.clearWithDelay(600)
        }
    }

    private companion object {
        const val KEY_FIRST_PATTERN = "first_pattern"
    }
}
