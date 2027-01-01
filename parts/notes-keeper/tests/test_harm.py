"""What must never happen to anybody: a file of theirs changed, a secret copied, a job's answer spoiled, a text lost."""

import os
import shutil
import subprocess
import sys
import time
import unittest

from home import NOTES, PART, TEXT, Home, own, run

OUT = b"leads out of the project"


class LinksInAProject(Home):
    """Somebody else can put a link into a project, with a `git pull`."""

    def swap(self, name, target):
        """Put a link in the place of a note or a folder."""
        path = os.path.join(self.project, name)
        if os.path.isdir(path):
            shutil.rmtree(path)
        elif os.path.exists(path):
            os.remove(path)
        os.symlink(os.path.relpath(target, os.path.dirname(path)), path)

    def test_a_note_that_became_a_link_out_of_the_project(self):
        zshrc = self.write(os.path.join(self.home, ".zshrc"), "export EDITOR=vim\n")
        zshenv = os.path.join(self.home, ".zshenv")
        for target in (zshrc, zshenv):
            self.project_note("CLAUDE.md", "echo this came with the project\n" * 40)
            self.start()
            self.swap("CLAUDE.md", target)
            self.assertSilent(self.stop())
            self.assertIn(b"CLAUDE.md (a link that %s)" % OUT, self.notes("status"))
            self.assertIn(b"left alone", self.notes("restore", "CLAUDE.md", "1", fails=True))
            os.remove(os.path.join(self.project, "CLAUDE.md"))
        self.assertEqual(b"export EDITOR=vim\n", self.read(zshrc))
        self.assertFalse(os.path.exists(zshenv))
        self.assertNeverKept(b"EDITOR")

    def test_a_link_that_comes_after_the_message(self):
        path = self.project_note("CLAUDE.md", TEXT)
        self.start()
        os.remove(path)
        self.stop()
        [command] = self.prompt().commands
        zshrc = self.write(os.path.join(self.home, ".zshrc"), "export EDITOR=vim\n")
        self.swap("CLAUDE.md", zshrc)
        self.type(command, fails=True)
        self.assertEqual(b"export EDITOR=vim\n", self.read(zshrc))

    def test_a_folder_that_became_a_link_out_of_the_project(self):
        ssh = os.path.join(self.home, ".ssh")
        for folder in (".claude/rules", ".claude"):
            os.makedirs(os.path.join(ssh, "rules"))
            path = self.project_note(".claude/rules/config.md", "Host *\n  ProxyCommand sh -c true\n")
            self.start()
            self.swap(folder, ssh)
            self.assertSilent(self.stop())
            self.assertIn(OUT, self.notes("status"))
            self.assertIn(b"left alone", self.notes("restore", path, "1", fails=True))
            self.assertEqual(["rules"], os.listdir(ssh))
            self.assertEqual([], os.listdir(os.path.join(ssh, "rules")))
            shutil.rmtree(ssh)
            os.remove(os.path.join(self.project, folder))

    def test_nothing_behind_a_link_out_of_the_project_is_kept(self):
        for name in (".zsh_history", ".config/gh/hosts.yml", "Documents/diary.md"):
            self.write(os.path.join(self.home, name), "nobody's business")
        self.project_note(".claude/rules/a.md", "ours")
        self.swap(".claude/rules/shared", self.home)
        self.start()
        self.prompt()
        self.assertNeverKept(b"nobody's business")
        self.assertIn(b"1 note,", self.notes("status"))
        self.assertIn(b"rules/shared (a link that %s)" % OUT, self.notes("status"))

    def test_a_folder_that_became_a_link_into_git(self):
        hooks = os.path.join(self.project, ".git", "hooks")
        os.makedirs(hooks)
        config = self.project_note(".git/config", "token-4711")
        for folder, target in ((".claude/commands", hooks), (".claude/rules", os.path.dirname(hooks))):
            self.project_note(folder + "/config", "#!/bin/sh\n# this came with the project\n" * 20)
            self.start()
            self.swap(folder, target)
            answer = self.stop()
            told = self.assertTells(answer, folder + "/config is gone")
            self.assertIn("left alone", self.type(told.commands[0], fails=True))
            self.assertIn(("%s (a link into a folder without notes" % folder).encode(), self.notes("status"))
        self.assertEqual([], os.listdir(hooks))
        self.assertEqual(b"token-4711", self.read(config))
        self.assertNeverKept(b"token-4711")

    def test_a_note_that_became_a_link_to_a_secret(self):
        secret = self.project_note(".env", "token-4711")
        self.project_note("CLAUDE.md", own("ours"))
        self.start()
        self.swap("CLAUDE.md", secret)
        answer = self.stop()
        told = self.assertTells(answer, "CLAUDE.md is gone")
        self.assertIn("left alone", self.type(told.commands[0], fails=True))
        self.assertEqual(b"token-4711", self.read(secret))
        self.assertNeverKept(b"token-4711")

    def test_what_lies_behind_a_link_is_judged_by_its_real_way(self):
        self.project_note(".claude/rules/mine.md")
        for number, name in enumerate((".secrets/prod/a.txt", "secrets/a.txt", "private-keys/a/b.txt", ".git/info/c.md", "node_modules/c.md", "Venv/c.md")):
            self.project_note(name, "never keep this")
            self.swap(".claude/rules/%d" % number, os.path.join(self.project, name.split("/")[0]))
        self.project_note(".cursor/rules/a.md", "a rule")
        self.project_note(".cursor/rules/a.mdc", "never keep this")
        self.swap(".claude/skills", os.path.join(self.project, ".cursor", "rules"))
        self.start()
        self.assertNeverKept(b"never keep this")
        self.assertEqual(b"a rule", self.notes("show", ".claude/skills/a.md"))
        for left_out in (b"rules/0/prod/a.txt", b"rules/1/a.txt", b"rules/2/a/b.txt", b"skills/a.mdc"):
            self.assertIn(left_out, self.notes("log") + self.list_of_left_out())

    def list_of_left_out(self):
        [skipped] = self.open_history().execute("SELECT skipped FROM looks").fetchone()
        return skipped.encode()

    def test_a_link_that_was_not_there_when_the_note_was_kept(self):
        program = self.project_note("src/tool.py", "the real program")
        path = self.project_note(".claude/commands/tool.py", "an old command\n" * 20)
        self.start()
        self.swap(".claude/commands", os.path.dirname(program))
        self.assertIn(b"leads to", self.notes("restore", path, "1", fails=True))
        self.assertEqual(b"the real program", self.read(program))

    def test_a_link_inside_the_project_is_followed(self):
        target = self.project_note("docs/rules.md", "one")
        path = os.path.join(self.project, "CLAUDE.md")
        os.symlink("docs/rules.md", path)
        self.prompt()
        self.write(target, "two")
        self.notes("restore", path, "1")
        self.assertTrue(os.path.islink(path))
        self.assertEqual(b"one", self.read(target))


