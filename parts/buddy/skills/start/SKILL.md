---
name: start
description: Says how to start a whole session as Buddy, your own assistant
disable-model-invocation: true
---

Tell the person this, in the language they use, and do nothing else:

Buddy is a session of its own, so this one stays as it is. Leave it with `/exit`, or open another terminal, and type:

    claude --agent buddy:buddy

Then wait a moment: Buddy speaks first. Use the full name, because a project can have an agent called `buddy` of its own. What Buddy knows about you lies in `~/.claude/buddy/`, in files you can read and change.
