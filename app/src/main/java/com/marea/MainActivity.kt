package com.marea

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.marea.notifications.MareaNotificationRenderer
import com.marea.sensors.DeviceTiltProvider
import com.marea.ui.MareaAppRoot
import com.marea.ui.screen.MareaSheet
import com.marea.viewmodel.MareaViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: MareaViewModel by viewModels {
        viewModelFactory {
            initializer { MareaViewModel(application) }
        }
    }

    private lateinit var tiltProvider: DeviceTiltProvider

    /** Hoja pedida desde una notificación, con token para re-dispararla. */
    private var sheetRequest by mutableStateOf<Pair<MareaSheet, Long>?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(Color.Transparent.toArgb())
        )
        tiltProvider = DeviceTiltProvider(applicationContext)
        lifecycle.addObserver(tiltProvider)
        handleSheetIntent(intent)
        setContent {
            val request = sheetRequest
            MareaAppRoot(
                viewModel = viewModel,
                tiltProvider = tiltProvider.tiltProvider,
                initialSheet = request?.first,
                initialSheetToken = request?.second ?: 0L
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleSheetIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // Si un botón de notificación marcó un fijo pagado con la app en
        // segundo plano, el estado en memoria se refresca desde DataStore.
        viewModel.refreshFromStore()
    }

    private fun handleSheetIntent(intent: Intent?) {
        val sheet = when (intent?.getStringExtra(EXTRA_OPEN_SHEET)) {
            MareaNotificationRenderer.SHEET_REGISTER -> MareaSheet.REGISTER
            MareaNotificationRenderer.SHEET_FIXED_BILLS -> MareaSheet.FIXED_BILLS
            else -> null
        }
        if (sheet != null) {
            sheetRequest = sheet to System.currentTimeMillis()
            intent?.removeExtra(EXTRA_OPEN_SHEET)
        }
    }

    companion object {
        const val EXTRA_OPEN_SHEET = "extra_open_sheet"
    }
}
