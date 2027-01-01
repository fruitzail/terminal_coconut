package app.coconut.shell

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import android.os.SystemClock
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import app.coconut.core.Net
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

/**
 * Answers `wifi`, `net`, `lan`, `ping`, `ip` and `ifconfig` from inside Linux with what Android lets an app see.
 * Requests and answers are files in a box in the app's private storage, so no other app can reach it: there is no port.
 */
class NetBridge(private val context: Context, private val scope: CoroutineScope, private val allowed: () -> Boolean, /** Shows Android's question, if the app is on screen. */ private val askLocation: () -> Unit) {
    private val jobs = ConcurrentHashMap<String, Job>()
    private val read = HashMap<String, Long>()
    private val cm = context.getSystemService(ConnectivityManager::class.java)

    private class Reply(private val file: File) {
        fun say(vararg lines: String) = say(lines.asList())
        @Synchronized fun say(lines: List<String>) { if (file.exists() && lines.isNotEmpty()) file.appendText(lines.joinToString("") { "$it\n" }) }
        @Synchronized fun end(code: Int) { if (file.exists()) File(file.path + ".end").writeText("$code") }
    }

    /** Its box is about to be emptied: the next requests start from the top. */
    fun forget(box: File) { read.remove(box.path) }

    /** The `net` file of a box grew. Main thread. */
    fun heard(box: File, requests: File) {
        val key = box.path
        val from = read[key]?.takeIf { it <= requests.length() } ?: 0L
        val text = requests.inputStream().use { it.skip(from); it.readBytes() }
        val whole = text.lastIndexOf('\n'.code.toByte()) + 1
        read[key] = from + whole
        String(text, 0, whole).lines().mapNotNull(Net::request).forEach { r ->
            if (r.verb == "cancel") { jobs.remove(key + r.id)?.cancel(); return@forEach }
            val file = File(box, "net-${r.id}")
            if (runCatching { file.delete(); file.createNewFile() }.getOrDefault(false).not()) return@forEach
            val reply = Reply(file)
            jobs[key + r.id] = scope.launch(Dispatchers.IO) {
                var code = 1
                try {
                    if (!allowed()) reply.say("Network commands are off. Settings, Terminal, Network commands.") else code = answer(r, reply)
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { reply.say("Failed: ${Net.clean(e.message ?: e.javaClass.simpleName, 200)}") }
                finally { reply.end(code); jobs.remove(key + r.id) }
            }
        }
    }

    private suspend fun answer(r: Net.Request, out: Reply): Int {
        if (r.args.any { it == "-h" || it == "--help" || it == "help" }) { out.say(Net.HELP); return 0 }
        when (r.verb) {
            "wifi" -> return wifi(r.columns, out)
            "net" -> net(out)
            "lan" -> return lan(r.columns, out)
            "ping" -> return ping(r.args, out)
            "ip" -> out.say(Net.ip(r.args, ifaces(), routes()))
            "ifconfig" -> out.say(Net.ifconfig(ifaces()))
        }
        return 0
    }

    private fun ifaces(): List<Net.Iface> = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty().map { n ->
        Net.Iface(n.name, n.index, runCatching { n.mtu }.getOrDefault(0), runCatching { n.isUp }.getOrDefault(false), runCatching { n.isLoopback }.getOrDefault(n.name == "lo"),
            n.interfaceAddresses.mapNotNull { a -> a.address.hostAddress?.let { Net.Address(it.substringBefore('%'), a.networkPrefixLength.toInt()) } })
    }.sortedBy { it.index }

    @Suppress("DEPRECATION")
    private fun routes(): List<Net.Route> = cm.allNetworks.mapNotNull(cm::getLinkProperties).flatMap { p ->
        p.routes.mapNotNull { route ->
            val dev = p.interfaceName ?: return@mapNotNull null
            val gateway = route.gateway?.takeUnless { it.isAnyLocalAddress }?.hostAddress
            val d = route.destination
            val source = p.linkAddresses.firstOrNull { (it.address.address.size == 4) == (d.address.address.size == 4) }?.address?.hostAddress
            Net.Route(if (d.prefixLength == 0) "default" else "${d.address.hostAddress}/${d.prefixLength}", gateway, dev, if (gateway == null) source else null)
        }
    }.distinctBy { "${it.to} ${it.via} ${it.dev}" }

    @Suppress("DEPRECATION")
    private fun net(out: Reply) {
        val active = cm.activeNetwork
        val all = cm.allNetworks.mapNotNull { n -> val p = cm.getLinkProperties(n) ?: return@mapNotNull null; Triple(n, p, cm.getNetworkCapabilities(n)) }.sortedByDescending { it.first == active }
        if (all.isEmpty()) out.say("Not connected to any network.")
        all.forEach { (n, p, c) ->
            val kind = when {
                c == null -> "Network"
                c.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
                else -> "Network"
            }
            out.say("$kind  ${p.interfaceName.orEmpty()}" + if (n == active) "  (in use)" else "")
            p.linkAddresses.forEach { out.say("  address  ${it.address.hostAddress}/${it.prefixLength}") }
            p.routes.filter { it.isDefaultRoute }.mapNotNull { it.gateway?.takeUnless { g -> g.isAnyLocalAddress }?.hostAddress }.forEach { out.say("  gateway  $it") }
            p.dnsServers.forEach { out.say("  dns      ${it.hostAddress}") }
        }
        out.say("Android hides hardware addresses.", "More: ip addr, ip route, lan")
    }

    private fun granted(permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    @Suppress("DEPRECATION", "MissingPermission")
    private suspend fun wifi(columns: Int, out: Reply): Int {
        val wm = context.applicationContext.getSystemService(WifiManager::class.java)
        if (!granted(Manifest.permission.ACCESS_FINE_LOCATION) && !granted(Manifest.permission.ACCESS_COARSE_LOCATION)) {
            withContext(Dispatchers.Main) { askLocation() }
            out.say("Android shows the list of networks only to apps that may use location.", "Allow location for Coconut in the question on screen, or in the phone's", "settings under Apps, Coconut, Permissions. Then run wifi again.")
            return 1
        }
        val location = context.getSystemService(LocationManager::class.java)
        if (Build.VERSION.SDK_INT >= 28 && !location.isLocationEnabled) { out.say("Location is switched off. Android hides the list of networks until it is on:", "pull down the quick settings and switch on Location, then run wifi again."); return 1 }
        if (!wm.isWifiEnabled && !wm.isScanAlwaysAvailable) { out.say("Wi-Fi is off. Switch it on and run wifi again."); return 1 }
        val newest = { wm.scanResults.maxOfOrNull { it.timestamp } ?: 0L }
        val before = newest()
        // Refused after 4 scans in 2 minutes. The list that is there is shown then, with its age.
        if (runCatching { wm.startScan() }.getOrDefault(false)) { var waited = 0; while (newest() <= before && waited++ < 40) delay(200) }
        val found: List<ScanResult> = wm.scanResults
        val age = found.maxOfOrNull { it.timestamp }?.let { ((SystemClock.elapsedRealtime() - it / 1000) / 1000).coerceAtLeast(0) }
        val mine = runCatching { wm.connectionInfo.bssid }.getOrNull()
        out.say(Net.wifi(found.map { Net.Ap(it.SSID.orEmpty(), it.BSSID.orEmpty(), it.frequency, it.level, it.capabilities.orEmpty()) }, columns, age, mine))
        return 0
    }

    private suspend fun ping(args: List<String>, out: Reply): Int = coroutineScope {
        val safe = Net.ping(args) ?: run { out.say("Usage: ping [-c count] [-i seconds] [-s bytes] [-W seconds] host", "This stands in until iputils is installed: add nettools"); return@coroutineScope 2 }
        val p = ProcessBuilder(listOf(if (':' in safe.last() && File("/system/bin/ping6").exists()) "/system/bin/ping6" else "/system/bin/ping") + safe).redirectErrorStream(true).start()
        try {
            val job = coroutineContext[Job]!!
            // Reading cannot be interrupted, so each line looks whether anyone still wants it.
            runInterruptible { p.inputStream.bufferedReader().forEachLine { out.say(it); if (!job.isActive) p.destroy() }; p.waitFor() }
        } finally { p.destroy() }
    }

    /** The network the phone shares with other devices: Wi-Fi or a cable, never mobile data or a VPN. */
    @Suppress("DEPRECATION")
    private fun home(): Pair<Network, Net.Subnet>? = cm.allNetworks.firstNotNullOfOrNull { n ->
        val c = cm.getNetworkCapabilities(n) ?: return@firstNotNullOfOrNull null
        if (c.hasTransport(NetworkCapabilities.TRANSPORT_VPN) || !(c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) return@firstNotNullOfOrNull null
        cm.getLinkProperties(n)?.linkAddresses?.firstNotNullOfOrNull { a -> a.address.hostAddress?.let { Net.subnet(it, a.prefixLength) } }?.let { n to it }
    }

    private suspend fun lan(columns: Int, out: Reply): Int = coroutineScope {
        val (network, subnet) = home() ?: run { out.say("Not on a local network. Connect to Wi-Fi first. Mobile data is not searched."); return@coroutineScope 1 }
        out.say("Searching ${subnet.from}/${subnet.prefix}, ${subnet.hosts.size} addresses.", "Only search networks that are yours.")
        if (subnet.cut) out.say("This network is larger. Only the /22 around this phone is searched.")
        val names = ConcurrentHashMap<String, String>()
        val mdns = launch { mdns(names) }
        val gateway = cm.getLinkProperties(network)?.routes?.firstOrNull { it.isDefaultRoute && it.gateway?.address?.size == 4 }?.gateway?.hostAddress
        val ports = ConcurrentHashMap<String, MutableSet<Int>>()
        val up = ConcurrentHashMap.newKeySet<String>()
        val gate = Semaphore(48)
        suspend fun knock(hosts: List<String>, which: Collection<Int>, millis: Int) = hosts.flatMap { h -> which.map { p -> h to p } }.map { (h, p) ->
            async { gate.withPermit { when (connect(network, h, p, millis)) { true -> { up.add(h); ports.getOrPut(h) { ConcurrentHashMap.newKeySet() }.add(p) }; false -> up.add(h); null -> Unit } } }
        }.awaitAll()
        runInterruptible { sweep(network, subnet.hosts, up) }
        knock(subnet.hosts.filter { it !in up }, Net.KNOCK, 500)
        ensureActive()
        knock(up.toList(), Net.PORTS.keys, 800)
        // The router often knows the names the devices gave it.
        up.toList().map { h -> async { gate.withPermit { if (!names.containsKey(h)) kotlinx.coroutines.withTimeoutOrNull(1500) { runInterruptible { runCatching { InetAddress.getByName(h).canonicalHostName }.getOrNull() } }?.takeIf { it != h }?.let { names.putIfAbsent(h, it) } } } }.awaitAll()
        mdns.cancel()
        out.say(Net.hosts(up.map { Net.Host(it, names[it], ports[it].orEmpty().toList(), if (it == gateway) "(gateway)" else "") }, columns))
        out.say("${up.size} ${if (up.size == 1) "device" else "devices"} answered.", "Sleeping phones may be missing.")
        0
    }

    /** One ping to each through an ordinary ICMP socket, which needs no root, and a second of listening. */
    private fun sweep(network: Network, hosts: List<String>, up: MutableSet<String>) {
        val fd = try { Os.socket(OsConstants.AF_INET, OsConstants.SOCK_DGRAM, OsConstants.IPPROTO_ICMP) } catch (_: Exception) { return }
        try {
            network.bindSocket(fd)
            val wanted = hosts.toHashSet()
            // Echo request. The kernel fills in the identifier and the checksum.
            val echo = byteArrayOf(8, 0, 0, 0, 0, 0, 0, 1)
            val buffer = ByteArray(128)
            val from = InetSocketAddress(0)
            fun listen(millis: Int) {
                val poll = StructPollfd().apply { this.fd = fd; events = OsConstants.POLLIN.toShort() }
                var wait = millis
                while (Os.poll(arrayOf(poll), wait) > 0) {
                    Os.recvfrom(fd, buffer, 0, buffer.size, 0, from)
                    from.address?.hostAddress?.takeIf { it in wanted }?.let(up::add)
                    wait = 0
                }
            }
            repeat(2) {
                for (h in hosts) {
                    if (Thread.currentThread().isInterrupted) return
                    if (h !in up) runCatching { Os.sendto(fd, echo, 0, echo.size, 0, InetAddress.getByName(h), 0) }
                    listen(2)
                }
                val until = SystemClock.elapsedRealtime() + 700
                while (SystemClock.elapsedRealtime() < until) listen(100)
            }
        } catch (_: Exception) {
            // Without it the TCP knocks still find most devices.
        } finally { runCatching { Os.close(fd) } }
    }

    /** True if open, false if the device said no, null if nothing answered. */
    private suspend fun connect(network: Network, host: String, port: Int, millis: Int): Boolean? = withContext(Dispatchers.IO) {
        ensureActive()
        Socket().use { s ->
            try { network.bindSocket(s); s.connect(InetSocketAddress(host, port), millis); true }
            catch (e: ConnectException) { if (e.message?.contains("ECONNREFUSED") == true) false else null }
            catch (_: IOException) { null }
        }
    }

    /** Devices that announce themselves. Android resolves one at a time. */
    @Suppress("DEPRECATION")
    private suspend fun mdns(into: ConcurrentHashMap<String, String>) {
        val nsd = context.getSystemService(NsdManager::class.java) ?: return
        val found = kotlinx.coroutines.channels.Channel<NsdServiceInfo>(64)
        val listeners = SERVICES.mapNotNull { type ->
            val l = object : NsdManager.DiscoveryListener {
                override fun onStartDiscoveryFailed(t: String, code: Int) = Unit
                override fun onStopDiscoveryFailed(t: String, code: Int) = Unit
                override fun onDiscoveryStarted(t: String) = Unit
                override fun onDiscoveryStopped(t: String) = Unit
                override fun onServiceFound(info: NsdServiceInfo) { found.trySend(info) }
                override fun onServiceLost(info: NsdServiceInfo) = Unit
            }
            runCatching { nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, l); l }.getOrNull()
        }
        try {
            for (info in found) {
                val done = kotlinx.coroutines.CompletableDeferred<NsdServiceInfo?>()
                runCatching { nsd.resolveService(info, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(i: NsdServiceInfo, code: Int) { done.complete(null) }
                    override fun onServiceResolved(i: NsdServiceInfo) { done.complete(i) }
                }) }.onFailure { done.complete(null) }
                kotlinx.coroutines.withTimeoutOrNull(1500) { done.await() }?.let { i -> i.host?.hostAddress?.let { into[it] = i.serviceName } }
            }
        } finally { listeners.forEach { runCatching { nsd.stopServiceDiscovery(it) } } }
    }

    private companion object {
        val SERVICES = listOf("_workstation._tcp", "_http._tcp", "_ssh._tcp", "_smb._tcp", "_ipp._tcp", "_googlecast._tcp", "_airplay._tcp", "_androidtvremote2._tcp")
    }
}
