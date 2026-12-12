package app.pinnace.android.data

import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/**
 * Traffic one host moved on one local day, split by what the system reports about the network that
 * carried it. [day] is a [LocalDate] epoch day; the record survives host renames because it also
 * keeps the display name seen at the time.
 */
@Serializable
data class DataUsageEntry(
    val day: Long,
    val hostId: String,
    val hostName: String,
    val metered: Boolean,
    val receivedBytes: Long = 0,
    val sentBytes: Long = 0,
) {
    val totalBytes: Long get() = receivedBytes + sentBytes
}

/** One bar of the seven-day chart. */
internal data class DailyDataUsage(
    val date: LocalDate,
    val unmeteredBytes: Long,
    val meteredBytes: Long,
) {
    val totalBytes: Long get() = unmeteredBytes + meteredBytes
}

/** One row of the By Mac list. */
internal data class HostDataUsage(
    val hostId: String,
    val name: String,
    val unmeteredBytes: Long,
    val meteredBytes: Long,
) {
    val totalBytes: Long get() = unmeteredBytes + meteredBytes
}

/** Everything the Data Usage screen shows, already narrowed to its day window. */
internal data class DataUsageSummary(
    val days: List<DailyDataUsage>,
    val hosts: List<HostDataUsage>,
) {
    val unmeteredBytes: Long get() = days.sumOf { it.unmeteredBytes }
    val meteredBytes: Long get() = days.sumOf { it.meteredBytes }
    val totalBytes: Long get() = unmeteredBytes + meteredBytes
    val isEmpty: Boolean get() = totalBytes == 0L
}

/**
 * Builds the seven-day window ending at [today], filling days without traffic with zeroes so the
 * chart keeps one place per weekday. Current host names win over the name stored with a record, so
 * renaming a Mac updates old totals too.
 */
internal fun List<DataUsageEntry>.summarizeDataUsage(
    today: LocalDate,
    days: Int = DATA_USAGE_WINDOW_DAYS,
    currentHostNames: Map<String, String> = emptyMap(),
): DataUsageSummary {
    val lastDay = today.toEpochDay()
    val firstDay = lastDay - (days - 1)
    val window = filter { it.day in firstDay..lastDay }
    val byDay = window.groupBy { it.day }

    val daily = (0 until days).map { offset ->
        val date = LocalDate.ofEpochDay(firstDay + offset)
        val entries = byDay[date.toEpochDay()].orEmpty()
        DailyDataUsage(
            date = date,
            unmeteredBytes = entries.sumOf { if (it.metered) 0L else it.totalBytes },
            meteredBytes = entries.sumOf { if (it.metered) it.totalBytes else 0L },
        )
    }

    val hosts = window
        .groupBy { it.hostId }
        .map { (hostId, entries) ->
            HostDataUsage(
                hostId = hostId,
                name = currentHostNames[hostId]?.takeIf { it.isNotBlank() }
                    ?: entries.maxByOrNull { it.day }?.hostName?.takeIf { it.isNotBlank() }
                    ?: hostId,
                unmeteredBytes = entries.sumOf { if (it.metered) 0L else it.totalBytes },
                meteredBytes = entries.sumOf { if (it.metered) it.totalBytes else 0L },
            )
        }
        .sortedWith(
            compareByDescending<HostDataUsage> { it.totalBytes }
                .thenBy { it.name.lowercase(Locale.getDefault()) },
        )

    return DataUsageSummary(days = daily, hosts = hosts)
}

/**
 * Totals use decimal units (the same convention as
 * [app.pinnace.android.session.formatTrafficVolume]) and keep one decimal for fractional values,
 * matching the original Data Usage page.
 */
internal fun formatDataUsage(bytes: Long, locale: Locale = Locale.getDefault()): String {
    if (bytes <= 0L) return "0 KB"
    val value = bytes.toDouble()
    return when {
        value >= 1_000_000_000.0 -> formatDataUnit(value / 1_000_000_000.0, "GB", locale)
        value >= 1_000_000.0 -> formatDataUnit(value / 1_000_000.0, "MB", locale)
        value >= 1_000.0 -> formatDataUnit(value / 1_000.0, "KB", locale)
        else -> String.format(locale, "%.0f B", value)
    }
}

/** Axis labels stay short and carry the unit that fits the tick's magnitude. */
internal fun formatDataUsageAxis(
    bytes: Double,
    locale: Locale = Locale.getDefault(),
): String {
    val value = bytes.coerceAtLeast(0.0)
    return when {
        value >= 1_000_000_000.0 -> String.format(locale, "%.1f GB", value / 1_000_000_000.0)
        value >= 1_000_000.0 -> {
            val megabytes = value / 1_000_000.0
            if (megabytes >= 10.0 || abs(megabytes - megabytes.roundToInt()) < 0.05) {
                String.format(locale, "%.0f MB", megabytes)
            } else {
                String.format(locale, "%.1f MB", megabytes)
            }
        }

        value >= 1_000.0 -> String.format(locale, "%.0f KB", value / 1_000.0)
        value > 0.0 -> String.format(locale, "%.0f B", value)
        else -> "0"
    }
}

private fun formatDataUnit(value: Double, unit: String, locale: Locale): String =
    if (abs(value - value.roundToInt()) < 0.05) {
        String.format(locale, "%.0f %s", value, unit)
    } else {
        String.format(locale, "%.1f %s", value, unit)
    }

/** Days kept on disk. The screen reads the last seven; older records are dropped after a month. */
internal const val DATA_USAGE_RETENTION_DAYS = 30

/** Days in the chart and in the totals above the By Mac list. */
internal const val DATA_USAGE_WINDOW_DAYS = 7
