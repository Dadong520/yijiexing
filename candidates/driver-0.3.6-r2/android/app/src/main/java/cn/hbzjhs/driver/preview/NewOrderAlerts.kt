package cn.hbzjhs.driver.preview

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Process-wide owner of new-order reminders: the foreground dialog and the background overlay both
 * render [current] and nothing else, so a reminder has exactly one lifetime (3s from first display,
 * monotonic) whichever surface shows it. Candidate waiting is [GrabActions] and outlives it.
 * Main thread only.
 */
object NewOrderAlerts {
    private const val PREFS = "driver_grab_seen_v1"
    private const val PREF_KEYS = "keys"
    private val main = Handler(Looper.getMainLooper())
    private var book = GrabAlertBook()
    private var installed = false
    private val mutableCurrent = MutableStateFlow<GrabAlert?>(null)
    val current: StateFlow<GrabAlert?> = mutableCurrent.asStateFlow()

    private val mutableOpenRequested = MutableStateFlow<GrabAlertKey?>(null)
    /** A BID/detail open the user explicitly asked for from the overlay; consumed once per account. */
    val openRequested: StateFlow<GrabAlertKey?> = mutableOpenRequested.asStateFlow()

    /** Removes the order notification of a retired reminder (set by the announcer). */
    internal var onRetired: ((GrabAlertKey) -> Unit)? = null
    /** Re-renders the background overlay (set by the location service). */
    internal var onChanged: (() -> Unit)? = null

    private val expiry = Runnable { book.tick(now()); sync() }

    internal fun now(): Long = SystemClock.elapsedRealtime()

    val account: String get() = book.account
    val epoch: Long get() = book.epoch

    /**
     * Seen/dismissed keys (account|order|round only, ≤512) persist in private prefs so a restart or
     * switching account and back never replays the same round. Installed once, before any reminder.
     */
    fun install(context: Context) {
        if (installed) return
        installed = true
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stored = prefs.getString(PREF_KEYS, "").orEmpty().split('\n').filter { it.isNotBlank() }
        val log = BoundedSeenLog(512, stored) { keys -> prefs.edit().putString(PREF_KEYS, keys.joinToString("\n")).apply() }
        val previousAccount = book.account
        book = GrabAlertBook(seen = log)
        if (previousAccount.isNotBlank()) book.bind(previousAccount)
        sync()
    }

    fun bind(account: String) {
        if (book.bind(account)) mutableOpenRequested.value = null
        GrabActions.bindAccount(account)
        sync()
    }

    /** Admits this account's not-yet-seen grabbable orders; returns those that will remind, in order. */
    fun admit(account: String, orders: List<JSONObject>, onlyNewest: Boolean): List<JSONObject> {
        bind(account)
        val now = now()
        val byKey = orders.mapNotNull { order -> grabAlertFor(account, order, now)?.let { it to order } }
        // Reminders dropped by the bounded queue get no voice/notification either; the hall keeps them.
        val admitted = book.admit(byKey.map { it.first }, onlyNewest, now).map { it.key }
            .filter { book.isActionable(it, now) }.toSet()
        sync()
        return byKey.filter { it.first.key in admitted }.map { it.second }
    }

    fun markSeen(account: String, orders: List<JSONObject>) {
        bind(account)
        val now = now()
        book.markSeen(orders.mapNotNull { grabAlertFor(account, it, now)?.key })
    }

    fun retainAvailable(account: String, orders: List<JSONObject>) {
        if (account != book.account) return
        val now = now()
        book.retain(orders.mapNotNull { grabAlertFor(account, it, now)?.key }.toSet(), now)
        sync()
    }

    fun dismiss(key: GrabAlertKey) {
        book.dismiss(key, now())
        sync()
    }

    /** Offline, active trip, logout or service stop: every reminder ends. Candidate waiting is separate. */
    fun clear() {
        book.clear()
        mutableOpenRequested.value = null
        sync()
    }

    fun isLive(key: GrabAlertKey): Boolean = book.isLive(key, now())
    fun isActionable(key: GrabAlertKey): Boolean = book.isActionable(key, now())
    fun remainingMs(): Long = book.remainingMs(now())

    /**
     * Read-only for countdown display: ms left of the reminder now presented for exactly [key]
     * (bound account, same order and round), else null. Reading never restarts or extends it.
     */
    fun reminderRemainingMs(key: GrabAlertKey): Long? {
        val shown = book.current ?: return null
        if (shown.key != key || key.account.isBlank() || key.account != book.account) return null
        return book.remainingMs(now())
    }

    /** Foreground/background switch: hand the same reminder to the other surface, no restart. */
    fun notifyPresence() = main.post { onChanged?.invoke() }

    internal fun notifyChanged() = onChanged?.invoke()

    fun requestOpen(key: GrabAlertKey) {
        mutableOpenRequested.value = key
        dismiss(key)
    }

    fun consumeOpen(account: String): GrabAlertKey? {
        val requested = mutableOpenRequested.value
        mutableOpenRequested.value = null
        return requested?.takeIf { it.account == account && it.account == book.account }
    }

    private fun sync() {
        mutableCurrent.value = book.current
        book.drainRetired().forEach { key -> onRetired?.invoke(key) }
        main.removeCallbacks(expiry)
        if (book.current != null) main.postDelayed(expiry, book.remainingMs(now()).coerceAtLeast(1L))
        onChanged?.invoke()
    }
}

/** A final (or retryable) candidate result, scoped to the session generation that produced it. */
data class GrabResult(val key: GrabAlertKey, val outcome: GrabOutcome, val foreground: Boolean, val generation: Long)

/**
 * The single competition entry for every surface (hall, detail, confirm, dialog, overlay,
 * notification): one explicit click → one real order.accept {id, competitionRound} with a requestId
 * kept until an authoritative outcome. While an attempt waits it polls /api/state about once a second
 * then backs off (bounded), feeding the same state to the UI and the service so nothing polls twice.
 * Main thread only.
 */
