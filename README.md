# robot-waiter-mobile

The robot's screen app: a thin Android WebView shell that shows our web app
(`/guest` on the restaurant server) full screen on the AutoXing MARS head
unit. All screen logic lives in the web app (robot-waiter-frontend), so the
web app updates when the server is redeployed. The APK only needs
rebuilding when the shell itself changes.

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

## Build

You need JDK 17 (`brew install openjdk@17`) and the Android SDK with
platform 36 at `~/Library/Android/sdk`.

```sh
make check      # unit tests and lint, warnings fail
make debug      # dist/robot-waiter-screen-0.1.0-debug.apk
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
2. Build the signed APK: `make release` writes `dist/robot-waiter-screen-0.1.0.apk`.
3. Open `http://ROBOT_IP:8080/` and choose "Third-party app". Upload the
   APK and press Install.
4. Open the app on the robot. Enter the server address and pair the screen.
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

## Still to check on the robot

- The head unit's Android version and its WebView version, from the
  diagnostics screen.
- How the 8080 page starts a third-party app after a reboot, which tells
  whether the home-screen switch is needed.
- That our app comes back after CarPad finishes a delivery.
