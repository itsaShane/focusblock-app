package com.focusblock.app

import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class UnlockActivity : AppCompatActivity() {

    private lateinit var store: ScheduleStore
    private lateinit var message: TextView
    private lateinit var patternView: PatternLockView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_pattern)
        store = ScheduleStore(this)

        findViewById<TextView>(R.id.patternTitle).setText(R.string.unlock_title)
        message = findViewById(R.id.patternMessage)
        patternView = findViewById(R.id.patternView)
        val cancelButton = findViewById<Button>(R.id.patternCancelButton)

        message.setText(R.string.unlock_prompt)
        cancelButton.visibility = View.VISIBLE
        cancelButton.setOnClickListener { finish() }

        patternView.onPatternComplete = { pattern ->
            if (store.verifyPattern(pattern)) {
                setResult(RESULT_OK)
                finish()
            } else {
                message.setText(R.string.wrong_pattern)
                patternView.showError()
                patternView.postDelayed({ patternView.reset() }, 600)
            }
        }
    }
}
