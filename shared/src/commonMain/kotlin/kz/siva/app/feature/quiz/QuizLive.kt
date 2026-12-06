package kz.siva.app.feature.quiz

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kz.siva.app.net.ApiEnv
import kz.siva.app.net.ApiException
import kz.siva.app.net.ApiJson
import kz.siva.app.platform.nowMs

/* Live game, the player's side (components/quiz/live.tsx QuizJoin + QuizPlayer, lib/quiz-live.ts). Transport: one
   WebSocket (GET /api/quiz/live/ws?token=…), which Ktor runs on OkHttp and Darwin alike. The host's projector screen
   stays on the site. */

/** the five game powers (lib/quiz-game.ts GAME_POWERS), usable once per game */
val GAME_POWERS = listOf("fifty_fifty", "plus_time", "double_score", "skip", "streak_shield")

data class LiveReveal(
    val index: Int = 0,
    val correct: JsonElement? = null,
    val explanation: String = "",
    val last: Boolean = false,
    /** null for a host copy; the player always gets «you» */
    val isCorrect: Boolean? = null,
    val points: Int = 0,
    val score: Int = 0,
    val rank: Int = 0,
)

data class LiveUi(
    val code: String = "",
    val nickname: String = "",
    /** no identity for this room on the device: the player has to join first */
    val needsJoin: Boolean = false,
    /** connecting | connected | reconnecting | ended */
    val connection: String = "connecting",
    /** lobby | question | reveal | finished | ended */
    val phase: String = "lobby",
    val title: String = "",
    val players: List<LivePlayer> = emptyList(),
    val leaders: List<Leader> = emptyList(),
    val question: PlayQuestion? = null,
    val index: Int = 0,
    val total: Int = 0,
    /** local clock ms: now + (deadline − serverTime) */
    val deadline: Long = 0,
    val answer: JsonElement? = null,
    val acked: Boolean = false,
    val pending: Boolean = false,
    val reveal: LiveReveal? = null,
    val errorCode: String = "",
    val score: Int = 0,
    val streak: Int = 0,
    val usedPowers: List<String> = emptyList(),
    val hidden: List<Int> = emptyList(),
    val double: Boolean = false,
    val shield: Boolean = false,
    val kicked: Boolean = false,
    val endedReason: String = "",
) {
    val ended: Boolean get() = phase == "ended" || phase == "finished" || connection == "ended"
}

/** applies one server frame to the player's state (pure; the twin of LiveBoard's receive switch) */
object LiveReducer {
    private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull ?: ""
    private fun JsonObject.int(k: String) = (this[k] as? JsonPrimitive)?.intOrNull ?: 0
    private fun JsonObject.long(k: String) = (this[k] as? JsonPrimitive)?.longOrNull ?: 0L
    private fun JsonObject.bool(k: String) = (this[k] as? JsonPrimitive)?.booleanOrNull ?: false
    private fun JsonObject.obj(k: String) = this[k] as? JsonObject

