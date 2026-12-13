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
            AppTheme { Surface(Modifier.fillMaxSize()) { Box(Modifier.safeDrawingPadding()) { App(store) } } }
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
