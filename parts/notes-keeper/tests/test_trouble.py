"""What can go wrong around the part: killed runs, two sessions, a lost history, git settings, a look without an end."""

import ast
import hashlib
import json
import os
import shutil
import signal
import sqlite3
import subprocess
import time
import unittest
import zlib

from home import NOTES, PART, TEXT, Answer, Home, own, run

NOT_KEPT = "nothing is being kept"


class KilledAndCrowded(Home):
    def test_a_run_that_is_killed_leaves_nothing_half_done(self):
        paths = [self.note("rules/%d.md" % number, "0 %d %s" % (number, TEXT)) for number in range(200)]
        started = time.perf_counter()
        self.assertSilent(self.start())
        a_whole_run = time.perf_counter() - started
        turn = killed = 0
        while killed < 20:
            turn += 1
            process = self.launch("Stop" if turn % 2 else "UserPromptSubmit")
            moment = time.perf_counter() + a_whole_run * (turn % 20) / 20
            while time.perf_counter() < moment:
                pass  # a short sleep can take ten times as long as asked for
            try:
                os.killpg(process.pid, signal.SIGKILL)
            except OSError:
                pass  # it had already ended
            if process.wait():
                killed += 1
            else:
                a_whole_run *= 0.8
            for path in paths:
                self.write(path, "%d %s" % (turn, self.read(path).split(b" ", 1)[1].decode()))
        self.assertSilent(self.stop())
        for path in paths[::40]:
            self.assertEqual(self.read(path), self.notes("show", path))
        for line in self.notes("log").decode().splitlines():
            self.assertRegex(line, "200 notes|older")

    def test_two_sessions_at_once_lose_nothing_and_tell_once(self):
        paths = [self.note("rules/%d.md" % number, own(number)) for number in range(500)]
        self.prompt()
        os.remove(paths[0])
        self.write(paths[1], "new " + TEXT)
        processes = [(event, self.launch(event)) for event in ("Stop", "UserPromptSubmit") * 4]
        answers = []
        for event, process in processes:
            answers.append(Answer(process.stdout.read(), event))
            self.assertEqual((b"", 0), (process.stderr.read(), process.wait()))
        told = [answer for answer in answers if answer.person]
        self.assertEqual(1, len(told), [answer.person for answer in told])
        self.assertTells(told[0], "~/.claude/rules/0.md")
        self.assertEqual(("new " + TEXT).encode(), self.notes("show", paths[1]))
        self.assertEqual(2, len(self.versions(paths[1])))


    def test_a_look_keeps_nobody_waiting(self):
        """It looks first, and only then locks the history."""
        for event in ("UserPromptSubmit", "Stop"):
            # On a very busy computer it may not have looked yet when the note changes. Then it gets another try.
            self.assertTrue(any(self.looks_before_it_waits(event, "before %s %d" % (event, turn)) for turn in range(6)), event)

    def looks_before_it_waits(self, event, text):
        path = self.note("CLAUDE.md", text)
        self.stop()
        db = self.occupy_history()
        process = self.launch(event)
        time.sleep(1)
        self.write(path, "written while it waited")
        db.execute("ROLLBACK")
        process.wait()
        return self.notes("show", path) == text.encode()

    def test_a_look_from_before_another_sessions_save_does_not_count(self):
        path = self.note("rules/git.md", "old " + TEXT)
        self.prompt()
        for event in ("UserPromptSubmit", "Stop"):
            number = int(self.versions(path)[0][0]) + 1
            db = self.occupy_history()
            process = self.launch(event)
            time.sleep(1)  # by now it has looked, and waits
            text = ("new %d %s" % (number, TEXT)).encode()
            self.write(path, text)
            digest = hashlib.sha256(text).digest()
            db.execute("INSERT INTO texts VALUES (?, ?)", (digest, zlib.compress(text)))
            db.execute("INSERT INTO versions SELECT path, ?, time, ?, ?, mode FROM versions ORDER BY number DESC LIMIT 1",
                       (number, digest, len(text)))
            db.execute("UPDATE notes SET newest = ?, settled = ?", (number, number))
            db.execute("COMMIT")
            self.assertSilent(Answer(process.stdout.read(), event))
            process.wait()
            self.assertEqual(text, self.notes("show", path))
            self.assertEqual(number, int(self.versions(path)[0][0]))


