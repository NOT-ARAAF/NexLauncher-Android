# Known issues

| # | Issue | Impact | State |
| --- | --- | --- | --- |
| 1 | No GLFW/EGL glue and no renderer binary | Minecraft starts but cannot draw; the game stops at the graphics stage | Open. Needs a glue pack you have the rights to use, or a GPLv3 port (see [NATIVE_RUNTIME.md](NATIVE_RUNTIME.md)) |
| 2 | App never run on a physical device by the maintainers | Layout, frame timing and downloads on hardware are unverified | Open. Testers welcome; attach a log |
| 3 | Release APK uses the Android debug key | Anyone with the standard debug key can sign an update for it | Open. A private keystore is needed for distribution |
| 4 | Forge / NeoForge depend on the vendor installer | Modern Forge runs installer processors inside a JVM; a failure is reported with the installer output instead of a fixed result | Partial by design |
| 5 | Microsoft sign-in needs a browser for the device-code step | Devices without a default browser cannot finish sign-in | Open |
| 6 | No crash upload | Logs stay on the device until you copy them | Open |
| 7 | Auto-provisioning was tested as unit tests and a build, not on a phone | A failed runtime download is reported in the UI, but the flow itself is unproven on hardware | Open |

## Reporting

Use the **Bug report** template. Include:

- app version (Settings → About) and Android version with the device model;
- exact steps, expected result, actual result;
- the launch log or the download error text;
- whether the APK came from this repository's Releases page.

Remove account tokens and email addresses from logs before you post.
