#!/bin/sh
# Starts a script of Buddy's for a hook: for_buddy.sh <script>, with the event on its input.
# Python needs its time to start, and most sessions aren't Buddy's. So a session steps aside here, but only one that is
# surely another: the event names it, it left no mark, and the word buddy stands nowhere. All else goes to the script,
# which decides.
event=$(cat)
case $event in
*[Bb][Uu][Dd][Dd][Yy]*) ;;
*"\"session_id\":\"$CLAUDE_CODE_SESSION_ID\""*)
    [ -z "$CLAUDE_PLUGIN_DATA" ] || [ -e "$CLAUDE_PLUGIN_DATA/sessions/$CLAUDE_CODE_SESSION_ID" ] || exit 0 ;;
esac
printf %s "$event" | /usr/bin/python3 -I "${0%/*}/$1" hook
