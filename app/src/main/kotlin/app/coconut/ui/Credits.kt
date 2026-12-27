package app.coconut.ui

import androidx.compose.runtime.Composable

/** Whose work is in here. The full list, with what was taken, is CREDITS.md; the licence texts are in assets/licenses. */
private val CREDITS = listOf(
    Triple("Termux", "The terminal itself. Apache 2.0", "https://github.com/termux/termux-app"),
    Triple("PRoot", "STMicroelectronics, Cédric Vincent and Termux. GPL 2.0", "https://github.com/termux/proot"),
    Triple("talloc", "The Samba Team. LGPL 3.0", "https://talloc.samba.org"),
    Triple("llama.cpp", "Georgi Gerganov and contributors. MIT", "https://github.com/ggml-org/llama.cpp"),
    Triple("zsh-autosuggestions", "Thiago de Arruda, Eric Freese and contributors. MIT", "https://github.com/zsh-users/zsh-autosuggestions"),
    Triple("fast-syntax-highlighting", "zsh-syntax-highlighting contributors and zdharma. BSD", "https://github.com/zdharma-continuum/fast-syntax-highlighting"),
    Triple("Shizuku", "RikkaApps. Apache 2.0", "https://github.com/RikkaApps/Shizuku-API"),
    Triple("Compose and Material", "Android Open Source Project. Apache 2.0", "https://github.com/androidx/androidx"),
    Triple("Kali Linux", "OffSec. Downloaded when you ask", "https://www.kali.org"),
    Triple("Ubuntu", "Canonical. Downloaded when you ask", "https://ubuntu.com"),
    Triple("Debian", "The Debian Project. Downloaded when you ask", "https://www.debian.org"),
    Triple("Parrot Security", "Downloaded when you ask", "https://parrotsec.org"),
    Triple("Arch Linux ARM", "Packed by Menci. Downloaded when you ask", "https://github.com/Menci/docker-archlinuxarm"),
    Triple("TigerVNC", "Draws the desktops. GPL 2.0. Downloaded when you ask", "https://tigervnc.org"),
    Triple("XFCE, LXQt and i3", "Their own teams. Downloaded when you ask", "https://www.xfce.org"),
    Triple("Foundation-Sec", "Cisco Foundation AI. Downloaded when you ask", "https://huggingface.co/fdtn-ai"),
    Triple("Hex", "The listening strip and the rules that tidy speech. Christopher Langton. MIT", "https://github.com/anomalyco/hex"),
    Triple("Google Sans Flex", "Google. SIL Open Font License 1.1. The font", "https://github.com/googlefonts/googlesans-flex"),
    Triple("Material Symbols", "Google. Apache 2.0. The icons", "https://fonts.google.com/icons"),
    Triple("Gemini", "Google. The look follows its Android app, in our own drawing", "https://gemini.google.com"),
    Triple("Moshi", "Gave the idea of approving an agent from a notification", "https://apps.apple.com/app/id6757859949"),
    Triple("T3 Code", "Gave the idea of one place for agents, with checkpoints", "https://github.com/pingdotgg/t3code"),
)

@Composable
fun Credits(open: (String) -> Unit) = Group("Made with the work of") { CREDITS.forEach { (name, by, link) -> Line(name, by, { open(link) }) } }
