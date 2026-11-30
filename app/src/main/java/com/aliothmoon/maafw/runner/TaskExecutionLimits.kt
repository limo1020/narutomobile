package com.aliothmoon.maafw.runner

object TaskExecutionLimits {
    const val DEFAULT_MINUTES = 30
    const val MIN_MINUTES = 5
    const val MAX_MINUTES = 180
    val presets = listOf(5, 10, 15, 30, 60, 120, 180)

    fun normalize(minutes: Int): Int = minutes.coerceIn(MIN_MINUTES, MAX_MINUTES)
    fun parse(value: String): Int = value.toIntOrNull()?.let(::normalize) ?: DEFAULT_MINUTES
}
