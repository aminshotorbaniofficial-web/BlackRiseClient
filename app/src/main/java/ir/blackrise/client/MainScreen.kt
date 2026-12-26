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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

private val DNS_NAMES = mapOf("cloudflare" to "Cloudflare", "google" to "Google", "quad9" to "Quad9", "adguard" to "AdGuard")

private val EaseCss = CubicBezierEasing(.25f, .1f, .25f, 1f)

@Composable
fun MainScreen(themeIndex: Int, onTheme: (Int) -> Unit) {
    val context = LocalContext.current
    val p = LocalPalette.current
    val store = remember { ConfigStore(context) }
    val ui = remember { UiPrefs(context) }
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
    var deleteIdx by remember { mutableStateOf<Int?>(null) }
    var editIdx by remember { mutableStateOf<Int?>(null) }
    var query by remember { mutableStateOf("") }
    val routing = remember { AppRouting(context) }
    val subs = remember { mutableStateListOf<Sub>().also { it.addAll(store.loadSubs()) } }
    var autoHours by remember { mutableStateOf(store.autoHours) }
    var showSubs by remember { mutableStateOf(false) }
    var showBackup by remember { mutableStateOf(false) }
    var domStrat by remember { mutableStateOf(ui.str("domstrat", "auto")) }
    var pingMs by remember { mutableStateOf(ui.str("pingms", "3000")) }
    var totRx by remember { mutableStateOf(ui.str("totRx", "0").toLongOrNull() ?: 0L) }
    var totTx by remember { mutableStateOf(ui.str("totTx", "0").toLongOrNull() ?: 0L) }
    var memText by remember { mutableStateOf("") }
    var testResult by remember { mutableStateOf<String?>(null) }
    var showAbout by remember { mutableStateOf(false) }
    var dnsId by remember { mutableStateOf(ui.str("dns", "cloudflare")) }
    var mtu by remember { mutableStateOf(ui.str("mtu", "1500")) }
    var toastText by remember { mutableStateOf("") }
    var toastOn by remember { mutableStateOf(false) }
    var toastSeq by remember { mutableStateOf(0) }

    fun t(key: String) = tr(lang, key)
    fun toast(msg: String) { toastText = msg; toastOn = true; toastSeq++ }

    LaunchedEffect(toastSeq) {
        if (toastSeq > 0) { delay(1500); toastOn = false }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            val ok = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(Backup.export(context).toByteArray()) }
            }.isSuccess
            toast(if (ok) "Backup saved" else "Backup failed")
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val r = runCatching {
                val txt = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
                Backup.import(context, txt)
            }
            if (r.isSuccess) (context as? Activity)?.recreate() else toast((if (lang == "FA") "بازیابی ناموفق: " else "Restore failed: ") + r.exceptionOrNull()?.message)
        }
    }
    var subBusy by remember { mutableStateOf(false) }
    var rMode by remember { mutableStateOf(routing.mode) }
    var rApps by remember { mutableStateOf(routing.packages) }
    var showApps by remember { mutableStateOf(false) }
    val pings = remember { mutableStateMapOf<String, Int>() }   // -1 testing, -2 n/a, else ms
    val flags = remember {
        mutableStateMapOf<String, Boolean>().also { m -> UiPrefs.DEFAULTS.keys.forEach { m[it] = ui.get(it) } }
    }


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

    fun applyLinks(sub: Sub, links: List<String>) {
        val cur = profiles.getOrNull(selected)?.config
        profiles.removeAll { it.sub == sub.url }
        links.forEach { profiles.add(Profile(VpnController.defaultName(it), it, sub.url)) }
        store.save(profiles)
        val idx = profiles.indexOfFirst { it.config == cur }
        selected = if (idx >= 0) idx else selected.coerceIn(0, maxOf(0, profiles.size - 1))
        store.selected = selected
    }

    suspend fun refreshSub(sub: Sub, quiet: Boolean = false) {
        val r = withContext(Dispatchers.IO) { runCatching { SubFetcher.fetchFull(sub.url) } }
        r.onSuccess { res ->
            val links = res.links
            if (links.isEmpty()) { if (!quiet) toast("No valid servers in subscription"); return }
            applyLinks(sub, links)
            val i = subs.indexOfFirst { it.url == sub.url }
            if (i >= 0) subs[i] = sub.copy(updated = System.currentTimeMillis(), count = links.size, used = res.used, total = res.total, expire = res.expire)
            store.saveSubs(subs)
            if (!quiet) toast("${sub.name}: ${links.size} ${if (lang == "FA") "سرور" else "servers"}")
        }.onFailure { if (!quiet) toast((if (lang == "FA") "به‌روزرسانی ناموفق: " else "Update failed: ") + (it.message ?: it.toString())) }
    }

    fun addSubscription(url: String) {
        if (subs.any { it.url == url }) { toast("Already added"); return }
        val sub = Sub(SubFetcher.nameOf(url), url)
        subs.add(sub)
        store.saveSubs(subs)
        scope.launch {
            subBusy = true
            refreshSub(sub)
            subBusy = false
        }
    }

    fun importText(txt: String?) {
        val tx0 = txt?.trim()
        if (tx0.isNullOrBlank()) { toast(t("paste_fail")); return }
        val candidates =
            if (tx0.startsWith("[") || tx0.startsWith("{")) listOf(tx0)
            else tx0.lines().map { it.trim() }.filter { it.isNotEmpty() }
        var added = 0
        var subAdded = false
        candidates.forEach {
            if (it.startsWith("http://") || it.startsWith("https://")) { addSubscription(it); subAdded = true }
            else if (addProfile(it)) added++
        }
        if (added == 0 && !subAdded) toast(t("paste_fail"))
        else if (added > 0) { toast("${t("added")} ($added)"); error = null }
    }

    fun pasteFromClipboard() {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        importText(cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString())
    }

    val qrLauncher = rememberLauncherForActivityResult(
        com.journeyapps.barcodescanner.ScanContract()
    ) { res -> if (res.contents != null) importText(res.contents) }

    fun scanQr() {
        qrLauncher.launch(
            com.journeyapps.barcodescanner.ScanOptions()
                .setDesiredBarcodeFormats(com.journeyapps.barcodescanner.ScanOptions.QR_CODE)
                .setBeepEnabled(false)
                .setCaptureActivity(PortraitCaptureActivity::class.java)
                .setOrientationLocked(false)
                .setPrompt("")
        )
    }

    fun runPing() {
        val list = profiles.toList()
        list.forEach { pings[it.config] = -1 }
        list.forEach { pf ->
            scope.launch {
                val ms = withContext(Dispatchers.IO) { Ping.ms(context, pf.config) }
                pings[pf.config] = ms ?: -2
            }
        }
    }

    fun pickBest() {
        val list = profiles.toList()
        if (list.isEmpty()) { toast(t("nosrv")); return }
        toast("Finding the fastest server…")
        list.forEach { pings[it.config] = -1 }
        scope.launch {
            val res = list.map { pf -> async(Dispatchers.IO) { pf to Ping.ms(context, pf.config) } }.awaitAll()
            res.forEach { (pf, ms) -> pings[pf.config] = ms ?: -2 }
            val best = res.filter { it.second != null }.minByOrNull { it.second ?: Int.MAX_VALUE }
            if (best == null) { toast("No server responded"); return@launch }
            val idx = profiles.indexOfFirst { it.config == best.first.config }
            if (idx >= 0) { selected = idx; store.selected = idx }
            toast("${best.first.name} · ${best.second} ms")
        }
    }

    LaunchedEffect(tab, profiles.size) { if (tab == 1) runPing() }

    LaunchedEffect(Unit) {
        if (autoHours > 0 && status == Status.IDLE) {
            val limit = autoHours * 3600_000L
            subs.toList().forEach {
                if (System.currentTimeMillis() - it.updated > limit) refreshSub(it, quiet = true)
            }
        }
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
        VpnController.userStopped = false
        VpnController.lastConfig = prof.config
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
            SingBoxVpnService.lastError?.let { error = it }
        }
        // Tunnel came back by itself (auto-reconnect)
        if (sbState == CoreState.CONNECTED && status == Status.IDLE) {
            status = Status.CONNECTED
            error = null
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
            if (!(flags["clearstats"] ?: false) && (rx > 0 || tx > 0)) {
                totRx += rx; totTx += tx
                ui.setStr("totRx", totRx.toString()); ui.setStr("totTx", totTx.toString())
            }
            rx = 0; tx = 0
        }
    }

    LaunchedEffect(flags["mem"]) {
        if (flags["mem"] == true) {
            while (true) {
                memText = withContext(Dispatchers.IO) { MemInfo.read(context) }
                delay(2000)
            }
        } else memText = ""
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
        LocalLayoutDirection provides if (lang == "FA") LayoutDirection.Rtl else LayoutDirection.Ltr,
        LocalAppFont provides if (lang == "FA") VazirFamily else InterFamily,
        LocalLang provides lang
    ) {
        Box(Modifier.fillMaxSize().background(p.bg)) {
            AnimatedBackdrop(status)

            Column(Modifier.fillMaxSize()) {
                TopBar(
                    status = status,
                    label = when (status) {
                        Status.CONNECTED -> t("conn")
                        Status.CONNECTING -> t("connc")
                        Status.IDLE -> t("disc")
                    },
                    onLang = {
                        val next = LANGS[(LANGS.indexOf(lang) + 1) % LANGS.size]
                        lang = next
                        store.language = next
                    }
                )

                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 10.dp)
                ) {
                    when (tab) {
                        0 -> HomeTab(
                            status = status,
                            profile = profiles.getOrNull(selected),
                            rx = if (flags["clearstats"] == true) rx else rx + totRx,
                            tx = if (flags["clearstats"] == true) tx else tx + totTx,
                            seconds = seconds, error = error, memText = memText,
                            t = ::t,
                            onToggle = ::onToggle,
                            onPickServer = { tab = 1 },
                            onAdd = { showAdd = true },
                            onPaste = ::pasteFromClipboard,
                            onQr = ::scanQr
                        )
                        1 -> ServersTab(
                            profiles = profiles,
                            selected = selected,
                            connected = status != Status.IDLE,
                            pings = pings,
                            providers = subs.size,
                            subs = subs.toList(),
                            query = query,
                            onQuery = { query = it },
                            t = ::t,
                            onSelect = { selected = it; store.selected = it },
                            onLongPress = { if (status == Status.IDLE) deleteIdx = it },
                            onRefresh = { runPing() },
                            onBest = ::pickBest,
                            onAdd = { showAdd = true },
                            onPaste = ::pasteFromClipboard,
                            onQr = ::scanQr
                        )
                        else -> SettingsTab(
                            t = ::t,
                            lang = lang,
                            onLang = { lang = it; store.language = it },
                            themeIndex = themeIndex,
                            onTheme = onTheme,
                            core = core,
                            onCore = { core = it; store.core = it },
                            flags = flags,
                            dnsName = DNS_NAMES[dnsId] ?: "Cloudflare",
                            mtu = mtu,
                            onDns = {
                                val ids = AppRouting.DNS.keys.toList()
                                dnsId = ids[(ids.indexOf(dnsId) + 1) % ids.size]
                                ui.setStr("dns", dnsId)
                                toast("Applies on next connect")
                            },
                            onMtu = {
                                mtu = when (mtu) { "1280" -> "1400"; "1400" -> "1500"; else -> "1280" }
                                ui.setStr("mtu", mtu)
                                toast("Applies on next connect")
                            },
                            onBackup = { showBackup = true },
                            domStratName = when (domStrat) { "secure" -> "Secure DNS first"; "system" -> "System only"; else -> "Auto" },
                            onDomStrat = {
                                domStrat = when (domStrat) { "auto" -> "secure"; "secure" -> "system"; else -> "auto" }
                                ui.setStr("domstrat", domStrat)
                            },
                            pingMs = pingMs,
                            onPingMs = {
                                pingMs = when (pingMs) { "1500" -> "3000"; "3000" -> "5000"; else -> "1500" }
                                ui.setStr("pingms", pingMs)
                            },
                            onRate = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=${context.packageName}"))
                                    )
                                }.onFailure { toast("Not on the store yet") }
                            },
                            onTest = {
                                testResult = "Testing…"
                                scope.launch { testResult = withContext(Dispatchers.IO) { ConnTest.report(context) } }
                            },
                            onAbout = { showAbout = true },
                            onUpdate = {
                                toast("Checking for updates…")
                                scope.launch {
                                    val r = withContext(Dispatchers.IO) { runCatching { UpdateCheck.latest() } }
                                    val cur = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "0"
                                    r.onSuccess {
                                        if (UpdateCheck.isNewer(it.version, cur)) {
                                            toast((if (lang == "FA") "نسخهٔ جدید: " else "New version: ") + it.version)
                                            runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(it.url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                        } else toast("You are up to date")
                                    }.onFailure { toast("Update check failed") }
                                }
                            },
                            subCount = subs.size,
                            autoHours = autoHours,
                            onSubs = { showSubs = true },
                            onAutoHours = {
                                autoHours = when (autoHours) { 6 -> 12; 12 -> 24; 24 -> 0; else -> 6 }
                                store.autoHours = autoHours
                            },
                            routeMode = rMode,
                            routeCount = rApps.size,
                            onRouteMode = {
                                rMode = it; routing.mode = it
                                toast("Applies on next connect")
                            },
                            onManageApps = { showApps = true },
                            onFlag = { k, v -> flags[k] = v; ui.set(k, v) },
                            onReset = {
                                ui.reset()
                                UiPrefs.DEFAULTS.forEach { (k, v) -> flags[k] = v }
                                toast("Reset settings")
                            },
                            onToast = { toast(it) },
                            onLogs = { CoreLog.init(context); showLogs = true },
                            onOpenVpnSettings = {
                                context.startActivity(Intent(AndroidSettings.ACTION_VPN_SETTINGS))
                            }
                        )
                    }
                }

                BottomNav(
                    selected = tab,
                    items = listOf(
                        NavItem(Icons24.house, t("home")),
                        NavItem(Icons24.apps, t("servers")),
                        NavItem(Icons24.tune, t("settings"))
                    ),
                    onSelect = { tab = it }
                )
            }

            // .toast
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                AnimatedVisibility(
                    visible = toastOn,
                    enter = fadeIn(tween(300)) + slideInVertically(tween(300)) { 20 },
                    exit = fadeOut(tween(300)),
                    modifier = Modifier.padding(bottom = 98.dp)
                ) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(p.text)
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                    ) { Txt(toastText, p.bg, 12f, FontWeight.Bold) }
                }
            }
        }

    if (showLogs) LogDialog(onClose = { showLogs = false })

    if (showSubs) {
        SubsDialog(
            subs = subs,
            busy = subBusy,
            onAdd = { addSubscription(it) },
            onRefresh = { sub -> scope.launch { subBusy = true; refreshSub(sub); subBusy = false } },
            onDelete = { sub ->
                subs.removeAll { it.url == sub.url }
                store.saveSubs(subs)
                if (status == Status.IDLE) {
                    profiles.removeAll { it.sub == sub.url }
                    store.save(profiles)
                    selected = selected.coerceIn(0, maxOf(0, profiles.size - 1))
                    store.selected = selected
                }
            },
            onDismiss = { showSubs = false }
        )
    }

    testResult?.let { res ->
        val p2 = LocalPalette.current
        AlertDialog(
            onDismissRequest = { testResult = null },
            containerColor = p2.panel,
            shape = RoundedCornerShape(24.dp),
            title = { AText("Connection test", color = p2.text, fontWeight = FontWeight.Bold) },
            text = { AText(res, color = p2.sub, fontSize = 13.sp) },
            confirmButton = { TextButton(onClick = { testResult = null }) { AText("Close", color = p2.accent) } }
        )
    }

    var showWelcome by remember { mutableStateOf(UiPrefs(context).str("welcomed", "0") != "1" && profiles.isEmpty()) }
    if (showWelcome) {
        WelcomeDialog(LocalPalette.current, store.language == "FA") { addNow ->
            UiPrefs(context).setStr("welcomed", "1")
            showWelcome = false
            if (addNow) showAdd = true
        }
    }

    if (showAbout) {
        val p2 = LocalPalette.current
        val ver = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "1.0" }
        AlertDialog(
            onDismissRequest = { showAbout = false },
            containerColor = p2.panel,
            shape = RoundedCornerShape(24.dp),
            title = { AText("BlackRise $ver", color = p2.text, fontWeight = FontWeight.Bold) },
            text = {
                androidx.compose.foundation.layout.Column {
                    AText(
                        "Cores: Xray-core v26.11.9 (VLESS / VMess / Trojan), sing-box 1.10.2 (Hysteria2), WireGuard.\n" +
                            "Tunnel: hev-socks5-tunnel (tun2socks).\n\nOpen-source components keep their own licences.",
                        color = p2.sub, fontSize = 13.sp
                    )
                    MadeWithLove(p2, store.language == "FA")
                }
            },
            confirmButton = { TextButton(onClick = { showAbout = false }) { AText("Close", color = p2.accent) } }
        )
    }

    if (showBackup) {
        val p2 = LocalPalette.current
        AlertDialog(
            onDismissRequest = { showBackup = false },
            containerColor = p2.panel,
            shape = RoundedCornerShape(24.dp),
            title = { AText("Backup & restore", color = p2.text, fontWeight = FontWeight.Bold) },
            text = { AText("Servers, subscriptions and settings in one JSON file. Keep it private: it contains your server credentials.", color = p2.sub, fontSize = 13.sp) },
            confirmButton = {
                TextButton(onClick = { showBackup = false; exportLauncher.launch("blackrise-backup.json") }) {
                    AText("Export", color = p2.accent, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBackup = false; importLauncher.launch(arrayOf("*/*")) }) {
                    AText("Restore", color = p2.sub)
                }
            }
        )
    }

    if (showApps) {
        AppPickerDialog(
            initial = rApps,
            onDismiss = { showApps = false },
            onSave = { rApps = it; routing.packages = it; showApps = false; toast("Applies on next connect") }
        )
    }

    deleteIdx?.let { idx ->
        AlertDialog(
            onDismissRequest = { deleteIdx = null },
            containerColor = p.panel,
            shape = RoundedCornerShape(24.dp),
            title = { AText(t("del_title"), color = p.text, fontWeight = FontWeight.Bold) },
            text = { AText(profiles.getOrNull(idx)?.name ?: "", color = p.sub) },
            confirmButton = {
                Row {
                    TextButton(onClick = { editIdx = idx; deleteIdx = null }) {
                        AText("Edit", color = p.accent, fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = {
                        if (idx in profiles.indices && status == Status.IDLE) {
                            profiles.removeAt(idx)
                            store.save(profiles)
                            selected = selected.coerceIn(0, maxOf(0, profiles.size - 1))
                            store.selected = selected
                        }
                        deleteIdx = null
                    }) { AText(t("delete"), color = p.bad, fontWeight = FontWeight.Bold) }
                }
            },
            dismissButton = { TextButton(onClick = { deleteIdx = null }) { AText(t("cancel"), color = p.sub) } }
        )
    }

    editIdx?.let { idx ->
        val cur = profiles.getOrNull(idx)
        if (cur == null) editIdx = null else EditServerDialog(
            initial = cur,
            onDismiss = { editIdx = null },
            onSave = { np ->
                if (status == Status.IDLE && idx in profiles.indices) {
                    profiles[idx] = np
                    store.save(profiles)
                    if (idx == selected) VpnController.lastConfig = np.config
                }
                editIdx = null
            }
        )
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
}

// ---------------------------------------------------------------- top bar (.top)

@Composable
private fun TopBar(status: Status, label: String, onLang: () -> Unit) {
    val p = LocalPalette.current
    val dotColor by animateColorAsState(
        when (status) {
            Status.CONNECTED -> p.ok
            Status.CONNECTING -> p.accent2
            Status.IDLE -> p.bad
        }, tween(400), label = "dotColor"
    )
    val dotAlpha = if (status == Status.IDLE) 1f else {
        val pulse by rememberInfiniteTransition(label = "dot").animateFloat(
            0.3f, 1f,
            infiniteRepeatable(
                tween(if (status == Status.CONNECTED) 1000 else 600, easing = EaseCss),
                RepeatMode.Reverse
            ),
            label = "pulse"
        )
        pulse
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Txt("BLACKRISE", p.accent, 21f, FontWeight.ExtraBold, 0.5f, modifier = Modifier.alignByBaseline())
                Txt("v1.0", p.sub, 11f, FontWeight.Medium, modifier = Modifier.alignByBaseline())
            }
            Row(
                Modifier.padding(top = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(dotColor.copy(alpha = dotAlpha)))
                Txt(label.uppercase(), p.sub, 10.5f, FontWeight.SemiBold, 0.5f)
            }
        }
        Box(
            Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(p.panel)
                .border(1.dp, p.line, RoundedCornerShape(13.dp))
                .clickable { onLang() },
            contentAlignment = Alignment.Center
        ) { SvgIcon(Icons24.globe, 18.dp, p.text, 1.8f) }
    }
}

