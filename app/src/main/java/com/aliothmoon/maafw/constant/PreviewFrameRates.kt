package com.aliothmoon.maafw.constant

object PreviewFrameRates {
    const val DEFAULT = 30
    const val LOW_POWER = 20
    val supported: List<Int> = listOf(30, 60, 90, 120)

    fun normalize(value: Int): Int = value.takeIf { it == LOW_POWER || it in supported } ?: DEFAULT

    fun target(preference: Int, lowPower: Boolean): Int =
        if (lowPower) LOW_POWER else normalize(preference)

    fun parse(value: String?): Int = value?.toIntOrNull()?.let(::normalize) ?: DEFAULT
}
