package kz.siva.app.feature.campus

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kz.siva.app.feature.campus.surveys.Answer
import kz.siva.app.feature.campus.surveys.Survey
import kz.siva.app.feature.campus.surveys.SurveyFlowViewModel
import kz.siva.app.feature.campus.surveys.SurveyList
import kz.siva.app.feature.campus.surveys.SurveyListViewModel
import kz.siva.app.feature.campus.surveys.SurveysApi
import kz.siva.app.feature.campus.surveys.answersPayload
import kz.siva.app.feature.campus.surveys.canContinue
import kz.siva.app.feature.campus.surveys.flowPct
import kz.siva.app.feature.campus.surveys.toggleOption
import kz.siva.app.net.ApiJson
import kz.siva.app.net.text

/** Shapes: frontend/src/lib/voice.ts (Survey, Question) and backend/internal/surveys; the endpoints need an account, so there is no live sample. */
class SurveysTest {
    private val survey = """{"id":3,"university":"KATU","title":"Оқу сапасы","intro":"Қысқа сауалнама","anonymous":true,"status":"published","closesAt":"2026-12-20T00:00:00Z","done":false,
        "audience":{"faculties":[],"courses":[],"groups":[]},"responses":12,"questions":[
        {"id":"q1","type":"single","text":"Қанағаттанасыз ба?","required":true,"options":["Иә","Жоқ"]},
        {"id":"q2","type":"multiple","text":"Не ұнады?","required":false,"options":["А","Б","В"]},
        {"id":"q3","type":"scale","text":"Баға","required":true,"max":10,"minLabel":"нашар","maxLabel":"өте жақсы"},
        {"id":"q4","type":"text","text":"Пікір","required":false},
        {"id":"q5","type":"matrix","text":"Пәндер","required":true,"rows":["Мат","Физ"],"max":5}]}"""
    private val s get() = ApiJson.decodeFromString(Survey.serializer(), survey)

    @Test fun parses() {
        val l = ApiJson.decodeFromString(SurveyList.serializer(), """{"surveys":[$survey]}""").surveys.single()
        assertEquals(5, l.questions.size); assertTrue(l.anonymous); assertEquals(10, l.questions[2].max); assertEquals(listOf("Мат", "Физ"), l.questions[4].rows)
        assertTrue(ApiJson.decodeFromString(SurveyList.serializer(), """{"surveys":[]}""").surveys.isEmpty())
    }

    @Test fun requiredQuestionsBlockUntilAnswered() {
        val q = s.questions
        assertFalse(canContinue(q[0], null)); assertTrue(canContinue(q[0], Answer.Num(0))); assertFalse(canContinue(q[0], Answer.Num(5)))
        assertTrue(canContinue(q[1], null)); assertFalse(canContinue(q[2], Answer.Num(0))); assertTrue(canContinue(q[2], Answer.Num(10))); assertFalse(canContinue(q[2], Answer.Num(11)))
        assertFalse(canContinue(q[4], Answer.Many(listOf(3, 0)))); assertTrue(canContinue(q[4], Answer.Many(listOf(3, 4))))
        assertTrue(canContinue(q[3], Answer.Text("  ")))
    }

    @Test fun payloadLeavesOutUntouchedOptionalQuestions() {
        val a = mapOf("q1" to Answer.Num(1), "q2" to Answer.Many(emptyList()), "q3" to Answer.Num(7), "q4" to Answer.Text("  жақсы  "), "q5" to Answer.Many(listOf(3, 4)))
        assertEquals("""{"q1":1,"q3":7,"q4":"жақсы","q5":[3,4]}""", answersPayload(s.questions, a).toString())
        assertEquals(listOf(0, 2), toggleOption(Answer.Many(listOf(2)), 0).v); assertEquals(listOf(2), toggleOption(Answer.Many(listOf(0, 2)), 0).v)
        assertEquals(0, flowPct(0, 5)); assertEquals(40, flowPct(2, 5)); assertEquals(100, flowPct(9, 5)); assertEquals(0, flowPct(1, 0))
    }

    @Test fun listAndErrors() = runTest {
        val sv = Server()
        val vm = SurveyListViewModel(SurveysApi(sv.api), signedIn())
        sv.script.answer(body = """{"surveys":[$survey]}"""); vm.load()
        assertEquals("/api/surveys", sv.path()); assertEquals(1, vm.state.value.data?.size)
        sv.script.answer(403, errorJson("consent_required", "Алдымен келісім беріңіз")); vm.load()
        assertEquals("Алдымен келісім беріңіз", vm.state.value.error?.message); assertEquals(1, vm.state.value.data?.size)
    }

    @Test fun flowSendsAnswersAndShowsThanks() = runTest {
        val sv = Server()
        val vm = SurveyFlowViewModel(SurveysApi(sv.api), signedIn())
        vm.select(3)
        sv.script.answer(body = """{"survey":$survey}"""); vm.load()
        assertEquals("/api/surveys/3", sv.path())
        vm.start(); vm.answer("q1", Answer.Num(0)); vm.answer("q3", Answer.Num(8)); vm.answer("q5", Answer.Many(listOf(4, 4)))
        sv.script.answer(201, """{"award":{"xp":10,"coins":2}}""")
        vm.sendNow()
        assertEquals("POST", sv.last.method.value); assertEquals("/api/surveys/3/responses", sv.path()); assertEquals("""{"answers":{"q1":0,"q3":8,"q5":[4,4]}}""", sv.last.text())
        assertEquals(10, vm.done.value?.xp); assertTrue(vm.finished.value)
    }

    @Test fun alreadyAnsweredCountsAsDoneOtherErrorsStay() = runTest {
        val sv = Server()
        val vm = SurveyFlowViewModel(SurveysApi(sv.api), signedIn())
        vm.select(3); sv.script.answer(body = """{"survey":$survey}"""); vm.load()
        sv.script.answer(409, errorJson("already_answered", "Сіз жауап бердіңіз")); vm.sendNow()
        assertTrue(vm.finished.value); assertNull(vm.sendError.value)
        val vm2 = SurveyFlowViewModel(SurveysApi(sv.api), signedIn())
        vm2.select(3); sv.script.answer(body = """{"survey":$survey}"""); vm2.load()
        sv.script.answer(400, errorJson("invalid_answers", "Жауаптар дұрыс емес")); vm2.sendNow()
        assertFalse(vm2.finished.value); assertEquals("Жауаптар дұрыс емес", vm2.sendError.value); assertFalse(vm2.busy.value)
    }

    @Test fun surveyNotFoundKeepsTheCode() = runTest {
        val sv = Server()
        val vm = SurveyFlowViewModel(SurveysApi(sv.api), signedIn())
        vm.select(99); sv.script.answer(404, errorJson("not_found", "Табылмады")); vm.load()
        assertEquals("not_found", vm.state.value.error?.code); assertNull(vm.state.value.data)
    }
}