// ---------------------------------------------------------------- home

@Composable
private fun HomeTab(
    status: Status,
    profile: Profile?,
    rx: Long,
    tx: Long,
    seconds: Long,
    error: String?,
    memText: String,
    t: (String) -> String,
    onToggle: () -> Unit,
    onPickServer: () -> Unit,
    onAdd: () -> Unit,
    onPaste: () -> Unit,
    onQr: () -> Unit
) {
    val p = LocalPalette.current
    val statusColor by animateColorAsState(if (status == Status.CONNECTED) p.accent else p.text, tween(400), label = "stc")

    Column(Modifier.fillMaxSize()) {
        // .pill
        GlassCard(Modifier.fillMaxWidth().clickable { onPickServer() }) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Txt(t("server").uppercase(), p.sub, 11f, FontWeight.SemiBold, 0.4f)
                    Txt(profile?.name ?: t("nosrv"), p.text, 15f, FontWeight.Bold)
                }
                if (profile != null) ProtocolBadge(VpnController.protocolName(profile.config))
                SvgIcon(Icons24.chev, 16.dp, p.sub, 2f)
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            ConnectOrb(status = status, onClick = onToggle)
        }

        Txt(
            when (status) {
                Status.IDLE -> t("connect")
                Status.CONNECTING -> t("connecting")
                Status.CONNECTED -> t("connected")
            },
            statusColor, 17f, FontWeight.Bold, 0.3f, TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Box(Modifier.fillMaxWidth().padding(top = 3.dp).height(20.dp), contentAlignment = Alignment.Center) {
            if (status == Status.CONNECTED) Txt(formatDuration(seconds), p.sub, 13f, tnum = true)
        }

        if (memText.isNotEmpty()) {
            Txt(memText, p.sub, 11f, align = TextAlign.Center, tnum = true, modifier = Modifier.fillMaxWidth().padding(top = 2.dp))
        }

        if (error != null) {
            Txt(error, p.bad, 12f, align = TextAlign.Center, maxLines = 4, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
        }

        Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard(Modifier.weight(1f), Icons24.down, t("download"), formatBytes(rx), p.ok)
            StatCard(Modifier.weight(1f), Icons24.up, t("upload"), formatBytes(tx), p.accent)
        }

        ActionRow(t, onAdd, onPaste, onQr)
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun StatCard(modifier: Modifier, icon: List<String>, label: String, value: String, k: Color) {
    val p = LocalPalette.current
    GlassCard(modifier) {
        Row(
            Modifier.padding(13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                Modifier.size(34.dp).clip(RoundedCornerShape(12.dp)).background(k.a(0.15f)),
                contentAlignment = Alignment.Center
            ) { SvgIcon(icon, 16.dp, k, 2.2f) }
            Column {
                Txt(label, p.sub, 10.5f, FontWeight.SemiBold)
                Txt(value, p.text, 14f, FontWeight.Bold, tnum = true)
            }
        }
    }
}

@Composable
private fun ActionRow(t: (String) -> String, onAdd: () -> Unit, onPaste: () -> Unit, onQr: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        QA(Modifier.weight(1f), Icons24.add, t("add"), true, onAdd)
        QA(Modifier.weight(1f), Icons24.paste, t("paste"), false, onPaste)
        QA(Modifier.width(48.dp), Icons24.qr, null, false, onQr)
    }
}

