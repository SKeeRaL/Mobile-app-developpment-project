package com.splittrip.server

import com.splittrip.core.Category
import com.splittrip.core.Currency
import com.splittrip.server.export.CsvExport
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** `GET /trips/{id}/export.csv`: stored numbers only, safe text cells, one row per expense plus a total. */
class ExportRoutesTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `the CSV has the stored amounts, shares and a total row`() = withServer(dir) { _, client ->
        val t = client.sharedTrip()
        val all = t.allPids
        client.addExpense(t.owner.token, t.trip.id, equalExpense("Taxi", 30_000, t.ownerPid, all, spentOn = "2026-12-01", category = Category.TRANSPORT))
        client.addExpense(t.owner.token, t.trip.id, equalExpense("Museum", 900, t.ownerPid, all, Currency.USD, spentOn = "2026-12-02"))
        client.addExpense(t.second.token, t.trip.id, equalExpense("=1+1", 3_000, t.secondPid, all, spentOn = "2026-12-03"))
        client.addExpense(t.third.token, t.trip.id, equalExpense("Dinner, late", 9_000, t.thirdPid, all, spentOn = "2026-12-04"))

        val response = client.getWith("${t.base}/export.csv", t.second.token)
        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue(response.contentType()!!.match(ContentType.Text.CSV))
        assertTrue(response.headers[HttpHeaders.ContentDisposition]!!.contains("splittrip-trip-t.csv"))

        val body = response.bodyAsText()
        assertTrue(body.startsWith(CsvExport.BOM))
        val lines = body.removePrefix(CsvExport.BOM).split("\r\n")
        assertEquals("", lines.last())
        assertEquals(
            "date,title,category,paid_by,amount,currency,rate,rate_source,amount_KRW,share_Alice_KRW,share_Bob_KRW,share_Chloe_KRW",
            lines[0],
        )
        assertTrue(lines[1].startsWith("2026-12-01,Taxi,Transport,Alice,30000,KRW,"), lines[1])
        assertTrue(lines[1].endsWith(",30000,10000,10000,10000"), lines[1])
        assertTrue(lines[2].startsWith("2026-12-02,Museum,Food,Alice,9.00,USD,"), lines[2])
        assertTrue(lines[2].endsWith(",13500,4500,4500,4500"), lines[2])
        assertTrue(lines[3].startsWith("2026-12-03,'=1+1,Food,Bob,3000,KRW,"), lines[3])
        assertTrue(lines[4].startsWith("2026-12-04,\"Dinner, late\",Food,Chloe,9000,KRW,"), lines[4])
        assertEquals(",TOTAL,,,,,,,55500,18500,18500,18500", lines[5])
        assertEquals(7, lines.size)
    }

    @Test
    fun `an empty trip exports its header and a zero total`() = withServer(dir) { _, client ->
        val t = client.sharedTrip(baseCurrency = Currency.EUR)
        val lines = client.getWith("${t.base}/export.csv", t.owner.token).bodyAsText().removePrefix(CsvExport.BOM).split("\r\n")
        assertEquals(",TOTAL,,,,,,,0.00,0.00,0.00,0.00", lines[1])
    }

    @Test
    fun `cells and file names are safe`() {
        assertEquals("'@cmd", CsvExport.text("@cmd"))
        assertEquals("'-2+3", CsvExport.text("-2+3"))
        assertEquals("plain", CsvExport.text("plain"))
        assertEquals("\"say \"\"hi\"\"\"", CsvExport.quote("say \"hi\""))
        assertEquals("\"a\nb\"", CsvExport.quote("a\nb"))
        assertEquals("splittrip-jeju-2026.csv", CsvExport.fileName("  Jeju / 2026! "))
        assertEquals("splittrip-제주도.csv", CsvExport.fileName("제주도"))
        assertEquals("splittrip-trip.csv", CsvExport.fileName("***"))
        assertEquals("1234.56", CsvExport.money(123_456, Currency.EUR))
        assertEquals("-5", CsvExport.money(-5, Currency.KRW))
    }
}