class LostHistory(Home):
    def test_a_deleted_history_is_said_once_and_begins_again(self):
        self.note("rules/a.md")
        self.note("rules/b.md")
        for hook in (self.prompt, self.stop, self.start):
            self.assertSilent(hook())
            shutil.rmtree(self.history)
            answer = hook()
            self.assertIn("history", answer.person)
            self.assertIn("2 notes", answer.person)
            self.assertSilent(hook())
        self.assertIn(b"2 notes, 2 versions", self.notes("status"))

    def test_an_older_claude_code_hears_of_it_too(self):
        self.note("rules/a.md")
        self.prompt()
        shutil.rmtree(self.history)
        del self.env["CLAUDE_CODE_SESSION_ATTENDED"]
        self.assertIn("history", self.prompt().person)

    def test_the_first_history_of_all_is_nothing_to_talk_about(self):
        self.note("rules/a.md")
        self.assertSilent(self.start())

    def test_a_plugin_folder_nobody_may_write_to_is_no_reason_to_complain(self):
        self.note("rules/a.md")
        self.write(os.path.join(self.root, "a file"), "")
        self.env["CLAUDE_PLUGIN_DATA"] = os.path.join(self.root, "a file", "data")
        self.assertSilent(self.prompt())
        self.assertIn(b"1 note", self.notes("status"))

    def test_a_history_that_was_moved_is_not_a_deleted_one(self):
        self.note("rules/a.md")
        self.prompt()
        self.env["NOTES_KEEPER_DIR"] = os.path.join(self.root, "elsewhere")
        self.assertSilent(self.prompt())

    def test_a_damaged_history_is_set_aside_and_begins_again(self):
        self.note("rules/a.md")
        self.prompt()
        self.write(os.path.join(self.history, "history.db"), b"\x00garbage" * 4000)
        answer = self.prompt()
        self.assertIn("damaged", answer.person)
        self.assertIn("1 note", answer.person)
        self.assertSilent(self.prompt())
        self.assertIn(b"1 note, 1 version", self.notes("status"))
        aside = [name for name in os.listdir(self.history) if name.startswith("damaged-") and name.endswith(".db")]
        self.assertEqual(1, len(aside))
        self.assertIn(aside[0], answer.person)
        self.assertEqual(2, len(os.listdir(self.history)))

    def test_one_command_deletes_all_there_ever_was(self):
        self.note("rules/a.md", "a password")
        self.prompt()
        self.write(os.path.join(self.history, "history.db"), b"\x00a password" * 4000)
        self.prompt()
        self.type("rm -r ~/.local/state/notes-keeper")
        self.assertEqual([], os.listdir(os.path.dirname(self.history)))

    def test_what_happened_while_nobody_was_there_is_told_later(self):
        self.note("rules/a.md")
        self.prompt()
        shutil.rmtree(self.history)
        self.env["CLAUDE_CODE_SESSION_ATTENDED"] = "0"
        self.assertSilent(self.prompt())
        self.env["CLAUDE_CODE_SESSION_ATTENDED"] = "1"
        self.assertIn("history", self.start().person)
        self.assertSilent(self.start())


