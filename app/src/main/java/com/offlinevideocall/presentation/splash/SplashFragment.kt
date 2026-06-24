package com.offlinevideocall.presentation.splash

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.offlinevideocall.R
import com.offlinevideocall.databinding.FragmentSplashBinding
import com.offlinevideocall.util.PermissionManager
import dagger.hilt.android.AndroidEntryPoint

/**
 * Entry screen: shows branding, verifies/required runtime permissions are granted, then routes
 * to Home. Provides a graceful rationale + settings fallback flow when permissions are denied.
 */
@AndroidEntryPoint
class SplashFragment : Fragment() {

    private var _binding: FragmentSplashBinding? = null
    private val binding get() = _binding!!

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        if (result.values.all { it }) {
            goToHome()
        } else {
            showPermissionDenied()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentSplashBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.statusText.setText(R.string.initializing)
        checkPermissions()
    }

    private fun checkPermissions() {
        if (PermissionManager.hasAllRequiredPermissions(requireContext())) {
            goToHome()
        } else {
            showRationaleThenRequest()
        }
    }

    private fun showRationaleThenRequest() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.permissions_title)
            .setMessage(R.string.permissions_rationale)
            .setCancelable(false)
            .setPositiveButton(R.string.grant_permissions) { _, _ ->
                permissionLauncher.launch(PermissionManager.requiredPermissions())
            }
            .show()
    }

    private fun showPermissionDenied() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.permissions_title)
            .setMessage(R.string.permissions_denied)
            .setCancelable(false)
            .setPositiveButton(R.string.grant_permissions) { _, _ ->
                permissionLauncher.launch(PermissionManager.requiredPermissions())
            }
            .setNegativeButton(R.string.open_settings) { _, _ ->
                openAppSettings()
            }
            .show()
    }

    private fun openAppSettings() {
        val intent = android.content.Intent(
            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            android.net.Uri.fromParts("package", requireContext().packageName, null),
        )
        startActivity(intent)
    }

    override fun onResume() {
        super.onResume()
        // Re-check when returning from settings.
        if (PermissionManager.hasAllRequiredPermissions(requireContext()) &&
            findNavController().currentDestination?.id == R.id.splashFragment
        ) {
            goToHome()
        }
    }

    private fun goToHome() {
        if (findNavController().currentDestination?.id == R.id.splashFragment) {
            findNavController().navigate(R.id.action_splash_to_home)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
