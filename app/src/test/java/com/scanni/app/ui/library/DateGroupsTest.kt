package com.scanni.app.ui.library

import com.scanni.app.domain.model.Document
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class DateGroupsTest {

    private val today = LocalDate.of(2026, 12, 25)

    private fun doc(date: LocalDate) = Document(
        id = date.toString(), title = "", folderId = null,
        createdAt = date.atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli(),
        updatedAt = 0, pageCount = 1, thumbPath = null,
    )

    @Test
    fun `groups run from the last seven days back through the months`() {
        val dates = listOf("2025-12-30", "2026-12-25", "2026-12-18", "2026-12-19", "2026-11-02").map(LocalDate::parse)

        val groups = groupByDate(dates.map(::doc), today, ZoneOffset.UTC)

        assertEquals(listOf(null, YearMonth.of(2026, 12), YearMonth.of(2026, 11), YearMonth.of(2025, 12)), groups.map { it.month })
        assertEquals(listOf("2026-12-25", "2026-12-19"), groups[0].documents.map { it.id })
        assertEquals(listOf(false, true, false, false), groups.map { it.isCurrentMonth })
    }

    @Test
    fun `nothing in, nothing out`() = assertEquals(emptyList<DateGroup>(), groupByDate(emptyList(), today, ZoneOffset.UTC))
}