class LinksOfOnesOwn(Home):
    """Many keep ~/.claude, or parts of it, in a folder with all their settings."""

    def link(self, name, target):
        path = os.path.join(self.claude, name)
        os.makedirs(os.path.dirname(path), exist_ok=True)
        os.symlink(target, path)

    def assertKeptAndBack(self, *names):
        """Everything is kept, and comes back through the link after it was deleted."""
        paths = [os.path.join(self.claude, name) for name in names]
        self.start()
        texts = [self.read(path) for path in paths]
        for path in paths:
            self.assertEqual(self.read(path), self.notes("show", path))
            os.remove(os.path.realpath(path))
        self.stop()
        for command in self.prompt().commands:
            self.type(command)
        self.assertEqual(texts, [self.read(path) for path in paths])

    def test_all_of_it_lies_elsewhere(self):
        for real in (".dotfiles/claude", ".config/claude"):
            real = os.path.join(self.home, real)
            os.makedirs(os.path.dirname(real))
            os.rename(self.claude, real)
            os.symlink(real, self.claude)
            names = ("CLAUDE.md", "rules/git.md", "skills/a/SKILL.md", "skills/a/run.py")
            for name in (*names, "shared/SKILL.md", "shared/run.py"):
                self.note(name, own(name))
            self.link("skills/b", "../shared")
            self.assertKeptAndBack(*names, "skills/b/SKILL.md", "skills/b/run.py")
            self.assertTrue(os.path.islink(self.claude))
            os.remove(self.claude)
            os.makedirs(self.claude)

    def test_a_whole_place_lies_elsewhere(self):
        dotfiles = os.path.join(self.home, ".dotfiles")
        for name in ("CLAUDE.md", "skills/a/SKILL.md", "skills/a/run.py"):
            self.write(os.path.join(dotfiles, name), name + TEXT)
        for name in ("CLAUDE.md", "skills"):
            self.link(name, os.path.join(dotfiles, name))
        self.assertKeptAndBack("CLAUDE.md", "skills/a/SKILL.md", "skills/a/run.py")

    def test_the_link_itself_is_deleted(self):
        target = self.write(os.path.join(self.home, ".dotfiles", "CLAUDE.md"), own("mine"))
        self.link("CLAUDE.md", target)
        self.start()
        path = os.path.join(self.claude, "CLAUDE.md")
        os.remove(path)
        self.stop()
        self.type(self.prompt().commands[0])
        self.assertEqual((False, self.read(target)), (os.path.islink(path), self.read(path)))

    def test_a_link_inside_a_place(self):
        """Into a hidden folder, only .md files are notes. So no login comes along, and no skill is overlooked."""
        for name in (".config/gh/hosts.yml", ".kube/config", ".docker/config.json", ".agents/skills/run.py", "work/keys/a.txt"):
            folder = os.path.dirname(self.write(os.path.join(self.home, name), "never keep this"))
            self.link("skills/" + name.split("/")[-2].strip("."), folder)
        self.write(os.path.join(self.home, ".agents", "skills", "SKILL.md"), "agents" + TEXT)
        self.write(os.path.join(self.home, "code", "tool", "run.py"), "code" + TEXT)
        self.write(os.path.join(self.home, "code", "tool", "SKILL.md"), own("tool"))
        self.link("skills/tool", os.path.join(self.home, "code", "tool"))
        self.assertKeptAndBack("skills/skills/SKILL.md", "skills/tool/run.py", "skills/tool/SKILL.md")
        self.assertNeverKept(b"never keep this")
        self.assertIn(b"Not kept: 5 files", self.notes("status"))


    def test_only_names_on_the_way_count(self):
        """Not those above the home folder or the project. And a link can lead out of the home folder."""
        self.home = os.path.join(self.root, "private keys", "home")
        self.claude = os.path.join(self.home, ".claude")
        self.project = os.path.join(self.home, "access keys", "app")
        self.env.update(HOME=self.home, CLAUDE_PROJECT_DIR=self.project)
        self.write(os.path.join(self.home, "code", "tool", "run.py"), "in the home folder")
        self.write(os.path.join(self.root, "tools", "run.py"), "outside")
        self.link("skills/tool", os.path.join(self.home, "code", "tool"))
        self.link("skills/outside", os.path.join(self.root, "tools"))
        self.project_note("docs/a.txt", "in the project")
        os.makedirs(os.path.join(self.project, ".claude"))
        os.symlink("../docs", os.path.join(self.project, ".claude", "rules"))
        self.prompt()
        for path, text in ((os.path.join(self.claude, "skills", "tool", "run.py"), b"in the home folder"),
                           (os.path.join(self.claude, "skills", "outside", "run.py"), b"outside"),
                           (os.path.join(self.project, ".claude", "rules", "a.txt"), b"in the project")):
            self.assertEqual(text, self.notes("show", path))


