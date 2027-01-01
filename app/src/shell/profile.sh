# Read by every login shell inside Linux. Replaced when Coconut is updated.
# Last, so that whatever is installed wins over the stand-ins.
export PATH="$HOME/.local/bin:$PATH:/usr/local/share/coconut/bin:/usr/local/share/coconut/standin"
export BROWSER=xdg-open
# Without real root, nmap must use ordinary connections.
[ -n "$COCONUT_ROOT" ] || export NMAP_UNPRIVILEGED=1
# Android starts apps with a stricter one, which would leave programs other users cannot run.
umask 022
