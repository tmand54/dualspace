# TwinSpace

An Android app for running **two copies of the same app**, each signed in to a different account
(two WhatsApps, two Instagrams, a second game account and so on). It works like the popular "dual
space" / "parallel space" app cloners, but it is built entirely on Android's own sandboxing: no
root, no code injection, no ads.

> Not affiliated with any existing app-cloning product. The display name is set in
> `app/src/main/res/values/strings.xml` (`app_name`).

## Features

| | |
|---|---|
| **Second space** | One tap creates an isolated space on the phone for your cloned apps. |
| **Clone apps** | Pick any installed app (several at once, with search) and a separate copy appears in the space. |
| **Separate data** | Each copy has its own accounts, files, settings and permissions. |
| **Launcher grid** | Open cloned apps from TwinSpace's home grid; touch and hold for options. |
| **Home-screen shortcuts** | Pin a cloned app to the launcher. The shortcut goes through the app lock. |
| **Notifications** | Cloned apps run in the background and notify you, marked with a badge. |
| **Privacy lock** | PIN (4–8 digits, salted PBKDF2, lock-out after 5 wrong tries) with optional fingerprint or face unlock. Locks whenever you leave the app. |
| **Remove / delete** | Remove single apps from the space, or delete the whole space and everything in it. |
| **Updates for free** | When an app updates, Android updates both copies. |

## How it works

Android has a built-in way to run a second, sandboxed copy of apps: the **work profile**
(a *managed profile*). TwinSpace creates one and becomes its owner, the same approach used by
open-source tools such as Shelter and Island.

```
 Personal profile                                  Second space (managed profile)
┌─────────────────────────────┐                  ┌──────────────────────────────────┐
│ TwinSpace UI (MainActivity) │  cross-profile   │ TwinSpace, as profile owner      │
│  • lists & launches clones ─┼── LauncherApps ─▶│  • cloned apps live here         │
│  • sends commands ──────────┼─ intent forward ▶│  • ProfileCommandActivity:       │
│                             │◀── result ───────┤    clone / remove / delete space │
└─────────────────────────────┘                  └──────────────────────────────────┘
```

* **Creating the space:** `ACTION_PROVISION_MANAGED_PROFILE`. Android shows its own setup screens
  (they say "work profile"). Then `ProfileSetup` names the space, hides TwinSpace's icon inside it,
  and registers a cross-profile intent filter so the personal copy can send it commands.
* **Listing and opening apps:** `LauncherApps` and `CrossProfileApps`, straight from the personal
  profile.
* **Cloning an app:** the copy inside the space un-hides or re-enables it (preinstalled apps), tries
  `installExistingPackage`, and otherwise installs the very same APK files (base + splits) with
  `PackageInstaller`. Android asks you to confirm that install. The first time, it also asks you to
  allow TwinSpace to install apps.
* **Removing an app:** uninstalled from the space only (preinstalled apps are hidden instead). The
  original app is never touched.
* **Commands** (`SpaceProtocol`) travel through Android's cross-profile intent forwarder to an
  activity protected by a signature-level permission, so only TwinSpace itself can send them.

## Requirements and limits

* Android 9 (API 28) or newer, on a device that supports work profiles (almost all do; some
  Android Go and heavily customised builds don't).
* Android allows **one work profile per device**. If the phone already has one (from an employer,
  or from Shelter, Island or Insular), remove it first. TwinSpace explains this when it happens.
* It's one second copy per app, not many. That is a limit of Android's work profiles.
* Because it is a real work profile, Android labels it "work" in some places (setup screens, the
  launcher's Work tab, a briefcase badge), and shows a short "switched to work profile" toast when
  TwinSpace sends a command into the space.
* Android lets only the default launcher pause or resume work profiles directly. If the space is
  paused, TwinSpace's **Turn on** button asks Android to wake it.

## Build

Requires JDK 17+ and the Android SDK (platform 36). Android Studio works out of the box.

```bash
./gradlew assembleDebug            # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest lint   # unit tests + Android lint
./gradlew assembleRelease          # minified; sign it with your own key before installing
```

Install the debug build with `adb install app/build/outputs/apk/debug/app-debug.apk`, open
TwinSpace, tap **Create my space**, and follow Android's setup.

## Project layout

```
app/src/main/java/io/github/tmand54/dualspace/
├── admin/   runs inside the space
│   ├── SpaceAdminReceiver.kt      device-admin component that owns the space
│   ├── ProfileSetup.kt            one-time, idempotent configuration of the space
│   ├── ProvisioningActivity.kt    Android's "space created" / policy-compliance hooks
│   └── ProfileCommandActivity.kt  clone / remove / delete commands from the personal side
├── space/   shared model, used from the personal side
│   ├── SpaceRepository.kt         state, app lists, launching, command intents
│   ├── SpaceProtocol.kt           command names and extras
│   ├── CloneShortcuts.kt          pinned home-screen shortcuts
│   └── AppSearch.kt               search and sort (unit-tested)
├── lock/    app lock: PIN hashing, lock state, biometrics
└── ui/      Jetpack Compose UI (home grid, add apps, settings, PIN screens)
```
