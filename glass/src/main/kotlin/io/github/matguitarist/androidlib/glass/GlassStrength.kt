package io.github.matguitarist.androidlib.glass

/**
 * Liquid Glass strength curve from Clear (0) to Tinted (1). Clear blurs and tints less so more background
 * and edge refraction show; Tinted frosts and darkens it for higher legibility.
 */
object GlassStrength {
    const val DEFAULT = 0.5f

    /** How much the glass's own blur is multiplied by. */
    fun blurScale(strength: Float): Float = piecewise(strength, 0.4f, 1f, 2.6f)

    /** How much the glass's tint opacity is multiplied by. */
    fun tintScale(strength: Float): Float = piecewise(strength, 0.3f, 1f, 2.5f)

    /** Quantizes strength into twentieths so cached blur copies stay bounded. */
    fun step(strength: Float): Float = (strength.coerceIn(0f, 1f) * 20f).let { Math.round(it) / 20f }

    private fun piecewise(s: Float, clear: Float, middle: Float, tinted: Float): Float {
        val t = s.coerceIn(0f, 1f)
        return if (t <= 0.5f) clear + (middle - clear) * (t / 0.5f) else middle + (tinted - middle) * ((t - 0.5f) / 0.5f)
    }
}
