// SPDX-License-Identifier: MIT
package com.mccal.folio

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView

/**
 * iOS's haptic vocabulary: the five impact weights of UIImpactFeedbackGenerator, the selection tick of UISelectionFeedbackGenerator and the
 * three patterns of UINotificationFeedbackGenerator. Each is played from Android's haptic primitives, which feel crisp and short on phones
 * with a good motor (the Fold's included), instead of the longer buzzes the older haptic constants give.
 */
internal enum class IosHaptic { LIGHT, MEDIUM, HEAVY, SOFT, RIGID, SELECTION, SUCCESS, WARNING, ERROR }

/** One primitive of a pattern: which primitive, how strong (0 to 1), and how long after the one before it, in ms. */
internal data class IosPulse(val primitive: Int, val scale: Float, val delayMs: Int = 0)

internal object IosHaptics {
    private const val CLICK = VibrationEffect.Composition.PRIMITIVE_CLICK
    private const val TICK = VibrationEffect.Composition.PRIMITIVE_TICK

    /** The pulses each haptic is made of. Only click and tick are used: they are the two primitives nearly every motor supports. */
    fun pattern(kind: IosHaptic): List<IosPulse> = when (kind) {
        IosHaptic.LIGHT -> listOf(IosPulse(CLICK, .4f))
        IosHaptic.MEDIUM -> listOf(IosPulse(CLICK, .7f))
        IosHaptic.HEAVY -> listOf(IosPulse(CLICK, 1f))
        IosHaptic.SOFT -> listOf(IosPulse(TICK, .6f))
        IosHaptic.RIGID -> listOf(IosPulse(TICK, 1f))
        IosHaptic.SELECTION -> listOf(IosPulse(TICK, .45f))
        // iOS's success is two taps rising, warning a strong tap then a weak one, error three firm taps.
        IosHaptic.SUCCESS -> listOf(IosPulse(TICK, .5f), IosPulse(CLICK, .9f, 90))
        IosHaptic.WARNING -> listOf(IosPulse(CLICK, .9f), IosPulse(TICK, .5f, 140))
        IosHaptic.ERROR -> listOf(IosPulse(CLICK, .75f), IosPulse(CLICK, .75f, 70), IosPulse(CLICK, 1f, 70))
    }

    /** What a phone that cannot play primitives feels instead, as an android.view.HapticFeedbackConstants value. */
    fun fallback(kind: IosHaptic, sdk: Int): Int = when (kind) {
        IosHaptic.LIGHT, IosHaptic.SOFT -> HapticFeedbackConstants.CLOCK_TICK
        IosHaptic.MEDIUM, IosHaptic.RIGID -> HapticFeedbackConstants.CONTEXT_CLICK
        IosHaptic.HEAVY, IosHaptic.WARNING -> HapticFeedbackConstants.LONG_PRESS
        IosHaptic.SELECTION -> if (sdk >= 34) HapticFeedbackConstants.SEGMENT_TICK else HapticFeedbackConstants.CLOCK_TICK
        IosHaptic.SUCCESS -> HapticFeedbackConstants.CONFIRM
        IosHaptic.ERROR -> HapticFeedbackConstants.REJECT
    }

    /** The iOS haptic Folio plays for one of Compose's haptic types, or null to keep the phone's own for it. */
    fun of(type: HapticFeedbackType): IosHaptic? = when (type) {
        // A press and hold that opens something: iOS's Haptic Touch.
        HapticFeedbackType.LongPress -> IosHaptic.MEDIUM
        // Stepping through values, pages and drop targets, and a slider hitting its end.
        HapticFeedbackType.SegmentTick, HapticFeedbackType.TextHandleMove -> IosHaptic.SELECTION
        HapticFeedbackType.SegmentFrequentTick -> IosHaptic.RIGID
        HapticFeedbackType.ContextClick -> IosHaptic.LIGHT
        HapticFeedbackType.GestureEnd -> IosHaptic.LIGHT
        HapticFeedbackType.ToggleOn -> IosHaptic.MEDIUM
        HapticFeedbackType.ToggleOff -> IosHaptic.SOFT
        HapticFeedbackType.Confirm -> IosHaptic.SUCCESS
        HapticFeedbackType.Reject -> IosHaptic.ERROR
        else -> null
    }
}

/**
 * Plays [IosHaptic]s. It follows Android's own Touch feedback switch, and the Folio Haptics switch above it decides whether one exists at
 * all (with it off Folio provides [NoHaptics], which is never wrapped).
 */
internal class IosHapticPlayer(private val context: Context, private val view: View) {
    private val vibrator: Vibrator? = runCatching { context.getSystemService(VibratorManager::class.java)?.defaultVibrator }.getOrNull()

    /** Whether this phone can play the two primitives the patterns use; asked once. */
    private val primitives: Boolean by lazy {
        val v = vibrator ?: return@lazy false
        runCatching { v.hasVibrator() && v.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK, VibrationEffect.Composition.PRIMITIVE_TICK) }
            .getOrDefault(false)
    }

    private fun touchFeedbackOn(): Boolean =
        runCatching { Settings.System.getInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) != 0 }.getOrDefault(true)

    fun play(kind: IosHaptic) {
        if (!touchFeedbackOn()) return
        val v = vibrator
        if (!primitives || v == null) {
            view.performHapticFeedback(IosHaptics.fallback(kind, Build.VERSION.SDK_INT))
            return
        }
        runCatching {
            val composition = VibrationEffect.startComposition()
            IosHaptics.pattern(kind).forEach { composition.addPrimitive(it.primitive, it.scale, it.delayMs) }
            val effect = composition.compose()
            if (Build.VERSION.SDK_INT >= 33) v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
            else v.vibrate(effect)
        }.onFailure { view.performHapticFeedback(IosHaptics.fallback(kind, Build.VERSION.SDK_INT)) }
    }
}

/** Compose's haptic feedback with each type Folio uses played the way iOS plays it; anything else goes to [base] unchanged. */
internal class IosHapticFeedback(private val base: HapticFeedback, private val player: IosHapticPlayer) : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
        val kind = IosHaptics.of(hapticFeedbackType)
        if (kind == null) base.performHapticFeedback(hapticFeedbackType) else player.play(kind)
    }

    fun play(kind: IosHaptic) = player.play(kind)
}

/** [base] with iOS haptics, unless it is [NoHaptics] (haptics off) or already iOS. */
@Composable
internal fun iosHaptics(base: HapticFeedback): HapticFeedback {
    if (base === NoHaptics || base is IosHapticFeedback) return base
    val context = LocalContext.current
    val view = LocalView.current
    return remember(base, context, view) { IosHapticFeedback(base, IosHapticPlayer(context, view)) }
}

/** Plays one [IosHaptic] through [this] when it is iOS haptics, and does nothing when haptics are off. */
internal fun HapticFeedback.ios(kind: IosHaptic) {
    when (this) {
        is IosHapticFeedback -> play(kind)
        NoHaptics -> Unit
        else -> performHapticFeedback(when (kind) {
            IosHaptic.SELECTION -> HapticFeedbackType.SegmentTick
            IosHaptic.SUCCESS -> HapticFeedbackType.Confirm
            IosHaptic.ERROR -> HapticFeedbackType.Reject
            IosHaptic.MEDIUM, IosHaptic.HEAVY, IosHaptic.WARNING -> HapticFeedbackType.LongPress
            else -> HapticFeedbackType.ContextClick
        })
    }
}
