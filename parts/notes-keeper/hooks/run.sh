#!/bin/sh
# Runs `notes hook`. When that fails, the person reads one line, once in a session, and the session goes on.

said="$CLAUDE_PLUGIN_DATA/said"

can_run() {
  # On a Mac without Apple's developer tools, python3 only opens a window that offers them. Not at every message.
  ! command -v xcode-select >/dev/null || xcode-select -p >/dev/null 2>&1
}

say() {
  [ "$CLAUDE_CODE_SESSION_ATTENDED" = 0 ] && return
  [ "$1" != SessionStart ] && [ -e "$said" ] && return
  { mkdir -p "${said%/*}" && : >"$said"; } 2>/dev/null
  printf '%s\n' "$2"
}

because() {
  printf '{"systemMessage": "notes-keeper: nothing is being kept, because %s."}' "$1"
}

if can_run; then
  answer=$("${0%/*}/../bin/notes" hook 2>/dev/null)
  code=$?
else
  code=127
fi

case $code in
  0)
    [ -e "$said" ] && rm -f "$said"
    [ -z "$answer" ] || printf '%s\n' "$answer"
    ;;
  1) say "$1" "$answer" ;;
  126 | 127) say "$1" "$(because "/usr/bin/python3 does not run here")" ;;
  *) say "$1" "$(because "the look at the notes was ended from outside, with code $code")" ;;
esac
exit 0
