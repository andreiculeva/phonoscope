# Phonoscope

A stethoscope for your Android phone or tablet. It shows everything the device knows about itself, live. On a big screen every page is listed at the side and the readings spread over several columns.

**[Download the latest APK](../../releases/latest)** (Android 10 or newer)

<img src="docs/home.png" width="270" alt="Home page: battery at 78%, discharging at 4.50 W, measured"> <img src="docs/battery.png" width="270" alt="Battery page with a graph of the last two minutes"> <img src="docs/dark.png" width="270" alt="Dark look, warning that the battery is hot">

<img src="docs/tablet.png" width="826" alt="On a tablet: all pages listed at the side, battery and live graphs beside them">

Pictures from an emulator, which makes up some of its values.

## What it shows

- **Battery:** charging and discharging speed in watts, level, temperature, current, voltage, health, charge cycles, capacity left, time left
- **Temperatures:** battery and heat status on every phone; processor, graphics, modem, case and more where the phone shares them or after the unlock below
- **Processor and graphics:** the clock of every core, chip model, graphics chip, power to spare
- **Memory and storage:** what is used, by what, and how much is free
- **Network and mobile:** live speed, signal, Wi‑Fi details, addresses, 4G and 5G signal quality, cell
- **Sensors:** every sensor with its live value
- **Display, cameras, sound, Bluetooth, location, system:** from refresh rate to satellites to the age of the last security update

Press any reading to see what it means and how it moved over the last two minutes. The search finds any of them by name.

## Watts, and when they are an estimate

Phones that report their battery current get a measured figure: current times voltage, every second. On phones that do not, Phonoscope works the speed out from how fast the charge changes, and marks it with an Estimate tag, in violet, with a dashed line on the graph. The same goes for every other value that is worked out and not read from the phone.

## The unlock

Android shows apps the battery's temperature and hides most of the others. A computer can lift that, once. Turn on USB debugging, connect the phone or tablet, and paste one line:

Windows, in PowerShell:

```
irm https://raw.githubusercontent.com/andreiculeva/phonoscope/main/unlock/unlock.ps1 | iex
```

Linux or macOS, in a terminal:

```
curl -fsSL https://raw.githubusercontent.com/andreiculeva/phonoscope/main/unlock/unlock.sh | bash
```

It gets adb from Google if the computer has none, waits for the device, grants three permissions and checks that they were accepted. It needs no root and lasts until the app is uninstalled. Everything else in the app works without it.

With adb at hand, this does the same:

```
adb shell "pm grant io.github.andreiculeva.phonoscope android.permission.DUMP; pm grant io.github.andreiculeva.phonoscope android.permission.BATTERY_STATS; pm grant io.github.andreiculeva.phonoscope android.permission.PACKAGE_USAGE_STATS"
```

## Privacy

The app has no internet permission. Reports are only made when you ask for one, and leave out the phone's name, position, addresses and paired devices.

## How it works

| Part | Where |
| --- | --- |
| Readers, one per section | `probes/` |
| Sampler, once a second while someone is looking | `core/Engine.kt` |
| Watts, measured or estimated | `core/PowerMeter.kt` |
| Pages, lists and graphs | `ui/` |

To add a reading, add a line to the reader it belongs to and a label to both `strings.xml` files.

## Building

`./gradlew assembleDebug` needs JDK 17 or newer and the Android SDK.

Each push to `main` or `dev` builds the app, runs the tests and opens every page on two emulators, Android 10 and 16. The pictures are on the `results-29` and `results-36` branches. A push to `main` with a new `versionName` publishes a release.
