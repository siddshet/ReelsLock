package com.siddshet.reelslock

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import java.text.DateFormat
import java.util.Date

class MainActivity : Activity() {

    companion object {
        private const val UNLOCK_MINUTES = 10
        private const val MIN_PIN_LENGTH = 4
    }

    private lateinit var status: TextView
    private lateinit var pinInput: EditText
    private lateinit var setPinButton: Button
    private lateinit var unlockButton: Button
    private lateinit var lockButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        status = findViewById(R.id.status)
        pinInput = findViewById(R.id.pin_input)
        setPinButton = findViewById(R.id.set_pin_button)
        unlockButton = findViewById(R.id.unlock_button)
        lockButton = findViewById(R.id.lock_button)

        findViewById<Button>(R.id.enable_button).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        setPinButton.setOnClickListener {
            val pin = pinInput.text.toString()
            if (pin.length < MIN_PIN_LENGTH) {
                toast("PIN must be at least $MIN_PIN_LENGTH digits")
                return@setOnClickListener
            }
            Prefs.setPin(this, pin)
            pinInput.text.clear()
            toast("PIN set")
            refresh()
        }

        unlockButton.setOnClickListener {
            if (!Prefs.checkPin(this, pinInput.text.toString())) {
                toast("Wrong PIN")
                return@setOnClickListener
            }
            Prefs.unlockFor(this, UNLOCK_MINUTES)
            pinInput.text.clear()
            toast("Reels unlocked for $UNLOCK_MINUTES minutes")
            refresh()
        }

        lockButton.setOnClickListener {
            Prefs.lockNow(this)
            toast("Locked")
            refresh()
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val serviceOn = isServiceEnabled()
        val hasPin = Prefs.hasPin(this)
        val locked = Prefs.isLocked(this)

        val lines = mutableListOf<String>()
        lines += if (serviceOn) "Blocker: ON ✅" else "Blocker: OFF. Turn it on below."
        lines += if (locked) {
            "Reels: locked 🔒"
        } else {
            val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(Prefs.unlockedUntil(this)))
            "Reels: unlocked until $time"
        }
        lines += "Reels blocked today: ${Prefs.blocksToday(this)}"
        if (!hasPin) lines += "\nSet a PIN first. You'll need it to unlock Reels."
        status.text = lines.joinToString("\n")

        pinInput.hint = if (hasPin) "Enter PIN to unlock" else "Choose a PIN ($MIN_PIN_LENGTH+ digits)"
        setPinButton.visibility = if (hasPin) View.GONE else View.VISIBLE
        unlockButton.visibility = if (hasPin && locked) View.VISIBLE else View.GONE
        lockButton.visibility = if (!locked) View.VISIBLE else View.GONE
        pinInput.visibility = if (!hasPin || locked) View.VISIBLE else View.GONE
    }

    private fun isServiceEnabled(): Boolean {
        val enabled = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val component = ComponentName(this, ReelsBlockerService::class.java)
        val full = component.flattenToString()
        val short = component.flattenToShortString()
        return enabled.split(':').any { it.equals(full, ignoreCase = true) || it.equals(short, ignoreCase = true) }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