@Composable
private fun QA(modifier: Modifier, icon: List<String>, label: String?, primary: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(16.dp)
    val fg = if (primary) p.accentText else p.text
    Row(
        modifier
            .clip(shape)
            .background(if (primary) p.accent else p.panel)
            .border(1.dp, if (primary) p.accent else p.line, shape)
            .clickable { onClick() }
            .padding(vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SvgIcon(icon, 16.dp, fg, 2f)
        if (label != null) Txt(label, fg, 13f, FontWeight.Bold)
    }
}

// ---------------------------------------------------------------- servers

@Composable
private fun ServersTab(
    profiles: List<Profile>,
    selected: Int,
    connected: Boolean,
    pings: Map<String, Int>,
    providers: Int,
    subs: List<Sub>,
    query: String,
    onQuery: (String) -> Unit,
    t: (String) -> String,
    onSelect: (Int) -> Unit,
    onLongPress: (Int) -> Unit,
    onRefresh: () -> Unit,
    onBest: () -> Unit,
    onAdd: () -> Unit,
    onPaste: () -> Unit,
    onQr: () -> Unit
) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
            Column {
                Txt(t("servers"), p.text, 21f, FontWeight.ExtraBold, modifier = Modifier.padding(top = 4.dp, bottom = 2.dp))
                Txt(if (LocalLang.current == "FA") "${profiles.size} · $providers ارائه‌دهنده" else "${profiles.size} · $providers provider" + if (providers == 1) "" else "s", p.sub, 12f)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconBtn(Icons24.bolt, false, onBest)
                IconBtn(Icons24.refresh, false, onRefresh)
                IconBtn(Icons24.add, true, onAdd)
            }
        }

        // .search
        val sShape = RoundedCornerShape(16.dp)
        Row(
            Modifier
                .padding(top = 12.dp, bottom = 14.dp)
                .fillMaxWidth()
                .clip(sShape)
                .background(p.panel)
                .border(1.dp, p.line, sShape)
                .padding(horizontal = 15.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SvgIcon(Icons24.search, 16.dp, p.sub, 2f)
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Txt(t("search"), p.sub, 13.5f, FontWeight.Medium)
                BasicTextField(
                    value = query,
                    onValueChange = onQuery,
                    singleLine = true,
                    textStyle = TextStyle(color = p.text, fontSize = 13.5.sp, fontWeight = FontWeight.Medium),
                    cursorBrush = SolidColor(p.accent),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        val q = query.trim().lowercase()
        val shown = profiles.mapIndexed { i, pf -> i to pf }.filter { (_, pf) ->
            q.isEmpty() || (pf.name + VpnController.protocolName(pf.config)).lowercase().contains(q)
        }

        if (shown.isEmpty()) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 30.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SvgIcon(Icons24.folder, 72.dp, p.line, 1.4f, fill = p.panelAlt)
                Txt(t("nosrv"), p.text, 15f, FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
                Txt(t("nosrvsub"), p.sub, 12f, align = TextAlign.Center, maxLines = 2)
            }
        } else {
            val groups = shown.groupBy { it.second.sub }
            var j = 0
            groups.forEach { (subUrl, items) ->
                if (groups.size > 1 || subUrl != "") {
                    val sub = subs.firstOrNull { it.url == subUrl }
                    SubHeader(
                        title = if (subUrl == "") "Manual" else (sub?.name ?: SubFetcher.nameOf(subUrl)),
                        count = items.size, sub = sub
                    )
                }
                items.forEach { (i, pf) ->
                    val d = (j++) * 60
                    AnimatedVisibility(
                        visibleState = remember(pf.config) { MutableTransitionState(false).apply { targetState = true } },
                        enter = fadeIn(tween(350, delayMillis = d)) +
                            slideInVertically(tween(350, delayMillis = d)) { 12 }
                    ) {
                        ServerCard(
                            profile = pf,
                            index = i,
                            selected = i == selected,
                            enabled = !connected,
                            ping = pings[pf.config],
                            onClick = { onSelect(i) },
                            onLongPress = { onLongPress(i) }
                        )
                    }
                }
            }
            Txt(t("del_hint"), p.sub, 11f, modifier = Modifier.padding(top = 2.dp, bottom = 2.dp))
        }

        ActionRow(t, onAdd, onPaste, onQr)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun IconBtn(icon: List<String>, primary: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .size(38.dp)
            .clip(shape)
            .background(if (primary) p.accent else p.panel)
            .border(1.dp, if (primary) p.accent else p.line, shape)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) { SvgIcon(icon, 16.dp, if (primary) p.accentText else p.text, 2f) }
}

@Composable
private fun ServerCard(
    profile: Profile,
    index: Int,
    selected: Boolean,
    enabled: Boolean,
    ping: Int?,
    onClick: () -> Unit,
    onLongPress: () -> Unit
) {
    val p = LocalPalette.current
    val proto = VpnController.protocolName(profile.config)
    val c = protocolColor(proto, p)
    val border by animateColorAsState(if (selected) p.accent else p.line, tween(300), label = "cardBorder")
    val bg by animateColorAsState(if (selected) mix(p.accent, 0.07f, p.panel) else p.panel, tween(300), label = "cardBg")
    val tick by animateFloatAsState(if (selected) 1f else 0f, tween(250), label = "tick")
    val k = when {
        ping == null || ping < 0 -> p.sub
        ping < 100 -> p.ok
        ping < 250 -> p.accent2
        else -> p.bad
    }
    val msText = when {
        ping == null || ping == -2 -> "—"
        ping == -1 -> "…"
        else -> "$ping ms"
    }
    GlassCard(
        Modifier
            .padding(bottom = 9.dp)
            .fillMaxWidth()
            .pointerInput(profile.config, enabled) {
                detectTapGestures(
                    onTap = { if (enabled) onClick() },
                    onLongPress = { onLongPress() }
                )
            },
        borderColor = border,
        background = bg
    ) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(c.a(0.15f)),
                contentAlignment = Alignment.Center
            ) { Txt(proto.take(1).uppercase(), c, 14f, FontWeight.ExtraBold) }
            Column(Modifier.weight(1f)) {
                Txt(profile.name, p.text, 13.5f, FontWeight.Bold, maxLines = 2)
                Box(Modifier.padding(top = 4.dp)) { ProtocolBadge(proto) }
            }
            Txt(msText, k, 11.5f, FontWeight.Bold, align = TextAlign.Right, tnum = true, modifier = Modifier.widthIn(min = 50.dp))
            SvgIcon(
                Icons24.check, 19.dp, p.accent, 2.4f,
                modifier = Modifier.graphicsLayer { scaleX = tick; scaleY = tick }
            )
        }
    }
}

