package com.offlinevideocall.presentation

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.os.bundleOf
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import com.offlinevideocall.R
import com.offlinevideocall.data.service.CallForegroundService
import com.offlinevideocall.databinding.ActivityMainBinding
import com.offlinevideocall.domain.model.CallState
import com.offlinevideocall.domain.repository.ConnectionRepository
import com.offlinevideocall.presentation.call.CallViewModel
import com.offlinevideocall.util.Constants
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import javax.inject.Inject

/**
 * Single-Activity host. Responsibilities:
 *  - own the NavHost,
 *  - register/unregister the Wi-Fi Direct receiver with the activity lifecycle,
 *  - centrally observe [CallState] to drive incoming-call/active-call navigation reliably from
 *    any screen,
 *  - run/stop the call foreground service,
 *  - enter Picture-in-Picture when the user leaves during an active call.
 */
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject
    lateinit var connectionRepository: ConnectionRepository

    private lateinit var binding: ActivityMainBinding
    private val callViewModel: CallViewModel by viewModels()

    private val navController: NavController
        get() = (supportFragmentManager.findFragmentById(R.id.nav_host_fragment) as NavHostFragment)
            .navController

    private val termsAcceptedKey = stringPreferencesKey("terms_accepted")

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)

        // Check if terms have been accepted; if not, show the terms activity.
        lifecycleScope.launchWhenCreated {
            val dataStore = getApplicationContext().dataStore
            val accepted = dataStore.data.first()[termsAcceptedKey] ?: false
            if (!accepted) {
                val intent = Intent(this, TermsAcceptanceActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                }
                startActivity(intent)
                finish()
                return@launchWhenCreated
            }
        }

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        observeCallState()
    }

    override fun onStart() {
        super.onStart()
        connectionRepository.register()
    }

    override fun onStop() {
        super.onStop()
        // Keep Wi-Fi Direct alive during a call (even backgrounded); only unregister when idle.
        if (callViewModel.callState.value is CallState.Idle ||
            callViewModel.callState.value is CallState.Ended
        ) {
            connectionRepository.unregister()
        }
    }

    private fun observeCallState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                callViewModel.callState.collect { state ->
                    handleCallState(state)
                }
            }
        }
    }

    private fun handleCallState(state: CallState) {
        when (state) {
            is CallState.Incoming -> navigateTo(
                R.id.incomingCallFragment,
                bundleOf("remoteName" to state.remoteName),
            )

            is CallState.Active -> {
                CallForegroundService.start(this)
                // Pop the outgoing/incoming "ringing" screen off the back stack so Back from the
                // call returns to Home (and not to a stale ringing screen).
                navigateTo(
                    R.id.videoCallFragment,
                    bundleOf("remoteName" to state.remoteName),
                    popUpToDestinationId = R.id.homeFragment,
                )
            }

            is CallState.Ended,
            is CallState.Rejected,
            is CallState.Failed -> {
                CallForegroundService.stop(this)
            }

            else -> Unit
        }
    }

    /**
     * Navigates directly to [destinationId] (works from any current destination, e.g. an
     * incoming call arriving while on Home), guarding against navigating onto the same screen.
     */
    private fun navigateTo(
        destinationId: Int,
        args: Bundle,
        popUpToDestinationId: Int? = null,
    ) {
        if (navController.currentDestination?.id == destinationId) return
        val options = popUpToDestinationId?.let {
            androidx.navigation.navOptions {
                // inclusive = false: keep Home on the stack so Back lands there.
                popUpTo(it) { inclusive = false }
            }
        }
        runCatching { navController.navigate(destinationId, args, options) }
    }

    // ---- Picture in Picture ----

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (callViewModel.callState.value is CallState.Active) {
            enterPipMode()
        }
    }

    fun enterPipMode() {
        if (!supportsPip()) return
        val params = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(9, 16))
            .build()
        enterPictureInPictureMode(params)
    }

    private fun supportsPip(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        } else false
}