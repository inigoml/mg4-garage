# Development

## Tools

- Windows with PowerShell 5.1 or later (the build script).
- JDK 11 or later, with `javac`, `java`, `jar` and `keytool` on the path.
- Android SDK with `platforms\android-28` and `build-tools`. Android Studio is not needed.

## Build

```powershell
.\build.ps1 -Sdk C:\path\to\android\sdk
```

In order: tests, icon, resources, compile, dex, package, align, sign, verify. The result is `garage.apk`.

## Signing key

On the first build a new key is created in `signing/` (ignored by git). **Back it up and never publish it.** Android only installs an update signed with the same key as the installed app, so an APK you build yourself cannot replace one from this repository's releases without uninstalling it first.

## Tests

The build runs them. On their own:

```powershell
javac -encoding UTF-8 --release 11 -d out src/io/github/inigoml/mg4garage/Rules.java src/io/github/inigoml/mg4garage/HaClient.java src/io/github/inigoml/mg4garage/HaAuth.java src/io/github/inigoml/mg4garage/Update.java test/io/github/inigoml/mg4garage/Tests.java
java -cp out io.github.inigoml.mg4garage.Tests res
```

They cover the rules (validation, door state, what to run for each door, which entities to list, language, distance, decision to open, the keys of old settings files), the HTTP client and the login against a local HTTP server (requests, errors, redirects, no retries, token renewal) and the translations (same keys and placeholders in every language).

The screens are not covered by automated tests. Check them on the car or on an emulator of 1920×720 against a Home Assistant you can safely operate:

- [ ] Each door button moves the right door, with one door and with two.
- [ ] Log in, pick entities from the lists, and log out.
- [ ] Light, dark and automatic, switching the car between day and night.
- [ ] Window mode: open, close with ✕ and with a tap outside, reopen, and go back to full screen.
- [ ] Far from home it does not open; with location off it asks.
- [ ] With the server down the doors show "No data".
- [ ] Nothing is requested while the app is in the background.
- [ ] Updating over the previous version keeps the settings.
- [ ] About shows the right version and, on a build with a lower `versionName` and no higher `versionCode` than the latest release, installs that release.
- [ ] No text is cut in any language you changed.

## Translating

1. Copy `res/values/strings.xml` to `res/values-xx/strings.xml` and translate the values. Keep `%1$s` and `%2$s`, and escape apostrophes as `\'`.
2. For a new language also add it to `Rules.LANGUAGES` and its own name, at the same position, to `Texts.NAMES`.
3. Run the tests.

All text the user reads is in the resources; only the language names are written in code, each in its own language.

## Release

1. Raise `versionCode` and `versionName` in `AndroidManifest.xml` and add an entry to `CHANGELOG.md`.
2. Build with the release key and go through the checklist above.
3. Check that the APK carries no personal data.
4. Tag `vX.Y`, matching `versionName`, and publish a **stable** GitHub release (not a pre-release) with the APK attached as `mg4-garage-X.Y.apk`. Installed apps find updates by that tag and file name, so keep both exactly:

```powershell
Copy-Item garage.apk mg4-garage-X.Y.apk
gh release create vX.Y mg4-garage-X.Y.apk --title "MG4 Garage X.Y" --notes-file notes.md
```

## Ideas for later

- Voice commands with MG4 Voice.
- A look closer to MG4 Launcher.
- English names in the example package, accepting the current ones too.
- Listing the entities by area.
- Door contact sensors instead of a calculated state.

## Conventions

Code, file names, comments and documents are in English.
