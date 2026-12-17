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
        if (!state.ready || state.on == null) return tr(R.string.msg_estado_de_energia_desconhecido_nao_e_525)
        if (!state.on) return tr(R.string.msg_a_tv_ja_indica_estar_desligada_526)
        if (!state.energy) return tr(R.string.msg_teclas_indisponiveis_nesta_tv_527)
        val id = s.tv.pin
        val now = System.nanoTime()
        if (last[id]?.let { now-it < 8_000_000_000L } == true)
            return tr(R.string.msg_pedido_de_energia_recente_nao_o_repe_528)
        currentCoroutineContext().ensureActive()
        val sent = try {
            checkAndSend {
                check(s.state.ready && s.state.on == true)
                last[id] = now
                s.remote.key(26)
            }
        } catch (_: Exception) { return tr(R.string.msg_falha_ao_enviar_power_estado_por_con_529) }
        if (!sent) return tr(R.string.msg_pedido_cancelado_530)
        repeat(24) {
            delay(75)
            val reply = s.remote.state
            if (reply.errorCount > state.errorCount) return tr(R.string.msg_a_tv_comunicou_um_erro_apos_power_531)
            if (reply.on == false) return tr(R.string.msg_a_tv_confirmou_o_estado_desligado_532)
            if (!s.state.ready) return tr(R.string.msg_power_enviado_a_ligacao_terminou_sem_533)
        }
        tr(R.string.msg_power_enviado_a_tv_nao_confirmou_o_d_534)
    }
}
