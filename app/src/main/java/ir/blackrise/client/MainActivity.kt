package ir.blackrise.client

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLogger.install(this)
        VpnManager.init(this)
        val report = CrashLogger.consume(this)
        setContent {
            val store = remember { ConfigStore(this@MainActivity) }
            var themeIdx by remember { mutableStateOf(store.theme.coerceIn(0, Palettes.size - 1)) }
            BlackRiseTheme(Palettes[themeIdx]) {
                MainScreen(themeIdx) { themeIdx = it; store.theme = it }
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
