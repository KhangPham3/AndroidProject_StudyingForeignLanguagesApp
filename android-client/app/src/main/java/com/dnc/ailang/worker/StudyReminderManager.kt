package com.dnc.ailang.worker

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.dnc.ailang.domain.model.ReminderConfig
import com.dnc.ailang.domain.model.ReminderPreset
import java.util.Calendar
import java.util.concurrent.TimeUnit

object StudyReminderManager {
    private const val PREFS_NAME = "ailang_reminder_prefs"
    private const val KEY_ENABLED = "reminder_enabled"
    private const val KEY_PRESET = "reminder_preset"
    private const val KEY_CUSTOM_HOURS = "reminder_custom_hours"
    private const val KEY_CUSTOM_START = "reminder_custom_start"
    private const val WORK_NAME = "ailang_study_reminder"

    fun loadConfig(context: Context): ReminderConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val enabled = prefs.getBoolean(KEY_ENABLED, false)
        val presetName = prefs.getString(KEY_PRESET, ReminderPreset.EVERY_4H.name)
        val preset = runCatching {
            ReminderPreset.valueOf(presetName ?: ReminderPreset.EVERY_4H.name)
        }.getOrDefault(ReminderPreset.EVERY_4H)
        val customHours = prefs.getInt(KEY_CUSTOM_HOURS, 2).coerceIn(1, 24)
        val customStart = prefs.getString(KEY_CUSTOM_START, "").orEmpty()
        return ReminderConfig(
            enabled = enabled,
            preset = preset,
            customHours = customHours,
            customStartTime = customStart,
        )
    }

    fun saveAndSchedule(context: Context, config: ReminderConfig) {
        val sanitizedHours = config.customHours.coerceIn(1, 24)
        val cleanedTime = config.customStartTime.trim()

        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, config.enabled)
            .putString(KEY_PRESET, config.preset.name)
            .putInt(KEY_CUSTOM_HOURS, sanitizedHours)
            .putString(KEY_CUSTOM_START, cleanedTime)
            .apply()

        val workManager = WorkManager.getInstance(context)
        if (!config.enabled) {
            workManager.cancelUniqueWork(WORK_NAME)
            return
        }

        val intervalHours = when (config.preset) {
            ReminderPreset.EVERY_1H -> 1
            ReminderPreset.EVERY_4H -> 4
            ReminderPreset.EVERY_8H -> 8
            ReminderPreset.CUSTOM -> sanitizedHours
        }
        val label = when (config.preset) {
            ReminderPreset.CUSTOM -> {
                if (cleanedTime.isNotBlank()) "Mỗi ${intervalHours}h • mốc $cleanedTime"
                else "Tùy chỉnh mỗi ${intervalHours}h"
            }
            else -> config.preset.label
        }

        val builder = PeriodicWorkRequestBuilder<StudyReminderWorker>(
            intervalHours.toLong(),
            TimeUnit.HOURS,
        ).setInputData(
            workDataOf(StudyReminderWorker.KEY_SCHEDULE_LABEL to label)
        )

        if (config.preset == ReminderPreset.CUSTOM && cleanedTime.isNotBlank()) {
            computeDelayMinutes(cleanedTime)?.let { delayMin ->
                builder.setInitialDelay(delayMin, TimeUnit.MINUTES)
            }
        }

        workManager.enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            builder.build(),
        )
    }

    fun sendTestNotificationNow(context: Context, config: ReminderConfig) {
        val label = when (config.preset) {
            ReminderPreset.CUSTOM -> "Mỗi ${config.customHours.coerceIn(1, 24)} giờ"
            else -> config.preset.label
        }
        StudyReminderWorker.showReminderNotification(
            context = context,
            title = "English For Everyone • Nhắc học ($label)",
            body = "Thông báo nhắc học đã hoạt động! Bạn có bài luyện phát âm IPA và bài tập đang chờ.",
        )
    }

    private fun computeDelayMinutes(hhMm: String): Long? {
        val parts = hhMm.split(":")
        if (parts.size != 2) return null
        val hour = parts[0].trim().toIntOrNull() ?: return null
        val minute = parts[1].trim().toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null

        val now = Calendar.getInstance()
        val target = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= now.timeInMillis) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        val diffMin = (target.timeInMillis - now.timeInMillis) / 60_000L
        return diffMin.coerceAtLeast(1L)
    }
}