// ---------------------------------------------------------------- settings

private val LocalFlags = androidx.compose.runtime.compositionLocalOf<Map<String, Boolean>> { emptyMap() }

private class SRow(
    val k: Color,
    val icon: List<String>,
    val title: String,
    val sub: String? = null,
    val toggle: String? = null,
    val value: String? = null,
    val trailing: (@Composable () -> Unit)? = null,
    val extra: (@Composable () -> Unit)? = null,
    val action: (() -> Unit)? = null
)

@Composable
private fun SettingsTab(
    t: (String) -> String,
    lang: String,
    onLang: (String) -> Unit,
    themeIndex: Int,
    onTheme: (Int) -> Unit,
    core: String,
    onCore: (String) -> Unit,
    flags: Map<String, Boolean>,
    dnsName: String,
    mtu: String,
    onDns: () -> Unit,
    onMtu: () -> Unit,
    onBackup: () -> Unit,
    domStratName: String,
    onDomStrat: () -> Unit,
    pingMs: String,
    onPingMs: () -> Unit,
    onRate: () -> Unit,
    onTest: () -> Unit,
    onAbout: () -> Unit,
    onUpdate: () -> Unit,
    subCount: Int,
    autoHours: Int,
    onSubs: () -> Unit,
    onAutoHours: () -> Unit,
    routeMode: String,
    routeCount: Int,
    onRouteMode: (String) -> Unit,
    onManageApps: () -> Unit,
    onFlag: (String, Boolean) -> Unit,
    onReset: () -> Unit,
    onToast: (String) -> Unit,
    onLogs: () -> Unit,
    onOpenVpnSettings: () -> Unit
) {
    val p = LocalPalette.current
    val blue = Color(0xFF60A5FA)
    val purple = Color(0xFFC084FC)
    val amber = Color(0xFFFBBF24)
    val red = Color(0xFFF87171)

    fun tg(k: Color, icon: List<String>, title: String, sub: String, key: String) =
        SRow(k, icon, title, sub, toggle = key, action = { onFlag(key, !(flags[key] ?: false)) })
    fun vl(k: Color, icon: List<String>, title: String, sub: String?, v: String) =
        SRow(k, icon, title, sub, value = v, action = { onToast(title) })

    CompositionLocalProvider(LocalFlags provides flags) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Txt(t("settings"), p.text, 21f, FontWeight.ExtraBold, modifier = Modifier.padding(top = 4.dp, bottom = 2.dp))
        Spacer(Modifier.height(12.dp))

        Group(
            "APPEARANCE", listOf(
                SRow(p.accent, Icons24.info, "Theme", trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Palettes.forEachIndexed { idx, pal ->
                            val on = idx == themeIndex
                            val ring by animateColorAsState(if (on) p.text else Color.Transparent, tween(200), label = "sw")
                            Box(
                                Modifier
                                    .size(26.dp)
                                    .border(2.dp, ring, CircleShape)
                                    .padding(2.dp)
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(listOf(pal.accent, pal.accent2)))
                                    .clickable { onTheme(idx) }
                            )
                        }
                    }
                }),
                SRow(blue, Icons24.link, "Language", trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        LANGS.forEach { l ->
                            val on = l == lang
                            val shape = RoundedCornerShape(9.dp)
                            Box(
                                Modifier
                                    .clip(shape)
                                    .background(if (on) p.accent else p.bg)
                                    .border(1.dp, if (on) p.accent else p.line, shape)
                                    .clickable { onLang(l) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) { Txt(l, if (on) p.accentText else p.sub, 11f, FontWeight.Bold) }
                        }
                    }
                })
            )
        )

        Group(
            "CONNECTION", listOf(
                tg(p.ok, Icons24.house, "Auto-connect on boot", "Start the tunnel when the phone turns on", "autoboot"),
                tg(p.ok, Icons24.refresh, "Auto-reconnect", "Reconnect automatically after a network change", "autoreconnect"),
                tg(p.accent2, Icons24.route, "Auto server failover", "If a server stays down, switch to the next one in your list", "failover"),
                tg(p.accent2, Icons24.moon, "Disconnect on lock", "Disconnect when the screen locks", "lock"),
                tg(p.ok, Icons24.house, "Bypass local network", "Keep LAN devices reachable while connected", "lan"),
                tg(blue, Icons24.shield, "Kill switch", "Block all traffic if the tunnel drops", "killswitch"),
                SRow(blue, Icons24.shield, "System VPN settings", t("vpn_settings"), value = "", action = onOpenVpnSettings)
            )
        )

        Group(
            "ROUTING & DNS", listOf(
                SRow(blue, Icons24.route, "Domain strategy", "How the server domain is resolved: Auto, Secure DNS first, System only", value = domStratName, action = onDomStrat),
                SRow(blue, Icons24.dns, "DNS servers", "Tap to switch · Block ads forces AdGuard", value = dnsName, action = onDns),
                tg(purple, Icons24.dns, "Fake DNS", "Experimental · Xray answers DNS with fake IPs, may break some apps", "fakedns"),
                tg(p.ok, Icons24.shield, "Block ads & trackers", "Filter ads and trackers via AdGuard DNS", "blockads"),
                tg(blue, Icons24.route, "Enable IPv6", "Off blocks IPv6 inside the tunnel so it can never leak (Xray core)", "ipv6")
            )
        )

        Group(
            "CORE TUNING", listOf(
                SRow(purple, Icons24.cpu, "Core engine",
                    "Auto: Xray for VLESS/VMess/Trojan, sing-box for Hysteria2. Applies on next connect.",
                    extra = {
                        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf("auto" to "Auto", "xray" to "Xray", "singbox" to "sing-box").forEach { (id, label) ->
                                val on = id == core
                                val shape = RoundedCornerShape(9.dp)
                                Box(
                                    Modifier
                                        .clip(shape)
                                        .background(if (on) p.accent else p.bg)
                                        .border(1.dp, if (on) p.accent else p.line, shape)
                                        .clickable { onCore(id) }
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                ) { Txt(label, if (on) p.accentText else p.sub, 11f, FontWeight.Bold) }
                            }
                        }
                    }),
                tg(purple, Icons24.layers, "Multiplexing (Mux)", "Share one connection across streams", "mux"),
                tg(p.accent2, Icons24.bolt, "TCP Fast Open", "Lower handshake latency on supported networks", "tfo"),
                tg(purple, Icons24.split, "Fragment", "Split the TLS handshake to evade deep packet inspection", "frag"),
                SRow(p.sub, Icons24.tune, "MTU", "Tunnel packet size · lower it if pages stall", value = mtu, action = onMtu)
            )
        )

        Group(
            "PER-APP PROXY", listOf(
                SRow(p.accent2, Icons24.apps, "Proxy mode", "All apps, selected apps, or exclude selected",
                    value = when (routeMode) { "include" -> "Selected apps"; "exclude" -> "Exclude selected"; else -> "All apps" },
                    action = {
                        onRouteMode(when (routeMode) { "all" -> "include"; "include" -> "exclude"; else -> "all" })
                    }),
                SRow(p.accent2, Icons24.apps, "Manage apps", "Choose which apps use the tunnel · applies on next connect",
                    value = if (routeCount == 0) "None" else if (routeMode == "exclude") "$routeCount ${if (LocalLang.current == "FA") "مستثنا" else "excluded"}" else "$routeCount ${if (LocalLang.current == "FA") "انتخاب‌شده" else "selected"}",
                    action = onManageApps)
            )
        )

        Group(
            "PROVIDERS", listOf(
                SRow(p.ok, Icons24.link, "Subscriptions", "Add and refresh provider links",
                    value = subCount.toString(), action = onSubs),
                SRow(p.ok, Icons24.refresh, "Auto-update", "How often subscriptions refresh (on app start)",
                    value = if (autoHours == 0) "Off" else if (LocalLang.current == "FA") "${autoHours} ساعت" else "${autoHours}h", action = onAutoHours),
                SRow(p.ok, Icons24.gauge, "Ping settings", "TCP connect test · tap to change the timeout", value = "TCP · ${pingMs}ms", action = onPingMs)
            )
        )

        Group(
            "SECURITY & PRIVACY", listOf(
                SRow(red, Icons24.eye, "Connection leak test", "Compare your real IP with the tunnel IP and measure real delay", value = "Run test", action = onTest),
                tg(blue, Icons24.finger, "Lock app", "Require fingerprint or PIN to open BlackRise", "biometric"),
                tg(blue, Icons24.eye, "Hide from screenshots", "Block screenshots and hide the app preview in Recents", "secure"),
                tg(p.sub, Icons24.cpu, "Clear stats on disconnect", "Off keeps adding up your total data across sessions", "clearstats"),
                tg(p.sub, Icons24.term, "Crash & diagnostic reports", "Keep a local report after an unexpected crash", "crashrep")
            )
        )

        Group(
            "APPLICATION", listOf(
                SRow(p.accent, Icons24.info, "About", "Version, licences and Xray / sing-box cores", value = "BlackRise", action = onAbout),
                SRow(p.accent2, Icons24.cloud, "Backup & restore", "Export or import your servers and settings", value = "", action = onBackup),
                SRow(blue, Icons24.refresh, "Check for updates", "Look for a newer release on GitHub", value = "", action = onUpdate),
                SRow(amber, Icons24.info, "Rate app", null, value = "", action = onRate)
            )
        )

        Group(
            "PERFORMANCE", listOf(
                tg(p.accent2, Icons24.cpu, "Memory monitor", "Show live RAM usage on the home screen", "mem")
            )
        )

        Group(
            "DEBUG", listOf(
                SRow(p.sub, Icons24.term, "Tunnel logs", "Core logs · view, copy, clear", value = "Open", action = onLogs)
            )
        )

        // .rst
        val rShape = RoundedCornerShape(18.dp)
        Box(
            Modifier
                .padding(top = 18.dp, bottom = 20.dp)
                .fillMaxWidth()
                .clip(rShape)
                .background(p.bad.a(0.09f))
                .border(1.dp, p.bad.a(0.45f), rShape)
                .clickable { onReset() }
                .padding(15.dp),
            contentAlignment = Alignment.Center
        ) { Txt("Reset settings", p.bad, 13.5f, FontWeight.Bold) }
    }
    }
}

