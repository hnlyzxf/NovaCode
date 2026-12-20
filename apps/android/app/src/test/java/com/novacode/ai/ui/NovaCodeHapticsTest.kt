package com.novacode.ai.ui

import android.annotation.SuppressLint
import android.content.Context
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import com.termux.view.NovaCodeHapticsPrefs
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NovaCodeHapticsTest {
    @Test fun enabledByDefaultWhenMarkerIsAbsent() {
        val dir = Files.createTempDirectory("novacode-haptics-default").toFile()
        try {
            assertFalse(File(dir, "novacode-haptics.disabled").exists())
            assertTrue(NovaCodeHapticsPrefs.isEnabled(dir))
            assertTrue(NovaCodeHapticsPrefs.isEnabled(null as Context?))
            assertTrue(NovaCodeHapticsPrefs.isEnabled(null as File?))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun disableAndReEnablePersistThroughMarkerFile() {
        val root = Files.createTempDirectory("novacode-haptics-persist").toFile()
        val filesDir = File(root, "nested/files")
        try {
            assertTrue(NovaCodeHapticsPrefs.isEnabled(filesDir))

            NovaCodeHapticsPrefs.setEnabled(filesDir, false)
            assertTrue(File(filesDir, "novacode-haptics.disabled").isFile)
            assertFalse(NovaCodeHapticsPrefs.isEnabled(filesDir))

            NovaCodeHapticsPrefs.setEnabled(filesDir, false)
            assertFalse(NovaCodeHapticsPrefs.isEnabled(filesDir))

            NovaCodeHapticsPrefs.setEnabled(filesDir, true)
            assertFalse(File(filesDir, "novacode-haptics.disabled").exists())
            assertTrue(NovaCodeHapticsPrefs.isEnabled(filesDir))

            NovaCodeHapticsPrefs.setEnabled(filesDir, true)
            assertTrue(NovaCodeHapticsPrefs.isEnabled(filesDir))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun performIfEnabledEnforcesStrictAndGate() {
        val dir = Files.createTempDirectory("novacode-haptics-gate").toFile()
        try {
            val recorded = mutableListOf<Int>()
            val systemOn = NovaCodeHapticsPrefs.Performer { constant ->
                recorded += constant
                true
            }
            val systemOff = NovaCodeHapticsPrefs.Performer { constant ->
                recorded += constant
                false
            }

            NovaCodeHapticsPrefs.setEnabled(dir, false)
            assertFalse(NovaCodeHapticsPrefs.performIfEnabled(dir, HapticFeedbackConstants.CLOCK_TICK, systemOn))
            assertEquals(emptyList<Int>(), recorded)

            NovaCodeHapticsPrefs.setEnabled(dir, true)
            assertTrue(NovaCodeHapticsPrefs.performIfEnabled(dir, HapticFeedbackConstants.LONG_PRESS, systemOn))
            assertEquals(listOf(HapticFeedbackConstants.LONG_PRESS), recorded)

            assertFalse(NovaCodeHapticsPrefs.performIfEnabled(dir, HapticFeedbackConstants.KEYBOARD_TAP, systemOff))
            assertEquals(
                listOf(HapticFeedbackConstants.LONG_PRESS, HapticFeedbackConstants.KEYBOARD_TAP),
                recorded,
            )

            assertFalse(NovaCodeHapticsPrefs.performIfEnabled(null as View?, HapticFeedbackConstants.CLOCK_TICK))
            assertFalse(NovaCodeHapticsPrefs.performIfEnabled(dir, HapticFeedbackConstants.CLOCK_TICK, null))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun prefsExposesExpectedPublicViewAndContextApi() {
        val isEnabledMethod = NovaCodeHapticsPrefs::class.java.getMethod("isEnabled", Context::class.java)
        val setEnabledMethod = NovaCodeHapticsPrefs::class.java.getMethod("setEnabled", Context::class.java, Boolean::class.java)
        val performMethod = NovaCodeHapticsPrefs::class.java.getMethod("performIfEnabled", View::class.java, Int::class.java)
        assertEquals(Boolean::class.java, isEnabledMethod.returnType)
        assertEquals(Void.TYPE, setEnabledMethod.returnType)
        assertEquals(Boolean::class.java, performMethod.returnType)
    }

    @SuppressLint("InlinedApi")
    @Test fun resolveConstantUsesLinearMotorConstantsOnApi34AndFallsBackOnApi33() {
        assertNotEquals(HapticFeedbackConstants.CLOCK_TICK, HapticFeedbackConstants.SEGMENT_FREQUENT_TICK)
        assertNotEquals(HapticFeedbackConstants.CLOCK_TICK, HapticFeedbackConstants.SEGMENT_TICK)
        assertNotEquals(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK, HapticFeedbackConstants.SEGMENT_TICK)

        for (sdk in listOf(31, 33)) {
            assertEquals(
                HapticFeedbackConstants.CLOCK_TICK,
                NovaCodeHapticFeedback.resolveConstant(HapticFeedbackType.SegmentFrequentTick, sdk),
            )
            assertEquals(
                HapticFeedbackConstants.CLOCK_TICK,
                NovaCodeHapticFeedback.resolveConstant(HapticFeedbackType.SegmentTick, sdk),
            )
        }

        for (sdk in listOf(34, 35)) {
            assertEquals(
                HapticFeedbackConstants.SEGMENT_FREQUENT_TICK,
                NovaCodeHapticFeedback.resolveConstant(HapticFeedbackType.SegmentFrequentTick, sdk),
            )
            assertEquals(
                HapticFeedbackConstants.SEGMENT_TICK,
                NovaCodeHapticFeedback.resolveConstant(HapticFeedbackType.SegmentTick, sdk),
            )
        }

        assertEquals(
            HapticFeedbackConstants.LONG_PRESS,
            NovaCodeHapticFeedback.resolveConstant(HapticFeedbackType.LongPress, 34),
        )
        assertEquals(
            HapticFeedbackConstants.VIRTUAL_KEY,
            NovaCodeHapticFeedback.resolveConstant(HapticFeedbackType.VirtualKey, 34),
        )
        assertEquals(
            HapticFeedbackConstants.VIRTUAL_KEY,
            NovaCodeHapticFeedback.resolveConstant(HapticFeedbackType.KeyboardTap, 34),
        )
        assertEquals(
            HapticFeedbackConstants.VIRTUAL_KEY,
            NovaCodeHapticFeedback.resolveConstant(HapticFeedbackType.ToggleOn, 34),
        )
        assertEquals(
            HapticFeedbackConstants.VIRTUAL_KEY,
            NovaCodeHapticFeedback.resolveConstant(HapticFeedbackType.ToggleOff, 34),
        )
        assertEquals(
            HapticFeedbackConstants.CLOCK_TICK,
            NovaCodeHapticFeedback.resolveConstant(HapticFeedbackType.ContextClick, 22),
        )
        assertEquals(
            HapticFeedbackConstants.CONTEXT_CLICK,
            NovaCodeHapticFeedback.resolveConstant(HapticFeedbackType.ContextClick, 23),
        )
        assertEquals(
            HapticFeedbackConstants.VIRTUAL_KEY,
            NovaCodeHapticFeedback.resolveConstant(HapticFeedbackType.Confirm, 29),
        )
        assertEquals(
            HapticFeedbackConstants.CONFIRM,
            NovaCodeHapticFeedback.resolveConstant(HapticFeedbackType.Confirm, 30),
        )
        assertEquals(
            HapticFeedbackConstants.LONG_PRESS,
            NovaCodeHapticFeedback.resolveConstant(HapticFeedbackType.Reject, 29),
        )
        assertEquals(
            HapticFeedbackConstants.REJECT,
            NovaCodeHapticFeedback.resolveConstant(HapticFeedbackType.Reject, 30),
        )
        assertEquals(
            HapticFeedbackConstants.CLOCK_TICK,
            NovaCodeHapticFeedback.resolveConstant(HapticFeedbackType.TextHandleMove, 34),
        )
        assertEquals(
            HapticFeedbackConstants.CLOCK_TICK,
            NovaCodeHapticFeedback.resolveConstant(HapticFeedbackType.GestureThresholdActivate, 34),
        )
        assertEquals(
            HapticFeedbackConstants.CLOCK_TICK,
            NovaCodeHapticFeedback.resolveConstant(HapticFeedbackType.GestureEnd, 34),
        )
    }

    @Test fun hapticFeedbackExtensionsDispatchExpectedTypes() {
        val dispatched = mutableListOf<HapticFeedbackType>()
        val recorder = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                dispatched += hapticFeedbackType
            }
        }

        recorder.tick()
        recorder.tap()
        recorder.longPress()
        recorder.sliderStep()
        recorder.sliderDetent()

        assertEquals(
            listOf(
                HapticFeedbackType.TextHandleMove,
                HapticFeedbackType.VirtualKey,
                HapticFeedbackType.LongPress,
                HapticFeedbackType.SegmentFrequentTick,
                HapticFeedbackType.SegmentTick,
            ),
            dispatched,
        )
    }
}
