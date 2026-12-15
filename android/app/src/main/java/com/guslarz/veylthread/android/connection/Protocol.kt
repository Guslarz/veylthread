package com.guslarz.veylthread.android.connection

import com.guslarz.veylthread.android.input.InputCommand
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.URI
import java.util.Base64
import org.json.JSONArray
import org.json.JSONObject

private const val DEFAULT_PORT = 47717
internal const val MAX_MOTION = 127
internal const val MAX_SCROLL = 10
internal const val MAX_TEXT_LENGTH = 64
private const val MAX_FRAME_SIZE = 4096

internal data class RemoteAddress(val host: String, val port: Int)

internal fun parseAddress(value: String): RemoteAddress {
    val parsed = URI("tcp://${value.trim()}")
    val host = parsed.host?.removeSurrounding("[", "]")
    require(!host.isNullOrEmpty() && parsed.userInfo == null && parsed.path.isNullOrEmpty())
    require(parsed.query == null && parsed.fragment == null)
    val port = if (parsed.port == -1) DEFAULT_PORT else parsed.port
    require(port in 1..65535)
    return RemoteAddress(host, port)
}

internal fun encode(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
internal fun decode(value: String): ByteArray = Base64.getUrlDecoder().decode(value)

internal class PairingCode(val pin: ByteArray, val secret: String)

internal fun parseCode(value: String): PairingCode {
    val code = decode(value.filterNot(Char::isWhitespace))
    require(code.size == 56)
    return PairingCode(code.copyOfRange(0, 32), encode(code.copyOfRange(32, 56)))
}

internal fun event(type: String, vararg fields: Pair<String, Any>): JSONObject =
    JSONObject().put("type", type).apply {
        fields.forEach { (key, value) -> put(key, value) }
    }

internal fun InputCommand.encode(): JSONObject = when (this) {
    is InputCommand.Move -> event("move", "x" to x, "y" to y)
    is InputCommand.Scroll -> event("scroll", "y" to y)
    is InputCommand.Click -> event("button", "button" to if (right) "right" else "left", "action" to "tap")
    is InputCommand.Drag -> event("button", "button" to "left", "action" to if (pressed) "down" else "up")
    is InputCommand.Key -> event("key", "key" to name, "mods" to JSONArray(modifiers.toList()))
    is InputCommand.Chord -> event("chord", "keys" to JSONArray(keys))
    is InputCommand.Text -> event("text", "text" to value)
}

internal fun OutputStream.send(message: JSONObject) {
    val data = "${message}\n".toByteArray(Charsets.UTF_8)
    if (data.size > MAX_FRAME_SIZE) throw IOException("Message is too long")
    write(data)
    flush()
}

internal fun BufferedInputStream.receive(): JSONObject {
    val frame = ByteArrayOutputStream()
    repeat(MAX_FRAME_SIZE) {
        val next = read()
        if (next == -1) throw IOException("Server closed the connection")
        if (next == '\n'.code) return JSONObject(frame.toString("UTF-8"))
        frame.write(next)
    }
    throw IOException("Message is too long")
}
