package com.moviediary.ui.diary

import java.util.Calendar
import java.util.Date
import java.util.GregorianCalendar

// Проверяет соответствие даты заданной точности и учитывает реальное число дней в месяце.
internal fun WatchConfirmation.isValidDate(): Boolean {
    if (precision == DatePrecision.UNKNOWN) return watchedAt == null
    val parts = watchedAt?.split('-') ?: return false
    val lengths = when (precision) {
        DatePrecision.DAY -> listOf(4, 2, 2)
        DatePrecision.MONTH -> listOf(4, 2)
        DatePrecision.YEAR -> listOf(4)
        DatePrecision.UNKNOWN -> return false
    }
    if (parts.map(String::length) != lengths || parts.any { part -> part.any { it !in '0'..'9' } }) return false
    val (year, month, day) = parts.map(String::toInt) + listOf(1, 1)
    if (year == 0 || month !in 1..12) return false
    val calendar = GregorianCalendar(year, month - 1, 1).apply { gregorianChange = Date(Long.MIN_VALUE) }
    return day in 1..calendar.getActualMaximum(Calendar.DAY_OF_MONTH)
}
