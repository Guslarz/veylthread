# Protocol v1

The protocol uses TLS 1.3 over TCP, with port 47717 as the default.

## Discovery and pairing

[Issue #6](https://github.com/Guslarz/veylthread/issues/6)

The server advertises the local DNS-SD service `_veylthread._tcp.local.` with its hostname, TCP port, and an `id` TXT record containing the SHA-256 fingerprint of its DER-encoded certificate in unpadded URL-safe Base64. The Android app discovers services in the foreground, lists them, and uses the selected service's current address. Pairing is tied to the server's identity, so address and port changes require no new code.

While DNS-SD discovery runs, the app checks the last successfully used address and port. For an older pairing with a manually saved IP address and no port, it uses port 47717. The app lists the saved server after verifying its certificate in a brief TLS handshake. This check exchanges only TLS handshake data. A DNS-SD result for the same identity supersedes the saved endpoint.

When the app discovers an unknown server identity, it sends `pair_probe` over TLS 1.3. The server accepts pairing requests from clients on the local link and displays a six-digit code in a desktop notification if there is no active code. Each code expires 60 seconds after generation, allows up to five started attempts, and can authorize one pairing. The app can request a code again. If the desktop session is unavailable or the notification fails, the server returns `notification`.

The app uses the code as the password for [SPAKE2-edwards25519-SHA256-HKDF-HMAC](https://www.rfc-editor.org/rfc/rfc9382.html). Roles A and B use the UTF-8 identifiers `veylthread-client` and `veylthread-server`, respectively. Both sides derive the password scalar as `SHA512(ASCII code) mod p`, interpreting the digest as a little-endian integer. Here `p` is the order of the Edwards25519 prime-order subgroup. The associated data is the 32-byte fingerprint of the certificate presented in the TLS handshake.

The app sends its token only after verifying the server's confirmation. The server stores only the SHA-256 hash of the client's random 24-byte token. The app encrypts the token with a key from Android Keystore and pins the server certificate on later connections. The server records the token and consumes the code under the same lock. Replacing the server certificate invalidates saved pairings.

The server continues to accept the v1 token from its configuration for older clients. The updated app migrates an existing pairing when it discovers a server with the same certificate fingerprint. The legacy administrator code consists of 75 characters of unpadded URL-safe Base64 and contains the certificate fingerprint followed by the 24-byte token.

Each message is a UTF-8 JSON object terminated by an LF. The maximum message size is 4096 bytes including the LF. Binary fields use unpadded URL-safe Base64. Key names are platform-independent.

| Direction | Type | Fields |
|---|---|---|
| Client → server, first message | `pair_probe` | `version: 1`. |
| Server → client | `pair_pending` | `version: 1`. Confirms that a code is available and ends the connection. |
| Client → server, first message | `pair` | `version: 1`. `point` is point A in compressed Ed25519 format. |
| Server → client | `pair_challenge` | `version: 1`. `point` is point B and `proof` is the MAC for role B. |
| Client → server | `pair_confirm` | `version: 1`. `proof` is the MAC for role A and `token` is a random 24-byte credential. |
| Server → client | `paired` | `version: 1`. Confirms that the server saved the pairing. |
| Client → server, first message or after `paired` | `hello` | `version: 1`. `token` is the client's credential. |
| Server → client | `ready` | `version: 1`. The optional `chords: true` field indicates support for `chord`. |
| Server → client | `error` | `reason` is `auth`, `busy`, `protocol`, `input`, `pair_expired`, `pair_attempts`, `notification`, or `pairing`. Ends the session. |
| Client → server | `move` | `x` and `y` are relative integers from −127 to 127. |
| Client → server | `scroll` | `y` is the number of steps from −10 to 10. Positive values scroll up. |
| Client → server | `button` | `button` is `left` or `right`. `action` is `down`, `up`, or `tap`. |
| Client → server | `key` | `key` is `a`–`z`, `escape`, `tab`, `enter`, `backspace`, `delete`, `space`, `left`, `right`, `up`, or `down`. Optional `mods` may contain `ctrl`, `alt`, or `shift`. |
| Client → server | `chord` | `keys` is a nonempty array of distinct [key names](#key-combinations). The client sends this message only after receiving `chords: true`. |
| Client → server | `text` | `text` contains 1 to 64 characters from the [supported character set](#text-input). |
| Client → server | `ping` | No additional fields. |
| Server → client | `pong` | No additional fields. |

After receiving `ready`, the client sends a `ping` every 3 seconds. Each side closes the connection after 12 seconds without receiving a message. The server accepts one active input session at a time and releases held buttons when that session ends. A `key` message presses and releases the key and its modifiers in a single event.

## Text input

The `text` message supports printable ASCII (U+0020 through U+007E), Polish letters (`ąćęłńóśźżĄĆĘŁŃÓŚŹŻ`), tab, and newline. The server translates characters into key events for the **Polish** keyboard layout (XKB `pl`, default variant). A message containing an unsupported character is rejected before emitting any input for that message.

## Android foreground reconnection

[Issue #13](https://github.com/Guslarz/veylthread/issues/13)

When the Android activity goes to the background, the client closes the input session. When the same activity returns to the foreground with local network access, the client automatically opens a new session to the server that was connected before it went into the background. Discovered servers use their previous endpoint, pinned identity, and saved token. Manual connections use their previous address and pairing credentials. Input becomes available after the server replies with `ready`.

Tapping **Disconnect** cancels the session and any pending reconnect. A fresh launch or a connection that has yet to reach `ready` does not trigger a reconnect. If the automatic attempt fails, the connection screen reports the error and lets the user connect again.

### Acceptance criteria

- Connect to a paired server from the discovery list. Lock and unlock the phone, then separately switch to another app and return. In each case, verify that the same server reconnects without tapping **Connect** or entering a code, and that the touchpad works.
- Repeat with a server connected by address. Tap **Disconnect**, then leave and return to the app. Verify that it stays disconnected.
- Take the server offline while the app is in the background. On return, verify that the app reports the failed attempt and offers the normal connection controls.

## Android touchpad scrolling

[Issue #14](https://github.com/Guslarz/veylthread/issues/14)

A vertical two-finger swipe on the connected Android touchpad sends signed `scroll` steps. Swiping up scrolls up and swiping down scrolls down. Small movements accumulate during a gesture, including movement from a finger already on the pad when the second finger lands. The first scroll step uses Android's touch slop, so a short swipe can scroll. A two-finger tap still sends a right-click, and lifting the fingers after a scroll leaves the pointer in place and sends no click.

### Acceptance criteria

- Connect the Android app to the Raspberry Pi and place the pointer over a scrollable window with room to scroll in both directions. Open **Touchpad** and swipe vertically with two fingers in each direction. Verify that the window scrolls in the corresponding direction without moving the pointer or clicking.
- Tap with two fingers and verify that the window receives a right-click. Swipe with one finger and verify that the pointer moves.
- In automated checks, verify that short movements accumulate and scroll in both directions, that each command stays within the protocol range, and that positive and negative values map to vertical wheel events on the server.

## Search status in the Android app

[Issue #11](https://github.com/Guslarz/veylthread/issues/11)

The connection screen shows a progress indicator while discovery starts, runs, or stops. Once Android confirms that discovery has stopped, the indicator disappears and the app offers to start again. Search errors and missing permissions have distinct messages. Users can select servers as results arrive and after manually stopping the search. Discovery stops when the app goes to the background and starts again when the app returns to the foreground with local network permission.

### Acceptance criteria for issue #11

- Open the connection screen on a network without a server. Verify that the progress indicator and search status remain visible while discovery runs.
- Tap **Stop search**. After Android confirms that discovery has stopped, verify that **Search stopped** and **Find servers** appear. Tap **Find servers** and verify that the progress indicator returns. Discovered servers remain selectable while the search runs and after stopping it manually.
- On Android 17, revoke local network permission. Verify that the screen reports the missing permission and does not indicate that a search is running.

## Key combinations

The `chord` message accepts the key names supported by `key` and the following additional keys.

- Digits `0`–`9` and function keys `f1`–`f12`.
- Punctuation keys `grave`, `minus`, `equal`, `leftbracket`, `rightbracket`, `backslash`, `semicolon`, `apostrophe`, `comma`, `period`, and `slash`.
- Modifier keys `ctrl`, `shift`, `alt`, `meta`, `rightctrl`, `rightshift`, `altgr`, and `rightmeta`.
- Other keys `capslock`, `insert`, `home`, `end`, `pageup`, `pagedown`, `printscreen`, `scrolllock`, `pause`, and `menu`.

The server validates the entire array before sending any events to the input device. An empty array, a duplicate, or an unknown key name causes a `protocol` error. The server presses the modifiers first, then the remaining keys in array order. It sends all presses in one input frame and releases all keys in reverse order in the next frame. The `key` and `text` message formats are unchanged.

## Android Keyboard modes

- **Live** opens the Android system keyboard when the user enters the mode with an active connection. Supported characters appear on the Pi immediately, including while the input method editor (IME) composes a word. The phone shows the keyboard and controls. After dismissing the system keyboard, the user can reopen it with **Show keyboard**. The app sends edits at the end of the text as Backspace events followed by the replacement text. Live uses the [supported character set](#text-input) and provides key buttons and one-shot modifier toggles.
- **Shortcuts** shows locally saved key combinations in the user's chosen order. Users can run or remove shortcuts, move them up or down one place, or select **Add shortcut** to create one. The list and its order persist across app restarts.
- **Manual** requests landscape orientation and shows a full QWERTY keyboard with digits, punctuation, function keys, modifiers, arrow keys, and navigation keys. Leaving the mode restores the system's default orientation. If the system keeps the current window orientation, as it can on [large screens running Android 17](https://developer.android.com/develop/adaptive-apps/guides/app-orientation-aspect-ratio-resizability), the keyboard remains available in a scrollable view. Tapping a key toggles its selection. **Send** sends the selected keys in a single `chord`. **Save** adds the combination to the end of the shortcut list if it is new. Both actions require at least one key and preserve the selection.
- Sending key combinations requires an active connection to a server that supports `chord`. Creating and organizing shortcuts is available without that connection. Switching modes and rotating the screen when entering Manual preserve the active connection.

### Acceptance criteria

1. Connect the phone to the Pi, focus a text editor on the Pi, and select **Keyboard → Live**. Verify that the Android keyboard opens automatically. Type `Zażółć gęślą jaźń! 123` and delete a character. Verify that edits appear immediately on the Pi and that the phone shows the keyboard and controls. Dismiss the keyboard with the Back gesture, reopen it with **Show keyboard**, and continue typing. Repeat with an IME that composes words. Verify that corrections at the end of the text appear on the Pi and that committing the word does not duplicate it.
2. Hold the phone in portrait and switch to **Manual**. Verify that the screen rotates. Select **Ctrl** and **A**, tap **Send**, and verify that the editor selects all text. Use an input event viewer on the Pi to check a combination of two regular keys. Both key presses must precede the first key release.
3. Save Ctrl+A with **Save**. In **Shortcuts**, create another combination with **Add shortcut**, move it above Ctrl+A, and run Ctrl+A from the list. Restart the app and check the order. Remove one shortcut, restart the app again, and check the updated list.
4. Switch from **Manual** to **Shortcuts**, then from **Manual** to **Touchpad**. Verify that the default orientation returns and remote control continues without reconnecting. With an older server, verify that Live works and that users can save and organize shortcuts while sending combinations is disabled.

## Acceptance criteria for issue #6

- On a shared local network, open the app and select the Pi from the list without entering its address or port. Discovering an unpaired server displays a desktop notification with six digits, including any leading zero.
- Try an incorrect code, then wait more than one minute and try the correct code. Both attempts fail. Request a fresh code and pair the devices. A second phone cannot reuse a consumed code.
- Restart the app and server, then change the Pi's network address or the server port. Select the server and use the touchpad without entering a code. The app never sends the saved token to a server presenting a different certificate.
- Try concurrent pairings with the same code and confirmations calculated for a different certificate. At most one concurrent attempt saves its token. Confirmations bound to the wrong certificate fail.
- After connecting successfully, restart the app while DNS-SD responses are delayed. Verify that the saved server appears after its certificate is checked. Change the server port or put a server with a different certificate at its old address. The stale endpoint produces no result, and the correct server's DNS-SD response allows the app to connect without pairing again.
