package com.offlinevideocall.presentation

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.lifecycleScope
import com.offlinevideocall.R
import com.offlinevideocall.databinding.ActivityTermsAcceptanceBinding
import com.offlinevideocall.util.Constants
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Activity shown on first launch to obtain user consent to the Terms of Service and Privacy Policy.
 */
class TermsAcceptanceActivity : ComponentActivity() {

    private lateinit var binding: ActivityTermsAcceptanceBinding
    private val termsAcceptedKey = stringPreferencesKey("terms_accepted")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityTermsAcceptanceBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Make the terms and privacy policy texts clickable
        binding.textContent.setOnClickListener {
            openUrl(Constants.TERMS_AND_CONDITIONS_URL)
        }
        binding.textPrivacy.setOnClickListener {
            openUrl(Constants.PRIVACY_POLICY_URL)
        }

        binding.buttonAccept.setOnClickListener {
            saveTermsAccepted(true)
            // Proceed to main app
            val intent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            startActivity(intent)
            finish()
        }
    }

    private fun openUrl(url: String) {
        val uri = Uri.parse(url)
        val intent = Intent(Intent.ACTION_VIEW, uri)
        if (intent.resolveActivity(packageManager) != null) {
            startActivity(intent)
        }
    }

    private suspend fun saveTermsAccepted(value: Boolean) {
        val dataStore = getDataStore()
        dataStore.edit { it[termsAcceptedKey] = value }
    }

    private fun getDataStore() = getApplicationContext().dataStore

    // Optional: auto‑proceed if already accepted (should not happen if launcher checks first)
    override fun onStart() {
        super.onStart()
        lifecycleScope.launchWhenStarted {
            val dataStore = getDataStore()
            val accepted = dataStore.data.first()[termsAcceptedKey] ?: false
            if (accepted) {
                val intent = Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                }
                startActivity(intent)
                finish()
            }
        }
    }
}