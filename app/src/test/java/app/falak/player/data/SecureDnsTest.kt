package app.falak.player.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class SecureDnsTest {
    @Test
    fun asksOnlyRealNames() {
        assertTrue(SecureDns.askable("line.myprovider.tv"))
        assertTrue(SecureDns.askable("Provider.COM."))
        assertFalse(SecureDns.askable("localhost"))
        assertFalse(SecureDns.askable("nas"))
        assertFalse(SecureDns.askable("tvheadend.local"))
        assertFalse(SecureDns.askable("box.lan"))
        assertFalse(SecureDns.askable("192.168.1.10"))
        assertFalse(SecureDns.askable("::1"))
    }

    @Test
    fun tellsBlockedAnswers() {
        fun at(vararg a: String) = a.map { InetAddress.getByName(it) }
        assertTrue(SecureDns.looksBlocked(emptyList()))
        assertTrue(SecureDns.looksBlocked(at("0.0.0.0")))
        assertTrue(SecureDns.looksBlocked(at("127.0.0.1", "::")))
        assertFalse(SecureDns.looksBlocked(at("104.16.1.1")))
        assertFalse(SecureDns.looksBlocked(at("0.0.0.0", "104.16.1.1")))
        assertFalse(SecureDns.looksBlocked(at("192.168.1.10")))
    }
}
