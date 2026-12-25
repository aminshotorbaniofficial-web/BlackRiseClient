package ir.blackrise.client

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.app.KeyguardManager
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    private var locked by mutableStateOf(false)
    private var unlockShown = false
    private var stoppedAt = 0L

    private val unlock = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        unlockShown = false
        if (it.resultCode == RESULT_OK) locked = false else finish()
    }

    private fun lockWanted(): Boolean =
        UiPrefs(this).get("biometric") && getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

    private fun askUnlock() {
        if (unlockShown) return
        @Suppress("DEPRECATION")
        val i = getSystemService(KeyguardManager::class.java)?.createConfirmDeviceCredentialIntent("BlackRise", null)
        if (i == null) { locked = false; return }
        unlockShown = true
        unlock.launch(i)
    }

    override fun onStart() {
        super.onStart()
        if (locked) askUnlock()
        else if (stoppedAt > 0 && System.currentTimeMillis() - stoppedAt > 30_000 && lockWanted()) {
            locked = true
            askUnlock()
        }
    }

    override fun onStop() {
        super.onStop()
        if (!unlockShown) stoppedAt = System.currentTimeMillis()
    }

    private fun applySecure() {
        if (UiPrefs(this).get("secure")) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
    }

    private val secureListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == "secure") runOnUiThread { applySecure() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applySecure()
        getSharedPreferences("ui_prefs", MODE_PRIVATE).registerOnSharedPreferenceChangeListener(secureListener)
        locked = lockWanted()
        CrashLogger.install(this)
        VpnManager.init(this)
        val report = CrashLogger.consume(this)
        setContent {
            val store = remember { ConfigStore(this@MainActivity) }
            var themeIdx by remember { mutableStateOf(store.theme.coerceIn(0, Palettes.size - 1)) }
            BlackRiseTheme(Palettes[themeIdx]) {
                if (locked) {
                    androidx.compose.foundation.layout.Box(
                        androidx.compose.ui.Modifier.fillMaxSize().background(LocalPalette.current.bg)
                    )
                } else MainScreen(themeIdx) { themeIdx = it; store.theme = it }
                if (report != null) ReportDialog(report)
            }
        }
    }
}

@Composable
fun ReportDialog(report: String) {
    val context = LocalContext.current
    var show by remember { mutableStateOf(true) }
    if (!show) return
    AlertDialog(
        onDismissRequest = { show = false },
        containerColor = Color(0xFF141417),
        title = { Text("Crash report", color = Color.White) },
        text = {
            SelectionContainer {
                Text(
                    report,
                    color = Color(0xFFD4D4D8),
                    fontSize = 10.sp,
                    modifier = androidx.compose.ui.Modifier.verticalScroll(rememberScrollState())
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("crash", report))
            }) { Text("Copy", color = Color(0xFFF97316)) }
        },
        dismissButton = {
            TextButton(onClick = { show = false }) { Text("Close", color = Color.Gray) }
        }
    )
}
