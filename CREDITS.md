# Credits

What is in Coconut that others made. The app shows this list in Settings, and the licence texts are in `app/src/main/assets/licenses`.

| Work | By | Licence | What was taken |
| --- | --- | --- | --- |
| [Termux](https://github.com/termux/termux-app) | Termux developers | Apache 2.0 | `terminal-emulator` and `terminal-view` at `e61a5be`. Changed: marks and capture for command blocks (`onMark`, `startCapture`) |
| [PRoot](https://github.com/termux/proot) | STMicroelectronics, Cédric Vincent, Termux | GPL 2.0 | `libproot.so`, a separate program, built by `tools/build-proot.sh` |
| [talloc](https://talloc.samba.org) | The Samba Team | LGPL 3.0 | Part of `libproot.so` |
| [llama.cpp](https://github.com/ggml-org/llama.cpp) | Georgi Gerganov and contributors | MIT | Runs the models |
| [zsh-autosuggestions](https://github.com/zsh-users/zsh-autosuggestions) | Thiago de Arruda, Eric Freese and contributors | MIT | `app/src/shell/zsh`, at `85919cd` |
| [fast-syntax-highlighting](https://github.com/zdharma-continuum/fast-syntax-highlighting) | zsh-syntax-highlighting contributors, zdharma | BSD 3-Clause | `app/src/shell/fsh`, at `4672ad5`. The folder `→chroma` is stored as `chroma` |
| [Shizuku API](https://github.com/RikkaApps/Shizuku-API) | RikkaApps | Apache 2.0 | ADB-level access |
| [Hex](https://github.com/anomalyco/hex), at `0e62371` | Christopher Langton and contributors | MIT | The strip and dot wave shown while listening (`ui/Voice.kt`) and the rules that tidy speech (`core/.../ly/anoma/hex`) |
| Jetpack Compose, Material 3 | Android Open Source Project | Apache 2.0 | The interface |
| Fonts | See `app/src/main/assets/fonts/OFL.txt` | OFL 1.1 | JetBrains Mono, Fira Code, IBM Plex Mono, Space Mono, VT323 |

[Inter](https://github.com/rsms/inter) by Rasmus Andersson (SIL Open Font License 1.1, cut down to Latin, Greek and Cyrillic letters) and [Lucide](https://lucide.dev) (ISC License, partly from Feather by Cole Bemis, MIT License) are the font and the icons.

Learned from, with no code taken: the Gemini app for Android by Google (a plain page with one glow at its foot; the drawing and the colors are our own), [Moshi](https://apps.apple.com/app/id6757859949) (approving an agent from a notification), [T3 Code](https://github.com/pingdotgg/t3code) (one place for agents, checkpoints), [Warp](https://www.warp.dev) (commands as blocks).
The marks are the ones FinalTerm began and iTerm2 and VS Code extended (OSC 133 and 633).

Downloaded only when you ask: Kali Linux (OffSec), Ubuntu (Canonical), Debian, Parrot Security, Arch Linux ARM as packed by [Menci](https://github.com/Menci/docker-archlinuxarm), TigerVNC, XFCE, LXQt and i3 from those distributions, models from Hugging Face under their own licences, and the coding agents from their makers.
