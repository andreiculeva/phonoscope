package io.github.andreiculeva.phonoscope

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.Icon
import android.os.Build
import android.os.IBinder
import io.github.andreiculeva.phonoscope.core.*
import io.github.andreiculeva.phonoscope.ui.Kit

/** Keeps the readings in a notification, with the temperature itself as the icon in the status bar. */
class MonitorService : Service() {
    private val tick = { refresh() }
    private val screen = object : BroadcastReceiver() {
        // Nobody reads a dark screen, and measuring would keep the phone from resting
        override fun onReceive(c: Context, i: Intent) { if (i.action == Intent.ACTION_SCREEN_OFF) Engine.leave(Engine.SERVICE) else Engine.watch(Engine.SERVICE) }
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Settings.init(this); Engine.init(this); Kit.init(this)
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.set_live), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        Engine.listen(tick)
        registerReceiver(screen, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON) })
    }

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        if (i?.action == STOP) { stopSelf(); return START_NOT_STICKY }
        safe {
            if (Build.VERSION.SDK_INT >= 34) startForeground(1, build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(1, build())
            running = true
        } ?: stopSelf()
        starting = false
        Engine.watch(Engine.SERVICE)
        return START_STICKY
    }

    override fun onDestroy() {
        running = false; starting = false
        Engine.forget(tick); Engine.leave(Engine.SERVICE)
        safe { unregisterReceiver(screen) }
        super.onDestroy()
    }

    private fun refresh() { if (running) safe { getSystemService(NotificationManager::class.java).notify(1, build()) } }

    private fun build(): Notification {
        val v = Engine.vitals
        val temp = v.batteryTemp
        val est = if (v.power == PowerSource.ESTIMATED) " (${getString(R.string.estimate)})" else ""
        val watts = if (v.watts.isNaN()) null else getString(if (v.watts > 0) R.string.live_in else R.string.live_out, (if (est.isEmpty()) "" else "≈ ") + Units.watts(v.watts)) + est
        val title = listOfNotNull(if (temp.isNaN()) null else Units.temp(temp), watts).joinToString(", ").ifEmpty { getString(R.string.f_reading) }
        val text = listOfNotNull(
            if (v.level.isNaN()) null else getString(R.string.live_battery, Units.percent(v.level)),
            if (v.cpuGhz.isNaN()) null else getString(R.string.live_cpu, Units.ghz(v.cpuGhz)),
            if (v.hottest.isNaN() || v.hottest <= temp) null else getString(R.string.live_hottest, Units.temp(v.hottest), v.hottestName),
        ).joinToString(", ")
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, MonitorService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL).setSmallIcon(if (temp.isNaN()) Icon.createWithResource(this, R.drawable.ic_heat) else number(temp))
            .setContentTitle(title).setContentText(text).setStyle(Notification.BigTextStyle().bigText(text)).setContentIntent(open).setOnlyAlertOnce(true).setOngoing(true).setShowWhen(false)
            .setCategory(Notification.CATEGORY_STATUS).setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(Notification.Action.Builder(null as Icon?, getString(R.string.stop), stop).build()).apply { if (Build.VERSION.SDK_INT >= 31) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE) }
            .build()
    }

    private fun number(celsius: Float): Icon {
        val t = Units.temp(celsius, 0).substringBefore(" ")
        val size = (24 * resources.displayMetrics.density).toInt()
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = Kit.figures; textAlign = Paint.Align.CENTER; textSize = size * if (t.length > 2) 0.85f else 1.12f }
        Canvas(b).drawText("$t", size / 2f, size / 2f + p.textSize * 0.335f, p)
        return Icon.createWithBitmap(b)
    }

    companion object {
        private const val CHANNEL = "live"
        private const val STOP = "stop"
        @Volatile var running = false; private set
        @Volatile var starting = false; private set

        fun start(c: Context) { starting = true; safe { c.startForegroundService(Intent(c, MonitorService::class.java)) } ?: run { starting = false } }
        fun stop(c: Context) { running = false; c.stopService(Intent(c, MonitorService::class.java)) }
    }
}
