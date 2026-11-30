package com.aliothmoon.maafw.constant

object PreviewFrameRates {
    const val DEFAULT = 30
    val supported: List<Int> = listOf(30, 60, 90, 120)

    fun normalize(value: Int): Int = value.takeIf { it in supported } ?: DEFAULT

    fun parse(value: String?): Int = value?.toIntOrNull()?.let(::normalize) ?: DEFAULT
}
