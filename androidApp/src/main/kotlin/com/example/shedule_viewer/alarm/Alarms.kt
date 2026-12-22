package com.example.shedule_viewer.alarm

import android.app.*
import android.content.*
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.example.shedule_viewer.R
import com.example.shedule_viewer.MainActivity
import com.example.shedule_viewer.Lesson
import com.example.shedule_viewer.monday
import com.example.shedule_viewer.campusZone
import com.example.shedule_viewer.presentation.Reminders
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

private val Context.settings by preferencesDataStore("reminders")
private val active = booleanPreferencesKey("active")
private val times = stringSetPreferencesKey("times")

class AlarmSettings(private val context: Context) : Reminders {
    private val manager = context.getSystemService(AlarmManager::class.java)!!
    private val mutex = Mutex()

    override suspend fun enabled() = context.settings.data.first()[active] == true

    private fun alarm(time: Long, lesson: Lesson? = null) = PendingIntent.getBroadcast(
        context, 0, Intent(context, LessonReminder::class.java).apply {
            action = time.toString()
            putExtra("subject", lesson?.subject)
            putExtra("room", lesson?.room)
            putExtra("start", lesson?.start?.toString())
        }, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    override suspend fun apply(
        enabled: Boolean,
        week: List<Lesson>,
        monday: kotlinx.datetime.LocalDate
    ) {
        mutex.withLock {
            val prefs = context.settings.data.first()
            val old = prefs[times].orEmpty().map { it.toLong() }
            val kept = mutableSetOf<String>()
            val now = System.currentTimeMillis()
            old.forEach { time ->
                if (!enabled || time <= now || Instant.fromEpochMilliseconds(time)
                        .toLocalDateTime(campusZone).date.monday() == monday
                ) {
                    manager.cancel(alarm(time))
                } else kept.add(time.toString())
            }
            if (enabled) {
                for (lesson in week.distinctBy { it.begins }) {
                    val time = lesson.begins ?: continue
                    if (time <= now) continue
                    manager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        maxOf(now + 1000, time - 600000),
                        alarm(time, lesson)
                    )
                    kept.add(time.toString())
                }
            } else context.getSystemService(NotificationManager::class.java)?.cancelAll()
            context.settings.edit {
                it[active] = enabled
                it[times] = kept
            }
        }
    }
}

class LessonReminder : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val time = intent.action?.toLongOrNull() ?: return
        if (time <= System.currentTimeMillis()) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (!manager.areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(
                    "lessons",
                    context.getString(R.string.schedule),
                    NotificationManager.IMPORTANCE_DEFAULT
                )
            )
        }
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, "lessons")
            .setSmallIcon(R.drawable.ic_calendar)
            .setContentTitle(intent.getStringExtra("subject"))
            .setContentText(
                context.getString(
                    R.string.alarm_text,
                    intent.getStringExtra("start"), intent.getStringExtra("room")
                )
            )
            .setContentIntent(open).setAutoCancel(true).build()
        manager.notify(time.hashCode(), notification)
    }
}
