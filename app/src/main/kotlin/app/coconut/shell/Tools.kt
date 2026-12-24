package app.coconut.shell

/** One-tap setups. Each uses the publisher's own installer and runs in a visible terminal. */
enum class Tool(val label: String, val detail: String, private val steps: String, private val packages: String = "") {
    CLAUDE("Claude Code", "Anthropic's coding agent. Needs a paid plan or API key", "curl -fsSL https://claude.ai/install.sh | bash && . /etc/profile && claude", "git ripgrep"),
    ANTIGRAVITY("Antigravity CLI", "Google's coding agent. Needs a Google account", "curl -fsSL https://antigravity.google/cli/install.sh | bash && . /etc/profile && agy", "git"),
    NODE("Node.js and npm", "For JavaScript tools", "node --version", "nodejs npm"),
    PYTHON("Python", "With pip and virtual environments", "python3 --version", "python3-pip python3-venv"),
    BUILD("Git and build tools", "Git, compiler, make", "git --version && cc --version", "git build-essential"),
    ;

    val command: String get() = "apt-get update && apt-get install -y --no-install-recommends curl ca-certificates $packages && $steps"
}
