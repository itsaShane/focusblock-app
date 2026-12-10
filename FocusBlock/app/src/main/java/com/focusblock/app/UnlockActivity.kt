package com.focusblock.app

import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class UnlockActivity : AppCompatActivity() {

    private lateinit var store: ScheduleStore
    private lateinit var message: TextView
    private lateinit var patternView: PatternLockView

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
                patternView.clearWithDelay(600)
            }
        }
    }
}
