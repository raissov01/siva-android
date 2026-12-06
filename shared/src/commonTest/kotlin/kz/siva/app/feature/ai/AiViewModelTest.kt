package kz.siva.app.feature.ai

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kz.siva.app.core.Lang
import kz.siva.app.net.ApiException
import kz.siva.app.net.testPrefs

private class FakeChatApi : ChatApi {
    val calls = mutableListOf<List<ChatMsg>>()
    var langs = mutableListOf<String>()
    var profiles = mutableListOf<ChatProfile>()
    var next: suspend () -> ChatReply = { ChatReply("answer") }
    override suspend fun send(lang: String, messages: List<ChatMsg>, profile: ChatProfile): ChatReply {
        calls += messages; langs += lang; profiles += profile
        return next()
    }
}

private class MemStore(var saved: List<ChatMsg> = emptyList()) : ChatStore {
    override fun load() = saved
    override fun save(messages: List<ChatMsg>) { saved = messages }
}

@OptIn(ExperimentalCoroutinesApi::class)
class AiViewModelTest {
    private val api = FakeChatApi()
    private val store = MemStore()
    private val prefs = testPrefs()

    @BeforeTest fun up() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @AfterTest fun down() { Dispatchers.resetMain() }

    private fun vm(signedIn: Boolean = true) = AiViewModel(api, store, prefs, MutableStateFlow(signedIn))

    @Test fun sendAppendsTheQuestionAndTheAnswerAndPersists() {
        val vm = vm()
        vm.setDraft("  Сәлем  ")
        vm.send()
        val ui = vm.ui.value
        assertEquals(listOf(ChatMsg("user", "Сәлем"), ChatMsg("assistant", "answer")), ui.messages)
        assertEquals("", ui.draft)
        assertFalse(ui.busy)
        assertNull(ui.error)
        assertEquals(ui.messages, store.saved)
        assertEquals(listOf("kk"), api.langs)
    }

    @Test fun profileAndLanguageGoToTheServer() {
        prefs.update { it.copy(lang = Lang.RU, spec = "it", course = 3) }
        vm().send("hi")
        assertEquals(listOf("ru"), api.langs)
        assertEquals(ChatProfile("it", 3), api.profiles.single())
    }

    @Test fun emptyOrBusyDoesNotSend() {
        val gate = CompletableDeferred<ChatReply>()
        api.next = { gate.await() }
        val vm = vm()
        vm.send("   ")
        assertEquals(0, api.calls.size)
        vm.send("one")
        assertTrue(vm.ui.value.busy)
        vm.send("two")
        assertEquals(1, api.calls.size)
        assertEquals(1, vm.ui.value.messages.size)
        gate.complete(ChatReply("done"))
        assertFalse(vm.ui.value.busy)
        assertEquals(2, vm.ui.value.messages.size)
    }

    @Test fun quotaMessageIsShownVerbatimAndDayLimitIsNotRetryable() {
        val text = "Бүгінгі AI-чат лимиті таусылды (тәулігіне 20 сұрақ). Ертең қайта келіңіз."
        api.next = { throw ApiException(429, "day", text) }
        val vm = vm(signedIn = false)
        vm.send("hi")
        val err = assertNotNull(vm.ui.value.error)
        assertEquals(text, err.message)
        assertTrue(err.quota)
        assertFalse(err.retryable)
        assertFalse(vm.ui.value.busy)
        // the student's turn stays in the conversation
        assertEquals(listOf(ChatMsg("user", "hi")), vm.ui.value.messages)
    }

    @Test fun minuteLimitCanBeRetriedAndRetryDoesNotDuplicateTheQuestion() {
        var n = 0
        api.next = { if (n++ == 0) throw ApiException(429, "minute", "Слишком частые запросы. Повторите через минуту.") else ChatReply("ok") }
        val vm = vm()
        vm.send("hi")
        assertTrue(vm.ui.value.error!!.retryable)
        assertTrue(vm.ui.value.canRetry)
        vm.retry()
        assertNull(vm.ui.value.error)
        assertEquals(listOf(ChatMsg("user", "hi"), ChatMsg("assistant", "ok")), vm.ui.value.messages)
        assertEquals(2, api.calls.size)
        assertEquals(api.calls[0], api.calls[1])
    }

    @Test fun offlineAndBodylessErrorsUseTheSitesTexts() {
        api.next = { throw ApiException(0, "offline", "server text") }
        val vm = vm()
        vm.send("a")
        assertEquals("Байланыс жоқ. Интернетті тексеріңіз.", vm.ui.value.error!!.message)
        assertTrue(vm.ui.value.error!!.retryable)
        api.next = { throw ApiException(503, "http_503", "Сервер қатесі (503). Кейінірек қайталаңыз.") }
        vm.retry()
        assertEquals("ЖИ чат уақытша қолжетімсіз.", vm.ui.value.error!!.message)
        api.next = { throw ApiException(500, "http_500", "x") }
        vm.retry()
        assertEquals("Қате: HTTP 500", vm.ui.value.error!!.message)
        api.next = { throw ApiException(502, "upstream", "AI сервисі жауап бермеді. Кейінірек қайталаңыз.") }
        vm.retry()
        assertEquals("AI сервисі жауап бермеді. Кейінірек қайталаңыз.", vm.ui.value.error!!.message)
    }

    @Test fun unexpectedFailureBecomesAnOfflineStyleError() {
        api.next = { throw IllegalStateException("boom") }
        val vm = vm()
        vm.send("a")
        assertEquals(0, vm.ui.value.error!!.status)
        assertFalse(vm.ui.value.busy)
    }

    @Test fun conversationIsRestoredAndOnlyTheLast16TurnsAreSent() {
        store.saved = (1..30).map { ChatMsg(if (it % 2 == 1) "user" else "assistant", "m$it") } .dropLast(1)
        val vm = vm()
        assertEquals(29, vm.ui.value.messages.size)
        vm.send("fresh")
        val sent = api.calls.single()
        assertTrue(sent.size <= 16)
        assertTrue(sent.first().isUser)
        assertEquals("fresh", sent.last().content)
        assertEquals(31, vm.ui.value.messages.size)
    }

    @Test fun danglingQuestionAfterRestartOffersRetry() {
        store.saved = listOf(ChatMsg("user", "lost"))
        val vm = vm()
        assertTrue(vm.ui.value.canRetry)
        vm.retry()
        assertEquals(listOf(ChatMsg("user", "lost"), ChatMsg("assistant", "answer")), vm.ui.value.messages)
    }

    @Test fun clearEmptiesTheChatAndTheStore() {
        val vm = vm()
        vm.send("hi")
        vm.clear()
        assertEquals(emptyList(), vm.ui.value.messages)
        assertEquals(emptyList(), store.saved)
    }

    @Test fun draftIsCappedAtTheServersLimit() {
        val vm = vm()
        vm.setDraft("x".repeat(2500))
        assertEquals(ChatLimits.MAX_LEN, vm.ui.value.draft.length)
    }

    @Test fun signedOutStateIsExposed() {
        assertFalse(vm(signedIn = false).signedIn.value)
        assertTrue(vm(signedIn = true).signedIn.value)
    }
}