object GrabActions {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val watch = CompetitionWatch()
    /** orderId#round → local monotonic deadline. */
    private val anchors = mutableMapOf<String, Long>()
    /** One AVAILABLE/owned row as last seen in authoritative state. */
    private data class KnownRow(val kind: String, val stage: String, val competition: OrderCompetition?, val required: Boolean)
    private val known = mutableMapOf<String, KnownRow>()
    private val stateListeners = mutableListOf<(LocalApi.Credentials, JSONObject) -> Unit>()
    private var pollJob: Job? = null
    private var oneShot: Job? = null
    private var lastStateAt = Long.MIN_VALUE / 2
    private var lastCompetitionStateStartedAt = Long.MIN_VALUE
    private val resultCheckAt = mutableMapOf<String, Long>()
    /** /api/state reads currently on the wire from any base poller or the candidate poll. */
    private var inFlight = 0
    private val mutableVersion = MutableStateFlow(0L)
    /** Changes whenever availability or an attempt changes; UI reads it to recompose. */
    val version: StateFlow<Long> = mutableVersion.asStateFlow()
    private val mutableResults = MutableStateFlow<List<GrabResult>>(emptyList())
    val results: StateFlow<List<GrabResult>> = mutableResults.asStateFlow()

    /** Background result presenter (set by the announcer; one notification per key, replaced in place). */
    internal var onBackgroundResult: ((GrabAlertKey, String) -> Unit)? = null

    private fun now() = SystemClock.elapsedRealtime()
    private fun anchorKey(orderId: String, round: Int) = "$orderId#$round"

    private fun bump() {
        mutableVersion.value = mutableVersion.value + 1
        NewOrderAlerts.notifyChanged()
    }

    fun addStateListener(listener: (LocalApi.Credentials, JSONObject) -> Unit) {
        if (stateListeners.none { it === listener }) stateListeners += listener
    }

    fun removeStateListener(listener: (LocalApi.Credentials, JSONObject) -> Unit) {
        stateListeners.removeAll { it === listener }
    }

    /**
     * Base cadence for the surface that owns polling now (foreground store or background service, by
     * DriverUiPresence): ≤2s while really listening, ~1s with an open round or own candidacy, the
     * original long intervals otherwise; null = don't poll (not listening and nothing in progress).
     */
    fun baseInterval(data: JSONObject, foreground: Boolean): Long? =
        StateCadence.interval(data, foreground, localHot = watch.awaiting().isNotEmpty())

    /**
     * Single-flight gate for periodic reads: refused while any read is on the wire, while the
     * candidate poll runs (it delivers state to everyone), or when a state is younger than the
     * interval. Pair every true with [endFetch].
     */
    fun tryBeginBaseFetch(intervalMs: Long): Boolean {
        if (inFlight > 0 || pollJob?.isActive == true) return false
        if (now() - lastStateAt < intervalMs - 200L) return false
        inFlight++
        return true
    }

    fun endFetch() {
        if (inFlight > 0) inFlight--
    }

    fun bindAccount(account: String) {
        if (!watch.bind(account)) return
        resetLocal()
    }

    /** Logout, account switch or going offline: candidate waiting really ends; late results are dropped. */
    fun endSession() {
        watch.end()
        resetLocal()
    }

    private fun resetLocal() {
        anchors.clear()
        resultCheckAt.clear()
        lastCompetitionStateStartedAt = Long.MIN_VALUE
        known.clear()
        pollJob?.cancel()
        pollJob = null
        oneShot?.cancel()
        oneShot = null
        mutableResults.value = emptyList()
        bump()
    }

    private fun effectiveCompetition(account: String, order: DriverOrder): OrderCompetition? {
        val current = order.competition ?: return null
        if (account.isBlank() || account != watch.account || current.status != "READY") return current
        val cached = known[order.id]?.competition ?: return current
        return if (cached.round == current.round && cached.status != "READY") cached else current
    }

    fun availability(account: String, order: DriverOrder): GrabAvailability {
        val c = effectiveCompetition(account, order)
        return CompetitionRules.availability(
            order.kind.name, order.stage.name, c,
            c?.let { anchors[anchorKey(order.id, it.round)] }, now(),
            watch.isPending(competitionKey(account, order.id, c)),
            required = order.competitionRequired,
        )
    }

    fun availability(key: GrabAlertKey): GrabAvailability {
        val row = known[key.orderId] ?: return GrabAvailability.UNAVAILABLE
        val c = row.competition
        if (c != null && c.round.toString() != key.round) return GrabAvailability.UNAVAILABLE
        return CompetitionRules.availability(
            row.kind, row.stage, c, c?.let { anchors[anchorKey(key.orderId, it.round)] }, now(),
            watch.isPending(key), required = row.required,
        )
    }

    fun phase(key: GrabAlertKey): CompetitionWatch.Phase? = watch.attempt(key)?.phase

    /**
     * Read-only for countdown display: ms left until the already-anchored monotonic deadline of
     * [order]'s OPEN round as [account] sees it (may be ≤0). Null when the account isn't the bound
     * one, the round isn't OPEN, or no measured anchor exists (e.g. after a reset) — never invented.
     */
    fun competitionRemainingMs(account: String, order: DriverOrder): Long? {
        val c = effectiveCompetition(account, order) ?: return null
        if (account.isBlank() || account != watch.account || c.status != "OPEN") return null
        val deadline = anchors[anchorKey(order.id, c.round)] ?: return null
        return deadline - now()
    }

