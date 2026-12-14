package app.xui.manager

import android.graphics.*
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
        val cc = s?.let { it.country.ifEmpty { state(c).getString("cc_" + it.id, "")!! } }.orEmpty()
        v.setImageViewBitmap(R.id.ball, ball(cc, s?.let { state(c).getBoolean(it.id, false) }))
        v.setTextViewText(R.id.name, s?.name ?: "XUI")
        val intent = Intent(c, if (s == null) PickActivity::class.java else PopupActivity::class.java)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Mutable so the launcher can attach the widget position; the intent is explicit.
        val mutable = if (android.os.Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        v.setOnClickPendingIntent(R.id.ball, PendingIntent.getActivity(c, id, intent, PendingIntent.FLAG_UPDATE_CURRENT or mutable))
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

// Flag emoji cropped to a shaded sphere; the dot is the status light.
private fun ball(cc: String, online: Boolean?): Bitmap {
    val sheet = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
    val text = flag(cc)
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 200f }
    val r = Rect().also { p.getTextBounds(text, 0, text.length, it) }
    Canvas(sheet).drawText(text, 150f - r.exactCenterX(), 150f - r.exactCenterY(), p)
    val half = (r.height() * 0.38f).toInt()
    val out = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
    val c = Canvas(out)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    c.drawCircle(80f, 80f, 78f, paint)
    paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
    c.drawBitmap(sheet, Rect(150 - half, 150 - half, 150 + half, 150 + half), RectF(2f, 2f, 158f, 158f), paint)
    paint.xfermode = null
    paint.shader = RadialGradient(55f, 45f, 125f, intArrayOf(0x88FFFFFF.toInt(), 0, 0x99000000.toInt()), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP)
    c.drawCircle(80f, 80f, 78f, paint)
    paint.shader = null
    if (online != null) {
        paint.color = 0xFFFFFFFF.toInt(); c.drawCircle(132f, 28f, 22f, paint)
        paint.color = (if (online) 0xFF52C41A else 0xFFFF4D4F).toInt(); c.drawCircle(132f, 28f, 17f, paint)
    }
    return out
}

@Composable
private fun Mini(label: String, v: Int?) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator({ (v ?: 0) / 100f }, Modifier.fillMaxSize(),
            color = if ((v ?: 0) >= 90) Color(0xFFFF4D4F) else Color(0xFF4096FF), strokeWidth = 5.dp, trackColor = Color(0x33FFFFFF))
        Text(v?.let { "$it%" } ?: "N/A", fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
    Text(label, fontSize = 10.sp)
}

class PopupActivity : AppCompatActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0)
        val s = Store(this).load().find { it.id == state(this).getString("w_$id", null) } ?: return finish()
        val from = intent.sourceBounds
        val cc = s.country.ifEmpty { state(this).getString("cc_" + s.id, "")!! }
        val image = ball(cc, null).asImageBitmap()
        setContent { AppTheme { CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            var result by remember { mutableStateOf<Result<Status>?>(null) }
            val open = remember { Animatable(0f) }
            val scope = rememberCoroutineScope()
            fun close() { scope.launch { open.animateTo(0f, tween(350)); finish() } }
            BackHandler { close() }
            LaunchedEffect(Unit) { open.animateTo(1f, tween(650, easing = FastOutSlowInEasing)) }
            LaunchedEffect(Unit) { while (true) { result = runCatching { fetchStatus(s) }; delay(3000) } }
            BoxWithConstraints(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null) { close() },
                contentAlignment = AbsoluteAlignment.TopLeft) {
                val d = LocalDensity.current
                val screen = constraints.maxWidth
                val ballDp = 56.dp
                val size = with(d) { ballDp.toPx() }
                val full = minOf(with(d) { 304.dp.toPx() }, screen - 16f)
                val cx = from?.exactCenterX() ?: (screen / 2f)
                val cy = from?.exactCenterY() ?: (constraints.maxHeight / 2f)
                val right = cx < screen / 2
                val width = size + (full - size) * open.value
                val anchor = (if (right) cx - size / 2 else cx + size / 2 - full).coerceIn(8f, maxOf(8f, screen - full - 8f))
                val x = if (right) anchor else anchor + full - width
                val height = 116.dp
                Surface(Modifier.absoluteOffset { IntOffset(x.roundToInt(), (cy - with(d) { height.toPx() } / 2).roundToInt()) }
                    .size(with(d) { width.toDp() }, height), CircleShape, Color(0xE623252B), Color.White,
                    border = BorderStroke(1.dp, Color(0x66FFFFFF))) {
                    Box {
                        val st = result?.getOrNull()
                        fun bytes(v: Long?) = v?.let { Formatter.formatShortFileSize(this@PopupActivity, it) } ?: "N/A"
                        Column(Modifier.align(Alignment.Center).wrapContentWidth(if (right) Alignment.Start else Alignment.End, unbounded = true)
                            .requiredWidth(with(d) { full.toDp() })
                            .padding(start = if (right) 16.dp else 68.dp, end = if (right) 68.dp else 16.dp)
                            .alpha(open.value), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text((if (result == null) "⚪ " else if (result!!.isSuccess) "🟢 " else "🔴 ") + s.name, fontSize = 12.sp, maxLines = 1)
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) { Mini("CPU", st?.cpu); Mini("RAM", st?.ram); Mini("Disk", st?.disk) }
                            Text("↑${bytes(st?.up)}/s ↓${bytes(st?.down)}/s · Σ ${bytes(st?.sent?.let { a -> st.recv?.let { a + it } })}", fontSize = 9.sp, maxLines = 1)
                        }
                        Image(image, stringResource(R.string.change), Modifier.align(if (right) Alignment.CenterEnd else Alignment.CenterStart)
                            .padding(horizontal = if (open.value > .1f) 6.dp else 0.dp).size(ballDp)
                            .rotate((if (right) 1 else -1) * (full - size) / (size / 2) * open.value * 57.3f)
                            .clickable {
                                startActivity(Intent(this@PopupActivity, PickActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)); finish()
                            })
                    }
                }
            }
        } } }
    }
}
