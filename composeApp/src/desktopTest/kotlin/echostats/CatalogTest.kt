package echostats

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlinx.coroutines.runBlocking

class CatalogTest {
    @Test
    fun keepsOriginalOrderForListeningTimeAndUsesStableAlternateSorts() = runBlocking {
        val rows = listOf(
            rank("Zebra", "North", 40, 4),
            rank("alpha", null, 30, 2),
            rank("ALPHA", "South", 20, 2),
            rank("Other", "North", 10, 5).copy(qualified = 2)
        )
        assertEquals("Other", catalogRows(rows, "", Sort.Qualified).first().name)
        assertEquals(2L, Sort.Qualified.measure(rows.last()))
        assertSame(rows, catalogRows(rows, "", Sort.Time))
        assertEquals(listOf("Zebra", "Other"), catalogRows(rows, "north", Sort.Time).map { it.name })
        assertEquals(listOf("alpha", "ALPHA"), catalogRows(rows, "ALPHA", Sort.Events).map { it.name })
        assertEquals(listOf("alpha", "ALPHA", "Other", "Zebra"), catalogRows(rows, "", Sort.Name).map { it.name })
    }

    private fun rank(name: String, subtitle: String?, ms: Long, count: Long) =
        Rank(name, name, subtitle, ms, count, 0, 0, 0, null, 1, null, null)
}
