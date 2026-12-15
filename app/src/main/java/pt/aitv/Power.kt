package pt.aitv

import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// Remote v2 has a POWER key, not an idempotent physical power-off RPC.
// Only send once per confirmed ON state; losing TLS is not proof of success.
internal object Power {
    private val gate = Mutex()
    private val last = mutableMapOf<String,Long>()
    suspend fun off(s: ActiveTv, checkAndSend: ((()->Unit)->Boolean) = { it(); true }): String = gate.withLock {
        val state = s.state
        if (!state.ready || state.on == null) return "Estado de energia desconhecido. Não enviei POWER."
        if (!state.on) return "A TV já indica estar desligada."
        if (state.features and 2 == 0) return "Teclas indisponíveis nesta TV."
        val id = s.tv.pin
        val now = System.nanoTime()
        if (last[id]?.let { now-it < 8_000_000_000L } == true)
            return "Pedido de energia recente. Não o repeti."
        currentCoroutineContext().ensureActive()
        val sent = try {
            checkAndSend {
                check(s.state.ready && s.state.on == true)
                last[id] = now
                s.remote.key(26)
            }
        } catch (_: Exception) { return "Falha ao enviar POWER. Estado por confirmar." }
        if (!sent) return "Pedido cancelado."
        repeat(24) {
            delay(75)
            val reply = s.remote.state
            if (reply.errorCount > state.errorCount) return "A TV comunicou um erro após POWER."
            if (reply.on == false) return "A TV confirmou o estado desligado."
            if (!s.state.ready) return "POWER enviado. A ligação terminou sem confirmação."
        }
        "POWER enviado. A TV não confirmou o desligamento."
    }
}
