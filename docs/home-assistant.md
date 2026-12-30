# Home Assistant setup

MG4 Garage does not talk to the doors. It asks Home Assistant to run something (a script or a `cover`) and reads the state of each door from an entity.

- [What you need](#what-you-need)
- [If you already have a garage cover](#if-you-already-have-a-garage-cover)
- [A user for the car](#a-user-for-the-car)
- [Log in from the app](#log-in-from-the-app)
- [Long-lived token](#long-lived-token)
- [Choose the entities](#choose-the-entities)
- [One door or two](#one-door-or-two)
- [Build it with relays: the package](#build-it-with-relays-the-package)
- [Test it](#test-it)
- [The contract with the app](#the-contract-with-the-app)
- [Troubleshooting](#troubleshooting)

## What you need

- Home Assistant reachable **over HTTPS with a certificate the car trusts** (Home Assistant Cloud, or your own domain with a public certificate). The address is only scheme, host and port: `https://home.example.com:8123`. Plain HTTP and addresses with a path are refused. An extra sign-in page in front of Home Assistant (a proxy or access gateway) is not supported.
- **One or two doors** that Home Assistant can move.
- The home location set in Home Assistant (`zone.home`), used for the distance limit.

## If you already have a garage cover

Many garage integrations give you a `cover` entity. Then you need no package and no scripts:

- **One door:** pick the cover as *Open*, as *Close* and as the state of the door.
- **Two doors:** pick a script or a [cover group](https://www.home-assistant.io/integrations/group/) as *Open* and *Close*, and then each door's own cover to open, to close and as its state.

## A user for the car

Use a **separate, non-administrator user**, so it can be removed without touching anything else: *Settings → People → Add person*, allow them to sign in, and leave administrator off.

Home Assistant has no way to limit a user to the garage: whoever holds the car's login or token can do whatever that user can, which includes controlling your other devices.

## Log in from the app

1. In the app open **Settings → Connection** and type the address.
2. Tap **Log in to Home Assistant**. Your Home Assistant login page opens inside the app, with a notice that `https://github.com/inigoml/mg4-garage` is asking for access: that is the name the app identifies itself with. Nothing is downloaded from that address.
3. Type the user and password of the car's user.

The app never sees the password. It receives a login (a *refresh token*) and uses it to get short-lived access tokens.

- **Revoke it:** tap **Log out** in the app, or delete it in the user's profile → **Security** → *Refresh tokens*.
- **It expires** after 90 days without being used. Log in again.
- Changing the address in the app discards the login: it is never sent to another server.

If the login page does not appear or does not work in your car, use a long-lived token.

## Long-lived token

This is the "API key" of Home Assistant.

1. Sign in to Home Assistant in a browser **as the car's user**.
2. Open the profile (the user's name, bottom left).
3. Open the **Security** tab and go to **Long-lived access tokens**.
4. Tap **Create token**, name it `MG4`, and copy it. It is shown only once.
5. Put it in `garage.json` and [import it](../README.md#import-a-file-instead-of-typing), or type it in the app.

It is valid for 10 years. Delete it in the same place if the car or the file is lost.

## Choose the entities

Once connected, each field in **Settings → Doors** has a **Choose…** button that lists what Home Assistant has:

| Field | Listed |
|---|---|
| Open, close (main buttons) | scripts and `cover` entities |
| A door's own open and close (optional, two doors) | scripts and `cover` entities |
| State of a door | `input_select`, `cover`, and `binary_sensor` of type garage door, door or opening |

Covers of other kinds (blinds, curtains, awnings, windows) are left out. You can also type an entity ID by hand.

## One door or two

Set **Number of doors** in the app.

- **One door:** the main screen has *Open*, *Close* and the door. There is no "Door by door".
- **Two doors:** *Open* and *Close* move both, and "Door by door" appears. For each door you can set its name, its state, and either its own script or cover to open and close it, or the id that the main scripts receive (`puertas`).

## Build it with relays: the package

For motors with a single push button. The package gives you the two scripts the app uses by default, and calculates the state of each door.

**Wiring.** One relay per door, in parallel with the motor's push button. The package expects the usual single-button motor, where each pulse does the next thing:

```
closed -> opening -> stopped -> closing -> stopped -> opening ...
open   -> closing
```

Set each relay to **momentary (inching) mode**: it switches itself off about 1 second after being switched on. The package waits for the relay to be off before sending a pulse.

> [!WARNING]
> You are building remote control of a door that moves. Keep the motor's safety devices (photocells, obstacle detection) working, and consider that nobody may be looking when it moves.

**Install.**

1. Enable [packages](https://www.home-assistant.io/docs/configuration/packages/) in `configuration.yaml`, if you have not already:

   ```yaml
   homeassistant:
     packages: !include_dir_named packages
   ```

2. Copy [`home-assistant/garage_package.yaml`](../home-assistant/garage_package.yaml) into the `packages` folder.
3. Replace `switch.outer_door_relay` and `switch.inner_door_relay` with your relays.
4. Check the configuration and restart Home Assistant.
5. Set **Outer door travel time** and **Inner door travel time** to the seconds each door takes for a full run.
6. With both doors closed, set both **door state** helpers to `cerrada`.

**With a single door**, in the scripts `garaje_abrir` and `garaje_cerrar` change `default: [exterior, interior]` to `default: [exterior]`, and `default(['exterior', 'interior'])` to `default(['exterior'])`. The inner door's helpers can stay unused.

Optional: [`open_door_reminder.yaml`](../home-assistant/open_door_reminder.yaml) asks on your phone about a door that has been open for 15 minutes. Replace `notify.mobile_app_your_phone` with your phone.

The package is adapted from the configuration the author runs at home, with private parts removed and names translated. It has not been loaded on a clean Home Assistant in exactly this form, so check the configuration before relying on it and please report problems. It assumes a recent Home Assistant (the `triggers` / `actions` syntax).

### How it works

```
MG4 Garage --POST--> script.garaje_abrir / garaje_cerrar
                        |  one run per door
                        v
                     script.garaje_mover --> relay pulse(s) --> motor
                                               |
                     automation "door state" <-+   (+ travel timer)
                        |
                        v
MG4 Garage <--GET--- input_select.garaje_*_estado
```

- **The state is calculated, not measured.** The automation moves it one step on every relay pulse, and the travel timer marks the end of the run.
- A pulse that does not go through the relay (a remote received directly by the motor) is not seen, and the state drifts. Correct it by setting the helper by hand, or with the reminder package. A door contact sensor feeding the same helpers would avoid this.
- `garaje_mover` sends at most 3 pulses, waits for each one to be confirmed, and stops with a notification if the relay is unavailable.
- From "stopped halfway", reaching the goal can take several pulses, so the door may first move the other way.

## Test it

Before touching the app, in *Developer tools → Actions*, with the doors in sight:

```yaml
action: script.garaje_abrir
data:
  puertas: [exterior]
```

The door must open and `input_select.garaje_exterior_estado` must go `abriendo` → `abierta`. Then try `script.garaje_cerrar`, and then without `data` for both doors.

In the app, **Settings → Connection → Test connection** checks the address, the login or token, and that every chosen entity exists, without moving anything.

## The contract with the app

If you use your own automations, you only need to meet this.

| What | Default | Accepts |
|---|---|---|
| Open | `script.garaje_abrir` | a script or a `cover` |
| Close | `script.garaje_cerrar` | a script or a `cover` |
| A door's own open and close | none | a script or a `cover` |
| State of door 1 | `input_select.garaje_exterior_estado` | `input_select`, `cover`, `binary_sensor`, `sensor`, `input_text`, `input_boolean` |
| State of door 2 | `input_select.garaje_interior_estado` | the same |
| Home position | `zone.home` | fixed |

**Commands:**

| Case | Request |
|---|---|
| Main button, script | `POST /api/services/script/<name>` with `{}` |
| One door through the main script | `POST /api/services/script/<name>` with `{"puertas": ["<door id>"]}` |
| A door's own script | `POST /api/services/script/<name>` with `{}` |
| Cover | `POST /api/services/cover/open_cover` or `close_cover` with `{"entity_id": "cover.x"}` |

A script must **answer within 15 seconds**. Start a long movement with `script.turn_on`, as the package does, instead of waiting for the door.

**States** are read with `GET /api/states/<entity>` every 2 seconds while the app is on screen.

| State | Shown as |
|---|---|
| `cerrada`, `closed`, `off` | Closed |
| `abierta`, `open`, `on` | Open |
| `abriendo`, `opening` | Opening |
| `cerrando`, `closing` | Closing |
| `parada_abriendo`, `parada_cerrando` | Stopped halfway |
| anything else | No data |

The package's names and the `puertas` field are in Spanish because that is what the first installation uses (`exterior` is the outer door).

## Troubleshooting

| The app says | Look at |
|---|---|
| The login did not work | The address; that the page opens in a browser from outside your network; use a token if the car's browser cannot show it |
| No connection | The address opens from outside your network; HTTPS certificate valid; date of the car |
| Token rejected / does not accept the login or token | Log in again, or create a new token |
| Home Assistant cannot find that script or cover | The entities chosen in Settings; the package loaded |
| No data on a door | The state entity exists and holds one of the states above |
| Home Assistant does not give the home location | Set the home location (`zone.home`) |

In Home Assistant, the traces of `script.garaje_mover` and of the *Garage - door state* automation show what each pulse did.
