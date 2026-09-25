package io.github.fowles.stochastic_strength.platform

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import io.github.fowles.stochastic_strength.R
import io.github.fowles.stochastic_strength.domain.strava.StravaNotifier

class AndroidStravaNotifier(private val context: Context) : StravaNotifier {
    private val notificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private val channel by lazy {
        NotificationChannel(CHANNEL_ID, "Strava Export", NotificationManager.IMPORTANCE_LOW)
            .apply { description = "Notifications for Strava workout exports" }
            .also { notificationManager.createNotificationChannel(it) }
    }

    override fun uploadResult(success: Boolean, error: String?) {
        val (title, text) = if (success)
            "Exported to Strava!" to "Your workout has been uploaded."
        else
            "Strava export failed" to (error ?: "Unknown error")
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(context, title, Toast.LENGTH_SHORT).show()
        }
        if (ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return
        val notification = NotificationCompat.Builder(context, channel.id)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setTimeoutAfter(5_000)
            .build()
        notificationManager.notify(NOTIFICATION_ID, notification)
    }

    override fun exportCancelled() {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(context, "Strava Export Cancelled", Toast.LENGTH_SHORT).show()
        }
    }

    override fun exportError(details: String?) {
        val text = if (details.isNullOrBlank()) "Strava Export Error"
            else "Strava Export Error: $details"
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        }
    }

    private companion object {
        const val CHANNEL_ID = "strava_export"
        const val NOTIFICATION_ID = 1002
    }
}
