# MG4 Garage

An Android app for the screen of the MG4 that opens and closes two garage doors through [Home Assistant](https://www.home-assistant.io/).

![Main screen](docs/images/main.png)

- **One tap** to open or close both doors, with the state of each one in view.
- **Door by door:** the outer or the inner door on its own.
- **Guarded opening:** it opens only from the home Wi-Fi or near home, and asks when there is no GPS. Closing works from anywhere.
- **Your server, your token:** the app holds no address or key. You enter them and they stay on the car.
- **13 languages:** English, Spanish, French, Italian, Polish, Dutch, German, Portuguese, Greek, Norwegian, Danish, Swedish and Finnish.
- Plain Java, no libraries, no analytics. It talks to your Home Assistant and to nothing else.

| Door by door | Settings |
|---|---|
| ![Door by door](docs/images/doors.png) | ![Settings](docs/images/settings.png) |

## Requirements

- Android 7 or later. Designed for a wide screen such as the MG4's (1920×720).
- Home Assistant over HTTPS, set up as described in **[Home Assistant setup](docs/home-assistant.md)**. The app does nothing without that part.
- Two garage doors (outer and inner).

## Install

1. Set up [Home Assistant](docs/home-assistant.md) and create the token.
2. Download `mg4-garage-<version>.apk` from [Releases](https://github.com/inigoml/mg4-garage/releases) and install it in the car.
3. Open the app and allow location.
4. Enter the address and the token: type them in **Settings**, or import a file (below).
5. Tap **Test connection**, then **Save**.

### Import a file instead of typing

A long-lived token is too long to type comfortably. Create `garage.json`:

```json
{
  "url": "https://home.example.com",
  "token": "PASTE_THE_TOKEN_HERE",
  "max_distance_m": 500
}
```

| Key | Default |
|---|---|
| `url`, `token` | none, required |
| `script_open`, `script_close` | `garaje_abrir`, `garaje_cerrar` |
| `state_outer`, `state_inner` | `input_select.garaje_exterior_estado`, `input_select.garaje_interior_estado` |
| `home_wifi` | none (network names separated by commas) |
| `max_distance_m` | `500` (`0` removes the limit) |
| `button_side` | `left` or `right` |

Copy it to a USB stick or to the car's `Download` folder and tap **Settings → Import garage.json**. Then **delete the file everywhere**: it contains the token.

### Home Wi-Fi

With the car connected to your home network and location on: **Settings → Add the current Wi-Fi**. Repeat on each network you have. Do not add a phone's hotspot: it travels with the car and the limit would stop working.

## When it opens

| Situation | What happens |
|---|---|
| Connected to the home Wi-Fi | Opens without asking |
| Current GPS position within the limit | Opens |
| Current GPS position beyond the limit | Does not open and says how far you are |
| No home Wi-Fi and no GPS | Looks for GPS for 8 seconds, then asks |

This applies to opening one door or both. Closing is never blocked.

## Safety and privacy

- The distance limit lives **in the app**. It prevents opening by mistake; it does not protect your doors if someone copies the token.
- The token is kept in the app's private storage, is sent only to the address you entered, and redirects are not followed.
- The door state is calculated by Home Assistant, not measured by a sensor. Look before relying on it.
- If the car is lost or sold, delete the token in Home Assistant.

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
