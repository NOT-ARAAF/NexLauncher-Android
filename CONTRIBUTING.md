# Contributing

Thanks for helping. This project values honest reporting more than big feature lists.

## Before you start

- Read [README.md](README.md) and [docs/KNOWN_ISSUES.md](docs/KNOWN_ISSUES.md) so you know what is
  real and what is blocked.
- For a large change, open an issue first. Say what you want to change and how you will test it.
- Never add Minecraft game files, Mojang assets, or third-party launcher code to this repository.

## Build and test

```bash
./gradlew :app:testDebugUnitTest     # must pass
./gradlew :app:assembleRelease       # must build
```

Full steps, SDK versions and the toolchain: [docs/BUILD.md](docs/BUILD.md).

## Code rules

- Kotlin, Jetpack Compose, no new libraries unless the project already uses them or you explain why.
- Keep file work off the main thread. Long tasks go through `DownloadManager` or a coroutine on
  `Dispatchers.IO`.
- Verify hashes for anything downloaded. A file that fails its SHA-1 must never be marked complete.
- Report state honestly in the UI. If a component is missing, show that; do not hide it behind a
  button that cannot work.
- Match the existing style: 4-space indent, trailing commas in multi-line argument lists, small
  composables, no `TODO()` in shipping paths.

## Commits and pull requests

- One topic per pull request. Small diffs get reviewed faster.
- Commit messages: a short imperative subject, then a body that says why.
- In the pull request, list what you ran to test it, and what you could not test.
- Screenshots help for UI changes. Say if they come from an emulator, a device, or a mock.

## Reporting bugs

Use the issue templates. A useful report has: the app version, the Android version and device, the
exact steps, what you expected, what happened, and the launch log from the app (Settings → Logs, or
the Downloads/console view). Remove tokens and email addresses before you paste a log.

## Licence

No licence has been granted yet. By contributing you agree that your work can be distributed under
whatever licence the maintainer chooses later.
