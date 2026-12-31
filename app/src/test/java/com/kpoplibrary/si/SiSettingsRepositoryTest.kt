package com.kpoplibrary.si

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SiSettingsRepositoryTest {
    private lateinit var context: Context
    private lateinit var repository: SiSettingsRepository

    @Before
    fun setUp() = runBlocking {
        context = ApplicationProvider.getApplicationContext()
        repository = SiSettingsRepository(context)
        repository.settings.first().profiles.forEach { repository.deleteProfile(it.id) }
    }

    @After
    fun tearDown() = runBlocking {
        repository.settings.first().profiles.forEach { repository.deleteProfile(it.id) }
    }

    @Test
    fun `saved profiles and active selection survive repository recreation`() = runBlocking {
        val first = profile()
        val second = profile()
        repository.saveProfile(first, makeActive = true)
        repository.saveProfile(second)

        repository.setActiveProfile(second.id)
        val reloaded = SiSettingsRepository(context).settings.first()

        assertEquals(setOf(first.id, second.id), reloaded.profiles.map { it.id }.toSet())
        assertEquals(second.id, reloaded.activeProfileId)
    }

    @Test
    fun `deleting active profile selects another remaining profile`() = runBlocking {
        val first = profile()
        val second = profile()
        repository.saveProfile(first, makeActive = true)
        repository.saveProfile(second)
        repository.setActiveProfile(second.id)

        repository.deleteProfile(second.id)
        val settings = repository.settings.first()

        assertEquals(listOf(first.id), settings.profiles.map { it.id })
        assertEquals(first.id, settings.activeProfileId)
    }

    @Test
    fun `deleting last profile clears active selection`() = runBlocking {
        val only = profile()
        repository.saveProfile(only, makeActive = true)
        repository.deleteProfile(only.id)

        val settings = repository.settings.first()
        assertEquals(emptyList<SiProfile>(), settings.profiles)
        assertNull(settings.activeProfileId)
    }

    private fun profile() = SiProfile(
        id = UUID.randomUUID(),
        providerId = SiProviderId.DEEPSEEK,
        protocol = SiProtocol.DEEPSEEK_CHAT,
        baseUrl = "https://api.deepseek.com",
        model = null,
        encryptedApiKey = "enc:v1:iv:cipher",
        createdAt = 1L,
        updatedAt = 2L,
    )
}
