package app.coconut.core

/** What the network commands inside Linux say and accept. The app gathers the facts; all of it that can be tested is here. */
object Net {
    /** A line a script inside Linux put in the `net` file: `ID COLUMNS VERB ARGS...`. */
    class Request(val id: String, val columns: Int, val verb: String, val args: List<String>)

    private val ID = Regex("[0-9-]{1,40}")
    val VERBS = setOf("wifi", "net", "lan", "ip", "ifconfig", "ping", "cancel")

    /** The id becomes part of a file name, so nothing but digits and a dash gets through. */
    fun request(line: String): Request? {
        val p = line.trim().split(' ').filter { it.isNotEmpty() }
        if (p.size < 3 || !ID.matches(p[0]) || p[2] !in VERBS || line.length > 1000) return null
        return Request(p[0], (p[1].toIntOrNull() ?: 80).coerceIn(20, 400), p[2], p.drop(3).take(20))
    }

    /** Names of networks and devices are chosen by strangers, and must not be able to steer the terminal. */
    fun clean(s: String, max: Int = 64) = s.filterNot { it.isISOControl() || it in '\u200b'..'\u200f' || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' }.take(max)

    fun channel(mhz: Int) = when {
        mhz == 2484 -> 14
        mhz in 2412..2472 -> (mhz - 2407) / 5
        mhz == 5935 -> 2
        mhz in 5955..7115 -> (mhz - 5950) / 5
        mhz in 5000..5895 -> (mhz - 5000) / 5
        else -> 0
    }

    fun band(mhz: Int) = when { mhz < 3000 -> "2.4"; mhz < 5925 -> "5"; mhz < 10_000 -> "6"; else -> "60" }

    /** From the flags a scan gives, such as `[WPA2-PSK-CCMP][RSN-SAE-CCMP][ESS]`. */
    fun security(caps: String): String {
        val found = buildList {
            if ("SAE" in caps) add("WPA3")
            if ("OWE" in caps) add("OWE")
            if ("WPA2" in caps || "RSN-PSK" in caps) add("WPA2")
            if (Regex("""\[WPA-""").containsMatchIn(caps)) add("WPA")
            if ("EAP" in caps) add("Enterprise")
            if ("WEP" in caps) add("WEP")
        }
        return if (found.isEmpty()) "Open" else found.joinToString("/") + if ("WPS" in caps) " WPS" else ""
    }

    class Ap(val name: String, val bssid: String, val mhz: Int, val dbm: Int, val caps: String)

    fun wifi(all: List<Ap>, columns: Int, ageSeconds: Long?, mine: String? = null): List<String> {
        if (all.isEmpty()) return listOf("No networks in the list yet. Run wifi again in a few seconds.")
        val age = if (ageSeconds == null) "" else ", list is $ageSeconds s old" + if (ageSeconds > 20) " (Android allows 4 new scans in 2 minutes)" else ""
        val wide = columns >= 72
        val rows = all.sortedByDescending { it.dbm }.flatMap { a ->
            val name = clean(a.name, 32).ifEmpty { "(hidden)" }
            val mark = if (a.bssid.equals(mine, true)) "*" else " "
            if (wide) listOf("$mark %-28s %-17s %3d %-3s %4d  %s".format(name.take(28), a.bssid, channel(a.mhz), band(a.mhz), a.dbm, security(a.caps)))
            else listOf("$mark$name", "  ${a.bssid}", "  ${a.dbm} dBm  ch ${channel(a.mhz)}  ${band(a.mhz)} GHz  ${security(a.caps)}")
        }
        val head = if (wide) listOf("  %-28s %-17s %3s %-3s %4s  %s".format("NAME", "BSSID", "CH", "GHz", "dBm", "SECURITY")) else emptyList()
        return head + rows + "${all.size} ${if (all.size == 1) "network" else "networks"}$age. * is yours."
    }

    fun ipv4(text: String): Long? {
        val p = text.split('.'); if (p.size != 4) return null
        return p.fold(0L) { n, s -> val v = s.toIntOrNull()?.takeIf { it in 0..255 && s.length in 1..3 } ?: return null; (n shl 8) or v.toLong() }
    }

    fun ipv4(n: Long) = "${n shr 24 and 255}.${n shr 16 and 255}.${n shr 8 and 255}.${n and 255}"

    /** 10/8, 172.16/12, 192.168/16 and link-local: addresses of a network someone runs, not of the internet. */
    fun local(a: Long) = a shr 24 == 10L || a shr 20 == 0xAC1L || a shr 16 == 0xC0A8L || a shr 16 == 0xA9FEL

    /** [hosts] are the other addresses to try; [cut] says that the network is larger than is searched. */
    class Subnet(val hosts: List<String>, val prefix: Int, val cut: Boolean, val from: String)

    /** Only the network the phone itself is on, and at most a /22 of it around the own address. */
    fun subnet(own: String, prefix: Int): Subnet? {
        val me = ipv4(own) ?: return null
        if (!local(me) || prefix !in 1..30) return null
        val used = maxOf(prefix, 22)
        val mask = (0xFFFFFFFFL shl (32 - used)) and 0xFFFFFFFFL
        val net = me and mask; val last = net or (mask.inv() and 0xFFFFFFFFL)
        return Subnet(((net + 1) until last).filter { it != me }.map(::ipv4), used, prefix < 22, ipv4(net))
    }

    val PORTS = linkedMapOf(22 to "ssh", 23 to "telnet", 53 to "dns", 80 to "http", 139 to "netbios", 443 to "https", 445 to "smb", 554 to "rtsp", 631 to "ipp", 3389 to "rdp", 5000 to "5000", 5900 to "vnc", 8000 to "8000", 8080 to "http-alt", 8443 to "https-alt", 9100 to "printer", 62078 to "iphone")
    /** Asked where a ping gets no answer: a refused connection shows a device as well as an open one. */
    val KNOCK = listOf(80, 443, 22, 445)

    class Host(val address: String, val name: String?, val ports: List<Int>, val note: String = "")

    fun hosts(all: List<Host>, columns: Int): List<String> = all.sortedBy { ipv4(it.address) ?: 0 }.flatMap { h ->
        val name = h.name?.let { clean(it, 40) }.orEmpty()
        val ports = h.ports.sorted().joinToString(" ") { p -> PORTS[p].let { if (it == null || it == "$p") "$p" else "$p/$it" } }
        val head = listOf(h.address.padEnd(15), name, h.note).filter { it.isNotEmpty() }.joinToString("  ").trimEnd()
        if (ports.isEmpty()) listOf(head)
        else if (head.length + ports.length + 2 <= columns) listOf("$head  $ports")
        else listOf(head) + wrap(ports, columns - 4).map { "    $it" }
    }

    fun wrap(text: String, width: Int): List<String> = text.split(' ').fold(mutableListOf<String>()) { lines, word ->
        if (lines.isNotEmpty() && lines.last().length + 1 + word.length <= width) lines[lines.lastIndex] = lines.last() + " " + word else lines.add(word)
        lines
    }

    class Address(val ip: String, val prefix: Int) { val v6 get() = ':' in ip }
    class Iface(val name: String, val index: Int, val mtu: Int, val up: Boolean, val loopback: Boolean, val addresses: List<Address>)
    class Route(val to: String, val via: String?, val dev: String, val src: String? = null)

    private fun flags(i: Iface) = (if (i.loopback) listOf("LOOPBACK") else listOf("BROADCAST", "MULTICAST")) + if (i.up) listOf("UP", "LOWER_UP") else emptyList()

    /** The few forms of `ip` people type, printed as the real one prints them. Android hides hardware addresses. */
    fun ip(args: List<String>, ifaces: List<Iface>, routes: List<Route>): List<String> {
        val family = when { "-4" in args -> 4; "-6" in args -> 6; else -> 0 }
        val words = args.filterNot { it.startsWith("-") }
        val what = words.firstOrNull() ?: return listOf("Usage: ip addr | ip link | ip route", "This stands in until iproute2 is installed: add iproute2")
        if (words.drop(1).any { it !in setOf("show", "list", "ls", "s", "l", "dev") && ifaces.none { i -> i.name == it } }) return listOf("This stand-in only shows things. For the rest: add iproute2")
        val only = words.drop(1).firstOrNull { w -> ifaces.any { it.name == w } }
        val list = ifaces.filter { only == null || it.name == only }
        return when {
            "address".startsWith(what) -> list.flatMap { i ->
                listOf("${i.index}: ${i.name}: <${flags(i).joinToString(",")}> mtu ${i.mtu}") + i.addresses.filter { family == 0 || (family == 6) == it.v6 }.map { "    ${if (it.v6) "inet6" else "inet"} ${it.ip}/${it.prefix}" }
            }
            "link".startsWith(what) -> list.map { "${it.index}: ${it.name}: <${flags(it).joinToString(",")}> mtu ${it.mtu}" }
            "route".startsWith(what) -> routes.filter { r -> (family == 6) == (':' in r.to || r.via?.contains(':') == true) && (only == null || r.dev == only) }
                .map { r -> listOfNotNull(r.to, r.via?.let { "via $it" }, "dev ${r.dev}", r.src?.let { "src $it" }).joinToString(" ") }
            "neighbour".startsWith(what) || "neighbor".startsWith(what) -> listOf("The neighbour table is not available here. Use: lan")
            else -> listOf("This stand-in knows addr, link and route. For the rest: add iproute2")
        }
    }

    fun ifconfig(ifaces: List<Iface>): List<String> = ifaces.filter { it.up }.flatMap { i ->
        listOf("${i.name}: flags<${flags(i).joinToString(",")}>  mtu ${i.mtu}") + i.addresses.map { a ->
            if (a.v6) "        inet6 ${a.ip}  prefixlen ${a.prefix}" else "        inet ${a.ip}  netmask ${ipv4((0xFFFFFFFFL shl (32 - a.prefix)) and 0xFFFFFFFFL)}"
        } + ""
    }

    /** What may be passed to Android's ping. Null if something else was asked for, so that no option slips through. */
    fun ping(args: List<String>): List<String>? {
        val out = mutableListOf<String>(); var host: String? = null; var i = 0; var count = false
        while (i < args.size) {
            val a = args[i++]
            when {
                a == "-4" || a == "-6" || a == "-n" || a == "-q" -> out += a
                a in setOf("-c", "-W", "-w", "-s", "-i", "-t") -> {
                    val v = args.getOrNull(i++)?.toDoubleOrNull() ?: return null
                    if (v < (if (a == "-i") 0.2 else 0.0) || v > 65_000) return null
                    count = count || a == "-c" || a == "-w"
                    out += a; out += args[i - 1]
                }
                host == null && Regex("[A-Za-z0-9_][A-Za-z0-9_.:%-]*").matches(a) -> host = a
                else -> return null
            }
        }
        // Without an end it would go on if the terminal that asked went away without saying so.
        return host?.let { (if (count) out else out + listOf("-c", "20")) + it }
    }

    val HELP = """
        Network commands (they ask the Coconut app, so they work without root)
          wifi           networks around you: name, BSSID, channel, signal, security
          net            your address, gateway, DNS and interfaces
          lan            devices on your own network, their names and common open ports
          ping HOST      Android's ping, until iputils is installed
          ip, ifconfig   simple stand-ins, until the real ones are installed
          add nettools   installs ip, ping, dig, nc, curl, traceroute and nmap
        nmap uses ordinary connections here (-sT, and -sn by connecting).

        Only with real root, and not here: monitor mode, packet capture, injecting
        frames, SYN, UDP raw and ARP scans, and OS detection. Other devices' hardware addresses are not shown.
        Scan only networks that are yours or that you may test.
    """.trimIndent().lines()
}
