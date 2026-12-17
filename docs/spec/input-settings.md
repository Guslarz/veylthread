# Android input settings

[Issue #12](https://github.com/Guslarz/veylthread/issues/12)

Open **Settings** from the app header to adjust **Touchpad sensitivity**. The setting is available before connecting and during an active session. The slider ranges from 50% to 200% in increments of 25%, with 100% as the default. Changes save automatically on the phone and apply to the next touchpad gesture.

Sensitivity scales relative pointer movement for one-finger swipes and drags. Tap detection, hold timing, and two-finger scrolling use their existing thresholds. The app sends movement using the [Protocol v1](protocol-v1.md) `move` message and splits larger movements into deltas within the supported range.

## Acceptance criteria

- Open **Settings** with no saved preference and verify that the slider shows 100%. Change it while disconnected, close and reopen **Settings**, and verify the selected value.
- Connect to a server and compare equal one-finger movements above the gesture threshold at 50%, 100%, and 200%. The pointer receives proportionally scaled deltas in both axes, including while dragging. Each `move` delta stays within −127 to 127, and fractional movement accumulates within a gesture.
- At 50% and 200%, verify that one- and two-finger taps, two-finger scrolling, and releasing a drag work as before. Changing sensitivity during a session allows the next gesture to use the new value without reconnecting.
- Fully close and relaunch the app. Verify that **Settings** shows the last selected value and the touchpad uses it after connecting.
