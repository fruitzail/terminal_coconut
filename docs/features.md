# Features

Each row was written before the code. "Edge" is what must not go wrong.

| Feature | What it does | Edge |
| --- | --- | --- |
| Command blocks | Each command and its output is one item: copy it, put it back on the prompt, or ask the AI about it | Full-screen programs have no output to keep. Output is capped. A file shown with `cat` can fake a block, so "Use again" never presses Enter |
| Failed command | A bar appears after a failure: Ask why, Copy | Ctrl+C is not a failure |
| zsh | Suggestions, coloring, completion, shared history, a prompt that starts no programs | The user's own `~/.zshrc` loads last and wins, but Kali's unchanged default does not count as one. The list of completions is made in the background, never before a prompt. Falls back to bash if zsh can't be installed |
| `ask` | Puts a question in the AI's box from the prompt | It is never sent by itself: a program inside Linux must not be able to command the AI |
| Real root | On rooted phones Linux runs in a chroot with the kernel's real root | Mounts live in a private namespace, so removing Linux can never reach `/sdcard`. Removing refuses if a mount is found |
| Root shell | `su` in a tab | Shown only if `su` exists |
| AI on the phone | GGUF models, with a security model from Cisco's Foundation AI | Checked by SHA-256. Too large for the memory is said before downloading |
| Hugging Face search | Any GGUF model, with the version that fits the phone chosen first | Split files are left out: they need all parts |
| AI by key | Claude, OpenAI, Gemini, Groq, OpenRouter, Grok, DeepSeek, Mistral or your own server | Keys are locked by the phone's keystore and never sent unencrypted, except to the phone itself |
| How much the AI may do | Ask every time, run what only reads, or full access | Full access still stops before destructive commands unless that is switched off too |
| Agents | Claude Code, Codex, OpenCode and Antigravity, with their state on the tab | |
| Alerts | A notification when an agent needs you or finishes, or a long command ends | Only while the app is not on screen |
| Approve or deny | Buttons on the notification, for Claude Code | If the app is open, or nobody answers, Claude Code asks in the terminal as usual. Silence never approves |
| Checkpoints | The files of a git project are kept before each message to Claude Code, or with `checkpoint` | Never touches the branch, the index or ignored files. Going back first keeps what is there now |
| Servers | SSH, or mosh that survives changing networks; tmux on the other side keeps the session | An address can't smuggle in options |
| Tabs come back | After Android closes the app: each tab's text and folder | Programs that were running are gone, and it says so |
| More kinds of Linux | Kali, Arch, Ubuntu 26.04 and 24.04, Debian, Parrot, side by side | Images may have several layers, and a later one may take files away, but never outside its own folder. Installs from before keep their names. Arch's image holds a package key that anyone can download, so each phone makes its own first |
| Ready-made sets | Kali's tool collections, and Python, Node.js, a compiler, Firefox or something to show off | The size is said first. A set appears only where the distribution has it |
| Desktop | XFCE, LXQt or i3, full screen inside the app | No network port and no abstract socket, so no other app can see it. One at a time. It keeps running behind the terminal and ends when it is closed, when you log out, or with the app. A program inside can open the page only if you asked to install it, and can reach the clipboard only while you look |
| Desktop by touch | Tap, drag, hold for the right button, two fingers to scroll; or like a touchpad. Mouse, keyboard, any language | The second tap of a double tap lands on the same dot. The keyboard doesn't shrink the desktop, it moves it so the pointer stays in sight |
| Glass | The three looks and the colors of Pineapple | Gives up detail if the graphics chip is late |
| Speaking a command | The microphone on the bar and the "speak" key write what was said on the prompt | Enter is never pressed for the user. One line, no full stop, no capital a sentence would have. Symbols are often heard as words, so it is there to be checked |
| Speaking to the assistant | The words wait in the field | Ends when the speaker does, against the noise around. Heard by Mango on this phone if it has a voice, else by a provider that hears and whose key is kept (Groq, OpenAI, Mistral, Gemini), else by the phone's own recognizer. Recordings are never kept |
| One light | Pages are plain white or black. A glow stands at the foot of the page, behind the bar: palm green by day, deep green with fine dots by night. It rises once when the app opens, comes to the finger and goes home when it lifts. Every other color has the same in its own hue, the wallpaper's too | Touches are only watched, never taken. Nothing is drawn while it rests, or while a finger holds still. Still if animations or "Light where I touch" are off. Only in the app's own color |
| Touch leaves a light | A light in the fruit's color spreads from the finger and fades. Settings, Touch and voice, Light where I touch turns it off, and then it is the grey ripple | A quick tap is still seen |
| Font and icons | Inter comes with the app (257 KB), semi-bold for titles, icons are Lucide, one line of one width (`tools/glyphs.py`) | Scripts the font does not have, such as Hindi, are written in the phone's own |
| Looks for the voice | Dots, Wave, Bars or Glow, under Touch and voice | The choice is shown moving, with a voice that isn't there. Still if animations are off |

## How it was checked

Beyond the tests, version 0.3.0 was run on an Android 14 emulator (x86_64) with the real Kali image: installing, zsh with git, command blocks, a failure, tabs coming back, the assistant with a stand-in service including one approved command, a Claude Code question answered by the notification's button, and the root helper started as root.

For 0.4.0, on the same emulator: i3 inside the app, installed with `add`, with typing, the keys bar, all sizes, upright and sideways, leaving it running and closing it with nothing left behind. XFCE with Kali's look and Firefox, LXQt and i3 were also run in a Kali chroot and drawn by the app's own screen code. All six images were fetched from Docker Hub or Ubuntu and unpacked for arm64 (`LIVE=1 IMAGES=kali,arch,ubuntu26,debian,parrot` with `ImagesTest`).

For 0.4.1: the real arm64 image of Arch ran through QEMU, with packages from Arch Linux ARM's own server. `add` made the phone's own key and installed i3, XFCE and LXQt, and all three were started and drawn by the app's screen code. This found two mistakes in 0.4.0: a theme that Arch does not have, which stopped the whole XFCE install, and an i3 that opened empty where zsh was not installed. All package names were also compared with the arm64 lists of Arch, Kali and Ubuntu 24.04 and 26.04.

Not checked yet: installing packages in Debian and Parrot (their servers could not be reached from the build machine), Arch under proot, XFCE and LXQt under proot, how fast a desktop is on a phone, a desktop with real root, a rooted phone (`su` apps differ, and so do their SELinux rules), a live Claude Code session, SSH and mosh against a server, real AI services with a key, models running on a phone, and the frame rate of the glass look on a phone.
