package io.veylthread.android

import java.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolTest {
    @Test
    fun supportsHostnamesAndIPv6() {
        assertEquals(RemoteAddress("raspberrypi.local", 47717), parseAddress("raspberrypi.local"))
        assertEquals(RemoteAddress("fd00::1", 5000), parseAddress("[fd00::1]:5000"))
        assertThrows(IllegalArgumentException::class.java) { parseAddress("host:65536") }
        assertThrows(IllegalArgumentException::class.java) { parseAddress("host/path") }
    }

    @Test
    fun codeSeparatesPinAndSecret() {
        val plain = ByteArray(56) { it.toByte() }
        val encoder = Base64.getUrlEncoder().withoutPadding()
        val decoded = parseCode(encoder.encodeToString(plain).chunked(25).joinToString("\n"))
        assertArrayEquals(plain.take(32).toByteArray(), decoded.pin)
        assertEquals(encoder.encodeToString(plain.drop(32).toByteArray()), decoded.secret)
        assertThrows(IllegalArgumentException::class.java) { parseCode("short") }
    }

    @Test
    fun mapsEditsAndPolishText() {
        assertEquals(TextChange(2, "ęślę"), textChange("gxy", "gęślę"))
        assertEquals(TextChange(1, ""), textChange("ab", "a"))
        assertTrue("Zażółć gęślą jaźń!".all(::isRemoteCharacter))
        assertFalse(isRemoteCharacter('☺'))
    }
}
