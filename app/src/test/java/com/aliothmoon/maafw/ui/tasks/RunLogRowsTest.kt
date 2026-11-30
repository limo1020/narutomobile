package com.aliothmoon.maafw.ui.tasks

import com.aliothmoon.maafw.i18n.uiTextFromProject
import com.aliothmoon.maafw.runner.*
import org.junit.Assert.*
import org.junit.Test

class RunLogRowsTest {
    private fun line(id: Long, edge: RunLogTaskEdge? = null, kind: RunLogKind = RunLogKind.Info) =
        RunLogEntry(id, id * 1000, kind, uiTextFromProject("line $id"), task = edge?.let { RunLogTaskMark(it, "组织") })

    private val lines = listOf(
        line(1, RunLogTaskEdge.Start), line(2), line(3, RunLogTaskEdge.Succeeded),
        line(4, RunLogTaskEdge.Start), line(5, kind = RunLogKind.Error), line(6, RunLogTaskEdge.Failed, RunLogKind.Error),
        line(7), // Home recovery belongs to the task that failed.
        line(8, RunLogTaskEdge.Start), line(9),
    )

    @Test fun `completed tasks collapse while errors and the current task stay open`() {
        val rows = buildRunLogRows(groupRunLog(lines), true, emptyMap(), null)
        assertEquals(listOf(false, true, true), rows.filterIsInstance<RunLogHeaderRow>().map { it.expanded })
        assertEquals(listOf(5L, 6L, 7L, 9L), rows.filterIsInstance<RunLogLineRow>().map { it.entry.id })
        assertEquals(3, rows.filterIsInstance<RunLogHeaderRow>().size) // Repeated task labels stay separate.
    }

    @Test fun `users can expand a successful task and collapse an error task`() {
        val rows = buildRunLogRows(groupRunLog(lines), true, mapOf(1L to true, 4L to false), null)
        assertEquals(listOf(2L, 9L), rows.filterIsInstance<RunLogLineRow>().map { it.entry.id })
    }

    @Test fun `raw truncation notice follows its row through folding`() {
        val closed = buildRunLogRows(groupRunLog(lines), true, emptyMap(), 2)
        assertTrue(closed.none { it is RunLogOmittedRow })
        val open = buildRunLogRows(groupRunLog(lines), true, mapOf(1L to true), 2)
        assertEquals(1, open.filterIsInstance<RunLogOmittedRow>().size)
        assertTrue(open.map { it.key }.distinct().size == open.size)
    }

    @Test fun `a stopped task stays interrupted even before the round finishes`() {
        val stopped = groupRunLog(listOf(line(1, RunLogTaskEdge.Start), line(2, RunLogTaskEdge.Cancelled)))
        val rows = buildRunLogRows(stopped, true, emptyMap(), null)
        assertEquals(RunLogTaskStatus.Interrupted, (rows.first() as RunLogHeaderRow).status)
        assertEquals(1_000L, (rows.first() as RunLogHeaderRow).elapsedMillis)
        assertEquals(2L, (rows.last() as RunLogLineRow).entry.id)
    }

    @Test fun `problem filtering remains flat and visible`() {
        val problems = lines.filter { it.kind == RunLogKind.Error }
        val rows = buildRunLogRows(groupRunLog(problems), false, emptyMap(), null)
        assertTrue(rows.all { it is RunLogLineRow })
        assertEquals(listOf(5L, 6L), rows.filterIsInstance<RunLogLineRow>().map { it.entry.id })
    }
}
