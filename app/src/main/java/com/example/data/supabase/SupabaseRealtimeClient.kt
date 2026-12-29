package com.example.data.supabase

import com.example.data.config.SupabaseConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicInteger

data class RealtimeEvent(
    val table: String,
    val eventType: String, // INSERT | UPDATE | DELETE
    val record: JSONObject
)

/**
 * Real Supabase Realtime WebSocket client using the Phoenix Channels protocol.
 * Subscribes to postgres_changes on messages, conversations, statuses, typing_indicators,
 * message_reactions, calls, and call_signals with automatic heartbeat and reconnect.
 */
class SupabaseRealtimeClient(private val client: SupabaseClient) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refCounter = AtomicInteger(1)
    private var webSocket: WebSocket? = null
    private var heartbeatJob: Job? = null
    private var reconnectJob: Job? = null
    private var activeUserId: String? = null
    private var attempt = 0

    private val _events = MutableSharedFlow<RealtimeEvent>(extraBufferCapacity = 128)
    val events: SharedFlow<RealtimeEvent> = _events.asSharedFlow()

    fun connect(userId: String) {
        if (!SupabaseConfig.isConfigured) return
        if (activeUserId == userId && webSocket != null) return
        disconnect()
        activeUserId = userId
        openSocket()
    }

    private fun openSocket() {
        val session = client.currentSession() ?: return
        val req = Request.Builder().url(SupabaseConfig.realtimeWebSocketUrl).build()
        webSocket = client.http.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                attempt = 0
                joinTablesChannel(webSocket, session.accessToken)
                startHeartbeat(webSocket)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleFrame(text)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                scheduleReconnect()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                scheduleReconnect()
            }
        })
    }

    private fun joinTablesChannel(ws: WebSocket, accessToken: String) {
        val tables = listOf(
            "messages",
            "conversations",
            "conversation_members",
            "message_reactions",
            "message_receipts",
            "typing_indicators",
            "statuses",
            "calls",
            "call_signals"
        )
        val changes = JSONArray()
        tables.forEach { table ->
            changes.put(JSONObject().apply {
                put("event", "*")
                put("schema", "public")
                put("table", table)
            })
        }
        val payload = JSONObject().apply {
            put("config", JSONObject().apply {
                put("broadcast", JSONObject().put("self", false))
                put("presence", JSONObject().put("key", activeUserId ?: ""))
                put("postgres_changes", changes)
            })
            put("access_token", accessToken)
        }
        val frame = JSONObject().apply {
            put("topic", "realtime:heydude_live")
            put("event", "phx_join")
            put("payload", payload)
            put("ref", refCounter.getAndIncrement().toString())
        }
        ws.send(frame.toString())
    }

    private fun startHeartbeat(ws: WebSocket) {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive) {
                delay(25_000L)
                val hb = JSONObject().apply {
                    put("topic", "phoenix")
                    put("event", "heartbeat")
                    put("payload", JSONObject())
                    put("ref", refCounter.getAndIncrement().toString())
                }
                runCatching { ws.send(hb.toString()) }
            }
        }
    }

    private fun handleFrame(text: String) {
        runCatching {
            val root = JSONObject(text)
            if (root.optString("event") != "postgres_changes") return
            val data = root.optJSONObject("payload")?.optJSONObject("data") ?: return
            val table = data.optString("table", "")
            val type = data.optString("type", "")
            val record = data.optJSONObject("record") ?: data.optJSONObject("old_record") ?: return
            if (table.isNotBlank()) {
                _events.tryEmit(RealtimeEvent(table, type, record))
            }
        }
    }

    private fun scheduleReconnect() {
        heartbeatJob?.cancel()
        webSocket = null
        if (activeUserId == null) return
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            val backoff = minOf(30_000L, 1_500L * (1L shl minOf(attempt, 4)))
            attempt++
            delay(backoff)
            if (activeUserId != null) openSocket()
        }
    }

    fun disconnect() {
        activeUserId = null
        heartbeatJob?.cancel()
        reconnectJob?.cancel()
        webSocket?.close(1000, "User disconnect")
        webSocket = null
    }
}