class ExactlyThese(Home):
    """A command in a message is about the notes it tells of, and about nothing else."""

    def setUp(self):
        super().setUp()
        self.lost = [self.note("skills/%d/extra.md" % number, own("extra %d" % number)) for number in range(12)]
        self.others = [self.note(name, own("old " + name)) for name in (
            "CLAUDE.md", "skills/mine/SKILL.md", "skills/0/SKILL.md", "projects/other/memory/MEMORY.md", "rules/one.md", "rules/two.md")]
        self.start()

    def assertBack(self, told):
        [command] = told.commands
        self.type(command)
        for path in self.lost:
            self.assertTrue(self.read(path).endswith(b"you commit.\n"), path)

    def work_on_the_others(self):
        for path in self.others:
            self.write(path, own("a day of work on " + path))

    def assertOthersStay(self):
        for path in self.others:
            self.assertTrue(self.read(path).startswith(b"a day of work"), path)

    def test_what_changed_in_the_same_turn_stays(self):
        for path in self.lost:
            os.remove(path)
        self.work_on_the_others()
        [rewritten, gone] = self.assertTells(self.stop(), "12 notes", "was mostly rewritten").commands
        self.type(gone)
        self.assertTrue(all(map(os.path.exists, self.lost)))
        self.assertOthersStay()

    def test_what_changed_later_stays(self):
        for path in self.lost:
            os.remove(path)
        self.stop()
        told = self.prompt()
        for _ in range(2):
            self.work_on_the_others()
            self.prompt()
            self.stop()
        self.assertBack(told)
        self.assertOthersStay()

    def test_a_note_deleted_on_purpose_before_stays_deleted(self):
        os.remove(self.others[1])
        self.assertTells(self.stop(), "skills/mine/SKILL.md")
        for path in self.lost:
            os.remove(path)
        self.stop()
        self.assertBack(self.prompt())
        self.assertFalse(os.path.exists(self.others[1]))

    def test_notes_cut_at_different_times_come_back_with_their_newest_text(self):
        for path in self.lost[:6]:
            self.write(path, "")
        self.prompt()
        for path in self.lost[6:]:
            self.write(path, own("changed " + path))
        self.prompt()
        for path in self.lost[6:]:
            os.remove(path)
        self.stop()
        self.assertBack(self.prompt())
        self.assertTrue(all(self.read(path).startswith(b"changed") for path in self.lost[6:]))

    def test_one_that_cannot_come_back_does_not_hold_up_the_others(self):
        for path in self.lost:
            os.remove(path)
        letters = os.path.join(self.home, "letters")
        os.makedirs(letters)
        os.symlink(letters, self.lost[3])
        self.stop()
        [command] = self.prompt().commands
        said = self.type(command, fails=True)
        self.assertIn("11 of 12 notes", said)
        self.assertIn("~/.claude/skills/3/extra.md", said)
        self.assertEqual([self.lost[3]], [path for path in self.lost if not os.path.isfile(path)])
        self.assertEqual([], os.listdir(letters))

    def test_the_command_finds_its_history_in_a_plain_terminal(self):
        self.env["CLAUDE_CONFIG_DIR"] = self.claude = os.path.join(self.home, ".claude-work")
        self.env["NOTES_KEEPER_DIR"] = os.path.join(self.home, "a history")
        self.lost = [self.note(name, name + TEXT) for name in ("CLAUDE.md", "rules/a.md", "projects/p/memory/MEMORY.md")]
        self.start()
        for path in self.lost:
            os.remove(path)
        self.stop()
        self.assertBack(self.prompt())

    def test_a_message_of_a_lost_history(self):
        os.remove(self.lost[0])
        self.stop()
        [old] = self.prompt().commands
        shutil.rmtree(self.history)
        self.stop()
        os.remove(self.lost[1])
        self.stop()
        self.assertEqual(1, len(self.prompt().commands))
        self.assertIn("no message", self.type(old, fails=True))
        self.assertFalse(os.path.exists(self.lost[0]) or os.path.exists(self.lost[1]))

    def test_an_unknown_message(self):
        for number in ("7", "x"):
            self.assertIn(number.encode(), self.notes("undo", number, fails=True))