    /** Same for a reminder [key], using the last authoritative row and its exact round. */
    fun competitionRemainingMs(key: GrabAlertKey): Long? {
        if (key.account.isBlank() || key.account != watch.account) return null
        val c = known[key.orderId]?.competition ?: return null
        if (c.round.toString() != key.round || c.status != "OPEN") return null
        val deadline = anchors[anchorKey(key.orderId, c.round)] ?: return null
        return deadline - now()
    }

    /** What the 5s area of [order] shows for [account]; Hidden for BID/NEGOTIATED/no competition. */
    fun competitionCountdown(account: String, order: DriverOrder): CountdownPresentation.Competition =
        CountdownPresentation.competition(order.kind.name, effectiveCompetition(account, order)?.status, competitionRemainingMs(account, order))

    fun competitionCountdown(key: GrabAlertKey): CountdownPresentation.Competition {
        val row = known[key.orderId] ?: return CountdownPresentation.Competition.Hidden
        if (row.competition != null && row.competition.round.toString() != key.round) return CountdownPresentation.Competition.Hidden
        return CountdownPresentation.competition(row.kind, row.competition?.status, competitionRemainingMs(key))
    }

    /** From a 3s reminder (dialog/overlay/notification): only while that exact reminder is actionable. */
    fun grabAlert(key: GrabAlertKey, foreground: Boolean, onDone: () -> Unit = {}): String? {
        if (!NewOrderAlerts.isActionable(key)) {
            onDone()
            return "该新单提醒已结束，请在订单大厅查看"
        }
        return submit(key, foreground, onDone)
    }

    /**
     * Returns a message to show, or null when the request started or one is already running.
     * [onDone] runs exactly once: immediately when nothing is sent, else when the accept round trip
     * (and its state read) has finished — the notification receiver uses it to end goAsync.
     */
    fun submit(key: GrabAlertKey, foreground: Boolean, onDone: () -> Unit = {}): String? {
        val (message, job) = start(key, foreground)
        if (job == null) onDone() else job.invokeOnCompletion { onDone() }
        return message
    }