class NothingStops(Home):
    def test_a_history_that_cannot_be_written_is_one_line_in_a_session(self):
        self.note("rules/a.md")
        state = self.write(os.path.join(self.home, ".local", "state"), "a file in the way")
        for _ in range(2):
            answer = self.start()
            self.assertIn(NOT_KEPT, answer.person)
            for hook in (self.prompt, self.stop, self.prompt):
                self.assertSilent(hook())
        said = self.notes("status", fails=True)
        self.assertIn(b"~/.local/state", said)
        self.assertNotIn(b"next message", said)
        os.remove(state)
        self.assertSilent(self.prompt())
        shutil.rmtree(state)
        self.write(state, "again")
        self.assertIn(NOT_KEPT, self.prompt().person)
        self.assertSilent(self.prompt())

    def test_a_job_does_not_use_up_the_one_line(self):
        self.write(os.path.join(self.home, ".local", "state"), "a file in the way")
        self.env["CLAUDE_CODE_SESSION_ATTENDED"] = "0"
        self.assertSilent(self.start())
        self.assertSilent(self.prompt())
        self.env["CLAUDE_CODE_SESSION_ATTENDED"] = "1"
        self.assertIn(NOT_KEPT, self.prompt().person)

    def test_a_history_that_is_busy_is_one_line_and_stays_where_it_is(self):
        self.note("rules/a.md")
        self.prompt()
        db = self.occupy_history()
        self.assertIn(NOT_KEPT + " at the moment. OperationalError: database is locked", self.prompt().person)
        db.execute("ROLLBACK")
        self.assertSilent(self.prompt())
        self.assertEqual(["notes-keeper"], os.listdir(os.path.dirname(self.history)))

    def test_input_that_makes_no_sense_is_one_line(self):
        for words in (b"", b"[]", b"{", b'{"no_event": 7}'):
            self.hook_input = lambda event, words=words: words
            self.assertIn(NOT_KEPT, self.start().person)

    def test_a_look_that_takes_too_long_is_one_line(self):
        part = os.path.join(self.root, "part")
        shutil.copytree(PART, part)
        program = os.path.join(part, "bin", "notes")
        text = self.read(program).decode()
        for old, new in (("\nPATIENCE = 8 ", "\nPATIENCE = 1 "), ("\nBLINK = 0.5 ", "\nBLINK = 30 ")):
            self.assertIn(old, text)
            text = text.replace(old, new)
        self.write(program, text)
        path = self.note("CLAUDE.md")
        self.prompt()
        os.remove(path)
        self.assertIn(NOT_KEPT + " at the moment. A look at the notes took longer than 1 second", self.hook("Stop", part).person)
        self.assertIn("CLAUDE.md is gone", self.stop().person)

    def test_links_that_lead_to_each_other_do_not_use_up_the_time(self):
        """Eleven folders, a few links, and millions of ways through them. Each folder is read once."""
        folders = [os.path.dirname(self.note("skills/%d/SKILL.md" % number, "short")) for number in range(11)]
        for folder in folders:
            for other in folders:
                os.symlink(other, os.path.join(folder, "to " + os.path.basename(other)))

        self.assertSilent(self.prompt())
        self.assertIn(b"11 notes, 11 versions", self.notes("status"))

    def test_a_missing_python_is_one_line(self):
        part = os.path.join(self.root, "part")
        shutil.copytree(PART, part)
        with open(os.path.join(part, "bin", "notes"), "w") as file:
            file.write("#!/nowhere/python3\n")
        for said in (True, False):
            code, output, errors = run(self.hook_command("Stop", part), self.env, self.project, self.hook_input("Stop"))
            self.assertEqual((0, b""), (code, errors))
            self.assertEqual(said, (NOT_KEPT + ", because /usr/bin/python3") in Answer(output, "Stop").person)

    def test_a_look_that_the_system_ends_does_not_blame_python(self):
        part = os.path.join(self.root, "part")
        shutil.copytree(PART, part)
        with open(os.path.join(part, "bin", "notes"), "w") as file:
            file.write("#!/bin/sh\nkill -9 $$\n")
        answer = self.hook("Stop", part)
        self.assertIn(NOT_KEPT, answer.person)
        self.assertNotIn("python", answer.person)

    def test_a_mac_without_developer_tools_is_not_asked_to_install_them_at_every_message(self):
        # There, /usr/bin/python3 only opens a window that offers the tools.
        tool = self.write(os.path.join(self.root, "bin", "xcode-select"), "#!/bin/sh\nexit 2\n", 0o755)
        self.env["PATH"] = os.path.dirname(tool) + ":" + self.env["PATH"]
        self.note("rules/a.md")
        self.assertIn(NOT_KEPT, self.prompt().person)
        self.assertFalse(os.path.exists(self.history))

    def test_the_part_works_from_a_folder_with_an_odd_name(self):
        part = os.path.join(self.root, "it's an odd  näme")
        shutil.copytree(PART, part)
        path = self.note("rules/a.md")
        self.hook("UserPromptSubmit", part)
        os.remove(path)
        self.hook("Stop", part)
        [command] = self.hook("UserPromptSubmit", part).commands
        self.assertIn("odd  näme", command)
        self.type(command)
        self.assertEqual(TEXT.encode(), self.read(path))

    def test_a_broken_python_setup_has_no_say(self):
        folder = os.path.join(self.root, "python")
        for module in ("json", "sqlite3", "re", "sitecustomize"):
            self.write(os.path.join(folder, module + ".py"), "raise SystemExit('wrong module')")
            self.project_note(module + ".py", "raise SystemExit('wrong module')")
        self.env.update(PYTHONPATH=folder, PYTHONHOME=folder, PYTHONIOENCODING="ascii", LC_ALL="C")
        path = self.note("rules/\U0001f5d2 ü.md")
        self.assertSilent(self.prompt())
        os.remove(path)
        self.assertTells(self.stop(), "\U0001f5d2 ü.md")


