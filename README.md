# YHWH Alarm · Ten Is Time

Open **Alarms** to see the next ring and how much time is left. Tap **Add alarm**
to pick a local time. The standard Android picker respects your 12/24-hour
setting. Choose **Hour base** or **Minute base** to spell a time in tens.
For example, ten in base 5 and ten in base 17 give 05:17. Zero and one
are literal. Tap a time to edit or delete it. The switch controls daily repeats.

Alarms use local time, skip nonexistent times during daylight saving and
ring only once during a repeated hour. Open **Settings** to adjust the alarm
volume, the snooze interval, and the volume keys. While the alarm screen is
visible, volume keys snooze by default. You can assign them to Stop or volume
instead. Turn off snoozing to use them for volume. A ring stops after five
minutes if nobody answers it.

**Stop** ends the current ring. **Snooze** adds a single later ring and leaves
a quiet notification with **Cancel snooze**. Both actions are available from
the alarm screen and the ringing notification when allowed by Android. Allow
pop-up alerts, notifications and full-screen alarm access for quick controls
on a locked phone. If Android asks, allow exact alarms. After a force-stop,
reopen the app to restore scheduling.

Alarm 2 runs alongside the original local-key app. Existing alarms belong
to that original installation. Set and test your wake time in the new app
before switching off the old one.

Use the bottom bar for **World**, **Stopwatch** and **Timer**.

**World clock** shows an offline world map and city times. Each `10` uses
its own base for that hour or minute, with literal 0 and 1 where a valid base
cannot express the value as ten. The ordinary local time is on each city card.

**Stopwatch** tracks elapsed time and laps. **Timer** counts down from a
duration chosen as ten in a base. Both keep an ordinary time readout beneath
the changing base. Timer completion uses its own Android notification.

Turn on **Settings → Elarm** for the sound of sheer silence. Confirm the
warning to silence the app and suspend alarm delivery. Turn Elarm back off to
resume your enabled alarms.

Under **Settings → Appearance**, **שדי · Ember** is the default and **שי · Cloud**
is the cooler palette. The alarm list keeps normal times alongside their bases.

With notifications allowed, YHWH sometimes mumbles about seed before the next
enabled alarm, during local nighttime. With every alarm off, he sends “Abe.
It’s ten. Time to spread that seed.” around 10 a.m. and 10 p.m. Elarm also
silences these messages. **Settings → YHWH messages** opens their Android
notification channel. Android can defer delivery while the phone is idle.

## Build and install

Run `make build` with JDK 21 and Android SDK platform 36. On NixOS,
the supplied `shell.nix` can provide both. Run `make check` for the tests.
Use `make install` to install the APK to `~/.local/share` and add the
`yhwh-alarm` command to `~/.local/bin`. `make device` installs the debug
APK on an adb-connected Android 8.0 or newer device. Use `make uninstall`
to remove the host command and its APK.

For a release, increase versionCode and versionName in build.gradle and push
to master. Build YHWH Alarm packages the Android release. The LD website
publisher signs the verified APK and serves it at /yhwh/android/alarm.apk.
The old local-key channel at /yhwh/android/yhwh-alarm.apk is separate.
Run the full_tests workflow option or the emulator workflow for diagnostics.
