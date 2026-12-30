# Architecture

## Goals and constraints

- Operate one or two garage doors from the car in one tap, and show how each one is.
- Never open by accident; never lock anyone in.
- Small and auditable: plain Java, no libraries, no Gradle. One PowerShell script builds it.
- Android 7 or later (`minSdk 24`, `targetSdk 28`).

## Source layout

```
AndroidManifest.xml
build.ps1                  build, test and sign
src/io/github/inigoml/mg4garage/
  Rules.java               decisions and validation; no Android dependencies
  HaClient.java            Home Assistant REST client; no Android dependencies
  HaAuth.java              login with a user (OAuth 2, PKCE) and access tokens; no Android dependencies
  MainActivity.java        main and "door by door" views, state polling, commands, distance guard
  SettingsActivity.java    settings in tabs, entity lists, connection test, file import
  AboutPage.java           the About tab: version, and installing a newer one
  Update.java              finds and downloads the latest release; no Android dependencies
  LoginActivity.java       the Home Assistant login page in a WebView
  EntityList.java          the entities that fit a field
  AppSettings.java         stored settings and last known position
  Texts.java               app language and the texts that depend on a result
  WindowActivity.java      the main screen in a window (preview)
  Ui.java                  theme choice and widgets, built in code
  Palette.java             the colours of the light and dark themes
  DoorView.java            drawing of a door in a given state
  Wifi.java                name of the current network
res/                       strings (one folder per language), style, icon
test/io/github/inigoml/mg4garage/Tests.java
tools/IconGenerator.java   draws the icon at build time
home-assistant/            the server side, as packages
```

`Rules`, `HaClient`, `HaAuth` and `Update` have no Android imports on purpose: they hold what can go wrong and are tested on the PC with a small HTTPS test server, with no device or emulator.

The user interface is built in code, without layout XML.

## Themes and window mode

`Rules.dark` decides the theme from the setting and Android's `uiMode`. In automatic, only an explicit "not night" gives the light theme. Each activity applies the palette and the matching style before building its views, and is recreated if the answer changes.

Window mode is a second activity, `WindowActivity`, a subclass of the main one declared with a floating, translucent theme: Android only draws what is behind an activity declared that way. `MainActivity` stays the launcher entry and hands over to it when the setting says so. The size comes from `Rules.windowSize`: half of the screen, and larger when the screen's density needs it.

## Opening

```
Open tapped
  |-- limit off, or on the home Wi-Fi ----------------> send
  '-- read zone.home
        |-- no home position --------------------------> say so, do not open
        '-- wait up to 8 s for a fresh GPS position
              |-- fresh and within the limit ----------> send
              |-- fresh and beyond the limit ----------> do not open, show the distance
              '-- none --------------------------------> ask, showing the last known position
```

A position is **fresh** when it is at most 15 s old and accurate to 200 m or better. Only a fresh position can block: with no GPS, as usually happens inside a garage, the app asks instead of refusing.

Leaving the screen cancels a pending opening and closes the question. A command is never sent from the background.

Closing has no guard.

## Commands and state

- Open and Close each run a script or a `cover`. With two doors, one door uses its own script or cover if set, and otherwise the main script with `{"puertas": ["<door id>"]}`. A cover as the main action cannot move a single door, so Settings then asks for each door's own.
- A command is **never retried**. The request is streamed with a fixed length so that the HTTP stack does not resend it either. If the connection fails after sending, the app says the command may have arrived.
- While a command is in flight, all command buttons are disabled.
- The state of both doors is polled every 2 s while the app is visible, on a thread apart from the commands, so a slow poll never delays one. The next poll is scheduled when the previous one ends.
- A state that cannot be read is shown as "No data"; an old one is not left on screen.
- After two refusals of the login or token in a row, polling stops until the screen is shown again: Home Assistant counts each one as a failed login and can ban the address.
- Buttons are not disabled by state: the state is calculated and may be wrong.

## Login

The app is an OAuth 2 client of the user's Home Assistant ([auth API](https://contributors.home-assistant.io/core/internals/auth-api/)):

1. `LoginActivity` loads `/auth/authorize` with a random `state` and a PKCE challenge.
2. The user signs in on Home Assistant's own page, which redirects to `https://github.com/inigoml/mg4-garage/auth-callback`. The WebView stops there, without loading it: the redirect has the same host as the client id, so Home Assistant accepts it.
3. The code is exchanged for a refresh token, which is what the app stores. Access tokens live in memory and are renewed before they expire, so that no request is made with an expired one (which Home Assistant counts as a failed login).

If renewing fails, the request is not sent. Cookies and web storage are cleared when the login screen closes. The WebView only navigates within the Home Assistant address and stops on certificate errors.

## Updates

Opening the About tab asks `github.com/inigoml/mg4-garage/releases/latest` where it redirects to; the version is read from that address, so there is no API, account or rate limit to care about. If it is newer than `versionName`, the APK named after it is downloaded and passed to Android's `PackageInstaller`, which restricts the session to this application id, asks the driver to confirm, and rejects an APK signed with a different key. Nothing is checked or downloaded in the background, and only stable releases count.

## Security

- HTTPS only, with the system's certificate checks. The address cannot carry a path or credentials.
- Redirects are not followed by the API client, so the token never goes to another host. A login is discarded if the address changes.
- The login or token is in the app's private preferences, with backup disabled. It is never shown again, never logged and never part of an error message.
- The password is typed in Home Assistant's page; the app has no access to it and adds no bridge to that page.
- Nothing sensitive is in the APK or in this repository: no address, no token, no signing key.
- Permissions: internet; Wi-Fi state (home network); location (distance limit and Wi-Fi name); external storage read (import the settings file); request to install packages (its own updates).
- The only server contacted besides Home Assistant is GitHub, for updates, and it is sent no data about the car or its settings.

The limit is a safeguard against mistakes, not access control: whoever holds the login or token can call Home Assistant directly. A server-side check belongs in the Home Assistant scripts.

## Languages

`res/values/` is English and every other `res/values-xx/` must have the same keys and placeholders; a test enforces it. The app follows the car's language (`no` and `nn` count as Norwegian, anything untranslated as English) unless one is chosen in Settings.

## Design decisions

| Decision | Instead of | Why |
|---|---|---|
| Poll every 2 s | WebSocket subscription | Far less code without libraries; 2 s of delay is fine for a door |
| Native screen | Showing a Home Assistant dashboard | Big targets, the look of the car, and the distance limit |
| Guard in the app | Guard only in Home Assistant | The app knows the car's GPS and Wi-Fi |
| Scripts or covers as the interface | Calling the relays | The app knows nothing about the hardware |
| Login in a WebView | The system browser | The car may have no browser, and no app link is needed to come back |

## Names

The application id and the Java package are `io.github.inigoml.mg4garage`.

The default entity names, the `puertas` field and the values of the example package are Spanish, as in the first installation. The app also understands the states of covers and contact sensors.

The private version 1.1 used another application id, so this app installs next to it rather than over it. A `garaje.json` with its Spanish keys can still be imported.

## Known limitations

- One or two doors.
- With the example package there are no door sensors: the state can drift from reality.
- The `puertas` field name is fixed.
- The login page depends on the car's WebView; a long-lived token works without it.
- On Android 7 long labels do not shrink to fit (automatic text sizing needs Android 8).
