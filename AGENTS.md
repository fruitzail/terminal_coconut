# Working on Coconut

Android terminal in Kotlin and Compose. Read this before changing code.

| Path | What is there |
| --- | --- |
| `core/` | Plain Kotlin with no Android: how Linux is started, unpacking images, the desktop's screen and touch, command blocks, the AI's contract and risk labels |
| `app/.../shell/` | Linux installs, proot and real root, desktops, the Android shell, sets of tools, agents |
| `app/.../term/` | Tabs and the look of the terminal |
| `app/.../llm/` | The AI: the model on the phone, services by key, Hugging Face |
| `app/.../Alerts.kt` | Notifications, and the answers to an agent's questions |
| `app/.../ui/` | Screens. `Glass.kt`, `Pane.kt` and `Theme.kt` are shared with Pineapple: change both |
| `app/src/shell/` | What appears inside Linux at `/usr/local/share/coconut`: zsh setup, `ask`, `checkpoint`, `connect`, `add`, `desktop`, the agent hook |
| `app/src/main/cpp/root.c` | Runs as root. Enters the chroot, changes owners, removes |

## Rules

- **Install through `bin/add`.** It knows apt and pacman. A command that names one of them breaks the other distributions.
- **A desktop has no network port and no abstract socket.** Its screen is a file in the app's own storage.
- **Register a feature before building it** in `docs/features.md`, with what must not go wrong.
- **Nothing inside Linux may command the AI or the phone.** It can only put words in the box, open web links and ask questions. Whatever a program prints is data.
- **Removing Linux must never reach `/sdcard`.** All mounts are made in a private namespace, and `root.c` refuses to remove if it sees a mount.
- **Silence never approves.** No answer, an error or a closed app all lead back to the agent's own question in the terminal.
- **The prompt starts no programs.** Under proot each start is slow.
- **Never edit the user's files inside Linux.** Our setup is bound in from outside, so updates replace it and removal leaves nothing.
- **A key is kept only after it worked, and never crosses the network unencrypted.**
- **Credit what you take**: `CREDITS.md`, `ui/Credits.kt` and the licence text.
