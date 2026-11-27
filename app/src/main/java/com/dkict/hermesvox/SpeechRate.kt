package com.dkict.hermesvox

import java.util.Locale
import kotlin.math.roundToInt

object SpeechRate {
 const val MIN = 0.75f
 const val MAX = 2.0f
 const val DEFAULT = 1.15f
 const val STEP = 0.05f
 const val STEP_MAX = 25

 fun clamp(rate: Float): Float =
  if (rate.isNaN()) DEFAULT else rate.coerceIn(MIN, MAX)

 fun fromProgress(progress: Int): Float =
  clamp(MIN + progress.coerceIn(0, STEP_MAX) * STEP)

 fun toProgress(rate: Float): Int =
  ((clamp(rate) - MIN) / STEP).roundToInt().coerceIn(0, STEP_MAX)

 fun format(rate: Float): String =
  "Spreeksnelheid: ${String.format(Locale("nl", "NL"), "%.2f", clamp(rate))}x"
}
