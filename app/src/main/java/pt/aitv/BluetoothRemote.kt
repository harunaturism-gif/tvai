package pt.aitv

import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

/** Explicit foreground-only HID session. No discovery, unbonding, or background access. */
@RequiresApi(28)
@SuppressLint("MissingPermission")
class BluetoothRemote(private val context: Context) : BluetoothProfile.ServiceListener {
    private val adapter get() = context.getSystemService(BluetoothManager::class.java)?.adapter
    private var hid: BluetoothHidDevice? = null
    private var target: BluetoothDevice? = null
    val status = MutableStateFlow("")
    val connected = MutableStateFlow(false)
    fun bonded() = adapter?.bondedDevices.orEmpty().toList()
    fun start(device: BluetoothDevice) {
        close()
        target = device
        status.value = "A ligar por Bluetooth…"
        if (adapter?.getProfileProxy(context,this,BluetoothProfile.HID_DEVICE) != true)
            status.value = "Este telemóvel não suporta o perfil HID."
    }
    private val callback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(device: BluetoothDevice?, registered: Boolean) {
            if (registered) {
                val ok = target?.let { hid?.connect(it) } == true
                if (!ok) status.value = "A TV não aceitou o teclado Bluetooth."
            } else { status.value = "Perfil HID inativo."; connected.value = false }
        }
        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            if (device != target) return
            connected.value = state == BluetoothProfile.STATE_CONNECTED
            status.value = when(state) {
                BluetoothProfile.STATE_CONNECTED -> "Teclado ligado a ${device.name}"
                BluetoothProfile.STATE_CONNECTING -> "A ligar…"
                else -> "Bluetooth desligado"
            }
        }
    }
    override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
        hid = proxy as BluetoothHidDevice
        // Report 1 is a single keyboard usage. Report 2 is a 16-bit Consumer Control usage.
        val descriptor = ("05010906A101850105071900296515002565750895018100C0" +
            "050C0901A1018502150026FF0319002AFF03751095018100C0")
            .chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val info = BluetoothHidDeviceAppSdpSettings("AI TV","Comando","AI TV",
            BluetoothHidDevice.SUBCLASS1_KEYBOARD,descriptor)
        if (!proxy.registerApp(info,null,null,context.mainExecutor,callback)) status.value = "Perfil HID indisponível."
    }
    override fun onServiceDisconnected(profile: Int) { connected.value = false; hid = null }
    suspend fun press(key: Button): Boolean {
        val dev = target ?: return false
        val h = hid ?: return false
        val keyboard = mapOf(Button.UP to 82,Button.DOWN to 81,Button.LEFT to 80,Button.RIGHT to 79,
            Button.OK to 40,Button.BACK to 41,Button.MENU to 101)
        val media = mapOf(Button.PLAY to 176,Button.PAUSE to 177,Button.LOUDER to 233,Button.SOFTER to 234,
            Button.MUTE to 226,Button.FORWARD to 179,Button.REWIND to 180,Button.HOME to 547,Button.SEARCH to 545)
        val usage = keyboard[key] ?: media[key] ?: return false
        val id = if (key in keyboard) 1 else 2
        val bytes = ByteArray(id) { (usage shr (8*it)).toByte() }
        if (!h.sendReport(dev,id,bytes)) return false
        try { delay(65) } finally { h.sendReport(dev,id,ByteArray(id)) }
        return true
    }
    fun close() {
        runCatching {
            hid?.let {
                target?.let(it::disconnect)
                it.unregisterApp()
                adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE,it)
            }
        }
        target = null; hid = null; connected.value = false; status.value = ""
    }
}
