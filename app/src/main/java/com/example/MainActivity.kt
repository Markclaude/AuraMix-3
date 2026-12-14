package com.example

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.scanner.AudioPermissions
import com.example.ui.AutoMixAppRoot
import com.example.ui.MainViewModel
import com.example.ui.theme.AuraMixTheme
import com.example.ui.theme.MoodAccentPalettes

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(Color.BLACK),
      navigationBarStyle = SystemBarStyle.dark(Color.BLACK),
    )

    setContent {
      val mainViewModel: MainViewModel = viewModel()
      val activeStyle by mainViewModel.activeAccentStyle.collectAsStateWithLifecycle()
      val activeAccent =
        remember(activeStyle) {
          MoodAccentPalettes.resolve(mood = activeStyle.second, genre = activeStyle.first)
        }

      AuraMixTheme(accentPalette = activeAccent) {
        var hasAskedPermission by remember { mutableStateOf(false) }
        var showSettingsFallback by remember { mutableStateOf(false) }

        val permissionLauncher =
          rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestMultiplePermissions()
          ) {
            mainViewModel.refreshPermissionState()
            val audioPerm = AudioPermissions.audioReadPermission
            val granted = AudioPermissions.hasAudioPermission(this)
            showSettingsFallback =
              !granted &&
                hasAskedPermission &&
                !ActivityCompat.shouldShowRequestPermissionRationale(this, audioPerm)
          }

        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner) {
          val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
              mainViewModel.refreshPermissionState()
              if (AudioPermissions.hasAudioPermission(this@MainActivity)) {
                showSettingsFallback = false
              }
            }
          }
          lifecycleOwner.lifecycle.addObserver(observer)
          onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        AutoMixAppRoot(
          viewModel = mainViewModel,
          showSettingsFallback = showSettingsFallback,
          onRequestAudioPermission = {
            hasAskedPermission = true
            val permissionsToRequest =
              buildList {
                  add(AudioPermissions.audioReadPermission)
                  if (
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                      !AudioPermissions.hasNotificationPermission(this@MainActivity)
                  ) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                  }
                }
                .toTypedArray()
            permissionLauncher.launch(permissionsToRequest)
          },
          onOpenAppSettings = {
            val intent =
              Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", packageName, null),
              )
            startActivity(intent)
          },
        )
      }
    }
  }
}
