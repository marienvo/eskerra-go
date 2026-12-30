package com.eskerra.go.core.notifications

object NotificationAlarmTiming {
    fun next(pending: List<NotificationEvent>, now: Long): Long? {
        if (pending.any { it.dueAtEpochMillis <= now }) {
            return now + DesktopActivityGate.RETRY_DELAY_MILLIS
        }
        return pending.minOfOrNull { it.dueAtEpochMillis }
    }
}
