package app.xui.manager

import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebChromeClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import android.text.format.Formatter

class MainActivity : AppCompatActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val store = Store(this)
        setContent {
            val colors = if (isSystemInDarkTheme()) darkColorScheme(background = Color(0xFF0B1220), surface = Color(0xFF0B1220)) else lightColorScheme()
            MaterialTheme(colors) { Surface(Modifier.fillMaxSize()) { Box(Modifier.safeDrawingPadding()) { App(store) } } }
        }
    }
}

@Composable
fun App(store: Store) {
    var servers by remember { mutableStateOf(store.load()) }
    var editing by remember { mutableStateOf<Server?>(null) }
    var web by remember { mutableStateOf<String?>(null) }
    var tab by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    fun update(l: List<Server>) { servers = l; store.save(l) }

    web?.let { Panel(it) { web = null }; return }
    editing?.let { s ->
        Editor(s, { editing = null }) { new ->
            update(if (servers.any { it.id == new.id }) servers.map { if (it.id == new.id) new else it } else servers + new)
            editing = null
        }
        return
    }
    Column {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.logo), null, Modifier.size(40.dp))
            Spacer(Modifier.width(12.dp))
            Text("XUI Manager", style = MaterialTheme.typography.titleLarge)
        }
        TabRow(tab) {
            listOf(R.string.dash, R.string.settings, R.string.about).forEachIndexed { i, t ->
                Tab(tab == i, { tab = i }, text = { Text(stringResource(t)) })
            }
        }
        when (tab) {
            0 -> LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                item { Button({ editing = Server() }, Modifier.padding(vertical = 8.dp)) { Text(stringResource(R.string.add)) } }
                if (servers.isEmpty()) item { Text(stringResource(R.string.empty)) }
                items(servers, key = { it.id }) { s ->
                    ServerCard(s, { web = s.url }, { editing = s }, { update(servers - s) })
                }
            }
            1 -> Row(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
                listOf("fa" to "فارسی", "en" to "English").forEach { (tag, label) ->
                    Button({ AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag)) }) { Text(label) }
                }
            }
            else -> Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Image(painterResource(R.drawable.logo), null, Modifier.size(128.dp))
                Text("XUI Manager 0.1")
            }
        }
    }
}

fun errorText(e: Throwable) = when (e) {
    is AuthException -> R.string.e_auth
    is javax.net.ssl.SSLException -> R.string.e_ssl
    is java.io.InterruptedIOException -> R.string.e_timeout
    is java.io.IOException -> R.string.e_net
    else -> R.string.e_api
}

fun flag(cc: String) = if (cc.length == 2 && cc.all { it.isLetter() })
    cc.uppercase().map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("") else "🏳"

@Composable
fun ServerCard(s: Server, open: () -> Unit, edit: () -> Unit, delete: () -> Unit) {
    var result by remember(s) { mutableStateOf<Result<Status>?>(null) }
    var cc by remember(s) { mutableStateOf(s.country) }
    var ask by remember { mutableStateOf(false) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(s) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                result = runCatching { fetchStatus(s) }
                val ip = result?.getOrNull()?.ip
                if (s.country.isEmpty() && ip != null) cc = countryOf(ip).orEmpty()
                delay(10_000)
            }
        }
    }
    val st = result?.getOrNull()
    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(Modifier.padding(16.dp)) {
            Text("${flag(cc)} ${s.name}  $cc", style = MaterialTheme.typography.titleMedium)
            val r = result
            if (r == null) Text(stringResource(R.string.loading))
            else Text("● " + stringResource(if (r.isSuccess) R.string.online else R.string.offline),
                color = if (r.isSuccess) Color(0xFF22C55E) else Color(0xFFEF4444))
            r?.exceptionOrNull()?.let { Text(stringResource(errorText(it))) }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.SpaceEvenly) {
                Gauge("CPU", st?.cpu); Gauge("RAM", st?.ram); Gauge("Disk", st?.disk)
            }
            val ctx = androidx.compose.ui.platform.LocalContext.current
            fun size(v: Long?) = v?.let { Formatter.formatShortFileSize(ctx, it) } ?: "N/A"
            Text("Xray: ${st?.xray ?: "N/A"}   Panel: ${st?.version ?: "N/A"}")
            Text("IP: ${st?.ip ?: "N/A"}")
            Text("↑ ${size(st?.sent)}   ↓ ${size(st?.recv)}")
            Row {
                TextButton(open) { Text(stringResource(R.string.panel)) }
                TextButton(edit) { Text(stringResource(R.string.edit)) }
                TextButton({ ask = true }) { Text(stringResource(R.string.del)) }
            }
        }
    }
    if (ask) AlertDialog({ ask = false },
        confirmButton = { TextButton({ ask = false; delete() }) { Text(stringResource(R.string.del)) } },
        dismissButton = { TextButton({ ask = false }) { Text(stringResource(R.string.cancel)) } },
        text = { Text(stringResource(R.string.confirm)) })
}

