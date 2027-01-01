---
name: notes
description: "Shows and brings back older versions of the files Claude Code reads at a start: CLAUDE.md, memory notes, rules, skills, agents, commands. Use it when somebody says: put it back, bring back yesterday's version of my rules, what did my CLAUDE.md say last week, who deleted my note, are my notes being kept?"
allowed-tools: Bash("${CLAUDE_PLUGIN_ROOT}/bin/notes" status) Bash("${CLAUDE_PLUGIN_ROOT}/bin/notes" log *) Bash("${CLAUDE_PLUGIN_ROOT}/bin/notes" log)
---

The plugin notes-keeper keeps a history of these files. Use its command for it, with the full path as written here, because another program can have the name `notes` too:

```
"${CLAUDE_PLUGIN_ROOT}/bin/notes" status
"${CLAUDE_PLUGIN_ROOT}/bin/notes" log [file or folder]
"${CLAUDE_PLUGIN_ROOT}/bin/notes" show <file> [version]
"${CLAUDE_PLUGIN_ROOT}/bin/notes" restore <file or folder> [version]
"${CLAUDE_PLUGIN_ROOT}/bin/notes" undo <message>
```

If a message of notes-keeper told of the loss, run the `undo` command that stands in it, in the last one if there are several. Otherwise:

1. Find the version with `log`. A version is a number and has a date. `gone` means missing now, `was gone` that it came back later. "Yesterday's version" is the newest one in the list with a date of yesterday or earlier. If there is none, say so and name the oldest there is.
2. For a single file, look at the old text with `show`, so that you know it is the one the person means. If two versions fit, ask.
3. Put it back with `restore` and the full path. It keeps what is there now as a version of its own first, and it never deletes a note. Do not write the old text yourself: `restore` puts back every byte and the permissions.
4. Say in one sentence what is back, from when, and the number under which the text from before is kept.