class GitSettings(Home):
    def git(self, *words):
        env = {"HOME": self.root, "PATH": self.env["PATH"], "GIT_CONFIG_NOSYSTEM": "1"}
        subprocess.run(["git", "-c", "user.name=me", "-c", "user.email=me@example.com", *words],
                       cwd=self.project, env=env, check=True, stdout=subprocess.DEVNULL)

    def repo_bytes(self):
        return {os.path.join(folder, name): self.read(os.path.join(folder, name))
                for folder, _, names in os.walk(os.path.join(self.project, ".git")) for name in names}

    def test_git_settings_have_no_say_and_no_repo_is_touched(self):
        ran = os.path.join(self.root, "a git hook ran")
        for name in ("pre-commit", "post-commit", "reference-transaction", "post-index-change"):
            self.write(os.path.join(self.home, "hooks", name), "#!/bin/sh\ntouch \"%s\"\nexit 1\n" % ran, 0o755)
        self.write(os.path.join(self.home, ".gitconfig"), (
            "[core]\n\thooksPath = ~/hooks\n\tautocrlf = true\n\tfsmonitor = ~/hooks/pre-commit\n"
            "[init]\n\ttemplateDir = ~/hooks\n[commit]\n\tgpgSign = true\n[gpg]\n\tprogram = false\n"))
        path = self.project_note("CLAUDE.md", "one\ntwo\r\n")
        self.git("init", "--quiet")
        self.git("add", ".")
        self.git("commit", "--quiet", "--message", "theirs")
        before = self.repo_bytes()
        repo = os.path.join(self.project, ".git")
        self.env.update(GIT_DIR=repo, GIT_WORK_TREE=self.project, GIT_INDEX_FILE=os.path.join(repo, "index"),
                        GIT_OBJECT_DIRECTORY=os.path.join(repo, "objects"))
        self.assertSilent(self.start())
        self.assertSilent(self.prompt())
        os.remove(path)
        self.assertTells(self.stop(), "CLAUDE.md")
        self.notes("restore", path, "1")
        self.assertEqual(b"one\ntwo\r\n", self.read(path))
        self.assertEqual(before, self.repo_bytes())
        self.assertFalse(os.path.exists(ran))


class Quiet(unittest.TestCase):
    def test_it_talks_to_nobody_and_starts_nothing(self):
        with open(NOTES, encoding="utf-8") as file:
            code = ast.parse(file.read())
        modules = {name.name for part in ast.walk(code) if isinstance(part, ast.Import) for name in part.names}
        modules |= {part.module for part in ast.walk(code) if isinstance(part, ast.ImportFrom)}
        self.assertLessEqual(modules, {
            "collections", "contextlib", "errno", "functools", "fnmatch", "hashlib", "itertools", "json", "os", "re", "shlex",
            "signal", "sqlite3", "stat", "sys", "tempfile", "time", "unicodedata", "zlib"})
        starts = {part.attr for part in ast.walk(code) if isinstance(part, ast.Attribute)}
        self.assertFalse({name for name in starts if name.startswith(("system", "popen", "exec", "spawn", "fork"))} - {"execute", "executemany", "executescript"})


class Plugin(unittest.TestCase):
    def load(self, *path):
        with open(os.path.join(PART, *path), encoding="utf-8") as file:
            return json.load(file)

    def test_the_hooks_look_before_a_message_after_a_turn_and_when_a_session_starts(self):
        hooks = self.load("hooks", "hooks.json")["hooks"]
        self.assertEqual({"SessionStart", "UserPromptSubmit", "Stop"}, set(hooks))
        # A compaction happens in the middle of a turn, and the look after that turn is still to come.
        self.assertEqual("startup|resume|clear|fork", hooks["SessionStart"][0]["matcher"])
        for [group] in hooks.values():
            self.assertLessEqual(group["hooks"][0]["timeout"], 10)

    def test_the_marketplace_lists_the_part_under_its_own_name(self):
        plugin = self.load(".claude-plugin", "plugin.json")
        root = os.path.dirname(os.path.dirname(PART))
        with open(os.path.join(root, ".claude-plugin", "marketplace.json"), encoding="utf-8") as file:
            marketplace = json.load(file)
        self.assertEqual(("heybuddy", "Hey-Deepak"), (marketplace["name"], marketplace["owner"]["name"]))
        [entry] = [entry for entry in marketplace["plugins"] if entry["name"] == plugin["name"]]
        self.assertEqual(os.path.realpath(PART), os.path.realpath(os.path.join(root, entry["source"])))


if __name__ == "__main__":
    unittest.main()
