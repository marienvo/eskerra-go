package com.eskerra.go.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SyncDotTest {

    private val now = 1_000_000L
    private val synced = DurableSyncRecord(lastSyncedAtEpochMs = 500L)
    private val saved = synced.requested(now, PUSH_DEBOUNCE_MS)

    private fun dotAt(record: DurableSyncRecord, at: Long = now, online: Boolean = true) =
        syncSituation(record, online, remoteConfigured = true, nowEpochMs = at).dot

    @Test
    fun everythingPushed_hasNoDot() {
        assertEquals(SyncDot.None, dotAt(synced))
    }

    @Test
    fun aFreshSave_turnsYellowOnlyAfter45Seconds() {
        assertEquals(SyncDot.None, dotAt(saved, now + 44_999L))
        assertEquals(SyncDot.Yellow, dotAt(saved, now + 45_000L))
        assertEquals(now + 30_000L, nextSituationChangeAt(saved, now))
        assertEquals(now + 45_000L, nextSituationChangeAt(saved, now + 30_000L))
        assertNull(nextSituationChangeAt(saved, now + 45_000L))
    }

    @Test
    fun offlineOrFailed_isYellowAtOnce() {
        assertEquals(SyncDot.Yellow, dotAt(saved, online = false))
        assertEquals(SyncDot.Yellow, dotAt(saved.withStatus(DurableSyncStatus.Retrying("x", 0L))))
    }

    @Test
    fun aFailedCheckAtStart_isYellowWithoutLocalChanges() {
        val check = synced.requested(now, 0L).withStatus(DurableSyncStatus.Retrying("x", 0L))

        assertEquals(SyncDot.Yellow, dotAt(check))
    }

    @Test
    fun blocked_staysRedThroughANewAttemptAndOffline() {
        val retrying = saved
            .withStatus(DurableSyncStatus.Blocked("token"))
            .requested(now, 0L)
            .withStatus(DurableSyncStatus.Running("Fetching", now))

        assertEquals(SyncDot.Red, dotAt(retrying, online = false))
    }

    @Test
    fun success_clearsRedAndYellow() {
        val done = saved.withStatus(DurableSyncStatus.Blocked("token"))
            .completed(saved.requestedGeneration, now + 1L, confirmed = true)

        assertEquals(SyncDot.None, dotAt(done))
        assertEquals(now + 1L, done.lastSyncedAtEpochMs)
    }
}
