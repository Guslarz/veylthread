# Protocol v1

The protocol uses TCP port 47717 with TLS 1.3. The pairing code is 75 characters of unpadded URL-safe Base64. It decodes to the 32-byte SHA-256 fingerprint of the DER-encoded certificate followed by a 24-byte random secret. The client verifies the certificate during the handshake before sending the secret. Regenerating the Pi configuration invalidates the pairing code and saved pairings.

Each message is a UTF-8 JSON object terminated by an LF. The maximum message size is 4096 bytes including the LF. Key names are platform-independent.

| Direction | Type | Fields |
|---|---|---|
| Client → server, first message | `hello` | `version: 1`. The `token` is the final 24 bytes of the decoded pairing code, encoded as unpadded URL-safe Base64. |
| Server → client | `ready` | `version: 1` |
| Server → client | `error` | `reason` is `auth`, `busy`, `protocol`, or `input`. Ends the session. |
| Client → server | `move` | `x` and `y` are relative integers from −127 to 127. |
| Client → server | `scroll` | `y` is the number of steps from −10 to 10. Positive values scroll up. |
| Client → server | `button` | `button` is `left` or `right`. `action` is `down`, `up`, or `tap`. |
| Client → server | `key` | `key` is `a`–`z`, `escape`, `tab`, `enter`, `backspace`, `delete`, `space`, `left`, `right`, `up`, or `down`. Optional `mods` may contain `ctrl`, `alt`, or `shift`. |
| Client → server | `text` | `text` contains 1 to 64 characters from the set described in the [MVP specification](mvp.md#behavior). |
| Client → server | `ping` | No additional fields. |
| Server → client | `pong` | No additional fields. |

After receiving `ready`, the client sends a `ping` every 3 seconds. Each side closes the connection after 12 seconds without receiving a message. The server releases held buttons before accepting a new session. A `key` message presses and releases the key and its modifiers in a single event.
