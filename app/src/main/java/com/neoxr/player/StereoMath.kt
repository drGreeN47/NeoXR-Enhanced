package com.neoxr.player

/** Image coordinates are normalized independently inside each eye, for SBS and OU alike. */
object StereoMath {
    fun sourceX(output: Float, otherMinusSelf: Float, depth: Float): Float =
        output + (depth - 1f) * otherMinusSelf * 0.5f

    fun eyeAspect(width: Int, height: Int, layout: String, full: Boolean): Float {
        if (width <= 0 || height <= 0) return 0f
        if (layout == "off") return width.toFloat() / height
        if (!full) return 0f // preserve the existing anamorphic convention
        return if (layout == "tb") width.toFloat() / (height / 2f)
            else (width / 2f) / height
    }
}
