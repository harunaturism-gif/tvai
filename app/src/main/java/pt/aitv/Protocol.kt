package pt.aitv

import com.google.protobuf.CodedInputStream
import com.google.protobuf.CodedOutputStream
import com.google.protobuf.WireFormat
import java.io.*
import java.math.BigInteger
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey

// Small, bounded codec for the subset of Polo and RemoteMessage that we use.
// Unknown fields are skipped so a newer service can add features.
internal fun proto(vararg fields: Pair<Int, Any>): ByteArray {
    val buf = ByteArrayOutputStream()
    val out = CodedOutputStream.newInstance(buf)
    fields.forEach { (tag, value) ->
        when (value) {
            is Int -> out.writeInt32(tag, value)
            is String -> out.writeString(tag, value)
            is ByteArray -> out.writeByteArray(tag, value)
            else -> error(tr(R.string.msg_tipo_invalido_546))
        }
    }
    out.flush()
    return buf.toByteArray()
}

internal class Packet(bytes: ByteArray) {
    private val map = mutableMapOf<Int, Any>()
    init {
        val input = CodedInputStream.newInstance(bytes)
        while (!input.isAtEnd) {
            val tag = input.readTag()
            val n = WireFormat.getTagFieldNumber(tag)
            when (WireFormat.getTagWireType(tag)) {
                0 -> map[n] = input.readInt32()
                2 -> map[n] = input.readByteArray()
                else -> check(input.skipField(tag))
            }
            check(map.size < 512)
        }
    }
    fun int(n: Int) = map[n] as? Int ?: 0
    fun data(n: Int) = map[n] as? ByteArray
    fun sub(n: Int) = data(n)?.let(::Packet)
    fun text(n: Int) = data(n)?.decodeToString().orEmpty()
}

internal class Framed(private val input: InputStream, private val output: OutputStream) {
    @Synchronized fun write(bytes: ByteArray) {
        val out = CodedOutputStream.newInstance(output)
        out.writeUInt32NoTag(bytes.size)
        out.writeRawBytes(bytes)
        out.flush()
        output.flush()
    }
    fun read(): Packet {
        val first = input.read()
        if (first < 0) throw EOFException()
        val size = CodedInputStream.readRawVarint32(first, input)
        require(size in 1..262144)
        return Packet(ByteArray(size).also { DataInputStream(input).readFully(it) })
    }
    private fun polo(n: Int, bytes: ByteArray, ack: Int) {
        write(proto(1 to 2, 2 to 200, n to bytes))
        val response = read()
        require(response.int(2) == 200 && response.data(ack) != null) { tr(R.string.msg_a_tv_recusou_o_emparelhamento_547) }
    }
    fun requestPin(stage: (String) -> Unit = {}) {
        stage(tr(R.string.msg_remote_service_pedido_de_pin_548))
        polo(10, proto(1 to "atvremote", 2 to "AI TV Assistant"), 11)
        val encoding = proto(1 to 3, 2 to 6)
        stage(tr(R.string.msg_remote_service_opcoes_550))
        polo(20, proto(1 to encoding, 3 to 1), 20)
        stage(tr(R.string.msg_remote_service_configuracao_551))
        polo(30, proto(1 to encoding, 2 to 1), 31)
    }
    fun confirm(hash: ByteArray) = polo(40, proto(1 to hash), 41)
}

internal fun pairingHash(client: RSAPublicKey, tv: RSAPublicKey, pin: String): ByteArray {
    require(pin.matches(Regex("[a-fA-F0-9]{6}")))
    val sha = MessageDigest.getInstance("SHA-256")
    fun positive(x: BigInteger) = x.toByteArray().let { if (it[0] == 0.toByte()) it.copyOfRange(1, it.size) else it }
    for (key in listOf(client, tv)) {
        sha.update(positive(key.modulus))
        sha.update(positive(key.publicExponent))
    }
    val result = sha.digest(pin.drop(2).chunked(2).map { it.toInt(16).toByte() }.toByteArray())
    require(result.first() == pin.take(2).toInt(16).toByte()) { tr(R.string.msg_codigo_incorreto_552) }
    return result
}

data class TvState(
    val ready: Boolean = false, val on: Boolean? = null, val volume: Int? = null,
    val max: Int = 0, val muted: Boolean? = null, val app: String = "",
    val features: Int = 0, val errorCount: Int = 0
)

internal class RemoteV2(private val send: (ByteArray) -> Unit) {
    @Volatile var state = TvState()
        private set
    @Volatile private var ime = 0
    @Volatile private var fieldId = 0
    @Volatile var keyboard = false
        private set
    fun receive(p: Packet) {
        p.sub(1)?.let {
            val mask = it.int(1) and 615 // ping, key, IME, power, volume, app link
            state = state.copy(features = mask)
            val info = proto(3 to 1, 4 to "1", 5 to "atvremote", 6 to "1.0.0")
            send(proto(1 to proto(1 to mask, 2 to info)))
        }
        if (p.sub(2) != null) send(proto(2 to proto(1 to state.features)))
        if (p.sub(3) != null) state = state.copy(errorCount = state.errorCount + 1)
        p.sub(8)?.let { send(proto(9 to proto(1 to it.int(1)))) }
        p.sub(20)?.let {
            ime = it.sub(1)?.int(1) ?: 0
            fieldId = it.sub(2)?.int(1) ?: 0
            keyboard = fieldId != 0
            state = state.copy(app = it.sub(1)?.text(12).orEmpty().take(180))
        }
        p.sub(21)?.let {
            if (ime == 0) ime = it.int(1)
            if (fieldId == 0) fieldId = it.int(2)
        }
        p.sub(22)?.sub(2)?.let { fieldId = it.int(1); keyboard = true }
        p.sub(40)?.let { state = state.copy(ready = true, on = it.int(1) != 0) }
        p.sub(50)?.let {
            state = state.copy(volume = it.int(7), max = it.int(6), muted = it.int(8) != 0)
        }
    }
    fun key(code: Int) {
        check(state.features and 2 != 0)
        send(proto(10 to proto(1 to code, 2 to 3)))
    }
    fun launch(link: String) {
        check(state.features and 512 != 0)
        send(proto(90 to proto(1 to link)))
    }
    fun type(text: String) {
        check(state.features and 4 != 0 && text.length in 1..180)
        val typed = proto(1 to text.length, 2 to text.length, 3 to text)
        send(proto(21 to proto(1 to ime, 2 to fieldId, 3 to proto(1 to 1, 2 to typed))))
    }
}