@Composable
fun Gauge(label: String, v: Int?) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    val p by androidx.compose.animation.core.animateFloatAsState((v ?: 0) / 100f, label = label)
    Box(contentAlignment = Alignment.Center) {
        CircularProgressIndicator({ p }, Modifier.size(64.dp))
        Text(v?.let { "$it%" } ?: "N/A")
    }
    Text(label)
}

@Composable
fun Editor(s: Server, cancel: () -> Unit, save: (Server) -> Unit) {
    var name by remember { mutableStateOf(s.name) }
    var url by remember { mutableStateOf(s.url.ifEmpty { "https://" }) }
    var token by remember { mutableStateOf(s.token) }
    var cc by remember { mutableStateOf(s.country) }
    var error by remember { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    BackHandler(onBack = cancel)
    Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.name)) })
        OutlinedTextField(url, { url = it.trim() }, label = { Text(stringResource(R.string.url)) })
        OutlinedTextField(token, { token = it.trim() }, label = { Text(stringResource(R.string.token)) },
            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
        OutlinedTextField(cc, { cc = it.take(2).uppercase() }, label = { Text(stringResource(R.string.cc)) })
        if (url.startsWith("http://")) Text(stringResource(R.string.http), color = Color(0xFFF59E0B))
        error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
        Button({
            if (url.toHttpUrlOrNull() == null || name.isBlank()) { error = R.string.e_url; return@Button }
            val new = s.copy(name = name, url = url, token = token, country = cc)
            busy = true
            scope.launch {
                runCatching { fetchStatus(new) }.onSuccess { save(new) }.onFailure { error = errorText(it) }
                busy = false
            }
        }, enabled = !busy) { Text(stringResource(R.string.save)) }
        TextButton(cancel) { Text(stringResource(R.string.cancel)) }
    }
}

// SSL errors keep WebView's default behaviour: the load is cancelled.
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun Panel(url: String, close: () -> Unit) {
    var view by remember { mutableStateOf<WebView?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    fun back() { view?.takeIf { it.canGoBack() }?.goBack() ?: close() }
    BackHandler { back() }
    Column {
        Row {
            TextButton({ back() }) { Text(stringResource(R.string.back)) }
            TextButton({ view?.reload() }) { Text(stringResource(R.string.refresh)) }
        }
        if (progress < 100) LinearProgressIndicator({ progress / 100f }, Modifier.fillMaxWidth())
        AndroidView({ c ->
            WebView(c).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                webViewClient = WebViewClient()
                webChromeClient = object : WebChromeClient() {
                    override fun onProgressChanged(v: WebView, p: Int) { progress = p }
                }
                loadUrl(url)
                view = this
            }
        }, Modifier.fillMaxSize(), onRelease = { it.destroy() })
    }
}
