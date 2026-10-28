package uz.robotwaiter.screen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenAddressTest {
    @Test
    fun bareAddressOpensGuestApp() {
        val a = ScreenAddress.parse(" 192.168.1.20:8080 ")!!
        assertEquals("http://192.168.1.20:8080/guest", a.toString())
        assertEquals("http://192.168.1.20:8080/api/health", a.health)
        assertEquals("http://192.168.1.20:8080/guest", ScreenAddress.parse("http://192.168.1.20:8080/")!!.toString())
    }

    @Test
    fun keepsAnExplicitPageAndQuery() {
        assertEquals("https://screen.example/guest?robot=2", ScreenAddress.parse("HTTPS://screen.example/guest/?robot=2")!!.toString())
        assertEquals("http://10.0.0.5/demo", ScreenAddress.parse("http://10.0.0.5/demo#x")!!.toString())
    }

    @Test
    fun rejectsWhatIsNotAWebAddress() {
        for (s in listOf(null, "", "   ", "ftp://10.0.0.5", "file:///sdcard/x.html", "http://", "javascript:alert(1)", "http://bad host/")) {
            assertNull(s, ScreenAddress.parse(s))
        }
    }

    @Test
    fun staysInsideTheGuestApp() {
        val a = ScreenAddress.parse("192.168.1.20:8080")!!
        assertTrue(a.allows("http://192.168.1.20:8080/guest"))
        assertTrue(a.allows("http://192.168.1.20:8080/guest/pair?x=1"))
        assertFalse("kitchen board", a.allows("http://192.168.1.20:8080/kitchen"))
        assertFalse("admin panel", a.allows("http://192.168.1.20:8080/admin"))
        assertFalse("prefix is not a path", a.allows("http://192.168.1.20:8080/guestbook"))
        assertFalse("other port", a.allows("http://192.168.1.20:5173/guest"))
        assertFalse("other host", a.allows("http://192.168.1.21:8080/guest"))
        assertFalse("other scheme", a.allows("https://192.168.1.20:8080/guest"))
        assertFalse(a.allows("intent://scan#Intent;end"))
        assertFalse(a.allows("tel:+998901234567"))
    }

    @Test
    fun defaultPortsMatch() {
        val a = ScreenAddress.parse("http://robot.local/guest")!!
        assertTrue(a.allows("http://robot.local:80/guest"))
    }
}
