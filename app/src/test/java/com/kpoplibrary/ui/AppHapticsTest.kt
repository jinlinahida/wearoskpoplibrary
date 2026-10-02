package com.kpoplibrary.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppHapticsTest {

    @Test
    fun wearComposeHapticsSpecConstantsArePositive() {
        assertTrue(AppHaptics.WearComposeHapticsSpec.TICK > 0)
        assertTrue(AppHaptics.WearComposeHapticsSpec.CLICK > 0)
        assertTrue(AppHaptics.WearComposeHapticsSpec.LIMIT > 0)
    }

    @Test
    fun hapticIntensityParsingAndDefaults() {
        assertEquals(HapticIntensity.STANDARD, HapticIntensity.fromName(null))
        assertEquals(HapticIntensity.LIGHT, HapticIntensity.fromName("LIGHT"))
        assertEquals(HapticIntensity.STANDARD, HapticIntensity.fromName("STANDARD"))
        assertEquals(HapticIntensity.STRONG, HapticIntensity.fromName("STRONG"))
        assertEquals(HapticIntensity.STANDARD, HapticIntensity.fromName("invalid_value"))

        assertEquals("弱", HapticIntensity.LIGHT.displayName)
        assertEquals("标准", HapticIntensity.STANDARD.displayName)
        assertEquals("强劲", HapticIntensity.STRONG.displayName)
    }
}