    private fun LiveUi.withGame(g: JsonObject?): LiveUi {
        if (g == null) return this
        val used = (g["used"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: usedPowers
        val hidden = (g["hidden"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.intOrNull } ?: emptyList()
        return copy(score = g.int("score"), streak = g.int("streak"), usedPowers = used, hidden = hidden, double = g.bool("double"), shield = g.bool("shield"))
    }

    private fun leaders(e: JsonElement?): List<Leader> =
        (e as? JsonArray)?.mapNotNull { runCatching { ApiJson.decodeFromJsonElement(Leader.serializer(), it) }.getOrNull() } ?: emptyList()

    fun reduce(s: LiveUi, text: String, now: Long): LiveUi {
        val m = runCatching { ApiJson.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return s
        val d = m["data"] as? JsonObject ?: JsonObject(emptyMap())
        return when (m.str("type")) {
            "hello" -> {
                val you = d.obj("you")
                s.copy(title = d.str("title"), total = d.int("total"), phase = d.str("status").ifEmpty { s.phase },
                    acked = you?.bool("answered") ?: false, pending = false).withGame(you?.obj("game"))
            }
            "lobby" -> s.copy(players = (d["players"] as? JsonArray)?.mapNotNull {
                runCatching { ApiJson.decodeFromJsonElement(LivePlayer.serializer(), it) }.getOrNull()
            } ?: emptyList())
            "power_state" -> s.withGame(d).copy(pending = false)
            "time_added" -> s.copy(deadline = now + d.long("deadline") - d.long("serverTime"))
            "question" -> {
                val q = runCatching { ApiJson.decodeFromJsonElement(PlayQuestion.serializer(), d["question"] ?: JsonNull) }.getOrNull()
                s.copy(hidden = emptyList(), double = false, question = q, index = d.int("index"), total = d.int("total"),
                    deadline = now + d.long("deadline") - d.long("serverTime"), phase = "question", reveal = null, answer = null,
                    pending = false, acked = false, errorCode = "")
            }
            "answer_ack" -> s.copy(acked = true, pending = false)
            "answer_rejected" -> {
                val reason = d.str("reason")
                s.copy(errorCode = reason, pending = false, acked = s.acked || reason == "duplicate")
            }
            "reveal" -> {
                val you = d.obj("you")
                val r = LiveReveal(index = d.int("index"), correct = d["correct"], explanation = d.str("explanation"), last = d.bool("last"),
                    isCorrect = you?.let { it.bool("isCorrect") }, points = you?.int("points") ?: 0, score = you?.int("score") ?: 0, rank = you?.int("rank") ?: 0)
                s.withGame(you?.obj("game")).copy(reveal = r, phase = "reveal", leaders = leaders(d["leaderboard"]), pending = false, acked = false)
            }
            "ended" -> s.copy(phase = "ended", leaders = leaders(d["leaderboard"]), pending = false, endedReason = d.str("reason"))
            "kicked" -> s.copy(phase = "ended", kicked = true)
            "error" -> s.copy(errorCode = d.str("code"), pending = false)
            else -> s
        }
    }

    /** the frame ends the room for good (no reconnect) */
    fun isFinal(text: String): Boolean {
        val t = runCatching { (ApiJson.parseToJsonElement(text) as? JsonObject)?.get("type") as? JsonPrimitive }.getOrNull()?.contentOrNull
        return t == "ended" || t == "kicked"
    }
}

/* ---------------- /quiz/join ---------------- */

data class LiveJoinUi(val code: String = "", val nickname: String = "", val busy: Boolean = false, val error: QuizError? = null, val joined: String? = null) {
    val canJoin: Boolean get() = QuizLogic.isLiveCode(code) && nickname.trim().length >= 2 && !busy
}

class LiveJoinViewModel(private val api: QuizApi, private val identities: LiveIdentityStore) : ViewModel() {
    private val _ui = MutableStateFlow(LiveJoinUi())
    val ui: StateFlow<LiveJoinUi> = _ui.asStateFlow()
    private var started = false

    fun start(code: String) { if (!started) { started = true; setCode(code) } }
    fun setCode(c: String) { _ui.value = _ui.value.copy(code = c.filter { it in '0'..'9' }.take(6)) }
    fun setNickname(n: String) { _ui.value = _ui.value.copy(nickname = n.take(24)) }

    fun join() {
        val s = _ui.value
        if (!s.canJoin) return
        _ui.value = s.copy(busy = true, error = null)
        viewModelScope.launch {
            try {
                val t = api.liveJoin(s.code, s.nickname.trim())
                identities.save(LiveIdentity(s.code, t.nickname, t.rejoinKey))
                _ui.value = _ui.value.copy(busy = false, joined = s.code)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _ui.value = _ui.value.copy(busy = false, error = QuizError.of(e))
            }
        }
    }

    fun joinedHandled() { _ui.value = _ui.value.copy(joined = null) }
}

/* ---------------- /quiz/live/[code] ---------------- */

class LiveViewModel(
    private val api: QuizApi,
    private val transport: LiveTransport,
    private val identities: LiveIdentityStore,
    private val env: ApiEnv,
    private val clock: () -> Long = ::nowMs,
) : ViewModel() {
    private val _ui = MutableStateFlow(LiveUi())
    val ui: StateFlow<LiveUi> = _ui.asStateFlow()
    private var job: Job? = null
    private var queue = Channel<String>(Channel.UNLIMITED)
    private var open = false
    private var stopped = false

    fun start(code: String) {
        if (_ui.value.code == code && (job != null || _ui.value.needsJoin)) return
        val id = identities.read(code)
        if (id == null) { _ui.value = LiveUi(code = code, needsJoin = true); return }
        _ui.value = LiveUi(code = code, nickname = id.nickname)
        stopped = false
        job = viewModelScope.launch { loop(id) }
    }

    /** connectQuizLive: a fresh ticket per (re)connect, backoff up to 15 s, stop on ended/kicked or a dead room */
    private suspend fun loop(id: LiveIdentity) {
        var attempts = 0
        while (!stopped) {
            _ui.value = _ui.value.copy(connection = if (attempts > 0) "reconnecting" else "connecting")
            var final = false
            try {
                val t = api.liveJoin(id.code, id.nickname, id.rejoinKey)
                if (t.rejoinKey.isNotEmpty() && t.rejoinKey != id.rejoinKey) identities.save(id.copy(rejoinKey = t.rejoinKey))
                queue = Channel(Channel.UNLIMITED)
                val code = transport.run(QuizLogic.liveSocketUrl(t.token, t.wsUrl, env.baseUrl), queue,
                    onOpen = { attempts = 0; open = true; _ui.value = _ui.value.copy(connection = "connected") },
                    onText = { text ->
                        _ui.value = LiveReducer.reduce(_ui.value, text, clock())
                        if (LiveReducer.isFinal(text)) final = true
                    })
                open = false
                if (final || code == 4003 || code == 4004) { end(); return }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                open = false
                if (e.status in listOf(401, 403, 404, 410)) { _ui.value = _ui.value.copy(errorCode = e.code); end(); return }
            } catch (e: Exception) {
                open = false
                if (final) { end(); return }
            }
            if (stopped) return
            _ui.value = _ui.value.copy(connection = "reconnecting")
            delay(minOf(1000L shl minOf(attempts, 4), 15_000L) + (0..300).random())
            attempts++
        }
    }

    private fun end() {
        stopped = true
        open = false
        _ui.value = _ui.value.copy(connection = "ended")
    }

    private fun send(obj: JsonObject): Boolean {
        if (!open || stopped) return false
        return queue.trySend(obj.toString()).isSuccess
    }

    fun setAnswer(v: JsonElement?) {
        val s = _ui.value
        if (s.acked || s.pending || s.phase != "question") return
        _ui.value = s.copy(answer = v)
    }

    /** «Жауап беру»: answered once; correctness comes with the reveal */
    fun submit() {
        val s = _ui.value
        if (s.answer == null || s.pending || s.acked) return
        val ok = send(buildJsonObject { put("type", "answer"); put("index", s.index); put("answer", s.answer) })
        _ui.value = if (ok) s.copy(pending = true, errorCode = "") else s.copy(errorCode = "offline")
    }

    fun power(p: String) {
        val s = _ui.value
        if (s.pending || s.acked || p in s.usedPowers || s.phase != "question") return
        val ok = send(buildJsonObject { put("type", "power"); put("index", s.index); put("power", p) })
        _ui.value = if (ok) s.copy(pending = true) else s.copy(errorCode = "offline")
    }

    fun stop() { stopped = true; job?.cancel(); job = null }

    override fun onCleared() { stop(); super.onCleared() }
}