    private fun start(key: GrabAlertKey, foreground: Boolean): Pair<String?, Job?> {
        val credentials = LocalApi.credentials()
        if (credentials.token.isBlank()) return "请先登录后再抢单" to null
        if (key.account.isBlank() || key.account != watch.account) return "账号状态同步中，请稍后再试" to null
        val round = key.round.toIntOrNull() ?: return "该订单不参与竞抢" to null
        when (availability(key)) {
            GrabAvailability.CAN_GRAB -> Unit
            GrabAvailability.COMPETING -> return null to null
            GrabAvailability.CLOSED_WAITING -> {
                // Includes "no measured anchor yet": conservative, one timed read, never a resubmit.
                refreshOnce(credentials)
                return "本轮已截止或剩余时间未知，等待服务端最新状态" to null
            }
            GrabAvailability.INVALID -> {
                refreshOnce(credentials)
                return "订单竞抢信息异常，已刷新，请稍后再试" to null
            }
            else -> return "该订单本轮不可抢，请刷新订单大厅" to null
        }
        val attempt = watch.begin(key, now(), foreground) { UUID.randomUUID().toString() } ?: return null to null
        val generation = watch.generation
        bump()
        val job = scope.launch {
            fun owns() = generation == watch.generation && LocalApi.isCurrent(credentials)
            val body = JSONObject()
                .put("action", "order.accept")
                .put("payload", JSONObject().put("id", key.orderId).put("competitionRound", round))
                .put("requestId", attempt.requestId)
            try {
                if (!owns()) return@launch
                val postStarted = now()
                val data = LocalApi.request("POST", "/api/action", body, credentials = credentials)
                val postEnded = now()
                if (!owns()) return@launch
                // 200 only means "joined/pending"; never success. The outcome comes from state/results.
                watch.sent(key, attempt.token, CompetitionWatch.Phase.PENDING)
                if (!DriverUiPresence.visible) onBackgroundResult?.invoke(key, "已加入竞抢，等待派单结果")
                val timing = RequestTiming(postStarted, postEnded)
                val resultNode = data.optJSONObject("result") ?: data
                val joinedComp = parseCompetition(resultNode)
                if (joinedComp?.status == "OPEN" && joinedComp.round == round &&
                    postStarted >= lastCompetitionStateStartedAt
                ) {
                    val k = anchorKey(key.orderId, joinedComp.round)
                    known[key.orderId]?.let { prev ->
                        known[key.orderId] = prev.copy(competition = joinedComp)
                    }
                    anchorOpenRound(k, timing, joinedComp.remainingMs)
                }
                if (data.has("state")) {
                    observeState(credentials, data, timing = timing)
                } else if (joinedComp != null) {
                    if (joinedComp.status != "OPEN" || joinedComp.remainingMs <= 600L) {
                        val getStarted = now()
                        val state = LocalApi.request("GET", "/api/state", credentials = credentials)
                        if (!owns()) return@launch
                        observeState(credentials, state, timing = RequestTiming(getStarted, now()))
                    }
                } else {
                    val getStarted = now()
                    val state = LocalApi.request("GET", "/api/state", credentials = credentials)
                    if (!owns()) return@launch
                    observeState(credentials, state, timing = RequestTiming(getStarted, now()))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: LocalApiException) {
                if (!owns()) return@launch
                val outcome = CompetitionVerdicts.fromFailure(key.orderId, e.status, e.details.optString("reason"), e.message.orEmpty())
                if (outcome is GrabOutcome.Failed && outcome.retryable)
                    watch.sent(key, attempt.token, CompetitionWatch.Phase.UNCONFIRMED)
                else if (watch.finish(key, attempt.token) != null) publish(attempt, outcome)
            } catch (_: Exception) {
                // May or may not have reached the server: keep the requestId and learn from state.
                if (owns()) watch.sent(key, attempt.token, CompetitionWatch.Phase.UNCONFIRMED)
            }
            if (owns()) {
                bump()
                ensurePolling(credentials)
            }
        }
        return null to job
    }

    /**
     * Every authoritative driver payload passes here once (store, service, candidate poll). Anchors
     * windows from the measured [timing] of the request that fetched it (null = unmeasured: no new
     * anchor), resolves waiting attempts, then forwards to the other listeners ([from] excluded).
     */
    private fun anchorOpenRound(key: String, timing: RequestTiming?, remainingMs: Long) {
        CompetitionWindow.anchor(anchors[key], timing, remainingMs)?.let { anchors[key] = it }
        // The display stops conservatively. For the result read use the latest possible
        // server deadline from this sample, so a request just before expiry cannot occupy it.
        if (timing != null) {
            val upper = timing.receivedAt + remainingMs
            resultCheckAt[key] = minOf(resultCheckAt[key] ?: upper, upper)
        }
    }

    fun observeState(credentials: LocalApi.Credentials, data: JSONObject, from: Any? = null, timing: RequestTiming? = null): Boolean {
        if (!LocalApi.isCurrent(credentials)) return false
        val account = driverAccount(data)
        val rows = data.optJSONObject("state")?.optJSONArray("orders") ?: return false
        if (account.isBlank()) return false
        bindAccount(account)
        if (timing != null && timing.startedAt < lastCompetitionStateStartedAt) return false
        if (timing != null) lastCompetitionStateStartedAt = timing.startedAt
        val t = now()
        lastStateAt = t
        known.clear()
        val liveAnchors = mutableSetOf<String>()
        (0 until rows.length()).mapNotNull { rows.optJSONObject(it) }.forEach { row ->
            val id = row.optString("id")
            if (id.isBlank()) return@forEach
            val c = parseCompetition(row)
            val stage = row.optString("stage")
            known[id] = KnownRow(row.optString("kind"), stage, c, CompetitionRules.required(row))
            if (c != null && c.status == "OPEN" && stage == "AVAILABLE") {
                val k = anchorKey(id, c.round)
                liveAnchors += k
                // Keep the old anchor if this payload was unmeasured; never extend an existing one.
                anchorOpenRound(k, timing, c.remainingMs)
            }
        }
        anchors.keys.retainAll(liveAnchors)
        resultCheckAt.keys.retainAll(liveAnchors)
        watch.awaiting().forEach { a ->
            val outcome = CompetitionVerdicts.resolve(a.key, data, sentConfirmed = a.phase == CompetitionWatch.Phase.PENDING)
            when {
                outcome is GrabOutcome.Pending ->
                    if (a.phase == CompetitionWatch.Phase.UNCONFIRMED) watch.sent(a.key, a.token, CompetitionWatch.Phase.PENDING)
                outcome is GrabOutcome.Failed && outcome.retryable -> {
                    if (watch.sent(a.key, a.token, CompetitionWatch.Phase.RETRYABLE)) publish(a, outcome)
                }
                else -> if (watch.finish(a.key, a.token) != null) publish(a, outcome)
            }
        }
        sweepTimeouts()
        stateListeners.filter { it !== from }.toList().forEach { it(credentials, data) }
        bump()
        if (watch.nextPollDelay(t) != null) ensurePolling(credentials)
        return true
    }

    private fun sweepTimeouts() {
        watch.timedOut(now()).forEach { a ->
            if (watch.finish(a.key, a.token) != null)
                publish(a, GrabOutcome.Failed(a.key.orderId, "暂未收到派单结果，请在订单列表查看最新状态", retryable = false))
        }
    }

    private fun publish(attempt: CompetitionWatch.Attempt, outcome: GrabOutcome) {
        if (GrabOutcomes.isFinal(outcome)) NewOrderAlerts.dismiss(attempt.key)
        mutableResults.value = (mutableResults.value + GrabResult(attempt.key, outcome, attempt.foreground, watch.generation)).takeLast(10)
        if (!DriverUiPresence.visible) onBackgroundResult?.invoke(attempt.key, GrabOutcomes.message(outcome))
    }

    private fun ensurePolling(credentials: LocalApi.Credentials) {
        if (pollJob?.isActive == true) return
        val generation = watch.generation
        pollJob = scope.launch {
            while (isActive) {
                val nowMs = now()
                val baseWait = watch.nextPollDelay(nowMs) ?: break
                val nextDeadline = watch.awaiting().mapNotNull { a ->
                    val r = a.key.round.toIntOrNull() ?: return@mapNotNull null
                    resultCheckAt[anchorKey(a.key.orderId, r)]
                }.minOrNull()
                val wait = when {
                    nextDeadline == null -> baseWait
                    nextDeadline >= nowMs -> (nextDeadline - nowMs).coerceAtLeast(1L)
                    nowMs - nextDeadline <= 6_000L -> minOf(baseWait, 600L)
                    else -> baseWait
                }
                delay(wait)
                if (generation != watch.generation || !LocalApi.isCurrent(credentials)) break
                val deadlineDue = nextDeadline != null && now() >= nextDeadline
                // One bounded result read can pass an old periodic read at the deadline.
                // The older response cannot replace the competition state it has fetched.
                if (watch.awaiting().isNotEmpty() &&
                    (deadlineDue || (inFlight == 0 && now() - lastStateAt >= 300L))
                ) {
                    inFlight++
                    try {
                        val started = now()
                        val data = LocalApi.request("GET", "/api/state", credentials = credentials, stateReadTimeoutMs = 2_500)
                        if (generation != watch.generation) break
                        observeState(credentials, data, timing = RequestTiming(started, now()))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // Bounded: the attempt times out below instead of polling forever.
                    } finally {
                        endFetch()
                    }
                }
                sweepTimeouts()
                bump()
            }
        }
    }

    /** One conservative read when the local window has run out (no resubmission). */
    private fun refreshOnce(credentials: LocalApi.Credentials) {
        if (oneShot?.isActive == true || !tryBeginBaseFetch(1_000L)) return
        val generation = watch.generation
        oneShot = scope.launch {
            try {
                val started = now()
                val data = LocalApi.request("GET", "/api/state", credentials = credentials)
                if (generation == watch.generation) observeState(credentials, data, timing = RequestTiming(started, now()))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            } finally {
                endFetch()
            }
        }
    }

    /** Hands results to the activity once, only for the same account and session generation. */
    fun consumeResults(account: String): List<GrabResult> {
        val list = mutableResults.value
        if (list.isEmpty()) return emptyList()
        mutableResults.value = emptyList()
        return list.filter { it.key.account == account && it.generation == watch.generation }
    }
}

/** Target of the new-order notification's explicit "立即抢单" action; never launches an activity. */
class GrabActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_GRAB) return
        // The identity is the PendingIntent's own data (account+order+round); no extras, no token.
        val key = GrabActionIdentity.keyOf(intent.dataString) ?: return
        // Keeps the broadcast alive only for the short explicit submit: finished exactly once when the
        // accept round trip ends or after a bound, whichever comes first. No activity is started.
        val pending = goAsync()
        val finished = java.util.concurrent.atomic.AtomicBoolean(false)
        val finish = { if (finished.compareAndSet(false, true)) pending.finish() }
        Handler(Looper.getMainLooper()).postDelayed({ finish() }, SUBMIT_BOUND_MS)
        GrabActions.grabAlert(key, foreground = false, onDone = { finish() })?.let { message ->
            GrabActions.onBackgroundResult?.invoke(key, message)
        }
    }

    companion object {
        const val ACTION_GRAB = "cn.hbzjhs.driver.preview.GRAB_ORDER"
        /** Well under the system's background-broadcast limit; the request itself may continue after. */
        private const val SUBMIT_BOUND_MS = 9_000L
    }
}

