package com.dnc.ailang.worker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import androidx.core.app.NotificationCompat
import com.dnc.ailang.AilangApplication
import com.dnc.ailang.domain.repository.AuthRepository
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AilangFirebaseMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val app = applicationContext as? AilangApplication ?: return
        if (!app.authRepository.getCachedToken().isNullOrBlank()) {
            CoroutineScope(Dispatchers.IO).launch {
                app.authRepository.updateFcmToken(token)
            }
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val title = message.notification?.title ?: "English For Everyone"
        val body = message.notification?.body ?: "Bạn có cập nhật điểm mới."
        showNotification(title, body)
    }

    private fun showNotification(title: String, body: String) {
        val channelId = "ailang_cograding_channel"
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Co-Grading Notifications",
                NotificationManager.IMPORTANCE_DEFAULT,
            )
            manager.createNotificationChannel(channel)
        }
        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .build()
        manager.notify(System.currentTimeMillis().toInt(), notification)
    }

    companion object {
        /** Best-effort FCM token registration after login (no-op if google-services.json is absent). */
        fun syncCurrentTokenBestEffort(authRepository: AuthRepository) {
            runCatching {
                FirebaseMessaging.getInstance().token.addOnSuccessListener { fcmToken ->
                    if (!fcmToken.isNullOrBlank()) {
                        CoroutineScope(Dispatchers.IO).launch {
                            authRepository.updateFcmToken(fcmToken)
                        }
                    }
                }
            }
        }
    }
}
