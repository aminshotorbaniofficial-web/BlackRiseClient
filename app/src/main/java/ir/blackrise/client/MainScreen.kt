package ir.blackrise.client

import android.Manifest
import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.SystemClock
import android.provider.Settings as AndroidSettings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

enum class Status { IDLE, CONNECTING, CONNECTED }

fun formatBytes(b: Long): String = when {
    b < 1024 -> "$b B"
    b < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", b / 1024.0)
    b < 1024L * 1024 * 1024 -> String.format(Locale.US, "%.1f MB", b / 1048576.0)
    else -> String.format(Locale.US, "%.2f GB", b / 1073741824.0)
}

fun formatDuration(s: Long): String =
    String.format(Locale.US, "%02d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)

@Composable
fun MainScreen(themeIndex: Int, onTheme: (Int) -> Unit) {
    val context = LocalContext.current
    val p = LocalPalette.current
    val store = remember { ConfigStore(context) }
    val scope = rememberCoroutineScope()

    var lang by remember { mutableStateOf(store.language) }
    var tab by remember { mutableStateOf(0) }
    val profiles = remember { mutableStateListOf<Profile>().also { it.addAll(store.load()) } }
    var selected by remember {
        mutableStateOf(store.selected.coerceIn(0, maxOf(0, profiles.size - 1)))
    }
    var status by remember {
        mutableStateOf(if (VpnController.isUp()) Status.CONNECTED else Status.IDLE)
    }
    var error by remember { mutableStateOf<String?>(null) }
    var rx by remember { mutableStateOf(0L) }
    var tx by remember { mutableStateOf(0L) }
    var seconds by remember { mutableStateOf(0L) }
    var showAdd by remember { mutableStateOf(false) }
    var core by remember { mutableStateOf(store.core) }
    var showLogs by remember { mutableStateOf(false) }

    fun t(key: String) = tr(lang, key)
    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

    fun addProfile(text: String): Boolean {
        if (VpnController.validate(text) != null) return false
        profiles.add(Profile(VpnController.defaultName(text), text))
        store.save(profiles)
        if (profiles.size == 1 || status == Status.IDLE) {
            selected = profiles.lastIndex
            store.selected = selected
        }
        return true
    }

    fun pasteFromClipboard() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val txt = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
        if (txt.isNullOrBlank()) { toast(t("paste_fail")); return }
        val candidates =
            if (txt.startsWith("[") || txt.startsWith("{")) listOf(txt)
            else txt.lines().map { it.trim() }.filter { it.isNotEmpty() }
        var added = 0
        candidates.forEach { if (addProfile(it)) added++ }
        if (added == 0) toast(t("paste_fail")) else { toast("${t("added")} ($added)"); error = null }
    }

    fun doConnect() {
        val prof = profiles.getOrNull(selected)
        if (prof == null) {
            error = t("no_servers")
            tab = 1
            return
        }
        status = Status.CONNECTING
        error = null
        scope.launch {
            val r = VpnController.connect(context, prof.config)
            status = if (r.isSuccess) Status.CONNECTED else Status.IDLE
            r.exceptionOrNull()?.let { error = it.message ?: it.toString() }
        }
    }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    val sbState by SingBoxVpnService.state.collectAsState()
    LaunchedEffect(sbState) {
        if (sbState == CoreState.IDLE && status == Status.CONNECTED && !VpnManager.isUp()) {
            status = Status.IDLE
        }
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) doConnect() else error = t("perm_denied")
    }

    fun onToggle() {
        when (status) {
            Status.CONNECTING -> {}
            Status.CONNECTED -> scope.launch {
                VpnController.disconnect(context)
                status = Status.IDLE
            }
            Status.IDLE -> {
                if (Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED
                ) {
                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                val intent = VpnService.prepare(context)
                if (intent != null) permLauncher.launch(intent) else doConnect()
            }
        }
    }

    LaunchedEffect(status) {
        if (status == Status.CONNECTED) {
            while (true) {
                VpnController.stats()?.let { rx = it.first; tx = it.second }
                delay(1000)
            }
        } else if (status == Status.IDLE) {
            rx = 0; tx = 0
        }
    }

    LaunchedEffect(status) {
        if (status == Status.CONNECTED) {
            val start = SystemClock.elapsedRealtime()
            while (true) {
                seconds = (SystemClock.elapsedRealtime() - start) / 1000
                delay(1000)
            }
        } else {
            seconds = 0
        }
    }

    CompositionLocalProvider(
        LocalLayoutDirection provides if (lang == "FA") LayoutDirection.Rtl else LayoutDirection.Ltr
    ) {
        Box(Modifier.fillMaxSize().background(p.bg)) {
            AnimatedBackdrop(status)

            Scaffold(
                containerColor = Color.Transparent,
                bottomBar = {
                    FloatingNav(
                        selected = tab,
                        items = listOf(
                            NavItem(Icons.Default.Home, t("home")),
                            NavItem(Icons.Default.Dns, t("servers")),
                            NavItem(Icons.Default.Settings, t("settings"))
                        ),
                        onSelect = { tab = it }
                    )
                }
            ) { padding ->
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(horizontal = 20.dp)
                ) {
                    TopBar(
                        status = status,
                        title = t("title"),
                        lang = lang,
                        onLang = {
                            val next = LANGS[(LANGS.indexOf(lang) + 1) % LANGS.size]
                            lang = next
                            store.language = next
                        }
                    )
                    Spacer(Modifier.height(12.dp))

                    AnimatedContent(
                        targetState = tab,
                        transitionSpec = { fadeIn(tween(260)) togetherWith fadeOut(tween(140)) },
                        label = "tab",
                        modifier = Modifier.weight(1f)
                    ) { current ->
                        when (current) {
                            0 -> HomeTab(
                                status = status,
                                profile = profiles.getOrNull(selected),
                                protocol = profiles.getOrNull(selected)
                                    ?.let { VpnController.protocolName(it.config) } ?: "—",
                                rx = rx, tx = tx, seconds = seconds, error = error,
                                t = ::t,
                                onToggle = ::onToggle,
                                onPickServer = { tab = 1 },
                                onAdd = { showAdd = true },
                                onPaste = ::pasteFromClipboard
                            )
                            1 -> ServersTab(
                                profiles = profiles,
                                selected = selected,
                                connected = status != Status.IDLE,
                                t = ::t,
                                onSelect = { selected = it; store.selected = it },
                                onDelete = { i ->
                                    if (status == Status.IDLE) {
                                        profiles.removeAt(i)
                                        store.save(profiles)
                                        selected = selected.coerceIn(0, maxOf(0, profiles.size - 1))
                                        store.selected = selected
                                    }
                                },
                                onAdd = { showAdd = true },
                                onPaste = ::pasteFromClipboard
                            )
                            else -> SettingsTab(
                                t = ::t,
                                lang = lang,
                                onLang = { lang = it; store.language = it },
                                themeIndex = themeIndex,
                                onTheme = onTheme,
                                core = core,
                                onCore = { core = it; store.core = it },
                                onLogs = { CoreLog.init(context); showLogs = true },
                                onOpenVpnSettings = {
                                    context.startActivity(Intent(AndroidSettings.ACTION_VPN_SETTINGS))
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showLogs) {
        LogDialog(onClose = { showLogs = false })
    }

    if (showAdd) {
        AddDialog(
            t = ::t,
            onDismiss = { showAdd = false },
            onSave = { prof ->
                profiles.add(prof)
                store.save(profiles)
                if (profiles.size == 1 || status == Status.IDLE) {
                    selected = profiles.lastIndex
                    store.selected = selected
                }
                showAdd = false
                error = null
            }
        )
    }
}

@Composable
private fun TopBar(status: Status, title: String, lang: String, onLang: () -> Unit) {
    val p = LocalPalette.current
    val on = status == Status.CONNECTED
    val pulse by rememberInfiniteTransition(label = "dot").animateFloat(
        initialValue = 0.35f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulse"
    )
    val dot by animateColorAsState(
        when (status) {
            Status.CONNECTED -> p.ok
            Status.CONNECTING -> p.accent2
            Status.IDLE -> p.bad
        }, tween(400), label = "dotColor"
    )
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Brush.linearGradient(listOf(p.accent, p.accent2))),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(title, color = p.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(dot.copy(alpha = if (on || status == Status.CONNECTING) pulse else 1f))
                    )
                }
            }
        }
        Box(
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(p.panel)
                .border(1.dp, p.line, RoundedCornerShape(12.dp))
                .clickable { onLang() }
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Text(lang, color = p.text, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
    }
}

@Composable
private fun HomeTab(
    status: Status,
    profile: Profile?,
    protocol: String,
    rx: Long,
    tx: Long,
    seconds: Long,
    error: String?,
    t: (String) -> String,
    onToggle: () -> Unit,
    onPickServer: () -> Unit,
    onAdd: () -> Unit,
    onPaste: () -> Unit
) {
    val p = LocalPalette.current
    val rxAnim by animateFloatAsState(rx.toFloat(), tween(800), label = "rx")
    val txAnim by animateFloatAsState(tx.toFloat(), tween(800), label = "tx")

    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Selected server pill
        GlassCard(
            Modifier.fillMaxWidth().clickable { onPickServer() },
            corner = 18.dp
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(t("server"), color = p.sub, fontSize = 11.sp)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        profile?.name ?: t("no_servers"),
                        color = p.text, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1
                    )
                }
                if (profile != null) ProtocolBadge(protocol)
                Spacer(Modifier.width(8.dp))
                Icon(Icons.Default.UnfoldMore, contentDescription = null, tint = p.sub, modifier = Modifier.size(20.dp))
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            ConnectOrb(status = status, onClick = onToggle)
        }

        AnimatedContent(
            targetState = status,
            transitionSpec = { fadeIn(tween(300)) togetherWith fadeOut(tween(150)) },
            label = "statusText"
        ) { s ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = when (s) {
                        Status.IDLE -> t("connect")
                        Status.CONNECTING -> t("connecting")
                        Status.CONNECTED -> t("connected")
                    },
                    color = if (s == Status.CONNECTED) p.accent else p.text,
                    fontWeight = FontWeight.Bold, fontSize = 18.sp, letterSpacing = 1.sp
                )
                if (s == Status.CONNECTED) {
                    Spacer(Modifier.height(4.dp))
                    Text(formatDuration(seconds), color = p.sub, fontSize = 14.sp)
                }
            }
        }

        AnimatedVisibility(visible = error != null) {
            Text(
                error ?: "", color = p.bad, fontSize = 12.sp, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 10.dp)
            )
        }

        Spacer(Modifier.height(20.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatCard(Modifier.weight(1f), Icons.Default.ArrowDownward, t("download"), formatBytes(rxAnim.toLong()), p.ok)
            StatCard(Modifier.weight(1f), Icons.Default.ArrowUpward, t("upload"), formatBytes(txAnim.toLong()), p.accent)
        }

        Spacer(Modifier.height(14.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            QuickAction(Modifier.weight(1f), Icons.Default.Add, t("add"), onAdd)
            QuickAction(Modifier.weight(1f), Icons.Default.ContentPaste, t("paste"), onPaste)
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun StatCard(
    modifier: Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    tint: Color
) {
    val p = LocalPalette.current
    GlassCard(modifier, corner = 18.dp) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(tint.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) { Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp)) }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(label, color = p.sub, fontSize = 11.sp)
                Text(value, color = p.text, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun QuickAction(
    modifier: Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    val p = LocalPalette.current
    Row(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(p.accent.copy(alpha = 0.12f))
            .border(1.dp, p.accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(vertical = 13.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, color = p.accent, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
    }
}

@Composable
private fun ServersTab(
    profiles: List<Profile>,
    selected: Int,
    connected: Boolean,
    t: (String) -> String,
    onSelect: (Int) -> Unit,
    onDelete: (Int) -> Unit,
    onAdd: () -> Unit,
    onPaste: () -> Unit
) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(t("servers"), color = p.text, fontWeight = FontWeight.Bold, fontSize = 22.sp)
            Text("${profiles.size}", color = p.sub, fontSize = 14.sp)
        }
        Spacer(Modifier.height(4.dp))
        Text(t("hint2"), color = p.sub, fontSize = 12.sp)
        Spacer(Modifier.height(14.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            QuickAction(Modifier.weight(1f), Icons.Default.Add, t("add"), onAdd)
            QuickAction(Modifier.weight(1f), Icons.Default.ContentPaste, t("paste"), onPaste)
        }
        Spacer(Modifier.height(16.dp))

        if (profiles.isEmpty()) {
            Column(
                Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    Modifier.size(96.dp).clip(CircleShape).background(p.accent.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Default.Dns, contentDescription = null, tint = p.accent, modifier = Modifier.size(44.dp)) }
                Spacer(Modifier.height(16.dp))
                Text(t("empty"), color = p.text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                itemsIndexed(profiles) { index, prof ->
                    val d = (index * 70).coerceAtMost(500)
                    AnimatedVisibility(
                        visibleState = remember { MutableTransitionState(false).apply { targetState = true } },
                        enter = fadeIn(tween(350, delayMillis = d)) +
                            slideInVertically(tween(350, delayMillis = d)) { it / 3 }
                    ) {
                        ServerCard(
                            profile = prof,
                            selected = index == selected,
                            enabled = !connected,
                            onClick = { onSelect(index) },
                            onDelete = { onDelete(index) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ServerCard(
    profile: Profile,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val p = LocalPalette.current
    val proto = VpnController.protocolName(profile.config)
    val c = protocolColor(proto, p)
    val border by animateColorAsState(if (selected) p.accent else p.line, tween(300), label = "cardBorder")
    val tint by animateColorAsState(
        if (selected) p.accent.copy(alpha = 0.08f) else Color.Transparent, tween(300), label = "cardTint"
    )
    Box(Modifier.fillMaxWidth().background(tint, RoundedCornerShape(20.dp))) {
        GlassCard(
            Modifier.fillMaxWidth().clickable(enabled = enabled) { onClick() },
            borderColor = border
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(42.dp).clip(CircleShape).background(c.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(proto.take(1), color = c, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(profile.name, color = p.text, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
                    Spacer(Modifier.height(4.dp))
                    ProtocolBadge(proto)
                }
                AnimatedVisibility(visible = selected, enter = scaleIn() + fadeIn(), exit = fadeOut()) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = p.accent, modifier = Modifier.size(22.dp))
                }
                IconButton(onClick = onDelete, enabled = enabled) {
                    Icon(Icons.Default.Delete, contentDescription = null, tint = p.sub)
                }
            }
        }
    }
}

@Composable
private fun SettingsTab(
    t: (String) -> String,
    lang: String,
    onLang: (String) -> Unit,
    themeIndex: Int,
    onTheme: (Int) -> Unit,
    core: String,
    onCore: (String) -> Unit,
    onLogs: () -> Unit,
    onOpenVpnSettings: () -> Unit
) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text(t("settings"), color = p.text, fontWeight = FontWeight.Bold, fontSize = 22.sp)
        Spacer(Modifier.height(18.dp))

        SectionTitle(t("theme"))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Palettes.forEachIndexed { idx, pal ->
                val sel = idx == themeIndex
                val ringColor by animateColorAsState(if (sel) p.text else Color.Transparent, tween(250), label = "swatch")
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier
                            .size(58.dp)
                            .border(3.dp, ringColor, CircleShape)
                            .padding(5.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(pal.accent, pal.accent2)))
                            .clickable { onTheme(idx) }
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(pal.name, color = if (sel) p.text else p.sub, fontSize = 11.sp)
                }
            }
        }

        Spacer(Modifier.height(22.dp))
        SectionTitle(t("language"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LANGS.forEach { l ->
                val sel = l == lang
                val bg by animateColorAsState(if (sel) p.accent else p.panel, tween(250), label = "langBg")
                Box(
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(bg)
                        .border(1.dp, if (sel) p.accent else p.line, RoundedCornerShape(12.dp))
                        .clickable { onLang(l) }
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    Text(l, color = if (sel) Color.White else p.text, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }

        Spacer(Modifier.height(22.dp))
        SectionTitle("Core")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("auto" to "Auto", "xray" to "Xray", "singbox" to "sing-box").forEach { (id, label) ->
                val sel = id == core
                val bg by animateColorAsState(if (sel) p.accent else p.panel, tween(250), label = "coreBg")
                Box(
                    Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(bg)
                        .border(1.dp, if (sel) p.accent else p.line, RoundedCornerShape(12.dp))
                        .clickable { onCore(id) }
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    Text(label, color = if (sel) Color.White else p.text, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Auto picks the best engine per config: Xray (light, independent tun2socks) for VLESS/VMess/Trojan, sing-box for Hysteria2. Applies on next connect.",
            color = p.sub, fontSize = 11.sp
        )
        Spacer(Modifier.height(10.dp))
        InfoRow("Engines", "Xray + tun2socks, sing-box, WireGuard")
        Spacer(Modifier.height(8.dp))
        GlassCard(Modifier.fillMaxWidth().clickable { onLogs() }, corner = 16.dp) {
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Core logs", color = p.text, fontSize = 14.sp)
                Text("View / copy", color = p.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(8.dp))
        InfoRow("Version", "1.0.0")

        Spacer(Modifier.height(18.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .border(1.dp, p.accent.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                .clickable { onOpenVpnSettings() }
                .padding(vertical = 14.dp, horizontal = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(t("vpn_settings"), color = p.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun LogDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    var text by remember { mutableStateOf(CoreLog.dump()) }
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = Color(0xFF141417),
        title = { Text("Core logs", color = Color.White) },
        text = {
            androidx.compose.foundation.text.selection.SelectionContainer {
                Text(
                    text.takeLast(12_000),
                    color = Color(0xFFD4D4D8),
                    fontSize = 9.sp,
                    modifier = Modifier.verticalScroll(rememberScrollState())
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("logs", CoreLog.dump()))
            }) { Text("Copy all", color = Color(0xFFF97316)) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { CoreLog.clear(); text = CoreLog.dump() }) { Text("Clear", color = Color.Gray) }
                TextButton(onClick = { text = CoreLog.dump() }) { Text("Refresh", color = Color.Gray) }
                TextButton(onClick = onClose) { Text("Close", color = Color.Gray) }
            }
        }
    )
}

@Composable
private fun SectionTitle(text: String) {
    val p = LocalPalette.current
    Text(text.uppercase(), color = p.sub, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
    Spacer(Modifier.height(10.dp))
}

@Composable
private fun InfoRow(k: String, v: String) {
    val p = LocalPalette.current
    GlassCard(Modifier.fillMaxWidth(), corner = 16.dp) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(k, color = p.text, fontSize = 14.sp)
            Text(v, color = p.sub, fontSize = 14.sp)
        }
    }
}

@Composable
private fun AddDialog(
    t: (String) -> String,
    onDismiss: () -> Unit,
    onSave: (Profile) -> Unit
) {
    val context = LocalContext.current
    val p = LocalPalette.current
    var name by remember { mutableStateOf("") }
    var cfg by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (text != null) cfg = text
            if (name.isBlank()) {
                name = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: ""
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.panel,
        shape = RoundedCornerShape(24.dp),
        title = { Text(t("add"), color = p.text, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { Text(t("name")) }, singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = cfg, onValueChange = { cfg = it },
                    label = { Text(t("link_label")) },
                    minLines = 5, maxLines = 10,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                TextButton(onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val txt = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                    if (!txt.isNullOrBlank()) cfg = txt.trim()
                }) { Text(t("paste"), color = p.accent) }
                TextButton(onClick = { picker.launch(arrayOf("*/*")) }) {
                    Text(t("import_file"), color = p.accent)
                }
                if (err != null) Text(err!!, color = p.bad, fontSize = 12.sp)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val text = cfg.trim()
                    val problem = VpnController.validate(text)
                    if (problem != null) {
                        err = "${t("invalid")}: $problem"
                    } else {
                        onSave(Profile(name.ifBlank { VpnController.defaultName(text) }, text))
                    }
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = Color.White)
            ) { Text(t("save")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(t("cancel"), color = p.sub) }
        }
    )
}
