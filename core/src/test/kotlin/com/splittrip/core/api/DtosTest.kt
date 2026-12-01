package com.splittrip.core.api

import com.splittrip.core.Category
import com.splittrip.core.Currency
import com.splittrip.core.SettlementStrategy
import com.splittrip.core.SplitMode
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class DtosTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `expense request uses SPEC 6 field names and enum names`() {
        val request = ExpenseRequest(
            title = "Dinner", category = Category.FOOD, amountMinor = 60_000, currency = Currency.KRW,
            paidByParticipantId = "p1", mode = SplitMode.SHARES,
            splits = listOf(SplitInputDto("p1", 1), SplitInputDto("p2", 2)), spentOn = "2026-12-01",
        )
        val text = json.encodeToString(ExpenseRequest.serializer(), request)
        assertEquals(
            """{"title":"Dinner","category":"FOOD","amountMinor":60000,"currency":"KRW","paidByParticipantId":"p1",""" +
                """"mode":"SHARES","splits":[{"participantId":"p1","value":1},{"participantId":"p2","value":2}],"spentOn":"2026-12-01"}""",
            text,
        )
        assertEquals(request, json.decodeFromString(ExpenseRequest.serializer(), text))
    }

    @Test
    fun `error body matches SPEC 6`() {
        val body = ErrorBody(ErrorDetail("VALIDATION", "Invalid amount", mapOf("amountMinor" to "must be ≥ 1")))
        assertEquals(
            """{"error":{"code":"VALIDATION","message":"Invalid amount","fields":{"amountMinor":"must be ≥ 1"}}}""",
            json.encodeToString(ErrorBody.serializer(), body),
        )
    }

    @Test
    fun `settlement round-trips`() {
        val dto = SettlementDto(Currency.KRW, SettlementStrategy.OPTIMAL, listOf(TransferDto("a", "c", 40_000)), 6, 4)
        assertEquals(dto, json.decodeFromString(SettlementDto.serializer(), json.encodeToString(SettlementDto.serializer(), dto)))
    }
}
