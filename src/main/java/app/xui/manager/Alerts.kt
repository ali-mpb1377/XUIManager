package app.xui.manager

import android.app.*
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.work.*
import kotlinx.coroutines.delay
import java.util.concurrent.TimeUnit

private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

fun schedule(c: Context) {
    WorkManager.getInstance(c).enqueueUniquePeriodicWork("monitor", ExistingPeriodicWorkPolicy.KEEP,
        PeriodicWorkRequestBuilder<Monitor>(15, TimeUnit.MINUTES).setConstraints(online).build())
}

fun checkNow(c: Context) {
    WorkManager.getInstance(c).enqueueUniqueWork("now", ExistingWorkPolicy.KEEP,
        OneTimeWorkRequestBuilder<Monitor>().setConstraints(online).build())
}

class Monitor(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result {
        val c = applicationContext
        val prefs = c.getSharedPreferences("state", Context.MODE_PRIVATE)
        var up = 0
        val lines = Store(c).load().map { s ->
            var r = runCatching { fetchStatus(s) }
            if (r.isFailure) { delay(5000); r = runCatching { fetchStatus(s) } }
            val ok = r.isSuccess
            if (ok) up++
            if (ok != prefs.getBoolean(s.id, true)) alert(c, s, ok)
            prefs.edit().putBoolean(s.id, ok).apply()
            val st = r.getOrNull()
            val cc = s.country.ifEmpty { if (ok) countryFor(s, st?.ip).orEmpty() else "" }
            prefs.edit().putString("cc_" + s.id, cc).apply()
            (if (ok) "🟢 " else "🔴 ") + flag(cc) + " " + s.name +
                if (ok) "   CPU ${st?.cpu?.let { "$it%" } ?: "N/A"}  RAM ${st?.ram?.let { "$it%" } ?: "N/A"}" else ""
        }
        val time = android.text.format.DateFormat.getTimeFormat(c).format(java.util.Date())
        draw(c, SmallWidget::class.java, "🟢 $up    🔴 ${lines.size - up}", time)
        draw(c, ListWidget::class.java, lines.joinToString("\n"), time)
        drawTiles(c)
        return Result.success()
    }
}

private fun openApp(c: Context) = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

private fun alert(c: Context, s: Server, up: Boolean) {
    val nm = c.getSystemService(NotificationManager::class.java)
    nm.createNotificationChannel(NotificationChannel("alerts", c.getString(R.string.alerts), NotificationManager.IMPORTANCE_HIGH))
    nm.notify(s.id.hashCode(), Notification.Builder(c, "alerts")
        .setSmallIcon(if (up) android.R.drawable.stat_sys_upload_done else android.R.drawable.stat_notify_error)
        .setContentTitle((if (up) "🟢 " else "🔴 ") + s.name)
        .setContentText(c.getString(if (up) R.string.online else R.string.offline))
        .setColor(if (up) 0xFF52C41A.toInt() else 0xFFFF4D4F.toInt())
        .setContentIntent(openApp(c)).setAutoCancel(true).build())
}

private fun draw(c: Context, type: Class<*>, body: String, time: String) {
    val v = RemoteViews(c.packageName, R.layout.widget)
    v.setTextViewText(R.id.title, "XUI Manager  •  $time")
    v.setTextViewText(R.id.body, body)
    v.setOnClickPendingIntent(R.id.root, openApp(c))
    AppWidgetManager.getInstance(c).updateAppWidget(ComponentName(c, type), v)
}

open class Widget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) { schedule(c); checkNow(c) }
}
class SmallWidget : Widget()
class ListWidget : Widget()
