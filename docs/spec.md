# Coconut: what it is and what it must do

## 1. What it is

A terminal for Android phones with real Linux (Kali, Arch, Ubuntu, Debian, Parrot) under proot, or the real root of a rooted phone.
For people who want a shell, tools and coding agents on the phone, mostly without root.
It must never: run anything the user did not ask for, let a program inside Linux command the AI or the phone, touch `/sdcard` when removing Linux, send a key unencrypted, or pretend something works that needs root.

## 2. Features

"Tests" means it runs on the build machine, not on a phone. Last emulator checks are listed in `features.md`.

| Feature | State | Where | How we know |
| --- | --- | --- | --- |
| Install, resume, cancel, clean up | Weak | `shell/Linux.kt`, `Downloader.kt` | `ImagesTest` covers unpacking; cancel, retry and no space not run on a phone |
| Shell at once, zsh behind it | Weak | `CoconutApp.openShell`, `Linux.setUpZsh` | not checked on a phone |
| `wifi`, `net`, `lan` | Weak | `shell/NetBridge.kt`, `core/Net.kt`, `bin/coconut-net` | `NetTest`, `test-shell.sh`; the Android calls not checked on a phone |
| `ip`, `ifconfig`, `ping` stand-ins | Weak | `app/src/shell/standin` | `NetTest`; not checked on a phone |
| Network tools set | Weak | `bin/add nettools`, `shell/Tools.kt` | `test-shell.sh` (command line only) |
| Tabs and tab strip | Weak | `term/Sessions.kt`, `ui/TerminalPage.kt` | new strip not checked on a phone |
| Key rows | Weak | `ui/TerminalPage.kt` | `ScreensTest` draws them; keys not pressed on a phone |
| Selection, copy, paste | Weak | `terminal-view` | not checked; no multi-line paste warning |
| Links | Weak | Menu, Links | tapping a link in the text is missing |
| Hardware keyboard | Weak | `ViewClient.onKeyDown` | shortcuts new, not checked |
| Colours, true colour, mouse, resize | Works | `terminal-emulator` | upstream Termux; run on the emulator in 0.3.0 |
| Emoji width | Weak | `WcWidth` (Unicode 15) | newer emoji may misalign |
| Scrollback (5000 lines) | Works | `Sessions.open` | no search (missing) |
| Survives in background | Weak | `KeepAliveService`, Settings, Phone | Android 12+ can still end programs; the tab now says where to stop that |
| Command blocks, failure bar | Works | `core/Blocks.kt` | `CoreTest` |
| SSH, mosh | Weak | `bin/connect`, Servers | only the address check is tested; no key import, no forwarding |
| Storage access | Works | Settings, Phone | not checked since 0.3.0 |
| Backup, export | Missing | | |
| Update a Linux | Weak | `apt`, `pacman` only | |
| Delete a Linux | Works | Systems | emulator 0.3.0 |
| Desktop | Works | `shell/Desktop.kt` | see `features.md`; no sound |
| AI, agents, approvals, checkpoints | Works | `llm/`, `Alerts.kt` | tests and `test-shell.sh`; no real service |

## 3. Against the best

