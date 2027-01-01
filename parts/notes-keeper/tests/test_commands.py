"""notes status, notes log, notes show, notes restore."""

import os
import re
import shlex
import shutil
import signal
import stat
import subprocess
import time
import unittest

from home import NOTES, PART, TEXT, Home, own


class Status(Home):
    def test_it_says_that_nothing_is_kept_yet(self):
        self.assertIn(b"no history yet", self.notes("status", fails=True))

    def test_it_says_how_many_notes_are_kept_and_when_it_last_looked(self):
        self.note("rules/a.md")
        self.note("rules/b.md")
        self.prompt()
        self.note("rules/b.md", "changed")
        self.prompt()
        said = self.notes("status").decode()
        self.assertIn("2 notes", said)
        self.assertIn("3 versions", said)
        self.assertIn(time.strftime("%Y-%m-%d"), said)
        self.assertIn("~/.claude", said)
        self.assertIn(self.project, said)
        self.assertRegex(said, r"~/.local/state/notes-keeper, \d+ KB")

    def test_a_note_that_is_gone_is_not_counted_as_kept(self):
        path = self.note("rules/a.md")
        self.note("rules/b.md")
        self.prompt()
        os.remove(path)
        self.stop()
        self.assertIn(b"1 note,", self.notes("status"))

    def test_a_first_look_that_was_killed_is_no_history_yet(self):
        os.makedirs(self.history)
        self.write(os.path.join(self.history, "history.db"), "")
        self.assertIn(b"no history yet", self.notes("status", fails=True))

    def test_reading_works_where_nothing_may_be_written(self):
        path = self.note("rules/a.md", "one")
        self.prompt()
        os.chmod(os.path.join(self.history, "history.db"), 0o400)
        os.chmod(self.history, 0o500)
        self.assertIn(b"1 note,", self.notes("status"))
        self.assertIn(b"a.md", self.notes("log"))
        self.assertEqual(b"one", self.notes("show", path))

    def test_it_does_not_look_by_itself(self):
        self.note("rules/a.md")
        self.prompt()
        self.note("rules/b.md")
        self.assertIn(b"1 note,", self.notes("status"))

    def test_no_notes_is_not_the_same_as_not_looked(self):
        self.prompt()
        said = self.notes("status").decode()
        self.assertIn("0 notes", said)
        self.assertIn("~/.claude", said)


class Log(Home):
    def test_all_versions_of_a_note_newest_first(self):
        path = self.note("rules/a.md", TEXT)
        self.prompt()
        self.note("rules/a.md", TEXT * 2)
        self.prompt()
        os.remove(path)
        self.stop()
        numbers, lines = zip(*self.versions(path))
        self.assertEqual(("3", "2", "1"), numbers)
        self.assertIn(" gone", lines[0])
        self.assertNotIn("was gone", lines[0])
        self.notes("restore", path)
        self.assertIn("was gone", self.versions(path)[1][1])
        self.assertIn("2,000 bytes", lines[1])
        self.assertIn("1,000 bytes", lines[2])
        self.assertTrue(all(time.strftime("%Y-%m-%d") in line for line in lines))

    def test_without_a_name_it_lists_what_changed_everywhere(self):
        for number in range(30):
            self.note("rules/%d.md" % number, str(number))
        self.prompt()
        self.note("rules/7.md", "changed")
        self.project_note("CLAUDE.md", "new")
        self.prompt()
        lines = self.notes("log").decode().splitlines()
        self.assertTrue(any("~/.claude/rules/7.md" in line for line in lines[:2]), lines)
        self.assertTrue(any("my project/CLAUDE.md" in line for line in lines[:2]), lines)
        self.assertIn("30 notes", lines[2])
        self.assertLess(len(lines), 6)

    def test_a_folder_lists_what_changed_in_it(self):
        self.note("skills/one/a.md", "a")
        self.note("skills/one-more/b.md", "b")
        self.prompt()
        said = self.notes("log", os.path.join(self.claude, "skills", "one")).decode()
        self.assertIn("a.md", said)
        self.assertNotIn("b.md", said)

    def test_a_long_history_is_cut_off_with_a_word(self):
        path = self.note("rules/a.md", "0")
        for number in range(60):
            self.write(path, str(number))
            self.prompt()
        lines = self.notes("log").decode().splitlines()
        self.assertLess(len(lines), 55)
        self.assertIn("older", lines[-1])
        self.assertEqual(60, len(self.versions(path)))


