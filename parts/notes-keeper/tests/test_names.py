"""Every name a file can have, in every shell: a printed command works exactly as printed."""

import os
import shutil
import unicodedata
import unittest

from home import Home

NAMES = [
    "with a space.md", " space first.md", "it's.md", '"quoted".md', "ümläut.md",
    unicodedata.normalize("NFD", "zerlegt ü.md"), "emoji \U0001f5d2\ufe0f \U0001f469\u200d\U0001f469\u200d\U0001f467.md",
    "two\nlines.md", "line break last\n", "-rf.md",
    "--help", "back\\slash\\n.md", "$HOME `date` $(date).md", "*.md", "tab\there.md",
    "semi;colon&amp|pipe.md", "#hash.md", "%20.md", "bell\x07.md", "~.md",
    "!history!.md", "right\u202eto left.md", "wide\u00a0space.md", "new \U0001fae8.md", "{a,b}[c]?.md",
]
SHELLS = [shell for shell in ("/bin/sh", "/bin/bash", "/bin/zsh", "/bin/dash") if os.path.exists(shell)]


class Names(Home):
    def keep(self, paths):
        """Notes with their own path as text, so that no two are the same."""
        for path in paths:
            self.write(path, path.encode("utf-8", "surrogateescape"))
        self.note("CLAUDE.md", "still here")
        self.prompt()
        return paths

    def assertCommandsWork(self, paths):
        """Delete the notes, and type each printed command in every shell this computer has."""
        for path in paths:
            os.remove(path)
        self.stop()
        [command] = self.prompt().commands
        for shell in SHELLS:
            for path in filter(os.path.exists, paths):
                os.remove(path)
            self.type(command, shell)
            for path in paths:
                self.assertEqual(path.encode("utf-8", "surrogateescape"), self.read(path))

    def test_the_commands_work_with_every_name(self):
        self.note("rules/stays.md", "so that the folder is not empty")
        for some in (NAMES[:10], NAMES[10:20], NAMES[20:]):
            self.assertCommandsWork(self.keep([os.path.join(self.claude, "rules", name) for name in some]))

    def test_the_commands_work_with_every_folder_name(self):
        self.note("skills/stays/SKILL.md", "so that the folder is not empty")
        for some in (NAMES[:10], NAMES[10:20], NAMES[20:]):
            self.assertCommandsWork(self.keep([os.path.join(self.claude, "skills", name, "SKILL.md") for name in some]))

    def test_a_folder_with_a_line_break_comes_back_with_one_command(self):
        folder = os.path.join(self.claude, "skills", "two\nlines")
        paths = self.keep([os.path.join(folder, "%d.md" % number) for number in range(15)])
        shutil.rmtree(folder)
        self.stop()
        [command] = self.prompt().commands
        self.type(command)
        for path in paths:
            self.assertEqual(path.encode(), self.read(path))

    def test_a_name_that_is_no_valid_text(self):
        path = os.path.join(self.claude, "rules", os.fsdecode(b"\xff\xfe.md"))
        try:
            self.keep([path])
        except OSError:
            self.skipTest("this file system refuses such names")
        self.assertCommandsWork([path])

    def test_two_names_that_print_almost_alike(self):
        self.note("rules/stays.md", "so that the folder is not empty")
        self.assertCommandsWork(self.keep([os.path.join(self.claude, "rules", name) for name in ("a\nb.md", "a\\nb.md")]))

    def test_every_name_can_be_typed_by_hand(self):
        folder = os.path.join(self.claude, "rules")
        for name in NAMES:
            self.write(os.path.join(folder, name), name)
        self.prompt()
        for name in NAMES:
            for typed, where in ((os.path.join(folder, name), "/"), (name, folder)):
                self.assertEqual(name.encode(), self.notes("show", typed, cwd=where), (typed, where))
            self.assertEqual(name.encode(), self.notes("show", name, cwd="/", hint=True)[0], name)

    def test_every_name_can_be_copied_from_the_log(self):
        names = [*NAMES, "a\nb.md", "a\\nb.md"]
        for number, name in enumerate(names, 1):
            self.note("rules/" + name, name)
            if number % 9 == 0:
                self.prompt()
        printed = [line[41:] for line in self.notes("log").decode().splitlines()]
        self.assertEqual(sorted(name.encode() for name in names), sorted(self.notes("show", path, cwd="/") for path in printed))

    def test_an_umlaut_can_be_typed_in_both_ways(self):
        for name, written, typed in (("rücksicht.md", "NFC", "NFD"), ("vorläufig.md", "NFD", "NFC")):
            self.note("rules/" + unicodedata.normalize(written, name), name)
            self.prompt()
            path = os.path.join(self.claude, "rules", unicodedata.normalize(typed, name))
            self.assertEqual(name.encode(), self.notes("show", path))


if __name__ == "__main__":
    unittest.main()
