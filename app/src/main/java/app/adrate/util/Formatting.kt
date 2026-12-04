package app.adrate.util

import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Postgres `timestamptz` as JSON ("2026-12-04T17:01:02.123456+00:00") to epoch milliseconds. */
fun parseTimestampMs(value: String): Long? =
    runCatching { OffsetDateTime.parse(value).toInstant().toEpochMilli() }.getOrNull()

/** Seconds as m:ss (ads are short). */
fun formatDuration(ms: Long): String {
    val totalSeconds = (ms.coerceAtLeast(0) + 999) / 1000
    return "%d:%02d".format(Locale.ROOT, totalSeconds / 60, totalSeconds % 60)
}

private val dateTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
private val dateFormatter: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

fun formatDateTime(epochMs: Long, locale: Locale = Locale.getDefault()): String =
    dateTimeFormatter.withLocale(locale).format(Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()))

fun formatDate(epochMs: Long, locale: Locale = Locale.getDefault()): String =
    dateFormatter.withLocale(locale).format(Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()))

fun formatTimestamp(value: String): String = parseTimestampMs(value)?.let { formatDateTime(it) } ?: value
