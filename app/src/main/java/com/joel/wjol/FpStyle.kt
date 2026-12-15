package com.joel.wjol

/**
 * Per-model look flags that are not part of the generated picture spec.
 * HAZY = early/Kenwood-era units: the backlight is a soft, blurry, slightly
 * uneven glow instead of crisp light. Empty until the early-90s units arrive.
 */
object FpStyle {
    private val HAZY: Set<String> = emptySet()
    fun isHazy(id: String): Boolean = id in HAZY
}
