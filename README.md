# Coconut

A terminal for Android with Linux inside, a desktop to go with it, an AI that can use them, and a good shell from the first prompt.

- **Six kinds of Linux.** Kali, Arch, Ubuntu 26.04 and 24.04, Debian and Parrot, side by side. They run directly on the phone's processor. Without root through proot; on a rooted phone, if you choose, in a chroot with the kernel's real root.
- **A real desktop.** XFCE with Kali's own look, LXQt or i3, shown inside the app. Touch works like a finger or like a touchpad, and a mouse and keyboard work too. Nothing else to install, and no port that other apps could reach.
- **Ready-made sets.** Kali's top 10, web, password, wireless and forensic tools, or Python, Node.js and a compiler, with one tap.
- **Commands are things.** Each command and its output is one item to copy, use again, or ask the AI about. After a failure, "Ask why" is one tap.
- **An AI for security work.** A model on the phone, one of thousands from Hugging Face, or your own key for Claude, OpenAI, Gemini, Groq and others. It asks before each command, runs only what reads, or has full access: you choose.
- **zsh that is ready.** Suggestions, coloring and completion, with a prompt that starts no programs. Your own `~/.zshrc` still wins.
- **Coding agents.** Claude Code, Codex, OpenCode and Antigravity. A notification when one needs you, Approve and Deny buttons for Claude Code, and checkpoints of your files before every message to it.
- **Servers.** SSH and mosh, with tmux on the other side so that a session outlives the connection.
- **Tabs that come back** with their text and folder after Android closes the app.

[All features and their limits](docs/features.md) · [Credits](CREDITS.md)

Only test systems that are yours or that you were asked to test.

## Build

    git clone --recurse-submodules https://github.com/fruitzail/terminal_coconut
    export ANDROID_HOME=/path/to/sdk      # platform 37.0, NDK 29.0.14206865, CMake 3.31.6
    ./gradlew :app:assembleRelease

Releases are made on GitHub: [Releasing](docs/releasing.md). By hand, set `COCONUT_KEYSTORE` and `COCONUT_KEYSTORE_PASSWORD` to sign with the release key. Without them the build uses the debug key, and phones will refuse it as an update to a release-signed install.

`libproot.so` is built from pinned sources with `tools/build-proot.sh`. For an emulator, build it with `ABI=x86_64`, then the app with `-Pabi=x86_64`.

## Test

    ./gradlew :core:test :app:testDebugUnitTest    # LIVE=1 also asks the real Hugging Face
    sudo tools/test-shell.sh                       # the scripts that run inside Linux

Screens are rendered to `app/build/screens`. Set `FIXTURES` to a folder with `rootfs.tar.gz` to also unpack a real image.

## Limits

- `targetSdk` is 28, because newer targets may not execute downloaded programs. That rules out Google Play.
- proot is not real root: no raw sockets, monitor mode, kernel modules or Docker. Real root adds raw sockets; monitor mode also needs a Wi-Fi chip and driver that allow it.
- The labels on the AI's commands add friction. They are not a sandbox, and full access means what it says.
- Command blocks work inside Linux. The Android and root shells and other computers don't send the marks.
- Desktops are drawn by the processor, without sound. GNOME needs systemd, which cannot run here, so it is not offered. Ubuntu offers Firefox only as a snap, which cannot run here either.
- There is no official Arch image for arm64. The one used is built by Menci from Arch Linux ARM's packages, and each phone makes its own package key.
- Uninstalling the app deletes everything inside Linux except files under `/sdcard`.

## Licence

GPL 3.0. Parts by others keep theirs: see [Credits](CREDITS.md).
