package com.dnc.ailang.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.dnc.ailang.MainActivity
import com.dnc.ailang.R

class StudyReminderWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val label = inputData.getString(KEY_SCHEDULE_LABEL) ?: "Định kỳ"
        showReminderNotification(
            context = applicationContext,
            title = "Đã đến giờ ôn tập tiếng Anh",
            body = "Lịch nhắc ($label): Dành 5 phút luyện phát âm IPA hoặc làm bài tập mới nhé!",
        )
        return Result.success()
    }

    companion object {
        const val CHANNEL_ID = "ailang_study_reminders"
        const val KEY_SCHEDULE_LABEL = "schedule_label"
        private const val NOTIFICATION_ID = 3001

        fun showReminderNotification(
            context: Context,
            title: String,
            body: String,
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            runCatching {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Nhắc nhở lịch học tập",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = "Thông báo nhắc học viên ôn tập định kỳ (1h, 4h, 8h hoặc tùy chỉnh)"
                }
                manager.createNotificationChannel(channel)

                val intent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val pendingIntent = PendingIntent.getActivity(
                    context,
                    0,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )

                val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(R.drawable.ic_stat_efe)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .setAutoCancel(true)
                    .setContentIntent(pendingIntent)
                    .build()

                manager.notify(NOTIFICATION_ID, notification)
            }
        }
    }
}
