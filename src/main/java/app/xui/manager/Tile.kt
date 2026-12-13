package app.xui.manager

import android.app.AlertDialog
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.format.Formatter
import android.widget.RemoteViews
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import kotlinx.coroutines.delay

private fun state(c: Context) = c.getSharedPreferences("state", Context.MODE_PRIVATE)

fun drawTiles(c: Context) {
    val manager = AppWidgetManager.getInstance(c)
    val servers = Store(c).load()
    manager.getAppWidgetIds(ComponentName(c, TileWidget::class.java)).forEach { id ->
        val s = servers.find { it.id == state(c).getString("w_$id", null) }
        val v = RemoteViews(c.packageName, R.layout.tile)
        v.setTextViewText(R.id.flag, if (s == null) "＋" else flag(s.country.ifEmpty { state(c).getString("cc_" + s.id, "")!! }))
        v.setTextViewText(R.id.name, s?.name ?: "XUI")
        v.setTextViewText(R.id.dot, if (s == null) "⚪" else if (state(c).getBoolean(s.id, false)) "🟢" else "🔴")
        val intent = Intent(c, if (s == null) PickActivity::class.java else PopupActivity::class.java)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Mutable so the launcher can attach the widget position; the intent is explicit.
        val mutable = if (android.os.Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        v.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(c, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or mutable))
        manager.updateAppWidget(id, v)
    }
}

class TileWidget : Widget() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) { drawTiles(c); super.onUpdate(c, m, ids) }
}

class PickActivity : AppCompatActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        val servers = Store(this).load()
        val dialog = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert).setOnDismissListener { finish() }
        if (servers.isEmpty()) dialog.setMessage(R.string.empty)
        else dialog.setItems(servers.map { it.name }.toTypedArray()) { _, i ->
            state(this).edit().putString("w_$id", servers[i].id).apply()
            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
            drawTiles(this); checkNow(this)
        }
        dialog.show()
    }
}

class PopupActivity : AppCompatActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        val s = Store(this).load().find { it.id == state(this).getString("w_$id", null) } ?: return finish()
        val from = intent.sourceBounds
        setContent { AppTheme {
            var result by remember { mutableStateOf<Result<Status>?>(null) }
            var shown by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                shown = true
                while (true) { result = runCatching { fetchStatus(s) }; delay(3000) }
            }
            BoxWithConstraints(Modifier.fillMaxSize().clickable { finish() }, contentAlignment = AbsoluteAlignment.TopLeft) {
                val d = LocalDensity.current
                val w = with(d) { 210.dp.roundToPx() }
                val h = with(d) { 210.dp.roundToPx() }
                val right = from != null && from.centerX() < constraints.maxWidth / 2
                val x = if (from == null) (constraints.maxWidth - w) / 2 else if (right) from.right else from.left - w
                val y = if (from == null) (constraints.maxHeight - h) / 2 else from.top
                AnimatedVisibility(shown, Modifier.absoluteOffset { IntOffset(x.coerceIn(0, maxOf(0, constraints.maxWidth - w)), y.coerceIn(0, maxOf(0, constraints.maxHeight - h))) },
                    enter = fadeIn() + scaleIn(initialScale = .3f, transformOrigin = TransformOrigin(if (right) 0f else 1f, .2f))) {
                    Surface(Modifier.width(210.dp), RoundedCornerShape(24.dp), Color(0xE623252B), Color.White,
                        border = BorderStroke(1.dp, Color(0x55FFFFFF))) {
                        Column(Modifier.padding(16.dp)) {
                            val st = result?.getOrNull()
                            fun size(v: Long?) = v?.let { Formatter.formatShortFileSize(this@PopupActivity, it) } ?: "N/A"
                            Text((if (result == null) "⚪ " else if (result!!.isSuccess) "🟢 " else "🔴 ") + s.name, fontWeight = FontWeight.Bold)
                            Text("CPU: ${st?.cpu?.let { "$it%" } ?: "N/A"}")
                            Text("RAM: ${st?.ram?.let { "$it%" } ?: "N/A"}")
                            Text("↑ ${size(st?.up)}/s   ↓ ${size(st?.down)}/s")
                            Text("Σ ↑ ${size(st?.sent)}  ↓ ${size(st?.recv)}")
                            TextButton({ startActivity(Intent(this@PopupActivity, PickActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)); finish() }) {
                                Text(stringResource(R.string.change))
                            }
                        }
                    }
                }
            }
        } }
    }
}
