package kz.siva.app.feature.ai

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kz.siva.app.net.Api
import kz.siva.app.net.ApiException
import kz.siva.app.net.FakeEnv
import kz.siva.app.net.FakeTokens
import kz.siva.app.net.Script
import kz.siva.app.net.text

class ChatApiTest {
    private val base = "https://studenthub.example"
    private val script = Script()
    private val tokens = FakeTokens("sess.token")
    private val chat = HttpChatApi(Api(tokens, FakeEnv(base, "kk"), script.engine))

    @Test fun postsHistoryAndProfileWithSessionAndOrigin() = runTest {
        script.answer(body = """{"text":"  Сәлем!  "}""")
        val r = chat.send("kk", listOf(ChatMsg("user", "hi"), ChatMsg("assistant", "yo"), ChatMsg("user", "more")), ChatProfile("econ", 2))
        assertEquals("Сәлем!", r.text)
        assertFalse(r.hasAction)
        val req = script.requests.single()
        assertEquals("$base/api/chat", req.url.toString())
        assertEquals(base, req.headers["Origin"])
        assertEquals("sh_session=sess.token", req.headers["Cookie"])
        val body = Json.parseToJsonElement(req.text()).jsonObject
        assertEquals("kk", body["lang"]!!.jsonPrimitive.content)
        val msgs = body["messages"]!!.jsonArray
        assertEquals(3, msgs.size)
        assertEquals("assistant", msgs[1].jsonObject["role"]!!.jsonPrimitive.content)
        assertEquals("more", msgs[2].jsonObject["content"]!!.jsonPrimitive.content)
        assertEquals("econ", body["profile"]!!.jsonObject["spec"]!!.jsonPrimitive.content)
        assertEquals("2", body["profile"]!!.jsonObject["course"]!!.jsonPrimitive.content)
    }

    @Test fun englishUiAsksTheServerInRussianAndEmptyProfileFieldsAreOmitted() {
        val b = chatBody("ru", listOf(ChatMsg("user", "x")), ChatProfile())
        assertEquals("ru", b["lang"]!!.jsonPrimitive.content)
        assertTrue(b["profile"]!!.jsonObject.isEmpty())
        assertEquals("ru", chatBody("en", emptyList(), ChatProfile())["lang"]!!.jsonPrimitive.content)
    }

    @Test fun guestSendsNoCookie() = runTest {
        script.answer(body = """{"text":"ok"}""")
        HttpChatApi(Api(FakeTokens(), FakeEnv(base, "ru"), script.engine)).send("ru", listOf(ChatMsg("user", "x")), ChatProfile())
        assertNull(script.requests.single().headers["Cookie"])
    }

    @Test fun quotaErrorKeepsTheServersTextAndCode() = runTest {
        script.answer(429, """{"error":{"code":"day","message":"Бүгінгі AI-чат лимиті таусылды (тәулігіне 20 сұрақ). Ертең қайта келіңіз."}}""")
        val e = assertFailsWith<ApiException> { chat.send("kk", listOf(ChatMsg("user", "x")), ChatProfile()) }
        assertEquals(429, e.status)
        assertEquals("day", e.code)
        assertTrue(e.message.contains("тәулігіне 20 сұрақ"))
    }

    @Test fun replyParsing() {
        assertEquals("…", parseChatReply("{}").text)
        assertEquals("…", parseChatReply("not json").text)
        assertEquals("…", parseChatReply("""{"text":"   "}""").text)
        assertEquals("a\nb", parseChatReply("""{"text":"a\nb"}""").text)
        assertTrue(parseChatReply("""{"text":"x","action":{"type":"platonus_certificate"}}""").hasAction)
        assertFalse(parseChatReply("""{"text":"x","action":null}""").hasAction)
    }

    @Test fun historyIsTheLast16TurnsStartingWithTheStudent() {
        val all = (1..40).map { ChatMsg(if (it % 2 == 1) "user" else "assistant", "m$it") }
        val h = requestHistory(all)
        assertEquals(16, h.size)
        assertEquals("m25", h.first().content)
        // an assistant turn at the cut is dropped
        val odd = requestHistory(all.drop(1))
        assertTrue(odd.first().isUser)
        assertEquals(emptyList(), requestHistory(listOf(ChatMsg("assistant", "a"))))
    }

    @Test fun storedMessagesRoundTripAndBadDataIsDropped() {
        val list = listOf(ChatMsg("user", "Сәлем \"quoted\"\nline"), ChatMsg("assistant", "**ok**"))
        assertEquals(list, decodeMsgs(encodeMsgs(list)))
        assertEquals(emptyList(), decodeMsgs("garbage"))
        assertEquals(emptyList(), decodeMsgs(null))
        assertEquals(listOf(ChatMsg("user", "a")), decodeMsgs("""[{"role":"system","content":"x"},{"role":"user","content":"a"},{"role":"user","content":" "}]"""))
    }
}
