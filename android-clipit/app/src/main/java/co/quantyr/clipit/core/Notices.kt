package co.quantyr.clipit.core

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import co.quantyr.clipit.R
import co.quantyr.clipit.ui.MainActivity

/** "Your iPhone disconnected" notifications for known devices. */
object Notices {
    private const val CHANNEL_ID = "devices"

    fun disconnected(context: Context, peerId: String, name: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.devices_channel_name), NotificationManager.IMPORTANCE_DEFAULT)
        )
        val open = PendingIntent.getActivity(
            context, 3,
            Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_DEVICES),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_clip)
            .setContentTitle("$name disconnected")
            .setContentText("Clipward will reconnect when it's back on this Wi-Fi.")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(id(peerId), n)
    }

    fun clear(context: Context, peerId: String) = NotificationManagerCompat.from(context).cancel(id(peerId))

    // Keep clear of the foreground service notification (id 1).
    private fun id(peerId: String) = 1000 + (peerId.hashCode() and 0xFFFF)
}
