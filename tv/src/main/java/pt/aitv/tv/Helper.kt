package pt.aitv.tv

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo as Node
import java.net.*
import java.util.concurrent.Executors
import org.json.JSONObject
import pt.aitv.*

class Helper : AccessibilityService() {
    companion object {
        @Volatile var active: Helper? = null
        @Volatile var address = ""
    }
    private val allowed = setOf("com.netflix.ninja","com.google.android.youtube.tv",
        "com.amazon.amazonvideo.livingroom","com.disney.disneyplus")
    private val worker = Executors.newSingleThreadExecutor()
    @Volatile private var listener: ServerSocket? = null
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit
    override fun onServiceConnected() {
        if (active === this) return
        val vault = Vault(this)
        if (!Bridge.valid(vault.get("access"))) { disableSelf(); return }
        active = this
        worker.execute {
            while (active === this) {
                try {
                    // Rebind after a network change. Do not listen on wildcard, cellular or public addresses.
                    val host = NetworkInterface.getNetworkInterfaces().toList()
                        .filter { it.isUp && !it.isLoopback && (it.name.startsWith("eth") || it.name.startsWith("wlan")) }
                        .flatMap { it.inetAddresses.toList() }
                        .first { it is Inet4Address && it.isSiteLocalAddress }
                    ServerSocket().use { server ->
                        server.reuseAddress = true
                        server.bind(InetSocketAddress(host,Bridge.PORT),3)
                        server.soTimeout = 15000
                        listener = server
                        address = host.hostAddress.orEmpty()
                        while (active === this) {
                            server.accept().use { link ->
                                if (link.inetAddress.isSiteLocalAddress) runCatching {
                                    Bridge.serve(link,vault.get("access"),::handle)
                                }
                            }
                        }
                    }
                } catch (_: SocketTimeoutException) {
                    // Periodically check the network again.
                } catch (_: Exception) {
                    address = "A aguardar rede privada"
                    if (active === this) runCatching { Thread.sleep(3000) }
                }
            }
        }
    }
    override fun onDestroy() {
        if (active === this) active = null
        runCatching { listener?.close() }
        worker.shutdownNow()
        super.onDestroy()
    }
    fun sleep() = performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
    private fun nodes(pkg: String): List<Node> {
        val root = rootInActiveWindow ?: return emptyList()
        if (root.packageName?.toString() != pkg || pkg !in allowed) return emptyList()
        val nodes = mutableListOf<Node>()
        val queue = ArrayDeque<Node>()
        queue.add(root)
        while (queue.isNotEmpty() && nodes.size < 350) {
            val node = queue.removeFirst()
            if (node.isPassword || node.packageName?.toString() != pkg) continue
            nodes += node
            for (i in 0 until node.childCount.coerceAtMost(70)) node.getChild(i)?.let { queue.add(it) }
        }
        return nodes.filter { it.isVisibleToUser && it.isEnabled }
    }
    private fun Node.labels() = listOfNotNull(text,contentDescription).map { it.toString().trim().lowercase() }
    private val unsafe = Regex("""buy|compr|alug|rent|assin|subscr|pagamento|payment|confirm|instal|trial|teste gr.tis|€|\$""")
    private fun select(pkg: String, options: Set<String>): Boolean {
        var item = nodes(pkg).firstOrNull { it.labels().any { s -> s in options } } ?: return false
        repeat(3) {
            if (item.packageName?.toString() != pkg || item.labels().any(unsafe::containsMatchIn)) return false
            if (item.isClickable) return item.performAction(Node.ACTION_CLICK)
            item = item.parent ?: return false
        }
        return false
    }
    private fun find(pkg: String, query: String): Boolean {
        fun box() = nodes(pkg).firstOrNull { it.isEditable && !it.isPassword }
        var field = box()
        if (field == null) {
            if (!select(pkg,setOf("search","pesquisar","procurar","buscar","busca","pesquisa"))) return false
            for (i in 1..5) {
                Thread.sleep(250)
                field = box()
                if (field != null) break
            }
        }
        return field?.performAction(Node.ACTION_SET_TEXT,Bundle().apply {
            putCharSequence(Node.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,query)
        }) == true
    }
    private fun handle(o: JSONObject): JSONObject {
        val op = o.getString("op")
        val pkg = o.getString("pkg")
        val arg = o.getString("arg")
        val result = JSONObject()
        val ok = when (op) {
            "status" -> {
                val current = rootInActiveWindow?.packageName?.toString()?.takeIf { it in allowed }.orEmpty()
                result.put("app",current).put("audio",getSystemService(AudioManager::class.java).isMusicActive)
                    .put("timer",Sleep.at(this))
                true
            }
            "timer" -> {
                val time = arg.toLong()
                require(time-System.currentTimeMillis() in 1000..86500000)
                result.put("exact",Sleep.set(this,time))
                true
            }
            "cancel" -> { Sleep.set(this,0L); true }
            "sleep" -> sleep()
            "launch" -> {
                require(pkg in allowed)
                val intent = packageManager.getLeanbackLaunchIntentForPackage(pkg)
                    ?: packageManager.getLaunchIntentForPackage(pkg)
                if (intent != null) startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                intent != null
            }
            "search" -> arg.length in 1..160 && find(pkg,arg)
            "title" -> arg.length in 1..160 && !unsafe.containsMatchIn(arg.lowercase()) && select(pkg,setOf(arg.lowercase()))
            "play" -> select(pkg,setOf("play","resume","reproduzir","continuar a ver","assistir","retomar"))
            else -> false
        }
        return result.put("ok",ok)
    }
}
