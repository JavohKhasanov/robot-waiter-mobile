# robot-waiter-mobile

The robot's screen app: a thin Android WebView shell that shows our web app
(`/guest` on the restaurant server) full screen on the AutoXing MARS head
unit. All screen logic lives in the web app (robot-waiter-frontend), so the
web app updates when the server is redeployed. The APK only needs
rebuilding when the shell itself changes.

The app also carries the **robot link**: the server may run in the cloud,
outside the restaurant, and reach the robot through this app (see below).

The approach is set in docs/02-bizning-TZ.md, section 12.3. The robot facts
are in docs/03-robot-integratsiya.md, section 7.1.

## What the shell does

- Opens the configured page full screen with the system bars hidden, and
  keeps the screen on. The back button does nothing.
- Stays inside the guest app. Any navigation off the configured path, such
  as `/kitchen`, `/admin` or another host, is refused.
- When the page cannot load, shows "No connection to the server" and
  retries after 2, 4, 8, 15 and then every 30 s. It also retries as soon as
  the network comes back.
- Rebuilds the page if the WebView renderer crashes.
- Steps aside for CarPad. During a delivery CarPad takes the foreground and
  the page is hidden. When our app returns, the page becomes visible again
  and the web app refetches its state and reconnects its socket.
- Adds `RobotWaiterShell/<version>` to the user agent.

**Settings:** tap the top-left corner five times quickly. The settings are
also reachable from the no-connection screen. They hold:

- the server address;
- a connection check against `/api/health`;
- the home-screen switch;
- diagnostics: Android version, WebView package and Chrome engine version,
  screen size in px and dp, and the device's IP addresses.

**Chrome engine requirement:** the web app needs Chrome **111 or newer**
(Tailwind 4). On an older WebView the diagnostics show the engine in red.
Until Android System WebView is updated, the page renders broken.

## Robot link

The server's LAN driver needs the robot's own API on port 8090, which only
the restaurant's network can reach. The app runs on the robot itself, so it
dials out to the server's `/api/v1/robot-link` over WebSocket and runs the
server's calls against that API. Nothing is opened on the restaurant's
router. The protocol is described in robot-waiter-backend,
`internal/robotlink/hub.go`.

- **Pairing:** Admin panel → Robots → a robot with the driver "through the
  robot's app" → **Pairing code**. On the robot, open the settings (five taps
  in the corner) → **Robot link**, enter the code and press **Pair**. A code
  lasts 10 minutes and works once. Pairing again revokes the previous key.
- **Robot API address:** where the app finds the robot's API. The default is
  `127.0.0.1:8090`; on the emulator, use `10.0.2.2:8090` to reach `axsim` on
  the Mac. **Check the robot** asks the robot's API who it is.
- **Allowed calls:** only the seven calls the LAN driver makes, plus
  read-only topics (`RobotApi.kt`). Anything else the server asks for is
  refused, so a compromised server cannot install apps or change the
  robot's settings.
- **Behaviour:** a foreground service keeps the link while CarPad or anything
  else holds the screen. It reconnects after 1, 2, 5, 10 and then every
  30 s, and starts again after a reboot. When the server refuses the key, it
  stops until the robot is paired again.

## Build

You need JDK 17 (`brew install openjdk@17`) and the Android SDK with
platform 36 at `~/Library/Android/sdk`.

```sh
make check      # unit tests and lint, warnings fail
make debug      # dist/robot-waiter-screen-0.2.1-debug.apk
make install    # debug APK onto a phone connected by USB, and open it
make logs       # the shell's log lines from that phone
```

## Try it on a phone

1. Run the stack on the Mac. The demo stack serves everything on `:8088`;
   in development Vite serves on `:5173`.
2. Install the debug APK: `make install`, or copy the file to the phone.
   The phone must be on the same Wi-Fi as the Mac.
3. On first start the settings open. Enter the Mac's LAN address, for
   example `192.168.2.105:5173`. Press **Check**, then **Save and open**.
4. Pair the screen as usual. A manager signs in on the screen, then picks
   the robot.

Leave **Use as the home screen** off on a phone, so it keeps its own
launcher.

## Install on the robot

1. Create the release key, once: `make keystore`. Back up `release.jks`
   and `signing.properties`, which are not committed. Android only accepts
   an update signed with the same key. Without the key, the app has to be
   uninstalled first, and that loses its settings and pairing.
2. Build the signed APK: `make release` writes `dist/robot-waiter-screen-0.2.1.apk`.
3. Open `http://ROBOT_IP:8080/` and choose "Third-party app". Upload the
   APK and press Install.
4. Open the app on the robot. Enter the server address and pair the screen.
   Then pair the robot link with a code from Admin → Robots. If the robot
   does not answer at the default address, try its address from
   docs/03 and press **Check the robot**.
5. If the screen does not come back by itself after a reboot, switch
   **Use as the home screen** on.

For each new shell release, raise `versionCode` in `app/build.gradle.kts`.

## Checked on an emulator

Android 14 tablet with WebView (Chrome) 113, 28.10.2026. Each of these was
checked:

- First start opens the settings, and the server check answers.
- The guest app opens full screen, and pairing and the table survive a
  reinstall.
- Five taps in the corner open the settings.
- A dead address shows the no-connection screen. The page opens by itself
  once the server answers.
- Leaving the app and coming back makes the page refetch the menu and the
  robot.
- Killing the renderer rebuilds the page.

That run found that the web app used `AbortSignal.any` (Chrome 116), which
broke every request on Chrome 113. The fix is in robot-waiter-frontend.

The robot link was checked the same day, against `axsim` on the Mac:

- Pairing with a code from the admin panel turned the dialog to "paired".
- The server synced the robot's points and sent it to the kitchen through
  the app.
- The link came back by itself after a reinstall, and 3 s after a server
  restart.

## Still to check on the robot

- The head unit's Android version and its WebView version, from the
  diagnostics screen.
- How the 8080 page starts a third-party app after a reboot, which tells
  whether the home-screen switch is needed.
- That our app comes back after CarPad finishes a delivery.
- Which address the app reaches the robot's API at: `127.0.0.1:8090` is
  assumed. **Check the robot** in the settings answers it.
- That the robot's Android lets the link's foreground service run all day
  and start after a reboot.
