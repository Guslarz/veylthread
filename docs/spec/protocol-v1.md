# Protocol v1

The protocol uses TCP port 47717 with TLS 1.3. The pairing code is 75 characters of unpadded URL-safe Base64. It decodes to the 32-byte SHA-256 fingerprint of the DER-encoded certificate followed by a 24-byte random secret. The client verifies the certificate during the handshake before sending the secret. Regenerating the Pi configuration invalidates the pairing code and saved pairings.

Each message is a UTF-8 JSON object terminated by an LF. The maximum message size is 4096 bytes including the LF. Key names are platform-independent.

| Direction | Type | Fields |
|---|---|---|
| Client → server, first message | `hello` | `version: 1`. The `token` is the final 24 bytes of the decoded pairing code, encoded as unpadded URL-safe Base64. |
| Server → client | `ready` | `version: 1`. The optional `chords: true` field indicates support for `chord`. |
| Server → client | `error` | `reason` is `auth`, `busy`, `protocol`, or `input`. Ends the session. |
| Client → server | `move` | `x` and `y` are relative integers from −127 to 127. |
| Client → server | `scroll` | `y` is the number of steps from −10 to 10. Positive values scroll up. |
| Client → server | `button` | `button` is `left` or `right`. `action` is `down`, `up`, or `tap`. |
| Client → server | `key` | `key` is `a`–`z`, `escape`, `tab`, `enter`, `backspace`, `delete`, `space`, `left`, `right`, `up`, or `down`. Optional `mods` may contain `ctrl`, `alt`, or `shift`. |
| Client → server | `chord` | `keys` is a nonempty array of distinct [key names](#key-combinations). The client sends this message only after receiving `chords: true`. |
| Client → server | `text` | `text` contains 1 to 64 characters from the set described in the [MVP specification](mvp.md#behavior). |
| Client → server | `ping` | No additional fields. |
| Server → client | `pong` | No additional fields. |

After receiving `ready`, the client sends a `ping` every 3 seconds. Each side closes the connection after 12 seconds without receiving a message. The server releases held buttons before accepting a new session. A `key` message presses and releases the key and its modifiers in a single event.

## Key combinations

The `chord` message accepts the key names supported by `key` and the following additional keys.

- Digits `0`–`9` and function keys `f1`–`f12`.
- Punctuation keys `grave`, `minus`, `equal`, `leftbracket`, `rightbracket`, `backslash`, `semicolon`, `apostrophe`, `comma`, `period`, and `slash`.
- Modifier keys `ctrl`, `shift`, `alt`, `meta`, `rightctrl`, `rightshift`, `altgr`, and `rightmeta`.
- Other keys `capslock`, `insert`, `home`, `end`, `pageup`, `pagedown`, `printscreen`, `scrolllock`, `pause`, and `menu`.

The server validates the entire array before sending any events to the input device. An empty array, a duplicate, or an unknown key name causes a `protocol` error. The server presses the modifiers first, then the remaining keys in array order. It sends all presses in one input frame and releases all keys in reverse order in the next frame. The `key` and `text` message formats are unchanged.

## Android Keyboard modes

- **Live** opens the Android system keyboard when the user enters the mode with an active connection. Supported characters appear on the Pi immediately, including while the input method editor (IME) composes a word. The phone shows the keyboard and controls. After dismissing the system keyboard, the user can reopen it with **Show keyboard**. The app sends edits at the end of the text as Backspace events followed by the replacement text. Live uses the [MVP character set](mvp.md#behavior) and retains the original key buttons and modifier toggles.
- **Shortcuts** shows locally saved key combinations in the user's chosen order. Users can run or remove shortcuts, move them up or down one place, or select **Add shortcut** to create one. The list and its order persist across app restarts.
- **Manual** requests landscape orientation and shows a full QWERTY keyboard with digits, punctuation, function keys, modifiers, arrow keys, and navigation keys. Leaving the mode restores the system's default orientation. If the system keeps the current window orientation, as it can on [large screens running Android 17](https://developer.android.com/develop/adaptive-apps/guides/app-orientation-aspect-ratio-resizability), the keyboard remains available in a scrollable view. Tapping a key toggles its selection. **Send** sends the selected keys in a single `chord`. **Save** adds the combination to the end of the shortcut list if it is new. Both actions require at least one key and preserve the selection.
- Sending key combinations requires an active connection to a server that supports `chord`. Creating and organizing shortcuts is available without that connection. Switching modes and rotating the screen when entering Manual preserve the active connection.

### Acceptance criteria

1. Connect the phone to the Pi, focus a text editor on the Pi, and select **Keyboard → Live**. Verify that the Android keyboard opens automatically. Type `Zażółć gęślą jaźń! 123` and delete a character. Verify that edits appear immediately on the Pi and that the phone shows the keyboard and controls. Dismiss the keyboard with the Back gesture, reopen it with **Show keyboard**, and continue typing. Repeat with an IME that composes words. Verify that corrections at the end of the text appear on the Pi and that committing the word does not duplicate it.
2. Hold the phone in portrait and switch to **Manual**. Verify that the screen rotates. Select **Ctrl** and **A**, tap **Send**, and verify that the editor selects all text. Use an input event viewer on the Pi to check a combination of two regular keys. Both key presses must precede the first key release.
3. Save Ctrl+A with **Save**. In **Shortcuts**, create another combination with **Add shortcut**, move it above Ctrl+A, and run Ctrl+A from the list. Restart the app and check the order. Remove one shortcut, restart the app again, and check the updated list.
4. Switch from **Manual** to **Shortcuts**, then from **Manual** to **Touchpad**. Verify that the default orientation returns and remote control continues without reconnecting. With an older server, verify that Live works and that users can save and organize shortcuts while sending combinations is disabled.
