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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowUp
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
    val scope = rememberCoroutineScope()
    BoxWithConstraints(Modifier.fillMaxSize()) {
    val height = constraints.maxHeight.toFloat()
    val bottom = height - with(LocalDensity.current) { 56.dp.toPx() }
    val y = remember { Animatable(height) }
    var minimized by remember { mutableStateOf(false) }
    fun move(down: Boolean) { minimized = down; scope.launch { y.animateTo(if (down) bottom else 0f) } }
    var view by remember { mutableStateOf<WebView?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    fun dismiss() { scope.launch { y.animateTo(height); close() } }
    LaunchedEffect(Unit) { y.animateTo(0f) }
    BackHandler(!minimized) { view?.takeIf { it.canGoBack() }?.goBack() ?: move(true) }
    Surface(Modifier.fillMaxSize().graphicsLayer { translationY = y.value }) {
        Column {
            Row(Modifier.fillMaxWidth().pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = { move(y.value > if (minimized) bottom - height / 5 else height / 5) },
                    onDragCancel = { move(minimized) }
                ) { _, dy -> scope.launch { y.snapTo((y.value + dy).coerceIn(0f, bottom)) } }
            }.height(56.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                IconButton({ move(!minimized) }) { Icon(if (minimized) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null) }
                Text("3x-ui")
                Row {
                    if (!minimized) IconButton({ view?.reload() }) { Icon(Icons.Default.Refresh, null) }
                    IconButton({ dismiss() }) { Icon(Icons.Default.Close, null) }
                }
            }
            if (progress < 100) LinearProgressIndicator({ progress / 100f }, Modifier.fillMaxWidth())
            AndroidView({ c ->
                WebView(c).apply {
                    layoutParams = android.view.ViewGroup.LayoutParams(-1, -1)
                    settings.useWideViewPort = true
                    settings.loadWithOverviewMode = true
                    settings.setSupportZoom(true)
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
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
}
