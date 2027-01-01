package app.coconut.core

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test

class NetTest {
    @Test fun requests() {
        val r = Net.request("12-34 45 ping -c 2 10.0.0.1")!!
        assertEquals(listOf("12-34", "ping", "-c", "2", "10.0.0.1"), listOf(r.id, r.verb) + r.args); assertEquals(45, r.columns)
        assertEquals(20, Net.request("1-2 0 wifi ")!!.columns)
        // The id names a file: no paths. Unknown verbs and short lines are nothing.
        listOf("../x 80 wifi", "1 80 rm", "1 80", "", "a/b 80 net").forEach { assertNull(Net.request(it), it) }
    }

    @Test fun namesCannotSteerTheTerminal() {
        assertEquals("[2Jevil]0;x", Net.clean("\u001b[2Jevil\u001b]0;x\u0007\r\n"))
        assertEquals("ab", Net.clean("a\u202eb\u009b"))
        assertFalse(Net.wifi(listOf(Net.Ap("\u001b[31mred", "aa:bb", 2437, -40, "[ESS]")), 80, 3).any { '\u001b' in it })
    }

    @Test fun radio() {
        assertEquals(listOf(1, 13, 14, 36, 1, 0), listOf(2412, 2472, 2484, 5180, 5955, 100).map(Net::channel))
        assertEquals(listOf("2.4", "5", "6"), listOf(2437, 5745, 6115).map(Net::band))
        assertEquals("Open", Net.security("[ESS]"))
        assertEquals("WPA2 WPS", Net.security("[WPA2-PSK-CCMP][WPS][ESS]"))
        assertEquals("WPA3/WPA2", Net.security("[RSN-PSK+SAE-CCMP][ESS]"))
        assertEquals("WPA2/WPA", Net.security("[WPA-PSK-CCMP+TKIP][WPA2-PSK-CCMP+TKIP]"))
    }

    @Test fun wifiFitsNarrowScreens() {
        val aps = listOf(Net.Ap("A".repeat(32), "aa:bb:cc:dd:ee:ff", 5180, -70, "[WPA2-PSK-CCMP]"), Net.Ap("", "11:22:33:44:55:66", 2412, -40, "[ESS]"))
        val narrow = Net.wifi(aps, 40, 60)
        assertTrue(narrow.dropLast(1).all { it.length <= 40 }); assertTrue("(hidden)" in narrow[0])
        assertTrue("4 new scans" in narrow.last())
    }

    @Test fun onlyTheOwnNetwork() {
        val s = Net.subnet("192.168.1.20", 24)!!
        assertEquals(253, s.hosts.size); assertFalse("192.168.1.20" in s.hosts); assertFalse("192.168.1.0" in s.hosts); assertFalse("192.168.1.255" in s.hosts); assertFalse(s.cut)
        // Never more than a /22, around the own address.
        val big = Net.subnet("10.5.6.7", 8)!!
        assertTrue(big.cut); assertEquals(22, big.prefix); assertEquals(1021, big.hosts.size); assertEquals("10.5.4.0", big.from); assertEquals("10.5.4.1", big.hosts.first()); assertEquals("10.5.7.254", big.hosts.last())
        listOf("8.8.8.8" to 24, "100.64.1.1" to 24, "192.168.1.2" to 32, "192.168.1.2" to 0, "fe80::1" to 64).forEach { (a, p) -> assertNull(Net.subnet(a, p), a) }
        assertTrue(Net.subnet("172.31.0.1", 30) != null); assertNull(Net.subnet("172.32.0.1", 24))
        assertNull(Net.ipv4("1.2.3")); assertNull(Net.ipv4("1.2.3.256"))
    }

    @Test fun hostsAreSortedByAddress() {
        val out = Net.hosts(listOf(Net.Host("10.0.0.10", "tv", listOf(8080, 80)), Net.Host("10.0.0.2", null, emptyList(), "(gateway)")), 80)
        assertEquals(listOf("10.0.0.2         (gateway)", "10.0.0.10        tv  80/http 8080/http-alt"), out)
        assertTrue(Net.hosts(listOf(Net.Host("192.168.100.100", "printer", Net.PORTS.keys.toList())), 40).drop(1).all { it.length <= 40 })
    }

    private val wlan = Net.Iface("wlan0", 30, 1500, true, false, listOf(Net.Address("192.168.1.20", 24), Net.Address("fe80::1", 64)))

    @Test fun standIns() {
        val all = listOf(Net.Iface("lo", 1, 65536, true, true, listOf(Net.Address("127.0.0.1", 8))), wlan)
        assertTrue("    inet 192.168.1.20/24" in Net.ip(listOf("a"), all, emptyList()))
        assertFalse(Net.ip(listOf("-4", "addr", "show", "wlan0"), all, emptyList()).any { "inet6" in it || "lo:" in it })
        val routes = listOf(Net.Route("default", "192.168.1.1", "wlan0"), Net.Route("192.168.1.0/24", null, "wlan0", "192.168.1.20"), Net.Route("default", "fe80::1", "wlan0"))
        assertEquals(listOf("default via 192.168.1.1 dev wlan0", "192.168.1.0/24 dev wlan0 src 192.168.1.20"), Net.ip(listOf("r"), all, routes))
        assertTrue(Net.ip(listOf("link", "set", "wlan0", "down"), all, emptyList()).single().contains("only shows"))
        assertTrue("        inet 192.168.1.20  netmask 255.255.255.0" in Net.ifconfig(all))
    }

    @Test fun pingTakesNothingElse() {
        assertEquals(listOf("-c", "2", "example.org"), Net.ping(listOf("-c", "2", "example.org")))
        assertEquals(listOf("-c", "20", "10.0.0.1"), Net.ping(listOf("10.0.0.1")))
        listOf(listOf("-f", "a"), listOf("a", "b"), listOf("-i", "0", "a"), listOf("-c"), listOf(";id"), listOf("-I", "x", "a"), emptyList()).forEach { assertNull(Net.ping(it), "$it") }
    }
}
