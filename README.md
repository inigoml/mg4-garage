# MG4 Garage

An Android app for the screen of the MG4 that opens and closes one or two garage doors through [Home Assistant](https://www.home-assistant.io/).

![Main screen with two doors](docs/images/main.png)

- **One tap** to open or close, with the state of each door in view.
- **One or two doors.** With two, "Door by door" moves them separately.
- **Guarded opening:** it opens only from the home Wi-Fi or near home, and asks when there is no GPS. Closing works from anywhere.
- **Log in with your Home Assistant user**, or paste a long-lived token. No address or key is in the app.
- **Choose from your own entities:** scripts or covers to move the doors, and what holds the state of each one.
- **Light, dark or automatic theme.** Automatic follows the car's day and night.
- **Window mode (preview):** the app in a window of half the screen, over what you had open.
- **14 languages:** English, Spanish, French, Italian, Polish, Dutch, German, Portuguese, Greek, Norwegian, Danish, Swedish, Finnish and Turkish.
- **Updates from the app:** Settings → About says which version you have and installs the newest one from GitHub.
- Plain Java, no libraries, no analytics. It talks to your Home Assistant, and to GitHub only when you open About.

## Screenshots

| Light theme | Window mode (preview) |
|---|---|
| ![Main screen in the light theme](docs/images/main-light.png) | ![The app in a window over the home screen](docs/images/window.png) |

| Door by door | A single door |
|---|---|
| ![Door by door](docs/images/doors.png) | ![Main screen with one door](docs/images/main-one-door.png) |

| Settings: connection | Settings: doors |
|---|---|
| ![Address, login, token, test and import](docs/images/settings.png) | ![What opens and closes, and each door](docs/images/settings-doors.png) |

| Choosing from Home Assistant | About and updates |
|---|---|
| ![List of scripts and covers](docs/images/picker.png) | ![Version and check for updates](docs/images/about.png) |

## Requirements

- Android 7 or later. Designed for a wide screen such as the MG4's (1920×720).
- Home Assistant over HTTPS, with something that moves your door: a `cover` entity, or a script. See **[Home Assistant setup](docs/home-assistant.md)**, which also explains how to build it with one relay per door.

## Install

1. Prepare [Home Assistant](docs/home-assistant.md).
2. Download `mg4-garage-<version>.apk` from [Releases](https://github.com/inigoml/mg4-garage/releases) and install it in the car.
3. Open the app and allow location.
4. In **Settings → Connection**, type the address of your Home Assistant and tap **Log in to Home Assistant**.
5. In **Doors**, set the number of doors, and use **Choose…** to pick what opens, what closes and the state of each door.
6. Tap **Save**, then **Connection → Test connection**.

## Updating

**Settings → About** shows the version you have and looks for a newer release. **Download and install** fetches it from this repository and hands it to Android, which asks you to confirm; settings are kept. The first time, Android also asks you to allow installing apps from MG4 Garage. The app closes when the update is installed: open it again.

If your car does not let the app install, download the APK from [Releases](https://github.com/inigoml/mg4-garage/releases) and install it as you did the first time.

Versions before 2.2 cannot update themselves.

## Connecting to Home Assistant

**Log in (easiest).** Type the address and tap **Log in to Home Assistant**. Your own Home Assistant login page opens: type your user and password there. The app never sees the password; it keeps a login that you can revoke from your Home Assistant profile.

**Long-lived token.** If the login page does not work in your car, create a token ([how](docs/home-assistant.md#long-lived-token)) and type it in **Settings**, or import it from a file as below.

### Import a file instead of typing

A token is too long to type comfortably. Create `garage.json`:

```json
{
  "url": "https://home.example.com",
  "token": "PASTE_THE_TOKEN_HERE",
  "doors": 2,
  "max_distance_m": 500
}
```

| Key | Default |
|---|---|
| `url` | none, required |
| `token` | required unless you have logged in |
| `script_open`, `script_close` | `script.garaje_abrir`, `script.garaje_cerrar` (a script or a `cover`) |
| `doors` | `2` (or `1`) |
| `door1_name`, `door2_name` | translated "Outer" and "Inner" ("Door" with one) |
| `door1_state`, `door2_state` | `input_select.garaje_exterior_estado`, `input_select.garaje_interior_estado` |
| `door1_open`, `door1_close`, `door2_open`, `door2_close` | none: the main script, with the door id |
| `door1_id`, `door2_id` | `exterior`, `interior` |
| `home_wifi` | none (network names separated by commas) |
| `max_distance_m` | `500` (`0` removes the limit) |
| `button_side` | `left` or `right` |

Copy it to a USB stick or to the car's `Download` folder and tap **Settings → Connection → Import garage.json**. Then **delete the file everywhere**: it contains the token.

### Home Wi-Fi

With the car connected to your home network and location on: **Settings → Safety → Add the current Wi-Fi**. Repeat on each network you have. Do not add a phone's hotspot: it travels with the car and the limit would stop working.

## Look

In **Settings → Appearance**:

- **Theme:** *Automatic*, *Light* or *Dark* (the default). Automatic relies on Android's day and night setting; the line under the buttons shows what the car reports.
- **Screen:** *Full screen* or *Window (preview)*. The window is centred and takes two thirds of the width and three quarters of the height, so the side you chose for Open and Close still applies inside it. Close it with **✕**, the back key or a tap outside. Settings always opens full screen.

## When it opens

| Situation | What happens |
|---|---|
| Connected to the home Wi-Fi | Opens without asking |
| Current GPS position within the limit | Opens |
| Current GPS position beyond the limit | Does not open and says how far you are |
| No home Wi-Fi and no GPS | Looks for GPS for 8 seconds, then asks |

This applies to every opening. Closing is never blocked.

## Safety and privacy

- The distance limit lives **in the app**. It prevents opening by mistake; it does not protect your doors if someone copies the login or the token.
- The login or token is kept in the app's private storage, is sent only to the address you entered, and redirects are not followed.
- With the example package the door state is calculated by Home Assistant, not measured by a sensor. Look before relying on it.
- If the car is lost or sold, delete its login or token in your Home Assistant profile.

## Documentation

- [Home Assistant setup](docs/home-assistant.md)
- [Architecture](docs/architecture.md): how the app is built and why
- [Development](docs/development.md): build, test, translate, release
- [Changelog](CHANGELOG.md)

## Disclaimer

A personal project, not affiliated with or endorsed by MG Motor or SAIC. It moves real doors: use it at your own risk.

The translations other than English and Spanish were written with an AI assistant and have not been reviewed by native speakers. Corrections are welcome.

## License

[MIT](LICENSE)