/** Label and whether the primary button may be pressed, from the shared owner. */
internal fun alertPrimary(alert: GrabAlert): Pair<String, Boolean> {
    if (alert.bid) return "去报价" to true
    if (!alert.directGrab) return "查看订单" to true
    val availability = GrabActions.availability(alert.key)
    return when (GrabActions.phase(alert.key)) {
        CompetitionWatch.Phase.SENDING,
        CompetitionWatch.Phase.PENDING,
        CompetitionWatch.Phase.UNCONFIRMED -> GrabAvailability.COMPETING.label to false
        CompetitionWatch.Phase.RETRYABLE -> "重试抢单" to (availability == GrabAvailability.CAN_GRAB)
        null -> availability.label.ifBlank { "立即抢单" } to (availability == GrabAvailability.CAN_GRAB)
    }
}

@Composable
fun NewOrderDialog(
    orders: List<DriverOrder> = emptyList(),
    onOpen: (GrabAlert) -> Unit,
    onRejected: (String) -> Unit,
) {
    val alert by NewOrderAlerts.current.collectAsState()
    val version by GrabActions.version.collectAsState()
    val first = alert ?: return
    // Re-evaluates the local window inside the 3s and redraws both countdowns; reading the owner's
    // remaining time never extends the reminder or the 5s window.
    var tick by remember(first.key) { mutableIntStateOf(0) }
    LaunchedEffect(first.key) {
        while (true) {
            delay(100)
            tick++
        }
    }
    // Display-only lookup of the already-synced order; the reminder lifetime is owned elsewhere.
    val detail = orders.firstOrNull { it.id == first.key.orderId }
    val (label, enabled) = remember(first, version, tick) { alertPrimary(first) }
    val reminderMs = remember(first.key, tick) { NewOrderAlerts.reminderRemainingMs(first.key) }
    val competition = remember(first.key, version, tick) {
        if (first.directGrab) GrabActions.competitionCountdown(first.key) else CountdownPresentation.Competition.Hidden
    }

    val primaryGreen = Green
    val textDark = Ink
    val textGrey = Muted

    Dialog(
        onDismissRequest = { NewOrderAlerts.dismiss(first.key) },
        properties = DialogProperties(dismissOnBackPress = true, dismissOnClickOutside = false, usePlatformDefaultWidth = false)
    ) {
        DriverWindowBars()
        Card(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .wrapContentHeight(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceColor),
            elevation = CardDefaults.cardElevation(defaultElevation = 10.dp)
        ) {
            val runningComp = competition as? CountdownPresentation.Competition.Running
            // Single prominent timer across card top: active 5s competition takes priority over 3s reminder.
            LinearProgressIndicator(
                progress = { runningComp?.fraction ?: CountdownPresentation.fraction(reminderMs, GRAB_ALERT_MS) },
                modifier = Modifier.fillMaxWidth().height(6.dp),
                color = if (runningComp != null) AccentOrange else Warm,
                trackColor = if (runningComp != null) AccentSoft else WarmSoft,
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 18.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (first.directGrab) "新订单" else "发现新订单",
                        fontSize = 22.sp,
                        lineHeight = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = primaryGreen,
                        modifier = Modifier.weight(1f),
                    )
                    if (runningComp != null) {
                        Column(
                            Modifier
                                .background(AccentSoft, RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                "${runningComp.seconds}",
                                fontSize = 26.sp,
                                lineHeight = 30.sp,
                                fontWeight = FontWeight.Bold,
                                color = AccentDeep,
                            )
                            Text("秒抢单", fontSize = 11.sp, lineHeight = 14.sp, color = AccentDeep)
                        }
                    } else {
                        CountdownPresentation.ceilSeconds(reminderMs)?.let { s ->
                            Column(
                                Modifier
                                    .background(WarmSoft, RoundedCornerShape(14.dp))
                                    .padding(horizontal = 12.dp, vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text("$s", fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, color = Warm)
                                Text("秒后收起", fontSize = 11.sp, lineHeight = 14.sp, color = Warm)
                            }
                        }
                    }
                }
                if (competition != CountdownPresentation.Competition.Hidden && runningComp == null)
                    CompetitionCountdownBar(competition, Modifier.padding(top = 10.dp))

                Spacer(modifier = Modifier.height(12.dp))

                // Route and figures scroll inside a bounded area so the buttons below stay on screen
                // with large text on small phones.
                Column(
                    Modifier.fillMaxWidth().weight(1f, fill = false)
                        .verticalScroll(androidx.compose.foundation.rememberScrollState())
                ) {
                if (detail != null) {
                    // The shared ordered list: origin, every waypoint in order, destination.
                    RouteStops(detail, compact = true)
                    PassengerRemarkLine(detail, maxLines = 3)
                } else {
                    (listOf("起" to first.origin) + first.waypoints.mapIndexed { i, name -> "途${i + 1}" to name } + listOf("终" to first.destination))
                        .forEach { (tag, place) ->
                            Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(bottom = 6.dp)) {
                                Text("$tag：", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = if (tag == "终") Color(0xFFE65100) else primaryGreen)
                                Text(text = place, fontSize = 15.sp, color = textDark, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Pale, RoundedCornerShape(10.dp))
                        .padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    val fareText = when {
                        detail == null -> "未提供"
                        detail.destinationPending -> "费用待定"
                        else -> "¥${money(detail.fare)}"
                    }
                    listOf(
                        "订单金额" to fareText,
                        "预估行程" to (detail?.let { kmOrMissing(it.mileage) } ?: "未提供"),
                        "距乘客" to (detail?.let { kmOrMissing(it.distance) } ?: "未提供"),
                    ).forEach { (label, value) ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = value,
                                fontSize = when (label) {
                                    "订单金额" -> 20.sp
                                    "距乘客" -> 18.sp
                                    else -> 16.sp
                                },
                                fontWeight = if (label == "订单金额") FontWeight.ExtraBold else FontWeight.Bold,
                                color = when (label) {
                                    "订单金额" -> AccentDeep
                                    "距乘客" -> GreenStrong
                                    else -> textDark
                                },
                                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                            )
                            Text(label, fontSize = 12.sp, color = textGrey)
                        }
                    }
                }
                if (detail != null)
                    Text(newOrderSourceNote(detail.isPrivateExample), fontSize = 12.sp, lineHeight = 16.sp, color = Warm, modifier = Modifier.padding(top = 6.dp))
                if (first.directGrab)
                    Text(COMPETITION_NOTE, fontSize = 12.sp, lineHeight = 16.sp, color = textGrey, modifier = Modifier.padding(top = 6.dp))
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = { NewOrderAlerts.dismiss(first.key) },
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("关闭", fontSize = 15.sp, color = textGrey)
                    }

                    if (first.directGrab) {
                        GrabCountdownButton(
                            label = label,
                            progress = runningComp?.fraction,
                            enabled = enabled,
                            modifier = Modifier.weight(1.4f),
                            onClick = { GrabActions.grabAlert(first.key, foreground = true)?.let(onRejected) },
                        )
                    } else {
                        PrimaryButton(
                            label = label,
                            enabled = enabled,
                            modifier = Modifier.weight(1.4f),
                            onClick = {
                                NewOrderAlerts.dismiss(first.key)
                                onOpen(first)
                            },
                        )
                    }
                }
            }
        }
    }
}

