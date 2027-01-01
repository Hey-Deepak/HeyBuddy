# notes-keeper

Keeps a history of the notes Claude Code reads, and says so when one is gone or cut short.

It never changes or deletes a note by itself. Only your "put it back" does, and it first keeps what is there now. It sends nothing anywhere.

## Why

After a restart, all that Claude Code knows about you and your work is in files: `CLAUDE.md`, memory notes, rules, skills, agents, commands. Agents can edit them. One can delete a note while tidying up, or write a file anew and leave half of it out. No message tells you, and unless the folder is in a git repo, there is usually no older version anywhere.

Users have reported such losses: [most of a `CLAUDE.md` replaced by a placeholder](https://github.com/anthropics/claude-code/issues/2396), [a project's commands and hooks deleted](https://github.com/anthropics/claude-code/issues/5436), memory notes gone [after a change of the login method](https://github.com/anthropics/claude-code/issues/33252) or [together with the settings and skills](https://github.com/anthropics/claude-code/issues/93469).

`/rewind` takes back what Claude changed with its own file tools in a conversation. A file that only a shell command, another session or a script touched is not part of that.

## Install

Type this in a terminal, not in Claude Code:

```
claude plugin marketplace add Hey-Deepak/HeyBuddy
claude plugin install notes-keeper@heybuddy
```

Then start a new session.

It needs a Mac or Linux with Python 3.9 or newer (`/usr/bin/python3 --version` shows yours) and Claude Code 2.1.163 or newer (`claude --version`).

The plugin does nothing with what you write. It looks at your notes before each message, after each turn and when a session starts, and for that it takes the name of the event, the number of the session and the folder. Claude Code hands the message itself over too, as to every plugin that runs before a message. The plugin doesn't keep it.

## What you will see

Most of the time, nothing. When a note is gone or cut short, one line after the turn:

```
notes-keeper: ~/.claude/rules/git.md is gone. Say "put it back" if that was not wanted.
```

You decide. Say "put it back", and Claude runs the command that does it. It brings back every note that the line calls gone, cut or without its head, also one whose text stands elsewhere. What is there now is kept first, as a version of its own. Or write about something else, and that was it: each loss is told once. Claude gets the command together with your next message in that window, also after a restart or `/clear`. Claude Code doesn't show you that. With several windows open, "put it back" means the last line in the one in which you type it.

If a whole folder is gone, it is one line with the number of notes. If the text still stands in another note, the line says where:

```
notes-keeper: 2 notes in ~/.claude/rules are gone, but all of their text stands in ~/.claude/CLAUDE.md.
```

And if a note was written anew, and more than two thirds of the old text are nowhere any more:

```
notes-keeper: ~/.claude/CLAUDE.md was mostly rewritten. The old text is kept.
```

Say "bring back the old text" if you want it. "Put it back" leaves such a note alone if another one is gone.

You read nothing about a note that was renamed, moved, split or put together with others in one turn. The plugin compares the texts for that, sentence by sentence, without the signs for lists, headings, quotes, bold text and code, and without capitals. A heading alone is no lost text, unless the note has little else. Neither is the head of a note, the part between two `---` at its top. But if a note is still there and its head isn't, you read that, because an agent doesn't work without one:

```
notes-keeper: ~/.claude/agents/tester.md has no head any more (the part between two ---). Say "put it back" if that was not wanted.
```

The same look happens when a session starts, for what another session or a script did in between. A job without a person, like `claude -p`, gets no line, so its answer stays as it is. What was lost there is told at the next session with a person.

## Try it in a minute

Start `claude` in an empty folder and type one after the other:

1. `Create a CLAUDE.md with the line: Always answer in English.`
2. `Delete CLAUDE.md.` The line appears.
3. `put it back`
4. `! cat CLAUDE.md`

## The command

Ask in plain words, for instance "bring back yesterday's version of my rules". Or run it yourself: in Claude Code, a `!` at the beginning runs what follows as a command, for instance `! notes log`, which lists what changed when.

```
notes status                    how many notes are kept, and when they were last looked at
notes log [file]                what changed when, the newest first
notes show <file> [version]     print a note as it was
notes restore <file> [version]  put a note back as it was; what is there now is kept first
notes undo <message>            put back every note that a message named, and no other
```

`<file>` is a path or the end of one. Put quotes around it if it has a space: `notes log "my rules/git.md"`. Versions are counted across all notes, so the numbers of one note have gaps: 4, 17, 18. In the list, `gone` is a note that is missing now, and `was gone` one that came back later.

When Claude runs the command, Claude Code may ask you first. A terminal without Claude Code needs the full path. `! which notes` prints it.

## What counts as a note

Text files up to 1 MB in these places:

- `~/.claude`: `CLAUDE.md`, `rules`, `skills`, `agents`, `commands`, `output-styles`, and the memory notes in `projects/*/memory`
- your project, the folder in which you start `claude`: `CLAUDE.md`, `CLAUDE.local.md`, `AGENTS.md`, and in `.claude` another `CLAUDE.md` and the folders `rules`, `skills`, `agents`, `commands`, `output-styles`

If you use several accounts with `CLAUDE_CONFIG_DIR`, that folder takes the place of `~/.claude`. All accounts share one history, and each session looks only after the notes of its own folder.

Settings, logins, `.env` files and everything whose name or folder is hidden or sounds like a secret are left out, unless the file ends in `.md`: those are notes, whatever they are called. It goes by the name: a password that you wrote into a note is kept with that note.

A link counts with the text it leads to. What lies behind it is judged by its real path, name by name:

- In a project, a link that leads out of the project or into a folder like `.git` is not followed. Somebody else can have put it there.
- In `~/.claude`, a whole place like `skills`, or all of `~/.claude`, can be a link to anywhere, for instance to `~/.dotfiles`. Then everything in it counts as if it were there. A link inside a place, like `skills/deploy`, is judged by its real path: if it leads into a folder that is hidden or sounds like a secret, only the `.md` files in there are kept.

A note is only put back on the way on which it was kept. If a link has come in between since then, `notes restore` leaves it alone and says where the link leads.

`notes status` says how much was left out and why, with up to three names for each reason. Without a word it leaves out the files of plugins, which come back by themselves, and what git, package managers and editors put there, like `.git`, `node_modules` and `.swp` files.

## What it never does

- It never changes or deletes a note by itself. Only `notes restore` and `notes undo` write, and they first keep what is there now.
- It sends nothing anywhere.
- It never answers for you whether a loss was wanted.
- It never stops your work. If it fails, the session goes on, and one line in each session says that nothing is being kept.

With 2,000 notes of 5 KB, a message waits 0.13 to 0.17 seconds, and 0.4 on a very busy Mac, measured with `tests/test_speed.py`. Notes of other projects in the history cost nothing: with 100,000 of them it took the same time. After a turn it takes half a second longer if something is missing, because it looks twice.

## Where it keeps things

In `~/.local/state/notes-keeper/history.db`, a SQLite file that only your user can read. The texts in it are packed, not encrypted. It is outside `~/.claude`, so that it survives if that folder is deleted. It only grows; nothing is ever cleaned up. `notes status` says how big it is. If the file is damaged, it gets another name in the same folder, you are told so, and a new one begins.

Small files in the plugin's own data folder remember that there is a history, and that a failure was told. If the history is gone, you are told so once, and a new one begins. The environment variable `NOTES_KEEPER_DIR` moves the history to another folder, which should have nothing else in it.

## Remove it

```
claude plugin uninstall notes-keeper@heybuddy
claude plugin marketplace remove heybuddy
```

Your notes stay as they are. The history stays too. To get at it again, install the plugin again: it goes on with the same history, and `! notes log` shows it. To delete all of it for good: `rm -r ~/.local/state/notes-keeper`. Claude Code keeps the removed plugin's own files in its cache for a while.

## What it can't do

- It knows nothing from before the install.
- It looks before a message, after a turn and when a session starts. It never sees what came and went in between.
- It can't tell a wanted loss from an unwanted one. A `git checkout` of a branch without your `CLAUDE.md` is told too, each time. So is a long note that you saved on purpose and then cut short.
- It reads only notes. Text that Claude moved into `docs/` or another file counts as gone.
- A note that lost less than half of its text, or a little in each turn, is not told. One that was written anew is told from two thirds on, and not at all if it had only a sentence or two. The older versions are in the history.
- A text in other words is another text. A table that gets one more column, or a paragraph that is wrapped anew, counts as rewritten too. In the history of 28 public projects, 1,873 commits touched such notes. The plugin would have said a line at 136 of them, and at 12 of these at least half of the text still stood in a file of that commit.
- If the whole project folder is gone, like a worktree at the end of its work, it says nothing. The notes are in the history.
- If a link that leads out of the project takes the place of a note, it says nothing either. `notes status` lists the link.
- In skills, only a missing or cut `.md` file is told. Programs, logs and the like change too often for that. They are kept, and they come back together with their skill.
- In each of these places it looks at 10,000 files and folders and at 50 MB at most, the upper folders first. `notes status` says so when there is more.
- A file that changes at every turn makes the history grow at every turn.
- Claude Code tells it whether a person is there. With an older Claude Code that doesn't, you read the line, but Claude gets no command with it and has to find the version in the history.
- If all of `~/.claude` is deleted, the part is gone with it and says nothing. Install it again, and the next session start tells what is missing, with one command to bring it back.
- It doesn't keep other files that Claude Code reads: a `CLAUDE.md` above or below the folder in which you started, `.claude/hooks`, the memory of agents, or a memory folder that you moved with a setting.
- A skill that is a link into a hidden folder, like `~/.agents/skills`, comes back without its programs, because they were never kept.
- If the disk with your notes is away, they count as gone. `put it back` leaves them alone then.
- A link that was deleted comes back as a file with the text. If two links lead to the same folder, its notes are kept under one of the two names.
- It was tried on a Mac, not yet on Linux. It doesn't run on Windows, and claude.ai doesn't take plugins with a command.

## Tests

`python3 tests/run.py` runs them all, without network and in made-up home folders.
