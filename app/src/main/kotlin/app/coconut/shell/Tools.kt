package app.coconut.shell

/** One-tap setups. Each uses the publisher's own installer and runs in a visible terminal. */
enum class Tool(val label: String, val detail: String, private val steps: String, private val packages: String = "") {
    NODE("Node.js and npm", "For JavaScript tools", "node --version", "nodejs npm"),
    PYTHON("Python", "With pip and virtual environments", "python3 --version", "python3-pip python3-venv"),
    BUILD("Git and build tools", "Git, compiler, make", "git --version && cc --version", "git build-essential"),
    ;

    val command: String get() = "export DEBIAN_FRONTEND=noninteractive; apt-get update && apt-get install -y --no-install-recommends curl ca-certificates $packages && $steps"
}

/** Coding agents. Each is the publisher's own, and is installed the first time it is opened. */
enum class Coder(val label: String, val detail: String, val program: String, private val packages: String, private val install: String) {
    CLAUDE("Claude Code", "Anthropic. Approve from the notification, checkpoints before each message", "claude", "git ripgrep", "curl -fsSL https://claude.ai/install.sh | bash"),
    CODEX("Codex", "OpenAI", "codex", "git nodejs npm", "npm install -g @openai/codex"),
    OPENCODE("OpenCode", "Open source, works with many makers", "opencode", "git nodejs npm", "npm install -g opencode-ai"),
    ANTIGRAVITY("Antigravity CLI", "Google", "agy", "git", "curl -fsSL https://antigravity.google/cli/install.sh | bash"),
    ;

    val command: String get() = "export PATH=\"\$HOME/.local/bin:\$PATH\" DEBIAN_FRONTEND=noninteractive; " +
        "command -v $program >/dev/null || { apt-get update && apt-get install -y --no-install-recommends curl ca-certificates $packages && $install; }; hash -r; $program"
}
