package app.coconut.shell;

interface IPrivilegedShell {
    /** First line is the exit code, the rest is output. */
    String exec(String command, int timeoutSeconds) = 1;
    /** Transaction code reserved by Shizuku for shutdown. */
    void destroy() = 16777114;
}