class Show(Home):
    def test_the_text_is_printed_byte_for_byte(self):
        text = "Zeile eins\r\nZeile zwei\n\n  \U0001f5d2 kein Umbruch am Ende".encode() + b"\xff\xfe"
        path = self.note("rules/a.md", text)
        self.prompt()
        self.assertEqual(text, self.notes("show", path))

    def test_a_reader_that_stops_early_sees_no_error(self):
        path = self.note("rules/a.md", "x" * 1000000)
        self.prompt()
        self.assertEqual("x", self.type("%s show %s | head -c 1" % (shlex.quote(NOTES), shlex.quote(path))))

    def test_the_last_text_of_a_note_that_is_gone(self):
        path = self.note("rules/a.md", "the last text")
        self.prompt()
        os.remove(path)
        self.stop()
        self.assertEqual(b"the last text", self.notes("show", path))
        self.assertIn(b"gone", self.notes("show", path, "2", fails=True))

    def test_what_does_not_exist_is_said(self):
        path = self.note("rules/a.md")
        self.note("rules/b.md")
        self.prompt()
        self.assertIn(b"nothing.md", self.notes("show", "nothing.md", fails=True))
        self.assertIn(b"99", self.notes("show", path, "99", fails=True))
        self.assertIn(b"yesterday", self.notes("show", path, "yesterday", fails=True))
        self.assertIn(b"b.md", self.notes("show", os.path.dirname(path), fails=True))


class Names(Home):
    def test_a_note_can_be_named_by_the_end_of_its_path(self):
        self.note("rules/a.md", "a")
        self.project_note("CLAUDE.md", "ours")
        self.prompt()
        for typed, text in (("a.md", b"a"), ("rules/a.md", b"a"), ("CLAUDE.md", b"ours")):
            shown, hint = self.notes("show", typed, cwd="/", hint=True)
            self.assertEqual(text, shown)
            self.assertIn(typed.encode(), hint)
        self.assertEqual(b"a", self.notes("show", "~/.claude/rules/a.md", cwd="/"))

    def test_the_note_in_the_current_folder_comes_first(self):
        self.note("CLAUDE.md", "mine")
        self.project_note("CLAUDE.md", "ours")
        self.prompt()
        self.assertEqual(b"ours", self.notes("show", "CLAUDE.md", cwd=self.project))
        self.assertEqual(b"mine", self.notes("show", "CLAUDE.md", cwd=self.claude))

    def test_a_note_comes_before_a_folder_of_the_same_name(self):
        path = self.note("rules/git", "a note")
        self.prompt()
        os.remove(path)
        self.note("rules/git/inside.md", "in a folder")
        self.prompt()
        self.assertEqual(b"a note", self.notes("show", path))

    def test_a_path_through_a_link_leads_to_the_note(self):
        self.project_note("CLAUDE.md", "ours")
        self.note("CLAUDE.md", "mine")
        self.prompt()
        os.symlink(self.project, os.path.join(self.home, "shortcut"))
        self.assertEqual(b"ours", self.notes("show", os.path.join(self.home, "shortcut", "CLAUDE.md"), cwd="/"))

    def test_a_name_that_fits_two_notes_restores_none(self):
        paths = [self.note("CLAUDE.md", "one"), self.project_note("CLAUDE.md", "one")]
        self.prompt()
        for path in paths:
            self.write(path, "two")
        self.prompt()
        said = self.notes("restore", "CLAUDE.md", cwd="/", fails=True)
        self.assertIn(b"~/.claude/CLAUDE.md", said)
        self.assertIn(b"my project/CLAUDE.md", said)
        self.assertEqual([b"two", b"two"], [self.read(path) for path in paths])

    def test_the_readme_shows_the_same_help(self):
        with open(os.path.join(PART, "README.md"), encoding="utf-8") as file:
            readme = file.read()
        commands = [line.strip() for line in self.notes("help").decode().splitlines() if line.startswith("  notes ")]
        self.assertEqual(5, len(commands))
        for command in commands:
            self.assertIn("\n%s\n" % command, readme)

    def test_wrong_words_print_the_help(self):
        self.note("CLAUDE.md")
        self.prompt()
        for words in ((), ("help",), ("--help",), ("unknown",), ("show",), ("restore", "a", "1", "2"), ("restore", ""), ("log", "")):
            done = self.notes(*words, fails=words not in ((), ("help",), ("--help",)))
            self.assertIn(b"notes restore <file> [version]", done)


