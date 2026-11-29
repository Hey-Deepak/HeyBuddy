#!/bin/bash
# Hey Buddy: runs Claude Code inside tmux, so the Hey Buddy phone app can list and show this terminal.
# Installed by the Hey Buddy Mac app, which rewrites this file; edits here do not last.

default_claude=@CLAUDE_BIN@
claude_bin="${HEYBUDDY_CLAUDE_BIN:-$default_claude}"
[ -x "$claude_bin" ] || claude_bin=claude

# Print mode and subcommands draw no screen to show; inside tmux their output would vanish with the pane.
wants_screen=1
first_word=
for arg in "$@"; do
  case "$arg" in
    -p|--print|-v|--version|-h|--help) wants_screen= ;;
    -*) ;;
    *) [ -n "$first_word" ] || first_word="$arg" ;;
  esac
done
# Wrappers may put flags first, so the subcommand is the first plain word.
case "$first_word" in mcp|config|update|doctor|install|plugin|daemon|auth|setup-token|agents|migrate-installer) wants_screen= ;; esac

tmux_bin="$(command -v tmux 2>/dev/null)"
if [ -z "$tmux_bin" ]; then
  for candidate in /opt/homebrew/bin/tmux /usr/local/bin/tmux; do
    if [ -x "$candidate" ]; then tmux_bin="$candidate"; break; fi
  done
fi

if [ -n "$wants_screen" ] && [ -n "$tmux_bin" ] && [ -t 0 ] && [ -z "${TMUX:-}" ] && [ -z "${HEYBUDDY_NO_TMUX:-}" ] && [ -z "${HEYBUDDY_IN_TMUX:-}" ]; then
  # The pane starts with tmux's environment, not ours; hand ours over through a private file (values stay off argv).
  env_file="$(mktemp "${TMPDIR:-/tmp}/claude-heybuddy-env.XXXXXX" 2>/dev/null)" && chmod 600 "$env_file" && export -p > "$env_file" 2>/dev/null
  if [ -n "$env_file" ] && [ -s "$env_file" ]; then
    folder="$(basename "$PWD" | tr -c 'A-Za-z0-9_\n-' '-')"
    name="heybuddy-${folder}-$$"
    self="$(cd "$(dirname "$0")" && pwd)/$(basename "$0")"
    # The Mac tab owns the session: when this tab's tmux client goes (tab closed, detached), end it even if the
    # phone is still attached. bash runs the trap once the foreground tmux client has exited.
    trap '"$tmux_bin" kill-session -t "=$name" 2>/dev/null; exit 129' HUP TERM
    trap '"$tmux_bin" kill-session -t "=$name" 2>/dev/null' EXIT
    # Several argv words make tmux exec directly (no shell), so paths with spaces survive.
    # No exec: this shell must outlive tmux to delete the env file and fall back if the pane never started.
    # destroy-unattached: also ends a session nobody is attached to.
    "$tmux_bin" new-session -s "$name" -c "$PWD" -e HEYBUDDY_IN_TMUX=1 -e "HEYBUDDY_ENV_FILE=$env_file" /bin/bash "$self" "$@" \; set-option status off \; set-option mouse on \; set-option destroy-unattached on
    tmux_status=$?
    # The pane deletes the file before it starts Claude, so a missing file means Claude already ran there.
    [ -e "$env_file" ] || exit "$tmux_status"
    trap - HUP TERM EXIT
  fi
  [ -n "$env_file" ] && rm -f "$env_file"
fi

if [ -n "${HEYBUDDY_IN_TMUX:-}" ] && [ -n "${HEYBUDDY_ENV_FILE:-}" ]; then
  # The caller's terminal variables are stale here; keep the pane's own, and leave unset what the pane never had.
  pane_vars='TMUX|TMUX_PANE|TERM|TERM_PROGRAM|TERM_PROGRAM_VERSION'
  pane_env="$(export -p | grep -E "^declare -x ($pane_vars)=")"
  # shellcheck disable=SC1090
  . "$HEYBUDDY_ENV_FILE" 2>/dev/null
  rm -f "$HEYBUDDY_ENV_FILE"
  unset HEYBUDDY_ENV_FILE ${pane_vars//|/ }
  eval "$pane_env"
  export HEYBUDDY_IN_TMUX=1
fi

exec "$claude_bin" "$@"
