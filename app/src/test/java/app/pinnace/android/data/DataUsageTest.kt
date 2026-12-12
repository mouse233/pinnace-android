package app.pinnace.android.data

import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DataUsageTest {

    private val today = LocalDate.of(2026, 12, 12)

    @Test
    fun `the summary always holds seven days ending today`() {
        val summary = listOf(entry(received = 100, sent = 20)).summarizeDataUsage(today)

        assertEquals(DATA_USAGE_WINDOW_DAYS, summary.days.size)
        assertEquals(today.minusDays(6), summary.days.first().date)
        assertEquals(today, summary.days.last().date)
        assertEquals(0L, summary.days.first().totalBytes)
        assertEquals(120L, summary.days.last().totalBytes)
    }

    @Test
    fun `received and sent bytes are both counted and split by metering`() {
        val summary = listOf(
            entry(metered = false, received = 700, sent = 200),
            entry(metered = true, received = 100, sent = 50),
        ).summarizeDataUsage(today)

        val day = summary.days.last()
        assertEquals(900L, day.unmeteredBytes)
        assertEquals(150L, day.meteredBytes)
        assertEquals(1_050L, day.totalBytes)
        assertEquals(900L, summary.unmeteredBytes)
        assertEquals(150L, summary.meteredBytes)
    }

    @Test
    fun `records outside the seven-day window are ignored`() {
        val summary = listOf(
            entry(date = today.minusDays(7), received = 500),
            entry(date = today.minusDays(1), received = 40),
            entry(date = today.plusDays(1), received = 900),
        ).summarizeDataUsage(today)

        assertEquals(40L, summary.totalBytes)
    }

    @Test
    fun `hosts are grouped, sorted by total, and use the current display name`() {
        val summary = listOf(
            entry(hostId = "a", hostName = "Old name", received = 100),
            entry(hostId = "a", hostName = "Older name", metered = true, sent = 50),
            entry(hostId = "b", hostName = "Studio Mac", received = 300),
        ).summarizeDataUsage(
            today,
            currentHostNames = mapOf("a" to "Mac mini"),
        )

        assertEquals(listOf("b", "a"), summary.hosts.map { it.hostId })
        assertEquals("Mac mini", summary.hosts[1].name)
        assertEquals(150L, summary.hosts[1].totalBytes)
        assertEquals(100L, summary.hosts[1].unmeteredBytes)
        assertEquals(50L, summary.hosts[1].meteredBytes)
    }

    @Test
    fun `a deleted host keeps the name stored with its usage`() {
        val summary = listOf(entry(hostId = "gone", hostName = "Office Mac", received = 10))
            .summarizeDataUsage(today, currentHostNames = emptyMap())

        assertEquals("Office Mac", summary.hosts.single().name)
    }

    @Test
    fun `totals keep one decimal for fractional megabytes`() {
        assertEquals("0 KB", formatDataUsage(0, Locale.US))
        assertEquals("1.5 MB", formatDataUsage(1_500_000, Locale.US))
        assertEquals("902.8 MB", formatDataUsage(902_800_000, Locale.US))
        assertEquals("700 MB", formatDataUsage(700_000_000, Locale.US))
    }

    @Test
    fun `axis labels choose the unit that fits the tick`() {
        assertEquals("0", formatDataUsageAxis(0.0, Locale.US))
        assertEquals("250 MB", formatDataUsageAxis(250_000_000.0, Locale.US))
        assertEquals("1.0 GB", formatDataUsageAxis(1_000_000_000.0, Locale.US))
        assertTrue(formatDataUsageAxis(500.0, Locale.US).endsWith(" B"))
    }

    private fun entry(
        date: LocalDate = today,
        hostId: String = "host",
        hostName: String = "Mac",
        metered: Boolean = false,
        received: Long = 0,
        sent: Long = 0,
    ) = DataUsageEntry(
        day = date.toEpochDay(),
        hostId = hostId,
        hostName = hostName,
        metered = metered,
        receivedBytes = received,
        sentBytes = sent,
    )
}
