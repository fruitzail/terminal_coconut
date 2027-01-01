package app.coconut.shell

/** One-tap setups. Each installs from the distribution itself and runs in a visible terminal. Sizes are what gets downloaded, measured in Kali. */
enum class Tool(val label: String, val detail: String, private val packages: String, private val then: String = "true", private val on: (Distro) -> Boolean = { true }) {
    NETWORK("Network tools", "ip, ping, dig, netcat, curl, traceroute and nmap", "nettools", "net"),
    TOP10("Kali's top 10", "nmap, Metasploit, Burp, sqlmap, Wireshark and more. About 1.1 GB", "kali-tools-top10", on = { it == Distro.KALI }),
    INFORMATION("Finding out", "Scanners and lookups. About 1.2 GB", "kali-tools-information-gathering", on = { it == Distro.KALI }),
    WEB("Websites", "Testing web apps. About 2.2 GB", "kali-tools-web", on = { it == Distro.KALI }),
    PASSWORDS("Passwords", "hashcat, John, Hydra and word lists. About 1.3 GB", "kali-tools-passwords", on = { it == Distro.KALI }),
    WIRELESS("Wireless", "Most of it needs real root and a Wi-Fi chip that allows it. About 440 MB", "kali-tools-wireless", on = { it == Distro.KALI }),
    FORENSICS("Forensics", "Reading disks, files and memory. About 950 MB", "kali-tools-forensics", on = { it == Distro.KALI }),
    REVERSING("Taking programs apart", "Ghidra, radare2 and more. About 1.3 GB", "kali-tools-reverse-engineering", on = { it == Distro.KALI }),
    SHOW("Show off", "System card, btop and cmatrix", "show", "{ fastfetch 2>/dev/null || neofetch; }; echo 'Also try: btop, cmatrix'"),
    BROWSER("Firefox", "For the desktop", "browser", on = { it != Distro.UBUNTU && it != Distro.UBUNTU26 }),
    NODE("Node.js and npm", "For JavaScript tools", "node", "node --version"),
    PYTHON("Python", "With pip and virtual environments", "python", "python3 --version"),
    BUILD("Git and build tools", "Git, compiler, make", "build", "git --version && cc --version"),
    ;

    val command: String get() = "${Linux.ADD} curl ca-certificates $packages && $then"

    companion object { fun of(d: Distro) = entries.filter { it.on(d) } }
}

/** Coding agents. Each is the publisher's own, and is installed the first time it is opened. */
enum class Coder(val label: String, val detail: String, val program: String, private val packages: String, private val install: String) {
    CLAUDE("Claude Code", "Anthropic. Approve from the notification, checkpoints before each message", "claude", "git ripgrep", "curl -fsSL https://claude.ai/install.sh | bash"),
    CODEX("Codex", "OpenAI", "codex", "git node", "npm install -g @openai/codex"),
    OPENCODE("OpenCode", "Open source, works with many makers", "opencode", "git node", "npm install -g opencode-ai"),
    ANTIGRAVITY("Antigravity CLI", "Google", "agy", "git", "curl -fsSL https://antigravity.google/cli/install.sh | bash"),
    ;

    val command: String get() = "export PATH=\"\$HOME/.local/bin:\$PATH\"; " +
        "command -v $program >/dev/null || { ${Linux.ADD} curl ca-certificates $packages && $install; }; hash -r; $program"
}

/** Desktops that work without systemd, which rules out GNOME. [program] tells whether it is there. */
enum class Desk(val id: String, val label: String, val detail: String, val program: String) {
    XFCE("xfce", "XFCE", "The full desktop. In Kali, with Kali's own look. About 210 MB", "startxfce4"),
    LXQT("lxqt", "LXQt", "Plain and quick to learn, with the taskbar at the bottom. About 270 MB", "startlxqt"),
    I3("i3", "i3", "Windows arrange themselves, moved with keys. The lightest. About 150 MB", "i3"),
    ;

    /** The word at the end tells the app to open it. */
    val command: String get() = "${Linux.ADD} screen $id && echo $id > /run/coconut/desktop"
    fun installed(l: Linux) = l.has(program) && l.has("Xvnc")
}
