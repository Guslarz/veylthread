package com.guslarz.veylthread.android.connection

import com.guslarz.veylthread.android.input.InputCommand
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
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
    fun encodesInputAsProtocolFrames() {
        val wire = ByteArrayOutputStream().apply {
            send(InputCommand.Key("a", setOf("ctrl", "shift")).encode())
            send(InputCommand.Chord(listOf("ctrl", "a", "f12")).encode())
            send(InputCommand.Text("żółć").encode())
            send(InputCommand.Move(127, -127).encode())
            send(InputCommand.Scroll(-10).encode())
            send(InputCommand.Click(right = true).encode())
            send(InputCommand.Drag(pressed = true).encode())
            send(InputCommand.Drag(pressed = false).encode())
        }
        val input = wire.toByteArray().inputStream().buffered()
        val key = input.receive()
        assertEquals("key", key.getString("type"))
        assertEquals("a", key.getString("key"))
        assertEquals("ctrl", key.getJSONArray("mods").getString(0))
        assertEquals("shift", key.getJSONArray("mods").getString(1))

        val chord = input.receive()
        assertEquals("chord", chord.getString("type"))
        val keys = chord.getJSONArray("keys")
        assertEquals(listOf("ctrl", "a", "f12"), (0 until keys.length()).map(keys::getString))

        val text = input.receive()
        assertEquals("text", text.getString("type"))
        assertEquals("żółć", text.getString("text"))
        val move = input.receive()
        assertEquals("move", move.getString("type"))
        assertEquals(127, move.getInt("x"))
        assertEquals(-127, move.getInt("y"))
        val scroll = input.receive()
        assertEquals("scroll", scroll.getString("type"))
        assertEquals(-10, scroll.getInt("y"))

        val click = input.receive()
        assertEquals("button", click.getString("type"))
        assertEquals("right", click.getString("button"))
        assertEquals("tap", click.getString("action"))
        val down = input.receive()
        assertEquals("left", down.getString("button"))
        assertEquals("down", down.getString("action"))
        val up = input.receive()
        assertEquals("left", up.getString("button"))
        assertEquals("up", up.getString("action"))
        assertEquals(-1, input.read())
    }

    @Test
    fun frameSizeIncludesNewline() {
        val output = ByteArrayOutputStream()
        val prefix = "{\"type\":\"pong\"}"
        val atLimit = prefix.padEnd(4095) + "\n"
        assertEquals("pong", atLimit.byteInputStream().buffered().receive().getString("type"))
        assertThrows(IOException::class.java) {
            (" " + atLimit).byteInputStream().buffered().receive()
        }
        assertThrows(IOException::class.java) {
            output.send(InputCommand.Text("ą".repeat(2048)).encode())
        }
        assertEquals(0, output.size())
    }
}
