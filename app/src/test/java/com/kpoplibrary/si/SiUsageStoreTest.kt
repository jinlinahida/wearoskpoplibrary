package com.kpoplibrary.si

import androidx.test.core.app.ApplicationProvider
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SiUsageStoreTest {
    @Test
    fun `started record is updated after finish and survives reload`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = SiUsageStore(context)
        val id = UUID.randomUUID()
        val startedAt = System.currentTimeMillis()
        store.recordStarted(
            SiUsageRecord(
                id = id,
                startedAt = startedAt,
                finishedAt = null,
                feature = SiFeature.TEST,
                providerId = SiProviderId.DEEPSEEK,
                model = "deepseek-flash",
                status = SiUsageStatus.STARTED,
                latencyMs = null,
                usage = null,
            )
        )

        store.recordFinished(
            id = id,
            status = SiUsageStatus.SUCCEEDED,
            finishedAt = startedAt + 50,
            latencyMs = 50,
            usage = SiUsage(inputTokens = 3, outputTokens = 1),
        )

        val record = SiUsageStore(context).records.first().first { it.id == id }
        assertEquals(SiUsageStatus.SUCCEEDED, record.status)
        assertEquals(50L, record.latencyMs)
        assertEquals(3L, record.usage?.inputTokens)
        assertTrue(record.finishedAt != null)
    }
}
