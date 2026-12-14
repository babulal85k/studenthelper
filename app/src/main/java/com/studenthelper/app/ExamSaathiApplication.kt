package com.studenthelper.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.studenthelper.app.core.data.ReminderNotificationWorker
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class ExamSaathiApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    override fun onCreate() {
        super.onCreate()
        createReminderNotificationChannel()
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    private fun createReminderNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                ReminderNotificationWorker.CHANNEL_ID,
                "Exam Deadlines & Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Verified application deadlines, exam dates, admit cards, and result alerts."
            }
            manager.createNotificationChannel(channel)
        }
    }
}