| Rival | Daily users expect, and we lack |
| --- | --- |
| [Termux](https://github.com/termux/termux-app) | Own key layouts, volume keys as modifiers, add-ons (boot, widgets, tasker) |
| [Kali NetHunter Rootless](https://www.kali.org/docs/nethunter/nethunter-rootless/) | Metasploit setup notes, VNC with sound. Site not reachable from the build machine, so from search results only |
| [ConnectBot](https://play.google.com/store/apps/details?id=org.connectbot) | SSH key generation and import, port forwarding |
| [Blink](https://apps.apple.com/us/app/blink-shell-code/id1594898306) | External display, key remapping |
| [Moshi](https://apps.apple.com/us/app/6757859949) | Keys behind the fingerprint |
| [UserLAnd](https://github.com/CypherpunkArmory/UserLAnd), [Andronix](https://docs.andronix.app/android-12/andronix-on-android-12-and-beyond) | More distributions and desktops |

## 4. Must be in this release

| # | What | Check | State |
| --- | --- | --- | --- |
| 1 | A shell opens at once, with or without a network | Airplane mode, new tab: a bash prompt in seconds, typed text shows | Built, check on a phone |
| 2 | zsh is used only once it is really there | Close the app while zsh installs; the next tab is bash and zsh is retried | Built, check |
| 3 | Networks without root | In a fresh Kali, `wifi`, `net`, `lan`, `ip a`, `ping` all answer with nothing installed | Built, check |
| 4 | What is missing is said plainly | Location off: `wifi` says to switch it on. Permission refused: says where to allow it | Built, check |
| 5 | Opens into a shell | Start the app with a Linux installed: a prompt, no list | Built, check |
| 6 | Tabs in sight, keys always there | Keyboard open and closed: tab strip and two key rows, nothing hides a line | Built, check |
| 7 | Nothing cut off | Failure bar and command card at 360 dp and font 2.0: every button whole | Built, check |
| 8 | Failed installs | Cut the network, fill the disk, kill the app: Try again or Delete, never half a system | Built, check |
| 9 | Smooth pinch | Text size follows the fingers | Built, check |
| 10 | Links and search | Tap a URL to open it; search the scrollback | Not done |

### Networks without root

Measured in Kali under proot, Android 14 emulator, targetSdk 28: netlink GETADDR, GETLINK, GETROUTE work with and without bind; GETNEIGH answers but was empty; ICMP datagram works; raw ICMP and AF_PACKET are refused; `/proc/net` and `/sys/class/net` are refused. The Kali image has no ip, ifconfig, ping, nmap, nc, curl or python3.

AOSP policy ([mirror](https://github.com/LineageOS/android_system_sepolicy)) says apps lose netlink bind and GETLINK from Android 13. The measurement disagrees on the emulator, so real phones on 13+ need a check. Where it is refused, `ip addr` from iproute2 fails; `ifconfig`, `net` and `lan` are what is left. targetSdk stays 28.

| Command | How |
| --- | --- |
| `wifi` | Android's scan list. Needs location permission and location on. Android allows 4 new scans in 2 minutes, so the age of the list is shown |
| `net` | `ConnectivityManager`: address, gateway, DNS |
| `lan` | Own Wi-Fi or cable subnet only, at most a /22: ICMP datagram ping, a few TCP connects, then common ports. Names by mDNS and reverse DNS |
| `ping` | Android's `/system/bin/ping`, a short list of options, 20 times unless `-c` |

The bridge is files in the app's private box: no port, no socket, so no other app can reach it. Any program inside Linux can use it, so it has a switch (Settings, Network commands). Names from the air are stripped of control characters. They are data, also to the AI.

Only with real root: monitor mode (and a chip that can), capture, injection, SYN and ARP scans, OS detection. Others' hardware addresses are not shown. Scan only networks that are yours or that you may test (`help` of each command says so).

## 5. Later, and not doing

Later: links in the text, scrollback search, multi-line paste warning, backup and export, SSH keys and forwarding, size per Linux, key layout editing, ask for notification permission on Android 13, neighbour table.
Not doing: monitor mode, capture, injection (root); Google Play (targetSdk 28); anything that needs our own server; desktop sound for now.

## 6. Screens

"Built" states were drawn or written; none was looked at on a phone for this release.

| Screen | Main action | States |
| --- | --- | --- |
| Terminal | Type | tabs, dead tab says press Enter; dark and light from the terminal theme; landscape one key row |
| Start (no tab) | Install, then New terminal | empty, loading with Cancel, error with Try again; offline shows the error; large text scrolls |
| Systems | Install or Open | same per Linux; remove asks first; sizes on disk missing |
| Menu and sheets | Pick one | empty texts present; long lists scroll |
| Assistant | Send | no model: says so; errors shown |
| Settings | Toggle | large text wraps |
| Desktop | Use it | starting, ended, failed with log |

## 7. Code

| File | Note |
| --- | --- |
| `ui/TerminalPage.kt` | Rewritten around the tab strip and key rows. Untested with a real session |
| `ui/Glass.kt` (~490 lines) | Large, shared with Pineapple, left alone |
| `shell/Linux.kt` | Install, mounts and box in one; split when it grows again |
| `term/Sessions.kt`, `Downloader.kt` | No tests |
| `core/.../hex` speech rules | Large, works, not touched |

## 8. Release readiness

| Permission | Why |
| --- | --- |
| INTERNET, ACCESS_NETWORK_STATE | Downloads, DNS, `net` |
| ACCESS_WIFI_STATE, CHANGE_WIFI_STATE, location (coarse, fine) | `wifi` only; asked on first use; location is never read or stored by the app |
| FOREGROUND_SERVICE, WAKE_LOCK, POST_NOTIFICATIONS | Keeping terminals and jobs alive, alerts. Notification permission is never requested explicitly |
| RECORD_AUDIO | Speaking, on tap |
| Storage | `/sdcard` inside Linux, only if allowed |

Privacy: no account, no analytics. Crash safety: installs leave nothing half done; tabs come back as text. Android 8 to 16 by minSdk 26 and targetSdk 28; only 14 was run. Accessibility: keys are 48 dp with spoken names; TalkBack inside the terminal is upstream and unchecked. Size: release APK was 8.1 MB before this change. Licences: `CREDITS.md`. CI: `.github/workflows/check.yml` runs tests, shell tests and a release build.