/** Hall/detail button text for an AVAILABLE order; [version]/[tick] only drive recomposition. */
@Suppress("UNUSED_PARAMETER")
fun competitionLabel(account: String, order: DriverOrder, version: Long, tick: Int): String {
    val availability = GrabActions.availability(account, order)
    if (availability == GrabAvailability.LEGACY) return "立即抢单"
    val retry = GrabActions.phase(competitionKey(account, order.id, order.competition)) == CompetitionWatch.Phase.RETRYABLE
    val base = if (retry && availability == GrabAvailability.CAN_GRAB) "重试抢单" else availability.label
    // Remaining seconds of the server-anchored 5s window (STANDARD/RESERVED OPEN rounds only).
    val running = GrabActions.competitionCountdown(account, order) as? CountdownPresentation.Competition.Running
    return when {
        running != null && availability == GrabAvailability.CAN_GRAB -> "$base · 剩${running.seconds}秒"
        running != null && availability == GrabAvailability.COMPETING -> "$base · ${running.seconds}秒出结果"
        else -> base
    }
}

/** Detail page card of an AVAILABLE competition order: status, the same grab entry, own withdraw. */
@Composable
fun CompetitionCard(order: DriverOrder, store: ConnectedStore, onGrab: (DriverOrder) -> Unit, onWithdraw: () -> Unit) {
    val payload by store.payload.collectAsState()
    val version by GrabActions.version.collectAsState()
    val account = driverAccount(payload)
    var tick by remember(order.id) { mutableIntStateOf(0) }
    val availability = GrabActions.availability(account, order)
    val label = competitionLabel(account, order, version, tick)
    val serverPending = order.competition?.myOutcome == "PENDING"
    // Server-anchored 5s window only (same deadline GrabActions enforces); never a local restart.
    val countdown = remember(order, account, version, tick) { GrabActions.competitionCountdown(account, order) }
    val running = countdown is CountdownPresentation.Competition.Running
    LaunchedEffect(order.id, running) {
        while (running) {
            delay(200)
            tick++
        }
    }
    SheetCard {
        Text("5秒竞抢 · 第${order.competition?.round ?: 1}轮", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ink)
        if (countdown != CountdownPresentation.Competition.Hidden)
            CompetitionCountdownBar(countdown, Modifier.padding(top = 8.dp))
        Text(
            when (availability) {
                GrabAvailability.CAN_GRAB ->
                    if (order.competition?.status == "OPEN") "本轮竞抢已开启，截止前仍可抢单。" else "首位司机抢单后开启5秒竞抢。"
                GrabAvailability.COMPETING -> "你已加入本轮竞抢，正在同步派单结果；未获派前不会导航或显示乘客联系方式。"
                GrabAvailability.CLOSED_WAITING -> "5 秒竞抢已截止 · 正在同步派单结果…"
                else -> "本轮你已不可参与，订单状态以服务端为准。"
            } + "\n" + COMPETITION_NOTE,
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = Muted,
            modifier = Modifier.padding(top = 8.dp),
        )
        PrimaryButton(
            label,
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            enabled = availability == GrabAvailability.CAN_GRAB,
            onClick = { onGrab(order) },
        )
        // Only a server-confirmed candidacy can be withdrawn; it never cancels the passenger's order.
        // Full-width 48dp outlined danger action: clearly visible, still below the primary.
        if (serverPending)
            OutlinedButton(
                onClick = onWithdraw,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 48.dp),
                shape = RoundedCornerShape(14.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Danger.copy(alpha = 0.4f)),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = DangerSoft, contentColor = Danger),
            ) {
                Text("退出本轮竞抢", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
    }
}

