package com.djaccesible.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.djaccesible.app.ui.booth.BoothScreen
import com.djaccesible.app.ui.normal.FeedbackOptions
import com.djaccesible.app.ui.normal.LibraryActions
import com.djaccesible.app.ui.normal.NormalScreen
import com.djaccesible.app.ui.theme.DjTheme

class MainActivity : ComponentActivity() {

    private val viewModel: DjViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DjTheme {
                val mixer by viewModel.mixerState.collectAsStateWithLifecycle()
                val ui by viewModel.ui.collectAsStateWithLifecycle()
                val engineInfo by viewModel.engineInfo.collectAsStateWithLifecycle()

                TrackScreenReader(viewModel::setScreenReaderActive)

                val permission = audioPermission()
                val launcher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission(),
                    viewModel::onPermissionResult,
                )
                val folderPicker = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocumentTree(),
                    viewModel::addRootFolder,
                )
                val libraryActions = remember {
                    LibraryActions(
                        onLoadTrack = viewModel::loadTrack,
                        onRequestPermission = { launcher.launch(permission) },
                        onOpenAllTracks = viewModel::openAllTracks,
                        onOpenFolder = viewModel::openFolder,
                        onGoUp = viewModel::goUp,
                        onAddFolder = { folderPicker.launch(null) },
                        onRemoveRoot = viewModel::removeRootFolder,
                    )
                }
                val context = LocalContext.current
                LaunchedEffect(Unit) {
                    val granted = ContextCompat.checkSelfPermission(context, permission) ==
                        PackageManager.PERMISSION_GRANTED
                    if (granted) viewModel.onPermissionResult(true)
                }

                when (ui.screen) {
                    Screen.NORMAL -> NormalScreen(
                        mixer = mixer,
                        ui = ui,
                        engineInfo = engineInfo,
                        phrases = viewModel.phrases,
                        onAction = viewModel::onAction,
                        onTabSelected = viewModel::setTab,
                        libraryActions = libraryActions,
                        feedbackOptions = FeedbackOptions(
                            settings = ui.feedback,
                            onVibrationChange = viewModel::setVibration,
                            onVoiceChange = viewModel::setVoice,
                            onTestVibration = viewModel::testNextVibration,
                        ),
                        onEnterBooth = { viewModel.setScreen(Screen.BOOTH) },
                    )
                    Screen.BOOTH -> BoothScreen(
                        mixer = mixer,
                        screenReaderActive = ui.screenReaderActive,
                        phrases = viewModel.phrases,
                        onAction = viewModel::onAction,
                        onExit = { viewModel.setScreen(Screen.NORMAL) },
                    )
                }
            }
        }
    }

    private fun audioPermission(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
}

/**
 * Detecta si hay un lector con exploración táctil (TalkBack, Jieshuo, SandFly…).
 * Se usa para mostrar el botón Salir en Modo Cabina y decidir quién dice las alertas.
 */
@Composable
private fun TrackScreenReader(onChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    DisposableEffect(context) {
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        onChange(am.isTouchExplorationEnabled)
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { onChange(it) }
        am.addTouchExplorationStateChangeListener(listener)
        onDispose { am.removeTouchExplorationStateChangeListener(listener) }
    }
}
