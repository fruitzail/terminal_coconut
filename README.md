# Coconut

A terminal for Android with Ubuntu and Kali inside and an assistant that runs on the phone.

- **Linux without root.** Official Ubuntu 24.04 and Kali images run directly on the phone's CPU through proot.
- **Local assistant.** llama.cpp runs a GGUF model offline. It proposes commands; you approve them.
- **Coding agents.** One-tap setup for Claude Code and Antigravity CLI. Sign-in links open in the phone's browser.
- **Android access.** App-level by default, ADB-level through Shizuku, or root.
- **Appearance.** Bundled or imported fonts, seven themes, cursor shapes, extra keys.

## Build

    git clone --recurse-submodules <repo>
    export ANDROID_HOME=/path/to/sdk      # platform 37.0, NDK 29.0.14206865, CMake 3.31.6
    ./gradlew :app:assembleRelease

Set `COCONUT_KEYSTORE` and `COCONUT_KEYSTORE_PASSWORD` to sign with the release key. Without them the
build uses the debug key, and phones will refuse it as an update to a release-signed install.

`libproot.so` is built from pinned sources with `tools/build-proot.sh`.

## Test

    ./gradlew :core:test :app:testDebugUnitTest

Screens are rendered to `app/build/screens`. Set `FIXTURES` to a folder with `rootfs.tar.gz` to also unpack a real image.

## Limits

- `targetSdk` is 28, because newer targets may not execute downloaded programs. That rules out Google Play.
- proot is not real root: no raw sockets, monitor mode, kernel modules or Docker.
- The risk labels on commands add friction. They are not a sandbox.
- Uninstalling the app deletes everything inside Linux except files under `/sdcard`.

## Third-party code

| Part | Source | Licence |
| --- | --- | --- |
| `terminal-emulator`, `terminal-view` | termux/termux-app `e61a5be` | Apache 2.0 |
| `libproot.so` | termux/proot, with samba's talloc | GPL 2.0, LGPL 3.0 |
| `third_party/llama.cpp` | ggml-org/llama.cpp | MIT |
| Fonts | see `app/src/main/assets/fonts/OFL.txt` | SIL OFL 1.1 |