class Restore(Home):
    def test_the_version_before_the_last_change_comes_back(self):
        path = self.note("rules/a.md", "one")
        self.prompt()
        self.note("rules/a.md", "two")
        self.prompt()
        self.notes("restore", path)
        self.assertEqual(b"one", self.read(path))

    def test_the_same_again_without_a_version_does_not_bring_back_the_bad_text(self):
        path, other = self.note("rules/a.md", "good"), self.note("rules/b.md", "b")
        self.prompt()
        self.note("rules/a.md", "bad")
        self.prompt()
        for name in (path, path, os.path.dirname(path)):
            self.notes("restore", name)
            self.assertEqual(b"good", self.read(path))
        self.assertIn(b"already", self.notes("restore", path))
        self.note("rules/a.md", "bad again")
        self.notes("restore", path)
        self.assertEqual([b"good", b"b"], [self.read(path), self.read(other)])

    def test_a_restore_that_was_cut_off_is_told(self):
        paths = [self.note("rules/%04d.md" % number, own(number)) for number in range(1500)]
        self.start()
        shutil.rmtree(os.path.dirname(paths[0]))
        self.stop()
        [command] = self.prompt().commands
        self.assertEqual("", self.stop().person)
        process = subprocess.Popen([NOTES, *shlex.split(command)[1:]], env=self.env, cwd="/", start_new_session=True,
                                   stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        while not os.path.exists(paths[300]):
            self.assertIsNone(process.poll())
        os.killpg(process.pid, signal.SIGKILL)
        process.wait()
        answer = self.start()
        self.assertRegex(answer.person, r"1,[01]\d\d notes in ~/.claude/rules are gone")
        self.type(self.prompt().commands[0])
        self.assertTrue(all(map(os.path.exists, paths)))
        self.assertSilent(self.stop())

    def test_a_note_that_is_gone_comes_back_without_a_version(self):
        path = self.note("rules/a.md", "one")
        self.prompt()
        os.remove(path)
        self.notes("restore", path)
        self.assertEqual(b"one", self.read(path))

    def test_what_is_there_now_is_kept_first(self):
        path = self.note("rules/a.md", "one")
        self.prompt()
        self.note("rules/a.md", "never seen by any look")
        said = self.notes("restore", path, "1").decode()
        self.assertEqual(b"one", self.read(path))
        before = re.search(r"kept as version (\d+)", said).group(1)
        self.assertEqual(b"never seen by any look", self.notes("show", path, before))
        self.notes("restore", path, before)
        self.assertEqual(b"never seen by any look", self.read(path))

    def test_even_what_is_no_note_is_kept_first(self):
        path = self.note("rules/a.md", "one")
        self.prompt()
        for text in (b"\x00 a picture", b"x" * (1024 * 1024 + 1)):
            self.write(path, text)
            said = self.notes("restore", path, "1").decode()
            self.assertEqual(b"one", self.read(path))
            before = re.search(r"kept as version (\d+)", said).group(1)
            self.assertEqual(text, self.notes("show", path, before))

    def test_text_and_permissions_are_the_old_ones(self):
        text = b"\xef\xbb\xbfeins\r\nzwei\n\xff"
        for mode in (0o600, 0o444, 0o755):
            path = self.note("rules/%o.md" % mode, text, mode)
            self.prompt()
            os.remove(path)
            self.notes("restore", path)
            self.assertEqual(text, self.read(path))
            self.assertEqual(mode, stat.S_IMODE(os.stat(path).st_mode))

    def test_permissions_that_changed_later_are_known_too(self):
        path = self.note("rules/a.md", "one", 0o644)
        self.prompt()
        os.chmod(path, 0o600)
        self.prompt()
        os.remove(path)
        self.notes("restore", path)
        self.assertEqual(0o600, stat.S_IMODE(os.stat(path).st_mode))
        self.notes("restore", path, "1")
        self.assertEqual(0o644, stat.S_IMODE(os.stat(path).st_mode))

    def test_a_folder_that_no_longer_exists_is_made_again(self):
        path = self.project_note(".claude/skills/a/deep/SKILL.md", "one")
        self.prompt()
        shutil.rmtree(self.project)
        self.notes("restore", path, cwd="/")
        self.assertEqual(b"one", self.read(path))

    def test_a_folder_goes_back_to_a_version_and_nothing_is_deleted(self):
        one, two = self.note("rules/one.md", "one"), self.note("rules/two.md", "two")
        self.note("rules/same.md", "the same all the time")
        self.prompt()
        self.note("rules/one.md", "changed")
        os.remove(two)
        new = self.note("rules/new.md", "new")
        other = self.note("agents/other.md", "other")
        self.stop()
        said = self.notes("restore", os.path.join(self.claude, "rules"), "1").decode()
        self.assertEqual([b"one", b"two", b"new", b"other"], [self.read(path) for path in (one, two, new, other)])
        self.assertIn("2 notes", said)
        before = re.search(r"kept as version (\d+)", said).group(1)
        self.assertEqual(b"changed", self.notes("show", one, before))

    def test_a_folder_does_not_bring_back_the_worktrees_in_it(self):
        ours = [self.project_note(name, name + TEXT) for name in (".claude/rules/a.md", ".claude/skills/a/SKILL.md", "CLAUDE.md")]
        self.prompt()
        project, worktree = self.project, os.path.join(self.project, ".claude", "worktrees", "one")
        theirs = self.write(os.path.join(worktree, ".claude", "rules", "b.md"), "theirs")
        self.env["CLAUDE_PROJECT_DIR"] = worktree
        self.prompt()
        self.env["CLAUDE_PROJECT_DIR"] = project
        shutil.rmtree(worktree)
        for path in ours:
            os.remove(path)
        self.assertTells(self.stop(), "3 notes")
        self.notes("restore", project, "2")
        self.assertTrue(all(os.path.exists(path) for path in ours))
        self.assertFalse(os.path.exists(worktree))
        self.notes("restore", worktree)
        self.assertEqual(b"theirs", self.read(theirs))

    def test_a_folder_with_several_projects_comes_back_as_a_whole(self):
        paths = []
        for name in ("one", "two"):
            self.env["CLAUDE_PROJECT_DIR"] = os.path.join(self.root, "code", name)
            paths.append(self.write(os.path.join(self.root, "code", name, "CLAUDE.md"), name))
            self.prompt()
        shutil.rmtree(os.path.join(self.root, "code"))
        self.notes("restore", os.path.join(self.root, "code"), cwd="/")
        self.assertEqual([b"one", b"two"], [self.read(path) for path in paths])

    def test_a_link_stays_a_link(self):
        target = self.write(os.path.join(self.home, "dotfiles", "CLAUDE.md"), "one")
        link = os.path.join(self.claude, "CLAUDE.md")
        os.symlink(target, link)
        self.prompt()
        self.write(target, "two")
        self.notes("restore", link, "1")
        self.assertTrue(os.path.islink(link))
        self.assertEqual(b"one", self.read(target))

    def test_a_link_that_now_leads_to_a_key_is_left_alone(self):
        path = self.note("rules/a.md", "one")
        self.prompt()
        os.remove(path)
        secret = self.write(os.path.join(self.home, ".ssh", "id_ed25519"), "never keep this")
        os.symlink(secret, path)
        self.notes("restore", path, "1", fails=True)
        self.assertEqual(b"never keep this", self.read(secret))
        self.assertNeverKept(b"never keep this")

    def test_a_link_that_now_leads_to_a_folder_is_left_alone(self):
        path = self.note("rules/a.md", "one")
        self.prompt()
        os.remove(path)
        letters = os.path.dirname(self.write(os.path.join(self.home, "letters", "mum.txt"), "Dear Mum"))
        os.symlink(letters, path)
        self.assertIn(b"~/letters", self.notes("restore", path, "1", fails=True))
        self.assertEqual(["mum.txt"], os.listdir(letters))
        self.assertTrue(os.path.islink(path))

    def test_the_same_again_changes_nothing(self):
        path = self.note("rules/a.md", "one")
        self.prompt()
        os.remove(path)
        self.stop()
        self.notes("restore", path, "1")
        versions = self.versions(path)
        self.assertIn(b"already", self.notes("restore", path, "1"))
        self.assertEqual(versions, self.versions(path))

    def test_it_never_deletes_a_note(self):
        path = self.note("rules/a.md", "one")
        self.note("rules/b.md", "b")
        self.prompt()
        os.remove(path)
        self.stop()
        self.note("rules/a.md", "two")
        self.prompt()
        self.notes("restore", path, "2", fails=True)
        self.notes("restore", path, fails=True)
        self.assertEqual(b"two", self.read(path))

    def test_only_one_version_is_nothing_to_go_back_to(self):
        path = self.note("rules/a.md", "one")
        self.prompt()
        self.notes("restore", path, fails=True)
        self.notes("restore", path, "7", fails=True)
        self.assertEqual(b"one", self.read(path))

    def test_a_failed_restore_says_so_and_leaves_nothing_behind(self):
        if os.geteuid() == 0:
            self.skipTest("the superuser may write everywhere")
        path = self.note("rules/a.md", "one")
        self.prompt()
        self.note("rules/a.md", "two")
        os.chmod(os.path.dirname(path), 0o555)
        self.assertIn(b"Permission denied: ~/.claude/rules", self.notes("restore", path, "1", fails=True))
        self.assertEqual(b"two", self.read(path))
        self.assertEqual(["a.md"], os.listdir(os.path.dirname(path)))
        os.chmod(os.path.dirname(path), 0o755)
        os.chmod(path, 0)
        self.assertIn(b"a.md", self.notes("restore", path, "1", fails=True))
        os.chmod(path, 0o644)
        self.assertEqual(b"two", self.read(path))

    def test_twice_behind_a_link(self):
        real = os.path.join(self.home, ".dotfiles", "rules")
        os.makedirs(real)
        os.symlink(real, os.path.join(self.claude, "rules"))
        for text in ("one", "two"):
            path = self.note("rules/a.md", text)
            self.prompt()
        for version, text in (("1", b"one"), ("2", b"two")):
            self.notes("restore", path, version)
            self.assertEqual(text, self.read(os.path.join(real, "a.md")))

    def test_a_folder_that_comes_back_only_in_part(self):
        if os.geteuid() == 0:
            self.skipTest("the superuser may write everywhere")
        first, closed = self.note("rules/a/1.md", TEXT), self.note("rules/b/2.md", TEXT * 2)
        self.prompt()
        self.note("rules/a/1.md", TEXT * 3)
        self.note("rules/b/2.md", TEXT * 5)
        self.stop()
        os.chmod(os.path.dirname(closed), 0o555)
        said = self.notes("restore", os.path.join(self.claude, "rules"), "1", fails=True)
        self.assertIn(b"1 of 2 notes", said)
        self.assertIn(b"Permission denied: ~/.claude/rules/b", said)
        self.assertEqual([TEXT.encode(), (TEXT * 5).encode()], [self.read(first), self.read(closed)])
        self.assertSilent(self.stop())

    def test_a_folder_is_not_moved_over_an_older_one(self):
        path = self.note("rules/a.md", "one")
        self.prompt()
        os.remove(path)
        self.note("rules/a.md/b.md", "in the way")
        self.note("rules/a.md.folder/b.md", "in the way the last time")
        self.assertIn(b"a.md", self.notes("restore", path, "1", fails=True))
        self.assertEqual(["a.md", "a.md.folder"], sorted(os.listdir(os.path.dirname(path))))
        self.assertEqual(b"in the way the last time", self.read(path + ".folder/b.md"))

    def test_it_works_before_the_folder_was_looked_at_again(self):
        path = self.note("rules/a.md", "one")
        self.prompt()
        os.remove(path)
        self.note("rules/a.md/b.md", "in the way")
        self.notes("restore", path)
        self.assertEqual(b"one", self.read(path))
        self.assertEqual(b"in the way", self.read(path + ".folder/b.md"))


if __name__ == "__main__":
    unittest.main()
