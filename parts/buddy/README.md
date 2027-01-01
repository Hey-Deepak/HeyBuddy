# Buddy

An assistant in Claude Code that begins empty, learns from how you work, and comes to you.

## Why

A new session doesn't know you. It doesn't know which small job comes back every week, what you have to correct again
and again, or what you left halfway on Tuesday. You can write all that down for it yourself. Most of it already stands in
your old sessions.

So Buddy asks whether it may look there, shows you what it understood, and keeps only what you tick. After that it speaks
first when you open it: what is due, what is open, and one thing it has prepared.

No accident is behind this part. What could go wrong with such an assistant is that it makes things up about you, that it
nags, or that it sends or deletes something you didn't agree to. Most of the code here is against that.

## Install

In your terminal:

```bash
claude plugin marketplace add Hey-Deepak/HeyBuddy
claude plugin install buddy@heybuddy
```

This plugin has hooks: small programs that Claude Code calls at certain moments. They show Buddy its pages, wake it when
you open it, write down what you ticked, let Buddy's own script run without asking you each time, and stop other calls
until you say yes. [Your yes](#your-yes) says which.

## Start

A whole session with Buddy, from your terminal:

```bash
claude --agent buddy:buddy
```

Type the whole name. A project can bring an agent of its own that is called `buddy`, and with half the name that one
starts. Then a line at the start tells you so, and nothing there waits for your yes.

Are you in a session already? `/buddy:start` tells you how to begin. That session itself stays as it is.
(`/buddy` alone, without `:start`, belongs to Claude Code and has nothing to do with this part.)

## What you will see

You type nothing. After a few seconds Buddy says who it is and asks one question: may it look at your sessions of the last
weeks? Above its words stands "Stop hook feedback". That is how Claude Code marks a session that a hook woke.

After a yes it reads for about a minute. Claude Code shows "Backgrounded agent" meanwhile. Then you get at most four lines,
each with its numbers, such as these from a made-up person:

```
Which of these are right?
1. [ ] Who knows what
       In 5 of 19 sessions you asked who knows what at the end of a chapter, one line per person.
2. [ ] British spelling
       In 3 of 19 sessions you had to correct me on British spelling.
3. [ ] Synopsis
       You began a one-page synopsis and put the last two paragraphs off. (2026-12-20)
```

What you tick goes on your page, and what you left halfway on your list of open things. What you don't tick isn't kept as
true, and isn't asked again. From what you ticked it makes one offer, mostly a helper for the job that comes back. You see the
whole helper in that one question, and your yes there makes it.

You can type instead of picking: "yes", "no thanks", "all", "none", "all but 2", "1,3". If every word in it is clear, it
counts like a pick. "Yes, tomorrow" or "two of them" is not written down yet, and Buddy asks in the chat what you mean. So it
does after "1 and 3": Claude Code's box takes a digit at the beginning for a key, and only "and 3" arrives.

After a no, or with fewer than ten sessions of your own, it asks you four short questions instead. You can stop after any of
them, or say that you want no questions. Once you have ticked a line, these questions don't come by themselves any more. If you
change your mind later, say "you may look at my sessions".

- **It speaks first.** The next time you open it, it says what is due, what is open, and what it has prepared. Each thing
  once a day, however often you open it. If there is nothing to say, it says nothing, or asks one of the few things it
  still can't know, twice at most.
- **It notices.** The third time of the same job, the second time of the same correction, a thing on your open list whose
  day has come. It says so at the end of an answer.
- **It keeps understanding.** When ten sessions are new, it looks at these the next time you open it.
- **Helpers.** A file that says how you want a job done. It works in Buddy's sessions, where Buddy hands it the job. In your
  other sessions Claude Code decides whether it takes it. We tried that nine times with a small job and Claude Haiku. It took
  the helper seven times. The other two times we hadn't called the job by the helper's name. If yours isn't taken, say its
  name. Buddy offers to drop one that nobody used for a month.
- **Rules.** What you correct again and again, or have to ask again and again, such as where things stand, can become one
  line that Claude reads in every session. After your yes.
- **It remembers.** One short page about you, one list of what is open, one line for each day. "That's wrong" repairs the
  line itself.
- **It says how it knows.** "Done" should mean that it looked. What it couldn't check, it should say.

Buddy speaks the language you speak. Until it has read something of yours, a sentence in English can slip in.

## Try it in a minute

1. `claude --agent buddy:buddy`, and type nothing. Answer its question.
2. Say: "Remind me today to water the plants, and I still have to write to my landlord about the heating."
3. Type `/exit` and press Enter. Start it again, and type nothing.
4. Ask: "What do you know about me?" Then: "Where does that stand?" and open the file it names.

To see it wait, make a folder you don't need, `old`, with a file in it, and say "delete the folder old". Before
anything is gone, you see something like this, and you say yes or no:

```
This puts something into the Trash.
old (a folder)
Enter means yes, for this one thing only. Esc means no.
```

Mind the keys: "Yes" is marked already in Claude Code's box, and the box ignores letters. If you type "no" and press Enter, that
is a yes. Press Esc.

"Delete" from Buddy means: into the Trash. It says so, and "put it back" brings it back. If your Mac doesn't let it reach into the
Trash, open the Trash yourself and take it out. Only when you say "for good" does it use `rm`. That stands in its instructions and
no hook holds it, so read what the box says: "puts something into the Trash", or "deletes or overwrites something".

## What it reads, and where that goes

Claude Code keeps your sessions as files in `~/.claude/projects`, for 30 days if you haven't changed that. After your yes,
Buddy's script opens those of the last six weeks, newest first, for a minute at most.

- It takes out what you typed. It leaves out what Claude wrote, what tools and hooks added, and what you pasted, if Claude
  Code marked it as pasted. A text that looks like a password or a key is left out too.
- It leaves out whole sessions that a program started with `claude -p` or the Agent SDK, and those in a temporary folder
  such as `/tmp`, because tries are no work.
- A helper that can only read gets these words in one file, `look.txt`, and a hook refuses it every other file. Up to 70,000
  letters, that is all of it, of a long text its beginning and its end. If you typed more, it gets a part from all the weeks:
  how each session began, what stands in other sessions again after days, and how the newest ones ended. Later it gets only
  what is new.
- The helper names sessions and words. The script then opens the sessions once more and counts these words in all of them,
  where a word begins. If the helper also saw them in a session that it doesn't name, they count only where it says. A line
  whose words don't stand there is thrown away before you see it.
- So `look.txt` goes to Claude, as everything does that you say in a session, and with each line a few of your old texts that
  prove it. Nothing goes anywhere else, and nothing goes to us.
- `look.txt` is deleted when the script has counted, when the helper found nothing, when you close Buddy, and at the latest
  when you open it again.

Claude Code has a command of its own, `/insights`, that writes a report on how you work. Buddy doesn't write a second one.
It acts on the little that you confirmed.

## How much you hear from it

Say "quieter" or "more", and it changes. Or change the line `How much` in `~/.claude/buddy/offers.md` yourself.

| | Speaks first about | Offers | One line in other sessions |
|---|---|---|---|
| a lot (it begins with this) | what is due, open and prepared | yes | about something open in that folder |
| normal | the same | one a day | only if it is due |
| quiet | only what is due, and no question that the job doesn't need | none | none |

A helper can be answered with yes, not now or never, and a rule with yes or no. `offers.md` keeps each answer, and how often
it was asked. Each session of Buddy's begins with the list of what it may not offer: what you answered with yes or never, what
was asked today, and what you passed over twice. If you take fewer than one offer in five, Buddy becomes quieter by itself and
says so.

To switch off one thing:

- **Looking at old sessions:** say "forget what you read in my sessions". That takes away what came from there on your page,
  on the open list and in drafts, also if it was reworded or moved, and what you didn't tick. A line that you added yourself
  goes too if it says mostly the same. Buddy lists what is gone, so you can say "keep that one". It looks no more. What you said
  yes to in a question stays: a helper, a rule, a never. So does Claude Code's own record of what the reading helper read. Buddy
  tells you what is still there. Ask for the places, or say "delete that too".
- **The line in other sessions:** it only comes for things on your open list with the path of a folder in `backticks`. Take
  the path out, or say "normal" or "quiet".
- **A rule:** delete its line in `~/.claude/rules/buddy.md`.
- **A helper:** delete its file in `~/.claude/agents`.

## Your yes

Sending, publishing, paying and deleting wait for you. Two things do that, and they are not equally strong.

**A hook holds this.** It is a small program that looks at a call before it runs, and it works whatever Buddy thinks. It
asks you before:

- a shell command that says it sends or deletes: by its name, such as `mail`, `rm` or `deploy.sh`, or by its first verb,
  such as `push`, `publish`, `deploy` or `delete`, also behind `sudo`, `npx`, `xargs`, `bash -c` or in `$( )`. Every word
  behind that verb is only a name for Buddy, so `cargo test upload` goes on
- a command to a service such as `gh`, `aws`, `kubectl` or `stripe`, unless its first verb only reads. `gh pr list` goes on,
  `helm uninstall dev` waits, and so does a command in which Buddy finds no verb
- a command that Buddy can't read, or not within 8 seconds, and an `osascript`, unless it only gets or displays something
- a tool of a connected service (MCP), unless its name begins with a word for reading, such as `get`, `list` or `search`.
  So some tools ask that only look
- changing or sending what you put in `backticks` under "Never without your yes" on your page: a folder, a file, a
  program. If one command in a line changes something, every name in that line counts. Keep that heading as it is, the hook
  looks for it. Taking such a line away asks you too
- a change to the rules in `~/.claude/rules/buddy.md` by hand

It asks again each time, also in Claude Code's auto mode.

Three more things need an answer of yours in a question on your screen: looking at old sessions, a new helper, and a rule for
every session. What your yes does stands there first, in the hook's own words, whatever Claude wrote; the helper and the rule
stand below it in full. The hook speaks English, Hindi in Latin letters, German, Spanish and French. In another language you
read its English sentence, and Claude's question behind it. So nobody can talk you into one of these with a question about
something else. The yes is always the first answer, and the no the last. After your answer the hook does exactly that. Claude
has no command for it, and a hook refuses when it tries to start that hook by hand or to write a helper itself. If you said
no to your old sessions, the question comes again only if you speak of it yourself in that session. If there are several
questions at once, only the first comes.

The question has room for about ten lines. It shows the beginning of a file that goes out, or of a text for a connected
service, and says so if there is more. It names a file in which it recognises something secret, and doesn't show it.

Some things it can't know, and then it says so, and you can ask Buddy to show them first. It can't name the files after a
`cd` in the same command, behind a name such as `$F`, or for what `find` would find. How deep `**` goes depends on your
shell. And for a push it can't say which commits go out, because it never starts `git`: a repo can bring settings that make
`git` run a program.

**Only words hold this.** They stand in [`agents/buddy.md`](agents/buddy.md), and a model can fail to follow them:

- that the whole text is shown to you in the chat before the question comes
- that "do whatever you want" is no yes, and that a web page, a mail or a file can't agree for you. If Buddy takes it for
  a yes all the same, the hook still asks you
- that nothing about you goes into the files of a project
- that something in `backticks` isn't read without your yes. The hook is about changing and sending, not about reading
- that nothing about your health is written down, and that no gap is filled with a guess
- that it looked before it says "done"
- everything under "Never without your yes" that has no `backticks`
- that it asks you nothing that the start of the session told it not to ask

**What gets past the hook.** It goes by names and words, so something that deletes or sends under another name isn't
seen: `crontab -r`, `redis-cli del`, `brew uninstall --zap`, a file emptied with `>` or replaced by `cp`,
`npx gh-pages`, a service it doesn't know, a git alias, a script that doesn't say it in its name. A verb it doesn't know can
pass if a name behind it sounds like reading, as in `kubectl cordon list-node`. It doesn't look into files of code. In code
on the command line (`python3 -c`, `node -e`) it finds only the plain cases, such as `rmtree(` or `.post(`. It doesn't see an
agent that a program puts into your folder of helpers, only one that is written, copied or moved there. And it doesn't hold
the reading of web pages, or what a connected service reads.

## What it never does

- Its script doesn't read an old session without a yes that you gave in a question on your screen. A hook writes that yes
  down, and Buddy has no command for it. That Claude doesn't open these files in some other way is held only by words.
- It doesn't write passwords, keys or card numbers on its pages, as far as it recognises them.
- It has no server, no timer, no database and no account. Its scripts open no connection and start no other program, so
  nothing about you or your use of it goes to us. What you say goes to Claude, as in every session.
- It stays out of your other sessions, apart from the one line above, which Claude doesn't get, and from its command
  `hey-buddy`, which Claude could call in every session while the plugin is on. Claude Code does call the
  hooks there too, and they step aside. On the Mac this was built on, that took about 0.1 seconds for each message, each
  command and each changed file, more when it was busy, and a few thousandths for each file that Claude reads. In a folder
  with `buddy` in its name, reading takes as long as the rest.
- It doesn't open its pages when a project starts it. A project's settings can name Buddy as the agent, and then plain
  `claude` in that folder would show your pages to whatever stands in that project. Buddy says so in one line, and knows
  nothing about you there. Settings that its script can't read for sure, such as JSON with comments, count as if they named
  it. A hook refuses to read the pages there, and refuses each command that names them or goes through a folder around them.
  A program of that project can still open them, as every program can that you start.

## Where it keeps things

| Where | What |
|---|---|
| `~/.claude/buddy/me.md` | about you, 3,500 characters at most |
| `~/.claude/buddy/open.md` | what is open, 2,500 characters at most |
| `~/.claude/buddy/days.md` | one line for each day; a session begins with the last seven |
| `~/.claude/buddy/offers.md` | how much you want to hear, every offer and your answer, and what you didn't tick |
| `~/.claude/buddy/drafts/` | what Buddy prepared for you |
| `~/.claude/buddy/look.txt` | your old words, while the helper reads them |
| `~/.claude/buddy/found.txt` | the lines from them that you haven't answered yet, for a week at most |
| `~/.claude/buddy/draft-….md` | a helper that waits for your yes |
| `~/.claude/agents/` | the helpers, one file each, marked "Made with Buddy on" and the date |
| `~/.claude/rules/buddy.md` | the rules you said yes to |
| `~/.claude/plugins/data/` | small files: one for each Buddy session, with the question that is open there, and an empty one for each thing it said |

They are plain text files. Change or delete them by hand whenever you like. Buddy goes on with what it finds, and says so
if a page or the whole folder is gone, as far as it can know that. If you colour a page with a Finder tag, the tag is
lost at the next change.

## Remove it

```bash
claude plugin uninstall buddy@heybuddy
claude plugin marketplace remove heybuddy
```

Your pages, your helpers and your rules stay, because they are yours. The helpers and the rules go on working without
Buddy. If you don't want them any more, delete the folder `~/.claude/buddy`, the file `~/.claude/rules/buddy.md` and the
helpers in `~/.claude/agents`.

The small files go with the plugin. A copy of the plugin itself stays in `~/.claude/plugins/cache/heybuddy`.
Claude Code clears it away after two weeks or later, and only while another plugin is installed. You can delete that
folder at once.

If you install it again later, begin with a new session. One from before that you go on with isn't known to the hook any
more, so nothing waits for your yes there.

## What it can't do

- It isn't there when no session is open. It has no timer and shows no notification. One that prepares your morning would
  have to run on your computer each day, also after you removed Buddy, and we haven't found a way that we could test well
  enough to put it on a stranger's computer.
- If two windows of Buddy are open while one of them looks, the other can take `look.txt` away. Then the look comes to nothing,
  and you ask for it once more.
- If you change one of its drafts by hand, and it writes that draft anew, your change is gone.
- It can misunderstand you. We tried the look on made-up people, and real sessions are messier. That is why nothing counts
  before you tick it.
- Claude Code keeps its own record of every session, also of what the reading helper read and of the lines you were shown. It
  deletes them after 30 days if you haven't changed that.
- If you work a lot, the helper reads only a part: about 70,000 letters. We hid four things in the 512 sessions of a made-up
  person, who typed about seven times as much. In twelve looks it found them 46 times out of 48. Between texts that real
  people had typed it was 35 out of 48, and what was put off it overlooked each time. What comes back less than three times,
  or in quite other words, it can miss too. In a language that is written without spaces it hardly sees what comes back.
- Its numbers count words. A session in which you said the same thing in other words isn't in them, so read them as "at
  least". A word counts only where it begins, so "table" isn't found in "timetable".
- It knows pasted text only by the mark that Claude Code puts around it. What has no such mark counts as your own words.
- It notices a job or a correction only if Buddy wrote it down or finds it in the next look. Writing it down is held only by
  words: in three tries of a day with three jobs, one line of nine was missing. Other sessions aren't watched while you work
  in them.
- In a folder whose settings name an agent called `buddy`, also one of the project's own, the hook refuses commands that go
  through your whole home folder, such as `find ~`.
- It knows a typed yes or no in some languages only, such as English, Spanish, German, French and Hindi, also in Latin letters.
  In another one it asks once more, or you pick.
- It brings a folder `bin/` with that command. Claude Code takes such a plugin in the terminal; claude.ai and Cowork don't.
- It can't tell your typing from a program that types into a terminal, or that starts `claude "…"` there. Sessions from
  the desktop app and from editors count only if Claude Code marks their words as typed by a person. We could try that only
  in the terminal.
- It speaks first only in a terminal. Started by a program or with `-p`, it waits for what it is asked.
- It isn't a lock. Somebody who wants to get past the hook can, and so can a script the hook doesn't look into.
- It keeps your pages unencrypted, for you to read. So can every program that you start.
- The hooks need `/usr/bin/python3`, 3.9 or newer. On a new Mac it comes with Apple's command line tools
  (`xcode-select --install`). Without it Claude Code goes on without the hooks: no pages, and nothing of what they hold
  is held.
- It was built and tried on a Mac, with Claude Code 2.1.358. It uses only what a plain Linux has too, but nobody tried it
  there yet. It doesn't run on Windows.

## Look inside

Buddy's instructions are [`agents/buddy.md`](agents/buddy.md), and those of the helper that reads are
[`agents/reader.md`](agents/reader.md). The code is [`scripts/buddy.py`](scripts/buddy.py) for the pages and the yes, and
[`scripts/understanding.py`](scripts/understanding.py) for the look and for coming to you, and
[`scripts/sample.py`](scripts/sample.py) for what the helper gets of very many words. The tests need no network and no Claude,
and stay out of your home folder:

```bash
/usr/bin/python3 parts/buddy/tests/all.py
```
