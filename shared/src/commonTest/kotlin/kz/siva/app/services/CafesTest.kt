package kz.siva.app.services

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kz.siva.app.net.Api
import kz.siva.app.net.FakeEnv
import kz.siva.app.net.FakeTokens
import kz.siva.app.net.Script
import kz.siva.app.net.text

class CafesTest {
    private val latte = CafeItem(id = 5, nameKk = "Латте", price = 90000, options = listOf(
        CafeOption("size", "Көлемі", required = true, choices = listOf(CafeChoice("s", "S", delta = 0), CafeChoice("l", "L", delta = 30000))),
        CafeOption("syrup", "Сироп", multi = true, choices = listOf(CafeChoice("van", "Ваниль", delta = 20000), CafeChoice("car", "Карамель", delta = 20000))),
    ))

    @Test fun priceAndDefaults() {
        assertEquals(mapOf("size" to listOf("s")), Cafes.defaults(latte))
        assertEquals(160000, Cafes.unitPrice(latte, mapOf("size" to listOf("l"), "syrup" to listOf("van", "car"))))
        assertEquals(listOf("size"), Cafes.missing(latte, emptyMap()).map { it.id })
        assertEquals("1 600 ₸", Cafes.money(160000))
        assertEquals(Cafes.lineKey(5, mapOf("b" to listOf("2", "1"), "a" to listOf("x"))), Cafes.lineKey(5, mapOf("a" to listOf("x"), "b" to listOf("1", "2"))))
    }

    @Test fun placeSendsIdsNotPrices() = runTest {
        val script = Script()
        script.answer(201, """{"order":{"id":9,"pickupCode":"A12","status":"new","total":160000},"duplicate":false}""")
        val repo = CafeRepository(Api(FakeTokens("t"), FakeEnv("http://127.0.0.1:8080"), script.engine))
        val o = repo.place(1, listOf(CartLine("k", 5, 2, mapOf("size" to listOf("l")))), "2026-11-07T10:00:00Z", "pickup", "", "key-123456")
        assertEquals("A12", o.pickupCode)
        val body = script.requests.single().text()
        assertTrue(body.contains("\"itemId\":5") && body.contains("\"qty\":2") && body.contains("\"size\":[\"l\"]") && body.contains("\"key\":\"key-123456\""), body)
        assertTrue(!body.contains("price"), body)
    }
}
