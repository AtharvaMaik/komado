# Contributing to Komado

For a larger change, open an issue first so it can be discussed.

## What you need

- [Android Studio](https://developer.android.com/studio)
- A phone or emulator to try your changes on
- Some experience with [Android](https://developer.android.com/) and [Kotlin](https://kotlinlang.org/)

## Before you send a change

- Run `./gradlew check` and fix what fails.
- Try the change on a device, in light and dark themes.
- Add a line to [CHANGELOG.md](./CHANGELOG.md) if people will notice it.

[AGENTS.md](./AGENTS.md) describes how the code is organized. It applies to people and AI agents alike.

## Names in the code

Many packages are still called `mihon`, `tachiyomi` or `eu.kanade.tachiyomi`. That's on purpose:

- Extensions are built against some of them and stop working if they change.
- Tracker logins return to `mihon://` addresses that are registered with those services.
- Fixes from Mihon are easier to bring over.

Everything people see says Komado.

## Your own version

You're free to build on Komado under its [license](./LICENSE). Give your version its own name, icon and `applicationId`.
