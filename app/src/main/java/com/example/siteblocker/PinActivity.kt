package com.example.siteblocker

import android.app.Activity
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class PinActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_MODE = "extra_mode"
        const val MODE_CREATE = "create"
        const val MODE_VERIFY = "verify"
        const val RESULT_PIN_OK = Activity.RESULT_FIRST_USER + 1
    }

    private lateinit var title: TextView
    private lateinit var pinInput: EditText
    private lateinit var confirmInput: EditText
    private lateinit var submitBtn: Button
    private lateinit var errorText: TextView

    private var mode: String = MODE_VERIFY

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_pin)

        title = findViewById(R.id.pin_title)
        pinInput = findViewById(R.id.pin_input)
        confirmInput = findViewById(R.id.pin_confirm)
        submitBtn = findViewById(R.id.pin_submit)
        errorText = findViewById(R.id.pin_error)

        mode = intent.getStringExtra(EXTRA_MODE) ?: MODE_VERIFY

        if (mode == MODE_CREATE) {
            title.text = getString(R.string.pin_create_title)
            confirmInput.visibility = View.VISIBLE
            submitBtn.text = getString(R.string.pin_save)
        } else {
            title.text = getString(R.string.pin_enter_title)
            confirmInput.visibility = View.GONE
            submitBtn.text = getString(R.string.pin_confirm_btn)
        }

        submitBtn.setOnClickListener { onSubmit() }
    }

    private fun onSubmit() {
        val pin = pinInput.text.toString().trim()
        errorText.visibility = View.GONE

        if (pin.length < 4) {
            showError(getString(R.string.pin_too_short))
            return
        }

        if (mode == MODE_CREATE) {
            val confirm = confirmInput.text.toString().trim()
            if (pin != confirm) {
                showError(getString(R.string.pin_mismatch))
                return
            }
            PinManager.savePin(this, pin)
            Toast.makeText(this, R.string.pin_created, Toast.LENGTH_SHORT).show()
            setResult(RESULT_PIN_OK)
            finish()
        } else {
            if (PinManager.verifyPin(this, pin)) {
                setResult(RESULT_PIN_OK)
                finish()
            } else {
                showError(getString(R.string.pin_wrong))
                pinInput.text.clear()
            }
        }
    }

    private fun showError(msg: String) {
        errorText.text = msg
        errorText.visibility = View.VISIBLE
    }

    override fun onBackPressed() {
        if (mode == MODE_CREATE) {
            return
        }
        super.onBackPressed()
    }
}