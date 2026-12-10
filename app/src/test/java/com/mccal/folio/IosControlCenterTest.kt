package com.mccal.folio

import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The iOS pass on Control Center: the haptics each moment plays, and the corner growth that overshoots a touch before it settles. */
class IosControlCenterTest {
    @Test fun `each haptic Folio uses has its iOS counterpart`() {
        assertEquals(IosHaptic.MEDIUM, IosHaptics.of(HapticFeedbackType.LongPress))
        assertEquals(IosHaptic.SELECTION, IosHaptics.of(HapticFeedbackType.SegmentTick))
        assertEquals(IosHaptic.SELECTION, IosHaptics.of(HapticFeedbackType.TextHandleMove))
        assertEquals("a slider hitting its end bumps", IosHaptic.RIGID, IosHaptics.of(HapticFeedbackType.SegmentFrequentTick))
        assertEquals(IosHaptic.MEDIUM, IosHaptics.of(HapticFeedbackType.ToggleOn))
        assertEquals(IosHaptic.SOFT, IosHaptics.of(HapticFeedbackType.ToggleOff))
        assertEquals(IosHaptic.SUCCESS, IosHaptics.of(HapticFeedbackType.Confirm))
        assertEquals(IosHaptic.ERROR, IosHaptics.of(HapticFeedbackType.Reject))
    }

    @Test fun `every pattern is short and within the motor's range`() {
        IosHaptic.entries.forEach { kind ->
            val pulses = IosHaptics.pattern(kind)
            assertTrue("$kind has at least one pulse", pulses.isNotEmpty())
            assertTrue("$kind stays under a quarter second", pulses.sumOf { it.delayMs } < 250)
            pulses.forEach { assertTrue("$kind's strength is 0 to 1", it.scale in 0f..1f) }
        }
        assertEquals("error is three taps, as on iOS", 3, IosHaptics.pattern(IosHaptic.ERROR).size)
    }

    @Test fun `Control Center grows from its corner to exactly full size`() {
        assertEquals(CC_OPEN_FROM, ccOpenScale(0f, reduce = false), 1e-4f)
        assertEquals(1f, ccOpenScale(1f, reduce = false), 1e-4f)
        assertEquals(1f, ccOpenScale(1f, reduce = true), 1e-4f)
    }

    @Test fun `it overshoots a little near the end, and not at all under Reduce Motion`() {
        val peak = (0..100).maxOf { ccOpenScale(it / 100f, reduce = false) }
        assertTrue("passes full size", peak > 1f)
        assertTrue("by about a percent at most", peak < 1.015f)
        assertTrue((0..100).all { ccOpenScale(it / 100f, reduce = true) <= 1f })
    }

    @Test fun `the landing bounce is small and only past the end`() {
        assertEquals(0f, CcSettle.overshoot(.5f), 0f)
        assertEquals(0f, CcSettle.overshoot(1f), 0f)
        assertTrue(CcSettle.overshoot(1.08f) in 0f..0.03f)
    }

    @Test fun `Liquid Glass is a Control Center look of its own`() {
        assertTrue(CcLook.LIQUID in CcLook.entries)
        assertNull(runCatching { CcLook.valueOf("LIQUID") }.exceptionOrNull())
    }
}