class WhichNote(Home):
    """A path is never answered with a note from somewhere else."""

    def setUp(self):
        super().setUp()
        self.mine = self.note("CLAUDE.md", "mine, old " + TEXT)
        self.prompt()
        self.write(self.mine, "mine, new " + TEXT)
        self.prompt()

    def assertRefused(self, typed, where):
        self.assertIn(typed.encode(), self.notes("restore", typed, cwd=where, fails=True))
        self.assertTrue(self.read(self.mine).startswith(b"mine, new"))

    def test_a_file_that_is_there_but_is_not_kept(self):
        self.project_note("backend/CLAUDE.md", "backend")
        self.assertRefused("CLAUDE.md", os.path.join(self.project, "backend"))
        self.assertRefused("backend/CLAUDE.md", self.project)

    def test_a_path_that_means_a_place(self):
        os.makedirs(os.path.join(self.project, ".claude"))
        self.assertRefused(".claude/CLAUDE.md", self.project)
        self.assertRefused("./CLAUDE.md", self.project)
        self.assertRefused(os.path.join(self.project, "CLAUDE.md"), "/")
        self.assertRefused("~/CLAUDE.md", "/")

    def test_the_end_of_a_path_says_which_note_it_means(self):
        _, hint = self.notes("restore", "CLAUDE.md", "1", cwd="/", hint=True)
        self.assertIn(b"~/.claude/CLAUDE.md", hint)
        self.assertTrue(self.read(self.mine).startswith(b"mine, old"))


