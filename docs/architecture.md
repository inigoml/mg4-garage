# Architecture

## Goals and constraints

- Operate two garage doors from the car in one tap, and show how each one is.
- Never open by accident; never lock anyone in.
- Small and auditable: plain Java, no libraries, no Gradle. One PowerShell script builds it.
- Android 7 or later (`minSdk 24`, `targetSdk 28`).

## Source layout

```
AndroidManifest.xml
build.ps1                  build, test and sign
src/home/garage/
  Rules.java               decisions and validation; no Android dependencies
  HaClient.java            Home Assistant REST client; no Android dependencies
  MainActivity.java        main and "door by door" views, state polling, commands, distance guard
  SettingsActivity.java    settings form, connection test, file import
  AppSettings.java         stored settings and last known position
  Texts.java               app language and the texts that depend on a result
  Ui.java                  colours and widgets, built in code
  DoorView.java            drawing of a door in a given state
  Wifi.java                name of the current network
res/                       strings (one folder per language), style, icon
test/home/garage/Tests.java
tools/IconGenerator.java   draws the icon at build time
home-assistant/            the server side, as packages
```

`Rules` and `HaClient` have no Android imports on purpose: they hold what can go wrong and are tested on the PC with a small HTTPS test server, with no device or emulator.

The user interface is built in code, without layout XML.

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

- Both doors: the script is called with `{}`. One door: `{"puertas": ["exterior" | "interior"]}`.
- A command is **never retried**. The request is streamed with a fixed length so that the HTTP stack does not resend it either. If the connection fails after sending, the app says the command may have arrived.
- While a command is in flight, all command buttons are disabled.
- The state of both doors is polled every 2 s while the app is visible, on a thread apart from the commands, so a slow poll never delays one. The next poll is scheduled when the previous one ends.
- A state that cannot be read is shown as "No data"; an old one is not left on screen.
- Buttons are not disabled by state: the state is calculated and may be wrong.

## Security

- HTTPS only, with the system's certificate checks. The address cannot carry a path or credentials.
- Redirects are not followed, so the token never goes to another host.
- The token is in the app's private preferences, with backup disabled. It is never shown again, never logged and never part of an error message.
- Nothing sensitive is in the APK or in this repository: no address, no token, no signing key.
- Permissions: internet; Wi-Fi state (home network); location (distance limit and Wi-Fi name); external storage read (import the settings file).

The limit is a safeguard against mistakes, not access control: whoever holds the token can call Home Assistant directly. A server-side check belongs in the Home Assistant scripts.

## Languages

`res/values/` is English and every other `res/values-xx/` must have the same keys and placeholders; a test enforces it. The app follows the car's language (`no` and `nn` count as Norwegian, anything untranslated as English) unless one is chosen in Settings.

## Design decisions

| Decision | Instead of | Why |
|---|---|---|
| Poll every 2 s | WebSocket subscription | Far less code without libraries; 2 s of delay is fine for a door |
| Native screen | Showing a Home Assistant dashboard | Big targets, the look of the car, and the distance limit |
| Guard in the app | Guard only in Home Assistant | The app knows the car's GPS and Wi-Fi |
| Scripts as the interface | Calling the relays | The app knows nothing about the hardware |

## Compatibility with version 1.1

Version 1.1 was written in Spanish. Updating keeps everything:

- The application id stays `casa.garaje` and the launcher entry stays `casa.garaje.PantallaPrincipal`, so the update replaces the old app and launcher shortcuts keep working. The code lives in `home.garage`.
- Settings saved by 1.1 are moved to the new names on first start (`Rules.migrate`).
- A `garaje.json` with the old keys can still be imported.

The names of the Home Assistant entities, the `puertas` field and the state values are also Spanish: they are the contract with the server.

## Known limitations

- Exactly two doors.
- No door sensors: the state can drift from reality.
- Home Assistant contract names are fixed in Spanish, except the entity IDs.
- On Android 7 long labels do not shrink to fit (automatic text sizing needs Android 8).
