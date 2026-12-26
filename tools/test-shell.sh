#!/bin/bash
# Tests the scripts that run inside Linux. Needs git and base64; writes only to a temporary folder and /run/coconut.
set -euo pipefail
B=$(cd "$(dirname "$0")/../app/src/shell/bin" && pwd); W=$(mktemp -d); trap 'rm -rf "$W" /run/coconut' EXIT
is() { [ "$2" = "$3" ] || { echo "FAILED: $1: got '$2', wanted '$3'"; exit 1; }; echo "ok: $1"; }
cd "$W"; git init -q p; cd p; git config user.name t; git config user.email t@t
echo '*.log' > .gitignore; echo one > a; mkdir d; echo x > d/x; git add -A; git commit -qm first; echo staged > s; git add s
before=$(git status --porcelain)
"$B/checkpoint" save first >/dev/null; is 'status untouched' "$(git status --porcelain)" "$before"
echo two > a; rm -r d; echo new > 'b c'; mkdir e; echo y > e/y; echo keep > z.log
"$B/checkpoint" save second >/dev/null; "$B/checkpoint" save same >/dev/null
is 'unchanged files are kept once' "$("$B/checkpoint" list | wc -l)" 2
echo three > a; index=$(git ls-files -s | sha1sum)
(cd e; "$B/checkpoint" back 2 >/dev/null)
is 'a is back' "$(cat a)" one; is 'removed file is back' "$(cat d/x)" x; is 'later files are gone' "$(ls)" "$(printf 'a\nd\ns\nz.log')"
is 'index untouched' "$(git ls-files -s | sha1sum)" "$index"; is 'branch untouched' "$(git log --oneline | wc -l)" 1
"$B/checkpoint" back 1 >/dev/null; is 'what was there was kept' "$(cat a 'b c' e/y | tr '\n' ' ')" 'three new y '
mkdir -p "$W/none"; cd "$W/none"; is 'no project' "$("$B/checkpoint" save 2>&1 || true)" 'Checkpoints need a git project. Run git init here first.'
mkdir -p /run/coconut; : > /run/coconut/events; : > /run/coconut/answers
for a in allow deny pass; do
  (while ! grep -q permission /run/coconut/events; do sleep 0.05; done; echo "other allow" >> /run/coconut/answers; echo "$(cut -d' ' -f3 /run/coconut/events) $a" >> /run/coconut/answers) &
  out=$(echo '{"tool_name":"Bash","tool_input":{"command":"ls"}}' | COCONUT_TAB=7 "$B/coconut-hook" permission); wait
  is "answer $a" "$(grep -o '"behavior":"[a-z]*"' <<< "$out" || true)" "$([ $a = pass ] || echo "\"behavior\":\"$a\"")"
  is 'what the app reads' "$(cut -d' ' -f1,2 /run/coconut/events)" 'permission 7'
  : > /run/coconut/events; : > /run/coconut/answers
done
cd "$W/p"; echo four > a; echo '{"prompt":"fix the bug, please"}' | "$B/coconut-hook" prompt
is 'kept before a message' "$("$B/checkpoint" list | head -1 | cut -f3)" 'fix the bug, please'
is 'odd address refused' "$("$B/connect" '-oProxyCommand=id' 22 || true)" 'That is not an address.'

mkdir "$W/apt" "$W/pac" "$W/keys"; ln -s /usr/bin/true "$W/pac/pacman-key"
printf '#!/bin/sh\n[ "$1" = update ] || echo "$@"\n' > "$W/apt/apt-get"; printf '#!/bin/sh\n[ "$2" = there ] && echo "  Candidate: 1" || echo "  Candidate: (none)"\n' > "$W/apt/apt-cache"; printf '#!/bin/sh\necho "$@"\n' > "$W/pac/pacman"; chmod +x "$W"/apt/* "$W/pac/pacman"
is 'add with apt' "$(PATH="$W/apt:$PATH" "$B/add" build ssh '?there' '?missing' vim)" 'install -y --no-install-recommends git build-essential openssh-client there vim'
(PATH="$W/pac:$PATH"; export COCONUT_KEYS="$W/keys/k"; mkdir "$W/keys/k"; touch "$W/keys/k/coconut"
is 'add with pacman' "$("$B/add" node python build)" '-Syu --needed --noconfirm nodejs npm python python-pip git base-devel')
is 'odd desktop size refused' "$("$B/desktop" xfce '1x1;id' 96; echo $?)" 2