@Composable
private fun Group(title: String, rows: List<SRow>) {
    val p = LocalPalette.current
    Txt(title, p.sub, 10.5f, FontWeight.Bold, 0.6f, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(p.panel)
            .border(1.dp, p.line, shape)
    ) {
        rows.forEachIndexed { i, r ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
            SettingsItem(r)
        }
    }
}

@Composable
private fun SettingsItem(r: SRow) {
    val p = LocalPalette.current
    val on = r.toggle?.let { LocalFlags.current[it] } ?: false
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (r.action != null) Modifier.clickable { r.action.invoke() } else Modifier)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(r.k.a(0.15f)),
            contentAlignment = Alignment.Center
        ) { SvgIcon(r.icon, 17.dp, r.k, 2f) }
        Column(Modifier.weight(1f)) {
            Txt(r.title, p.text, 13.5f, FontWeight.Bold)
            if (r.sub != null) Txt(r.sub, p.sub, 11f, maxLines = 3)
            r.extra?.invoke()
        }
        when {
            r.trailing != null -> r.trailing.invoke()
            r.toggle != null -> Toggle(on)
            else -> {
                Txt(r.value ?: "", p.sub, 12.5f, FontWeight.Medium)
                SvgIcon(Icons24.chev, 16.dp, p.sub, 2f)
            }
        }
    }
}

