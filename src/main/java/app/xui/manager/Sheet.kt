package app.xui.manager

import android.annotation.SuppressLint
import android.webkit.*
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.launch

// Drag the header down (or tap the arrow) to close. SSL errors keep WebView's default: cancel.
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun Panel(url: String, close: () -> Unit) {
    val height = with(LocalDensity.current) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    val y = remember { Animatable(height) }
    val scope = rememberCoroutineScope()
    var view by remember { mutableStateOf<WebView?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    fun dismiss() { scope.launch { y.animateTo(height); close() } }
    LaunchedEffect(Unit) { y.animateTo(0f) }
    BackHandler { view?.takeIf { it.canGoBack() }?.goBack() ?: dismiss() }
    Surface(Modifier.fillMaxSize().graphicsLayer { translationY = y.value }) {
        Column {
            Row(Modifier.fillMaxWidth().pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = { if (y.value > height / 5) dismiss() else scope.launch { y.animateTo(0f) } },
                    onDragCancel = { scope.launch { y.animateTo(0f) } }
                ) { _, dy -> scope.launch { y.snapTo((y.value + dy).coerceAtLeast(0f)) } }
            }, Arrangement.SpaceBetween, Alignment.CenterVertically) {
                IconButton({ dismiss() }) { Icon(Icons.Default.KeyboardArrowDown, null) }
                Text("3x-ui")
                IconButton({ view?.reload() }) { Icon(Icons.Default.Refresh, null) }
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
}