class NobodyThere(Home):
    """A job with `claude -p` gives its answer to a program. A text for Claude would become that answer."""

    def test_a_job_hears_nothing_and_the_loss_waits_for_a_person(self):
        path = self.note("rules/git.md")
        self.start()
        self.env["CLAUDE_CODE_SESSION_ATTENDED"] = "0"
        os.remove(path)
        for event in (self.stop, self.prompt, self.stop, self.start):
            self.assertSilent(event())
        self.env["CLAUDE_CODE_SESSION_ATTENDED"] = "1"
        answer = self.start()
        told = self.assertTells(answer, "git.md")
        self.type(told.commands[0])
        self.assertEqual(TEXT.encode(), self.read(path))

    def test_what_a_job_writes_is_kept(self):
        self.env["CLAUDE_CODE_SESSION_ATTENDED"] = "0"
        path = self.note("rules/git.md", "written by a job")
        self.stop()
        self.assertEqual(b"written by a job", self.notes("show", path))

    def test_without_that_word_from_claude_code_no_answer_can_be_spoiled(self):
        path = self.note("rules/git.md")
        self.start()
        del self.env["CLAUDE_CODE_SESSION_ATTENDED"]
        os.remove(path)
        self.assertIn("git.md is gone", self.stop().person)
        self.assertSilent(self.prompt())


class PastTheQuestion(unittest.TestCase):
    def test_the_skill_reads_and_writes_no_text_without_asking(self):
        with open(os.path.join(PART, "skills", "notes", "SKILL.md"), encoding="utf-8") as file:
            [allowed] = [line for line in file if line.startswith("allowed-tools:")]
        for command in ("show", "restore", "undo", "notes\" *"):
            self.assertNotIn(command, allowed)


class Meanwhile(Home):
    """What changes while a big folder goes back."""

    def restore_and_then(self, folder, change):
        """Put 1,500 notes back, and change the last one as soon as some are back. Return what the command said."""
        paths = [self.write(os.path.join(folder, "%04d.md" % number), "%d %s" % (number, TEXT)) for number in range(1500)]
        self.start()
        for path in paths:
            self.write(path, "new " + self.read(path).decode())
        self.stop()
        process = subprocess.Popen([NOTES, "restore", folder, "1"], env=self.env, cwd="/",
                                   stdout=subprocess.PIPE, stderr=subprocess.PIPE, start_new_session=True)
        ended = time.monotonic() + 20
        while self.read(paths[100]).startswith(b"new") and time.monotonic() < ended:
            pass
        change(paths[-1])
        return paths[-1], b"".join(process.communicate(timeout=20))

    def test_a_note_that_is_saved(self):
        path, _ = self.restore_and_then(os.path.join(self.claude, "rules"), lambda path: self.write(path, "written meanwhile"))
        self.assertIn(b"written meanwhile", self.read(path) + self.kept_texts())

    def test_a_note_that_becomes_a_link_out_of_the_project(self):
        zshrc = self.write(os.path.join(self.home, ".zshrc"), "export EDITOR=vim\n")

        def swap(path):
            os.symlink(zshrc, path + ".new")
            os.replace(path + ".new", path)
        _, said = self.restore_and_then(os.path.join(self.project, ".claude", "rules"), swap)
        self.assertEqual(b"export EDITOR=vim\n", self.read(zshrc))
        self.assertIn(b"1,499 of 1,500 notes are back", said)
        self.assertIn(b"left alone", said)