/**
 * The 5s competition line: big remaining seconds + a shrinking bar while running, or plain status
 * text (not started / closed and waiting / unknown). Display only.
 */
@Composable
fun CompetitionCountdownBar(c: CountdownPresentation.Competition, modifier: Modifier = Modifier) {
    if (c == CountdownPresentation.Competition.Hidden) return
    val running = c as? CountdownPresentation.Competition.Running
    val tint = when (c) {
        is CountdownPresentation.Competition.Running -> Danger
        CountdownPresentation.Competition.NotStarted -> Sky
        else -> Muted
    }
    val soft = when (c) {
        is CountdownPresentation.Competition.Running -> DangerSoft
        CountdownPresentation.Competition.NotStarted -> SkySoft
        else -> SurfaceMuted
    }
    Column(
        modifier.fillMaxWidth().background(soft, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (running != null)
                Text("${running.seconds}", fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, color = tint)
            Text(
                if (running != null) "秒 · 竞抢剩余，结果以服务器为准" else CountdownPresentation.competitionText(c),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = tint,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
        }
        if (running != null)
            LinearProgressIndicator(
                progress = { running.fraction },
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(4.dp),
                color = tint,
                trackColor = SurfaceMuted,
            )
    }
}

// The 3s is only the reminder's life; the 5s window opens once on the server at the first valid grab.
internal const val COMPETITION_NOTE = "首位司机抢单后开启5秒竞抢，派单结果以服务器为准。提示3秒后收起，仍可在订单大厅查看。"

/**
 * Background surface for the current reminder. Shown only with the user's system overlay grant
 * (TYPE_APPLICATION_OVERLAY, never focusable, no full-screen launch); its lifetime is the owner's.
 */
class NewOrderOverlay(private val appContext: Context) {
    private val windowManager = appContext.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var currentView: View? = null
    private var currentKey: GrabAlertKey? = null
    private var primary: Button? = null
    private var shownAlert: GrabAlert? = null
    private var seconds: TextView? = null
    private var progress: android.widget.ProgressBar? = null
    private var competitionLine: TextView? = null

    val shownKey: GrabAlertKey? get() = currentKey

    fun show(alert: GrabAlert) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(appContext)) {
            hide()
            return
        }

        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { show(alert) }
            return
        }

        hide()

        val wm = windowManager ?: return
        val dm = appContext.resources.displayMetrics
        val density = dm.density
        val screenWidth = dm.widthPixels

        val cardWidth = Math.min((380 * density).toInt(), screenWidth - (24 * density).toInt())
        // Not named topMargin: inside LayoutParams.apply below that name must mean the params' field.
        val overlayTop = (96 * density).toInt()

        val rootLayout = LinearLayout(appContext).apply {
            orientation = LinearLayout.VERTICAL
            val padding16 = (16 * density).toInt()
            setPadding(padding16, padding16, padding16, padding16)
            background = GradientDrawable().apply {
                setColor(AndroidColor.WHITE)
                cornerRadius = 20 * density
                setStroke((3 * density).toInt(), AndroidColor.parseColor("#00796B"))
            }
            elevation = 12 * density
            // Touches on the card never fall through to the app underneath.
            isClickable = true
        }

        // Title row with the reminder's own big seconds badge (read from the owner, never extended).
        val header = LinearLayout(appContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleView = TextView(appContext).apply {
            text = if (alert.directGrab) "宜捷行 · 新订单" else "宜捷行 · 发现新订单"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setTextColor(AndroidColor.parseColor("#00796B"))
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        header.addView(titleView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        val secondsView = TextView(appContext).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            setTextColor(AndroidColor.parseColor("#B45309"))
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            val p = (10 * density).toInt()
            setPadding(p, (2 * density).toInt(), p, (2 * density).toInt())
            background = GradientDrawable().apply {
                setColor(AndroidColor.parseColor("#FFF4E5"))
                cornerRadius = 12 * density
            }
        }
        header.addView(secondsView)
        rootLayout.addView(header)
        val progressView = android.widget.ProgressBar(appContext, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = GRAB_ALERT_MS.toInt()
            isIndeterminate = false
            progressTintList = android.content.res.ColorStateList.valueOf(AndroidColor.parseColor("#B45309"))
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(AndroidColor.parseColor("#FFF4E5"))
        }
        rootLayout.addView(progressView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (6 * density).toInt()).apply {
            topMargin = (8 * density).toInt()
        })
        // The separate 5s competition status/seconds (only for direct-grab kinds; empty otherwise).
        val competitionView = TextView(appContext).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(0, (8 * density).toInt(), 0, 0)
            visibility = if (alert.directGrab) View.VISIBLE else View.GONE
        }
        rootLayout.addView(competitionView)

        // Full ordered route (origin, every waypoint, destination) scrolls in a bounded area so the
        // buttons stay fixed and pressable at 360dp / 1.3x font.
        val stops = LinearLayout(appContext).apply { orientation = LinearLayout.VERTICAL }
        (listOf("起" to alert.origin) + alert.waypoints.mapIndexed { i, name -> "途${i + 1}" to name } + listOf("终" to alert.destination))
            .forEach { (tag, place) ->
                stops.addView(TextView(appContext).apply {
                    text = "$tag：$place"
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                    setTextColor(AndroidColor.parseColor("#212121"))
                    maxLines = 2
                    setPadding(0, (4 * density).toInt(), 0, (4 * density).toInt())
                })
            }
        val scroller = ScrollView(appContext).apply { addView(stops) }
        val routeHeight =
            if (alert.waypoints.isEmpty()) LinearLayout.LayoutParams.WRAP_CONTENT
            else (dm.heightPixels * 0.28f).toInt()
        rootLayout.addView(scroller, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, routeHeight).apply {
            topMargin = (6 * density).toInt()
            bottomMargin = (10 * density).toInt()
        })
        if (alert.directGrab)
            rootLayout.addView(TextView(appContext).apply {
                text = COMPETITION_NOTE
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(AndroidColor.parseColor("#757575"))
                maxLines = 3
                setPadding(0, 0, 0, (8 * density).toInt())
            })

        // Equal-weight buttons wrap their text instead of being pushed off a 360dp/1.3x screen.
        val buttonBar = LinearLayout(appContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val buttonHeight = (52 * density).toInt()

        val btnClose = Button(appContext).apply {
            text = "关闭"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(AndroidColor.parseColor("#4B5B6B"))
            background = GradientDrawable().apply {
                setColor(AndroidColor.parseColor("#F2F4F6"))
                cornerRadius = 14 * density
            }
            minHeight = buttonHeight
            setOnClickListener {
                NewOrderAlerts.dismiss(alert.key)
                hide()
            }
        }
        buttonBar.addView(btnClose, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val (label, enabled) = alertPrimary(alert)
        val btnOpen = Button(appContext).apply {
            text = label
            isEnabled = enabled
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(AndroidColor.WHITE)
            minHeight = buttonHeight
            background = GradientDrawable().apply {
                setColor(AndroidColor.parseColor("#00796B"))
                cornerRadius = 14 * density
            }
            setOnClickListener {
                if (alert.directGrab) {
                    // One explicit click → one real order.accept; the owner disables it while competing.
                    GrabActions.grabAlert(alert.key, foreground = false)?.let { message ->
                        GrabActions.onBackgroundResult?.invoke(alert.key, message)
                        hide()
                    }
                } else {
                    // BID quoting and detail stay in the app: the user's tap on a visible overlay opens it.
                    NewOrderAlerts.requestOpen(alert.key)
                    hide()
                    try {
                        val intent = Intent(appContext, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                        }
                        appContext.startActivity(intent)
                    } catch (e: Exception) {}
                }
            }
        }
        buttonBar.addView(btnOpen, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f).apply {
            leftMargin = (8 * density).toInt()
        })
        rootLayout.addView(buttonBar)

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            cardWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = overlayTop
        }

        try {
            wm.addView(rootLayout, params)
            currentView = rootLayout
            currentKey = alert.key
            shownAlert = alert
            primary = btnOpen
            seconds = secondsView
            progress = progressView
            competitionLine = competitionView
            tick()
            android.util.Log.i("YJXOrderOverlay", "shown")
        } catch (e: Exception) {
            android.util.Log.w("YJXOrderOverlay", "not-shown:"+e.javaClass.simpleName)
            currentKey = null
            currentView = null
            primary = null
            shownAlert = null
        }
    }

    /** Refreshes the shown reminder's button from the shared owner without restarting anything. */
    fun render() {
        val alert = shownAlert ?: return
        val (label, enabled) = alertPrimary(alert)
        primary?.let {
            it.isEnabled = enabled
            it.text = label
        }
    }

    /**
     * Redraws both countdowns from their owners (reminder book / server-anchored 5s deadline) every
     * 200ms while this exact reminder is shown. Read-only: it never extends or re-arms either window;
     * once the owner retires the reminder the service hides this view and the ticker stops.
     */
    private val ticker = Runnable { tick() }

    private fun tick() {
        mainHandler.removeCallbacks(ticker)
        val alert = shownAlert ?: return
        val ms = NewOrderAlerts.reminderRemainingMs(alert.key)
        seconds?.text = CountdownPresentation.ceilSeconds(ms)?.let { "${it}秒" } ?: ""
        progress?.progress = (ms ?: 0L).coerceIn(0L, GRAB_ALERT_MS).toInt()
        if (alert.directGrab) {
            val c = GrabActions.competitionCountdown(alert.key)
            competitionLine?.apply {
                text = CountdownPresentation.competitionText(c)
                setTextColor(AndroidColor.parseColor(if (c is CountdownPresentation.Competition.Running) "#B42318" else "#4B5B6B"))
                visibility = if (c == CountdownPresentation.Competition.Hidden) View.GONE else View.VISIBLE
            }
        }
        render()
        if (ms != null) mainHandler.postDelayed(ticker, 200L)
    }

    fun hide() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { hide() }
            return
        }
        mainHandler.removeCallbacks(ticker)
        currentKey = null
        primary = null
        shownAlert = null
        seconds = null
        progress = null
        competitionLine = null
        val view = currentView
        if (view != null) {
            try {
                windowManager?.removeView(view)
            } catch (e: Exception) {}
            currentView = null
        }
    }

    fun close() {
        hide()
        mainHandler.removeCallbacksAndMessages(null)
    }
}
