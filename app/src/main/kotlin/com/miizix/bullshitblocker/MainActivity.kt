package com.miizix.bullshitblocker

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.miizix.bullshitblocker.service.BlockerService
import com.miizix.bullshitblocker.service.ScreenAnalysis
import com.miizix.bullshitblocker.ui.BlockerTheme
import com.miizix.bullshitblocker.ui.MainScreen
import com.miizix.bullshitblocker.ui.MainUiState
import java.time.LocalDate
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The status bar always sits on the dark status banner.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))

        val store = (application as BlockerApp).store
        val uiState = combine(BlockerService.isRunning, store.blockedPlatforms, store.stats) { isRunning, blocked, stats ->
            MainUiState(isRunning, blocked, stats.countOn(LocalDate.now()), stats.total)
        }

        setContent {
            BlockerTheme {
                val state by uiState.collectAsStateWithLifecycle(initialValue = null)
                val analysis by ScreenAnalysis.state.collectAsStateWithLifecycle()
                state?.let {
                    MainScreen(
                        state = it,
                        analysis = analysis,
                        // The restriction on apps installed outside of a store came with Android 13.
                        showRestrictedSettingsHelp = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                        onOpenAccessibilitySettings = {
                            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        },
                        onOpenAppInfo = {
                            startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", packageName, null),
                                ),
                            )
                        },
                        onSetBlocked = { platform, isBlocked ->
                            lifecycleScope.launch { store.setBlocked(platform, isBlocked) }
                        },
                        onStartAnalysis = {
                            ScreenAnalysis.request()
                            moveTaskToBack(true)
                        },
                        onShareReport = ::share,
                        onDiscardReport = ScreenAnalysis::clear,
                    )
                }
            }
        }
    }

    private fun share(report: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report)
        startActivity(Intent.createChooser(send, null))
    }
}
