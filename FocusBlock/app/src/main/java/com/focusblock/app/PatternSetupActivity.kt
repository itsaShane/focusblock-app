package com.focusblock.app

import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class PatternSetupActivity : AppCompatActivity() {

    private lateinit var store: ScheduleStore
    private lateinit var title: TextView
    private lateinit var message: TextView
    private lateinit var patternView: PatternLockView

    private var firstPattern: List<Int>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_pattern)
        store = ScheduleStore(this)

        title = findViewById(R.id.patternTitle)
        message = findViewById(R.id.patternMessage)
        patternView = findViewById(R.id.patternView)

        title.setText(R.string.pattern_setup_title)
        message.setText(R.string.pattern_draw_first)

        patternView.onPatternComplete = { pattern -> onPatternDrawn(pattern) }
    }

    private fun onPatternDrawn(pattern: List<Int>) {
        val first = firstPattern
        if (first == null) {
            firstPattern = pattern
            message.setText(R.string.pattern_draw_again)
            patternView.postDelayed({ patternView.reset() }, 400)
        } else if (first == pattern) {
            store.setPattern(pattern)
            Toast.makeText(this, R.string.pattern_set, Toast.LENGTH_SHORT).show()
            setResult(RESULT_OK)
            finish()
        } else {
            firstPattern = null
            message.setText(R.string.pattern_mismatch)
            patternView.showError()
            patternView.postDelayed({ patternView.reset() }, 600)
        }
    }
}