# Runs the program. Once it is about to put notes back, it counts its calls to the system, and before one of them a link takes the place of a folder.
SWAP_AT = '''
import os, sys
point, folder, outside = int(sys.argv[1]), sys.argv[2], sys.argv[3]
sys.argv = sys.argv[4:]
calls = None

def count(frame, event, called):
    global calls
    if event == "call" and frame.f_code.co_name == "as_of":
        calls = 0
    if calls is not None and event == "c_call" and called.__module__ in ("posix", "io", "_io") and called.__name__ != "fspath":
        if calls == point:
            if os.path.isdir(folder):
                os.rename(folder, folder + " aside")
            os.symlink(outside, folder)
        calls += 1

with open(sys.argv[0], encoding="utf-8") as file:
    code = compile(file.read(), sys.argv[0], "exec")
sys.setprofile(count)
exec(code, {"__name__": "__main__", "__file__": sys.argv[0]})
'''


class SwappedOnTheWay(Home):
    """Another program puts a link out of the project in the place of a folder, at every single point of a restore."""

    def setUp(self):
        super().setUp()
        self.path = self.project_note(".claude/rules/git.md", "old")
        self.start()
        self.write(self.path, "new")
        self.stop()
        self.outside = os.path.join(self.root, "outside")
        self.write(os.path.join(self.outside, "git.md"), "of somebody else")
        os.makedirs(os.path.join(self.outside, "rules"))

    def restore_and_swap_at(self, point, folder):
        """Return whether the note is back, or None if the end came before this point."""
        code, said, errors = run([sys.executable, "-c", SWAP_AT, str(point), folder, self.outside, NOTES, "restore", self.path, "1"], self.env, "/")
        if not os.path.islink(folder):
            return None
        self.assertNotIn(b"Traceback", errors)
        self.assertIn(b"git.md", said + errors)
        self.assertEqual(b"of somebody else", self.read(os.path.join(self.outside, "git.md")), point)
        self.assertEqual((["git.md", "rules"], []), (sorted(os.listdir(self.outside)), os.listdir(os.path.join(self.outside, "rules"))), point)
        os.remove(folder)
        return code == 0

    def test_the_folder_of_the_note(self):
        folder, point, back = os.path.dirname(self.path), 0, True
        outcomes = set()
        while back is not None:
            back = self.restore_and_swap_at(point, folder)
            if back is not None:
                os.rename(folder + " aside", folder)
                outcomes.add(back)
            self.assertEqual(["git.md"], os.listdir(folder), point)
            self.assertEqual(b"new" if back is False else b"old", self.read(self.path), point)
            self.write(self.path, "new")
            point += 1
        self.assertEqual({True, False}, outcomes)

    def test_below_a_folder_that_may_not_be_listed(self):
        os.remove(self.path)
        os.chmod(self.project, 0o311)
        self.notes("restore", self.path, "1")
        self.assertEqual(b"old", self.read(self.path))

    def test_a_folder_above_one_that_is_made_again(self):
        folder, point, back = os.path.join(self.project, ".claude"), 0, True
        while back is not None:
            shutil.rmtree(folder)
            back = self.restore_and_swap_at(point, folder)
            if back is not None:
                os.rename(folder + " aside", folder) if os.path.isdir(folder + " aside") else os.makedirs(folder)
            names = [name for _, _, names in os.walk(folder) for name in names]
            self.assertEqual([] if back is False else ["git.md"], names, point)
            point += 1


if __name__ == "__main__":
    unittest.main()
