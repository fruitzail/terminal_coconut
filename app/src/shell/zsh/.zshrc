# Coconut's zsh. Replaced when the app is updated: put your own settings in ~/.zshrc, which is read last and wins.
[[ -o interactive ]] || return
emulate sh -c '. "${ZDOTDIR%/*}/profile.sh"'
export ZSH_CACHE=${XDG_CACHE_HOME:-$HOME/.cache}/zsh
[[ -d $ZSH_CACHE ]] || mkdir -p $ZSH_CACHE

HISTFILE=$HOME/.zsh_history HISTSIZE=50000 SAVEHIST=50000
setopt share_history hist_ignore_all_dups hist_ignore_space hist_reduce_blanks extended_history
setopt auto_cd auto_pushd pushd_ignore_dups pushd_silent interactive_comments extended_glob no_beep prompt_subst no_flow_control no_prompt_sp
zmodload zsh/datetime zsh/complist
autoload -Uz add-zsh-hook compinit up-line-or-beginning-search down-line-or-beginning-search

# Completion. Listing every file takes long under proot, so it never delays a prompt: the last list is used at once,
# and a new one is made in the background, the first time and then daily.
_coco_list() {
  exec {_list}< <(mkdir -p $ZSH_CACHE; command zsh -fc 'autoload -Uz compinit; compinit -u -d $1.$$ && mv -f $1.$$ $1' - $ZSH_CACHE/dump </dev/null >/dev/null 2>&1; echo) # The echo keeps this open until the list is made.
  zle -F $_list _coco_listed
}
_coco_listed() {
  zle -F $1; exec {1}<&-
  (( $+_comps )) || { [[ -r $ZSH_CACHE/dump ]] || return 0; compinit -C -d $ZSH_CACHE/dump; local d; for d in $_coco_defs; do eval "compdef $d"; done }
}
if [[ -r $ZSH_CACHE/dump ]]; then compinit -C -d $ZSH_CACHE/dump
else typeset -ga _coco_defs; compdef() { _coco_defs+=("${(j: :)${(@q)@}}") }; fi
zstyle ':completion:*' menu select
zstyle ':completion:*' matcher-list 'm:{a-zA-Z}={A-Za-z}' 'l:|=* r:|=*'
zstyle ':completion:*' use-cache on
zstyle ':completion:*' cache-path $ZSH_CACHE
zstyle ':completion:*:descriptions' format '%F{8}%d%f'
zstyle ':completion:*' group-name ''

# Keys. Up and Down search for what is already typed.
bindkey -e
zle -N up-line-or-beginning-search; zle -N down-line-or-beginning-search
for k in '^[[A' '^[OA'; do bindkey $k up-line-or-beginning-search; done
for k in '^[[B' '^[OB'; do bindkey $k down-line-or-beginning-search; done
bindkey '^[[H' beginning-of-line '^[OH' beginning-of-line '^[[F' end-of-line '^[OF' end-of-line '^[[3~' delete-char '^[[Z' reverse-menu-complete
bindkey '^[[1;5C' forward-word '^[[1;5D' backward-word '^[[1;3C' forward-word '^[[1;3D' backward-word
unset k

alias ls='ls --color=auto' ll='ls -lh' la='ls -lAh' grep='grep --color=auto' ..='cd ..' ...='cd ../..'
alias g=git gs='git status -sb' gd='git diff' gl='git log --oneline --graph -20'
mkcd() { mkdir -p -- "$1" && cd -- "$1" }

# The prompt. Everything in it is read by zsh itself, because starting a program is slow under proot.
_coco_git() {
  _branch=
  local d=$PWD head
  while [[ ! -e $d/.git ]]; do [[ $d == / || -z $d ]] && return; d=${d:h}; done
  if [[ -f $d/.git ]]; then head=${"$(<$d/.git)"#gitdir: }; [[ $head == /* ]] || head=$d/$head; else head=$d/.git; fi
  [[ -r $head/HEAD ]] || return
  head=$(<$head/HEAD)
  # A branch's name must not be read as prompt codes.
  [[ $head == ref:* ]] && head=${head#ref: refs/heads/} || head=${head[1,7]}
  _branch=" %F{6}${head//\%/%%}%f"
}
_coco_start() {
  _began=$EPOCHREALTIME
  # Newlines and semicolons would end the message early.
  local c=${1[1,1500]}
  c=${c//\\/\\\\}; c=${c//;/\\x3b}; c=${c//$'\n'/\\x0a}; c=${c//[[:cntrl:]]/ }
  print -rn -- $'\e]633;E;'$c$'\a\e]133;C\a'
}
_coco_prompt() {
  local s=$?
  print -n "\e]133;D;$s\a\e]7;file://$HOST$PWD\a"
  # An answer without a line end gets one. zsh would do this itself, but before the mark.
  print -nP -- "%F{8}↵%f${(l:COLUMNS-1:)}\r\e[K"
  _took=
  if [[ -n $_began ]]; then
    local -F t=$(( EPOCHREALTIME - _began )); _began=
    local -i n=t
    (( n >= 3600 )) && _took=" $(( n/3600 ))h$(( n/60%60 ))m" || { (( n >= 60 )) && _took=" $(( n/60 ))m$(( n%60 ))s" || { (( n >= 2 )) && printf -v _took ' %.1fs' $t } }
  fi
  _coco_git
}
add-zsh-hook preexec _coco_start
precmd_functions=(_coco_prompt $precmd_functions)
PROMPT=$'%{\e]133;A\a%}%B%F{3}%(5~|…/%3~|%~)%f%b${_branch}%(?..%F{1} %?%f)%F{8}${_took}%f\n%(!.%F{1}.%F{2})❯%f %{\e]133;B\a%}'
PROMPT2='%F{8}…%f '

# Suggestions and coloring are loaded after the first prompt is already on the screen.
ZSH_AUTOSUGGEST_MANUAL_REBIND=1 ZSH_AUTOSUGGEST_BUFFER_MAX_SIZE=80 ZSH_AUTOSUGGEST_STRATEGY=(history completion)
ZSH_AUTOSUGGEST_HIGHLIGHT_STYLE='fg=8'
_coco_late() {
  zle -F $1; exec {1}<&-
  eval "$(dircolors -b 2>/dev/null)"; zstyle ':completion:*' list-colors ${(s.:.)LS_COLORS}
  source $ZDOTDIR/zsh-autosuggestions.zsh; source ${ZDOTDIR:h}/fsh/fast-syntax-highlighting.plugin.zsh
  _zsh_autosuggest_start; zle && zle -R
  () { (( $# )) || _coco_list } $ZSH_CACHE/dump(#qNmh-24)
}
# Kali puts a file there itself. Until someone changes it, it is nobody's choice.
zmodload zsh/mapfile
[[ -r ~/.zshrc && $mapfile[$HOME/.zshrc] != "$mapfile[/etc/skel/.zshrc]" ]] && source ~/.zshrc
source ${ZDOTDIR:h}/welcome.sh
exec {_fd}< <(:); zle -F $_fd _coco_late