// ---------------------------------------------------------------- dialogs

@Composable
private fun LogDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    val p = LocalPalette.current
    var text by remember { mutableStateOf(CoreLog.dump()) }
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = p.panel,
        shape = RoundedCornerShape(24.dp),
        title = { AText("Core logs", color = p.text, fontWeight = FontWeight.Bold) },
        text = {
            androidx.compose.foundation.text.selection.SelectionContainer {
                AText(
                    text.takeLast(12_000),
                    color = p.sub,
                    fontSize = 9.sp,
                    modifier = Modifier.verticalScroll(rememberScrollState())
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("logs", CoreLog.dump()))
            }) { AText("Copy all", color = p.accent) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { CoreLog.clear(); text = CoreLog.dump() }) { AText("Clear", color = p.sub) }
                TextButton(onClick = { text = CoreLog.dump() }) { AText("Refresh", color = p.sub) }
                TextButton(onClick = onClose) { AText("Close", color = p.sub) }
            }
        }
    )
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
        title = { AText(t("add_server"), color = p.text, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it },
                    label = { AText(t("name")) }, singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = cfg, onValueChange = { cfg = it },
                    label = { AText(t("link_label")) },
                    minLines = 5, maxLines = 10,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                TextButton(onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val txt = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                    if (!txt.isNullOrBlank()) cfg = txt.trim()
                }) { AText(t("paste_clip"), color = p.accent) }
                TextButton(onClick = { picker.launch(arrayOf("*/*")) }) {
                    AText(t("import_file"), color = p.accent)
                }
                if (err != null) AText(err!!, color = p.bad, fontSize = 12.sp)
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
                colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.accentText)
            ) { AText(t("save")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { AText(t("cancel"), color = p.sub) }
        }
    )
}

