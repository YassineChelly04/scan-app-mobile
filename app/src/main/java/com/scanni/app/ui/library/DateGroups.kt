package com.scanni.app.ui.library

import com.scanni.app.domain.model.Document
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** @param month null for the last seven days */
data class DateGroup(val month: YearMonth?, val isCurrentMonth: Boolean, val documents: List<Document>)

/** Newest first: the last seven days, the rest of this month, then month by month. */
fun groupByDate(documents: List<Document>, today: LocalDate, zone: ZoneId): List<DateGroup> {
    val weekStart = today.minusDays(6)
    val thisMonth = YearMonth.from(today)
    return documents
        .sortedByDescending { it.createdAt }
        .groupBy { document ->
            val day = Instant.ofEpochMilli(document.createdAt).atZone(zone).toLocalDate()
            if (day >= weekStart) null else YearMonth.from(day)
        }
        .map { (month, inGroup) -> DateGroup(month, month == thisMonth, inGroup) }
}
