package com.aliothmoon.maafw.runner

import org.junit.Assert.*
import org.junit.Test

class TaskExecutionLimitsTest {
    @Test fun `invalid stored values cannot disable protection`() {
        listOf("", "off", "9999999999999999").forEach { assertEquals(30, TaskExecutionLimits.parse(it)) }
        assertEquals(5, TaskExecutionLimits.parse("0"))
        assertEquals(5, TaskExecutionLimits.parse("-5"))
        assertEquals(180, TaskExecutionLimits.parse("999"))
    }
    @Test fun `normal selections are preserved`() {
        TaskExecutionLimits.presets.forEach { assertEquals(it, TaskExecutionLimits.parse(it.toString())) }
    }
}