private class AppInfo(val label: String, val pkg: String, val icon: androidx.compose.ui.graphics.ImageBitmap?)

@Composable
private fun AppPickerDialog(initial: Set<String>, onDismiss: () -> Unit, onSave: (Set<String>) -> Unit) {
    val context = LocalContext.current
    val p = LocalPalette.current
    var apps by remember { mutableStateOf<List<AppInfo>?>(null) }
    val picked = remember { mutableStateListOf<String>().also { it.addAll(initial) } }
    var q by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(i, 0)
                .map { it.activityInfo.packageName to it }
                .distinctBy { it.first }
                .filter { it.first != context.packageName }
                .map { (pkg, ri) ->
                    AppInfo(
                        ri.loadLabel(pm).toString(), pkg,
                        runCatching {
                            ri.loadIcon(pm).toBitmap(64, 64).asImageBitmap()
                        }.getOrNull()
                    )
                }
                .sortedBy { it.label.lowercase() }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.panel,
        shape = RoundedCornerShape(24.dp),
        title = { AText("Manage apps", color = p.text, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.height(420.dp)) {
                val sShape = RoundedCornerShape(14.dp)
                Box(
                    Modifier.fillMaxWidth().clip(sShape).background(p.bg).border(1.dp, p.line, sShape)
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    if (q.isEmpty()) Txt("Search apps…", p.sub, 13f)
                    BasicTextField(
                        value = q, onValueChange = { q = it }, singleLine = true,
                        textStyle = TextStyle(color = p.text, fontSize = 13.sp),
                        cursorBrush = SolidColor(p.accent), modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(8.dp))
                val list = apps
                if (list == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Txt("…", p.sub, 16f) }
                } else {
                    val shown = list.filter { q.isBlank() || it.label.contains(q, true) || it.pkg.contains(q, true) }
                    androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize()) {
                        items(shown.size) { idx ->
                            val a = shown[idx]
                            val on = a.pkg in picked
                            Row(
                                Modifier.fillMaxWidth()
                                    .clickable { if (on) picked.remove(a.pkg) else picked.add(a.pkg) }
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (a.icon != null) androidx.compose.foundation.Image(a.icon, null, Modifier.size(32.dp))
                                else Box(Modifier.size(32.dp))
                                Column(Modifier.weight(1f)) {
                                    Txt(a.label, p.text, 13.5f, FontWeight.SemiBold)
                                    Txt(a.pkg, p.sub, 10.5f)
                                }
                                Toggle(on)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(picked.toSet()) },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.accentText)
            ) { AText(if (LocalLang.current == "FA") "ذخیره (${picked.size})" else "Save (${picked.size})") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { AText("Cancel", color = p.sub) } }
    )
}

@Composable
private fun SubsDialog(
    subs: List<Sub>,
    busy: Boolean,
    onAdd: (String) -> Unit,
    onRefresh: (Sub) -> Unit,
    onDelete: (Sub) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalPalette.current
    var url by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.panel,
        shape = RoundedCornerShape(24.dp),
        title = { AText("Subscriptions", color = p.text, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = url, onValueChange = { url = it },
                    label = { AText("https://…") }, singleLine = true,
                    shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { val u = url.trim(); if (u.startsWith("http")) { onAdd(u); url = "" } },
                    enabled = !busy,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.accentText)
                ) { AText(if (busy) "…" else "Add subscription") }
                Spacer(Modifier.height(12.dp))
                subs.forEach { sub ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(Modifier.weight(1f)) {
                            Txt(sub.name, p.text, 13.5f, FontWeight.Bold)
                            val age = if (sub.updated == 0L) if (LocalLang.current == "FA") "هرگز به‌روز نشده" else "never updated" else {
                                val m = (System.currentTimeMillis() - sub.updated) / 60000
                                if (m < 60) if (LocalLang.current == "FA") "${m} دقیقه پیش" else "${m}m ago" else if (m < 1440) if (LocalLang.current == "FA") "${m / 60} ساعت پیش" else "${m / 60}h ago" else if (LocalLang.current == "FA") "${m / 1440} روز پیش" else "${m / 1440}d ago"
                            }
                            Txt("${sub.count} ${if (LocalLang.current == "FA") "سرور" else "servers"} · $age", p.sub, 11f)
                            if (sub.used > 0 || sub.total > 0 || sub.expire > 0) {
                                fun gb(b: Long) = String.format("%.1f GB", b / 1073741824.0)
                                val left = if (sub.expire > 0) {
                                    val d = (sub.expire - System.currentTimeMillis()) / 86_400_000L
                                    if (d < 0) if (LocalLang.current == "FA") " · منقضی" else " · expired" else if (LocalLang.current == "FA") " · ${d} روز مانده" else " · ${d}d left"
                                } else ""
                                val traffic = if (sub.total > 0) "${gb(sub.used)} / ${gb(sub.total)}" else "${gb(sub.used)} / ∞"
                                Txt(traffic + left, p.accent, 11f, FontWeight.Medium)
                            }
                        }
                        IconBtn(Icons24.refresh, false) { if (!busy) onRefresh(sub) }
                        IconBtn(Icons24.close, false) { onDelete(sub) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { AText("Close", color = p.accent) } }
    )
}
