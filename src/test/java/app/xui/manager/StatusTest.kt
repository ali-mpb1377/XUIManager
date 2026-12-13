package app.xui.manager

import org.junit.Assert.*
import org.junit.Test

class StatusTest {
    @Test fun parsesAndKeepsMissingValuesNull() {
        val s = parseStatus("""{"success":true,"obj":{"cpu":12.7,"mem":{"current":1,"total":4},"unavailableMetrics":["cpu"]}}""")
        assertNull(s.cpu); assertEquals(25, s.ram); assertNull(s.disk)
    }
}
