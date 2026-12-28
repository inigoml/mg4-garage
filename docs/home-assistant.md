# Home Assistant setup

MG4 Garage does not talk to the doors. It asks Home Assistant to run two scripts and reads the state of each door from two helpers. This page explains how to build that side.

- [What you need](#what-you-need)
- [Wiring and relays](#wiring-and-relays)
- [Install the package](#install-the-package)
- [How it works](#how-it-works)
- [User and token](#user-and-token)
- [Test it](#test-it)
- [The contract with the app](#the-contract-with-the-app)
- [Troubleshooting](#troubleshooting)

## What you need

- Home Assistant reachable **over HTTPS with a certificate the car trusts** (Home Assistant Cloud, or your own domain with a public certificate). The address is only scheme, host and port: `https://home.example.com:8123`. Plain HTTP and addresses with a path are refused.
- **Two doors**, called *outer* and *inner* in the app.
- One **relay per door**, wired in parallel with the motor's push button.
- The home location set in Home Assistant (`zone.home`), used for the distance limit.

A recent Home Assistant is assumed: the automations use the `triggers` / `actions` syntax.

## Wiring and relays

The package expects the usual single-button motor, where each pulse does the next thing:

```
closed -> opening -> stopped -> closing -> stopped -> opening ...
open   -> closing
```

Set each relay to **momentary (inching) mode**: it switches itself off about 1 second after being switched on. The package waits for the relay to be off before sending a pulse.

> [!WARNING]
> You are building remote control of a door that moves. Keep the motor's safety devices (photocells, obstacle detection) working, and consider that nobody may be looking when it moves.

## Install the package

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

Optional: [`open_door_reminder.yaml`](../home-assistant/open_door_reminder.yaml) asks on your phone about a door that has been open for 15 minutes. Replace `notify.mobile_app_your_phone` with your phone.

The package is adapted from the configuration the author runs at home, with private parts removed and names translated. It has not been loaded on a clean Home Assistant in exactly this form, so check the configuration before relying on it and please report problems.

## How it works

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

## User and token

Use a **separate, non-administrator user** for the car, so it can be removed without touching anything else.

1. *Settings → People → Add person*, allow them to sign in, and leave administrator off.
2. Sign in as that user, open the profile → **Security** → **Long-lived access tokens** → **Create token**. Name it `MG4`. It is shown only once.

A Home Assistant token is not limited to the garage: anyone who has it can do whatever that user can, which includes controlling your other devices. Do not share it, and delete it if the car or the file is lost.

## Test it

Before touching the app, in *Developer tools → Actions*, with the doors in sight:

```yaml
action: script.garaje_abrir
data:
  puertas: [exterior]
```

The door must open and `input_select.garaje_exterior_estado` must go `abriendo` → `abierta`. Then try `script.garaje_cerrar`, and then without `data` for both doors.

In the app, **Settings → Test connection** checks the address, the token, both scripts and both states without moving anything.

## The contract with the app

If you already have your own automations, you only need to meet this.

| What | Default entity | Can be changed in the app |
|---|---|---|
| Open | `script.garaje_abrir` | yes |
| Close | `script.garaje_cerrar` | yes |
| State of the outer door | `input_select.garaje_exterior_estado` | yes, another `input_select` |
| State of the inner door | `input_select.garaje_interior_estado` | yes, another `input_select` |
| Home position | `zone.home` | no |

**Commands** are `POST /api/services/script/<script>` with:

| Body | Meaning |
|---|---|
| `{}` | Both doors |
| `{"puertas": ["exterior"]}` | Outer door |
| `{"puertas": ["interior"]}` | Inner door |

The script must **answer within 15 seconds**. Start the long movement with `script.turn_on`, as the package does, instead of waiting for the door.

**States** are read with `GET /api/states/<entity>` every 2 seconds while the app is on screen.

| State | Shown as |
|---|---|
| `cerrada` | Closed |
| `abierta` | Open |
| `abriendo` | Opening |
| `cerrando` | Closing |
| `parada_abriendo`, `parada_cerrando` | Stopped halfway |
| anything else | No data |

The names are in Spanish because that is what the first installation uses, and the app sends and reads exactly these values.

## Troubleshooting

| The app says | Look at |
|---|---|
| No connection | The address opens from outside your network; HTTPS certificate valid; date of the car |
| Token rejected | Create a new token and import or type it again |
| Home Assistant cannot find that script | Script names in Settings; the package loaded |
| No data on a door | The `input_select` exists and holds one of the states above |
| Home Assistant gives no home position | Set the home location (`zone.home`) |

In Home Assistant, the traces of `script.garaje_mover` and of the *Garage - door state* automation show what each pulse did.
