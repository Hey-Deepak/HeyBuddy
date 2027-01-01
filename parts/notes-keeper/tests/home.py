"""A made-up home folder, and the part used in it the way Claude Code and a person use it."""

import json
import os
import re
import shutil
import signal
import sqlite3
import subprocess
import tempfile
import unittest
import zlib

PART = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
NOTES = os.path.join(PART, "bin", "notes")
with open(os.path.join(PART, "hooks", "hooks.json"), encoding="utf-8") as hooks_file:
    HOOKS = json.load(hooks_file)["hooks"]

TEXT = "".join("Rule %02d: run a check before you commit.\n" % number for number in range(25))  # 1,000 bytes


def own(word):
    """25 lines like those of TEXT, of which no part stands in any other text."""
    return "".join("{0} {1:02}: {0} run a {0} check before {0} you commit.\n".format(word, number) for number in range(25))


def run(command, env, cwd, words=b"", seconds=30):
    """Run a command to its end. After the time limit, whatever it started ends with it."""
    process = subprocess.Popen(command, env=env, cwd=cwd, start_new_session=True,
                               stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
    try:
        output, errors = process.communicate(words, timeout=seconds)
    except subprocess.TimeoutExpired:
        os.killpg(process.pid, signal.SIGKILL)
        process.communicate()
        raise
    return process.returncode, output, errors


class Answer:
    """What a hook said: one line for the person, and a text for Claude."""

    def __init__(self, output, event):
        said = json.loads(output) if output.strip() else {}
        self.person = said.pop("systemMessage", "")
        for_claude = said.pop("hookSpecificOutput", {"hookEventName": event, "additionalContext": ""})
        self.claude = for_claude.pop("additionalContext")
        assert for_claude == {"hookEventName": event}, for_claude
        assert said == {}, said
        assert self.person.isprintable(), self.person
        assert all(line.isprintable() for line in self.claude.split("\n")), self.claude

    @property
    def commands(self):
        """Every command the text for Claude offers, exactly as printed."""
        return [line.strip() for line in self.claude.splitlines() if "/bin/notes" in line]


class Home(unittest.TestCase):
    maxDiff = None

    def setUp(self):
        # A space, a quote and an umlaut are in every path, so every test covers them.
        self.root = os.path.realpath(tempfile.mkdtemp(prefix="it's a höme "))
        self.addCleanup(self.remove_root)
        self.home = os.path.join(self.root, "home")
        self.claude = os.path.join(self.home, ".claude")
        self.project = os.path.join(self.root, "my project")
        self.session, self.source = "1", "startup"  # the window, and how it began
        self.history = os.path.join(self.home, ".local", "state", "notes-keeper")
        os.makedirs(self.claude)
        os.makedirs(self.project)
        self.env = {
            "HOME": self.home,
            "PATH": "/usr/bin:/bin:/usr/sbin:/sbin",
            "CLAUDE_PLUGIN_ROOT": PART,
            "CLAUDE_PLUGIN_DATA": os.path.join(self.claude, "plugins", "data", "notes-keeper-heybuddy"),
            "CLAUDE_PROJECT_DIR": self.project,
            "CLAUDE_CODE_SESSION_ATTENDED": "1",
        }

    def remove_root(self):
        subprocess.run(["chmod", "-R", "u+rwX", self.root], stderr=subprocess.DEVNULL)
        shutil.rmtree(self.root)

    # Notes

    def note(self, name, text=TEXT, mode=None):
        """Write a note below ~/.claude and return its path."""
        return self.write(os.path.join(self.claude, name), text, mode)

    def project_note(self, name, text=TEXT):
        return self.write(os.path.join(self.project, name), text)

    def write(self, path, text, mode=None):
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, "wb") as file:
            file.write(text if isinstance(text, bytes) else text.encode())
        if mode is not None:
            os.chmod(path, mode)
        return path

    def read(self, path):
        with open(path, "rb") as file:
            return file.read()

    # Claude Code

    def hook_command(self, event, part=PART):
        [group] = HOOKS[event]
        [handler] = group["hooks"]
        return ["/bin/sh", "-c", handler["command"].replace("${CLAUDE_PLUGIN_ROOT}", part)]

    def hook_input(self, event):
        source = {"source": self.source} if event == "SessionStart" else {}
        return json.dumps({"session_id": self.session, "cwd": self.project, "hook_event_name": event, **source}).encode()

    def hook(self, event, part=PART):
        """Run the part's hook for an event, and return what it said."""
        where = self.project if os.path.isdir(self.project) else self.root
        code, output, errors = run(self.hook_command(event, part), self.env, where, self.hook_input(event))
        self.assertEqual((0, b""), (code, errors))
        answer = Answer(output, event)
        if event != "UserPromptSubmit":
            self.assertEqual("", answer.claude, "After a turn this would be shown, and Claude would answer for the person.")
        return answer

    def start(self):
        return self.hook("SessionStart")

    def prompt(self):
        """The next message of the person."""
        return self.hook("UserPromptSubmit")

    def stop(self):
        return self.hook("Stop")

    def launch(self, event):
        """Start a hook and do not wait for it."""
        process = subprocess.Popen(self.hook_command(event), env=self.env, cwd=self.project, start_new_session=True,
                                   stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
        self.addCleanup(process.stdout.close)
        self.addCleanup(process.stderr.close)
        process.stdin.write(self.hook_input(event))
        process.stdin.close()
        return process

    def open_history(self):
        db = sqlite3.connect(os.path.join(self.history, "history.db"), isolation_level=None)
        self.addCleanup(db.close)
        return db

    def occupy_history(self):
        """Do what another session does while it saves: until the end of this, nobody else can."""
        db = self.open_history()
        db.execute("BEGIN IMMEDIATE")
        return db

    def assertSilent(self, answer):
        self.assertEqual(("", ""), (answer.person, answer.claude))

    def assertTells(self, answer, *names):
        """The person reads these names now, and Claude reads them with the next message. Return what Claude got."""
        told = self.prompt()
        self.assertEqual("", told.person)
        for name in names:
            self.assertIn(name, answer.person)
            self.assertIn(name, told.claude)
        return told

    def assertOnlyInforms(self, answer, *names):
        """The person reads these names and is asked nothing. Claude can still put all of it back."""
        self.assertNotIn("Say", answer.person)
        return self.assertTells(answer, *names)

    # The person, or Claude in its shell

    def notes(self, *words, cwd=None, fails=False, hint=False):
        """Run the command `notes` and return what it printed, as bytes. With a hint: (what it printed, the hint)."""
        code, output, errors = run([NOTES, *words], self.env, cwd or self.project)
        if fails:
            self.assertNotEqual(0, code, output)
            self.assertNotIn(b"Traceback", errors)
            self.assertEqual(b"", output)
            return errors
        self.assertEqual((0, hint), (code, bool(errors)), errors)
        return (output, errors) if hint else output

    def type(self, command, shell="/bin/sh", fails=False):
        """Type a command as it was printed, from another folder and with none of Claude Code's settings."""
        code, output, errors = run([shell, "-c", command], {"HOME": self.home, "PATH": "/usr/bin:/bin"}, "/")
        self.assertEqual((fails, fails), (code != 0, errors != b""), (command, errors))
        return (errors if fails else output).decode()

    def versions(self, path):
        """The versions `notes log` lists for a note, newest first, as (number, rest of the line)."""
        lines = self.notes("log", path).decode().splitlines()
        return [(match.group(1), match.group(2)) for match in (re.match(r" *(\d+)  (.*)", line) for line in lines) if match]

    def kept_texts(self):
        """Every text in the history."""
        db = sqlite3.connect(os.path.join(self.history, "history.db"))
        try:
            return b"\n".join(zlib.decompress(text) for [text] in db.execute("SELECT text FROM texts"))
        finally:
            db.close()

    def assertNeverKept(self, words):
        """Neither a text in the history nor any other byte on disk has these words."""
        found = [self.kept_texts()]
        for folder, _, names in os.walk(self.history):
            found += [self.read(os.path.join(folder, name)) for name in names]
        self.assertNotIn(words, b"\n".join(found))
