<p align="center">
  <img src="app/src/main/res/playstore-icon.png" alt="CloneCat icon" width="128">
</p>

<h1 align="center">CloneCat</h1>

CloneCat manages apps across all Android users on a device work profile, private space, clone/dual apps user and secondary users and pins home screen shortcuts that launch an app inside another user.

No root, no PC, no ADB cable. Everything runs on-device through Shizuku.

## Screenshots

<p align="center">
  <img src="docs/users.png" alt="User list" width="260">
  <img src="docs/user-apps.png" alt="Apps of a user" width="260">
  <img src="docs/select-apps.png" alt="Select apps to install" width="260">
</p>

<p align="center">User list &middot; apps of a user &middot; picking apps to install into a user</p>

<p align="center">
  <a href="https://www.buymeacoffee.com/ahmetcanarslan">
    <img src="https://cdn.buymeacoffee.com/buttons/v2/default-yellow.png" alt="Buy Me A Coffee" width="220" />
  </a>
</p>

## Features

- List every user the device has, with app counts and status
- Browse installed apps of any user, including system apps
- Install an app that already exists on the main user into another user
- Uninstall apps from a specific user without touching the main profile
- Start or stop a user with one tap from the user list, or from a pinned pause/resume shortcut
- Stop all other users at once from the menu
- Rename users, in Android itself when Shizuku runs as root on Android 14+, otherwise inside CloneCat
- Force stop a single app inside a user
- Create work, clone and secondary users with a custom name, and delete them
- Remove several apps at once, optionally keeping their data
- Sync a user to a chosen app list
- Open the system app info screen of an app inside a user
- Command history with output of every shell command
- Per-user file manager for shared storage, with copy, move, rename and delete between users
- Unlock a locked private space when an action needs it
- Back up and restore per-user app selections and pinned shortcuts

## Home screen shortcuts

Pin a shortcut that opens an app inside another user directly from the launcher.

- Per-user badge colors
- Custom icons and labels
- Optional colored ring around the icon
- Target app is resolved at launch time, so shortcuts survive app updates
- Work, clone and private space apps open on top of the current screen
- Full secondary users require a user switch, always confirmed first

## Requirements

- Android 9 (API 28) or newer
- Shizuku installed and running

CloneCat can create work profiles, secondary users and, on Android 12+, clone profiles. The device decides how many of each are allowed and some ROMs refuse clone profiles. Private space can only be created from system Settings.

## Build

```bash
./gradlew assembleDebug          # build
./gradlew installDebug           # build + install on connected device
./gradlew lint                   # Android lint
```

compileSdk 36, targetSdk 36, minSdk 28. Views + viewBinding, no Compose. AGP 9 built-in Kotlin support.

## Known device limits

- `install-existing` into a clone user fails for third-party APKs on many ROMs. CloneCat falls back to a session install of the main user's APK and splits; if the ROM blocks that too, the OEM Dual Apps screen is the only route.
- Some ROMs stop idle background users, so CloneCat starts a user before acting on it.
- A locked private space reports `not running` / `not unlocked` until it is unlocked.

## Privacy

No account, no ads, no analytics. No internet permission. Everything stays on the device.

## License

Copyright (C) 2026 Ahmet Can Arslan

This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.

This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the [GNU General Public License](LICENSE) for more details.
