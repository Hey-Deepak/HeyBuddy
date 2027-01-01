"""What Claude needs to put a note back comes with the person's next message, and nobody sees it."""

import os
import shutil
import unittest

from home import PART, TEXT, Home, own


class TheNextMessage(Home):
    def setUp(self):
        super().setUp()
        self.path = self.note("rules/git.md")
        self.note("CLAUDE.md", "still here")
        self.start()

    def lose(self, path=None):
        os.remove(path or self.path)
        answer = self.stop()
        self.assertIn("is gone", answer.person)
        return answer

    def go_to(self, name, project=None):
        """The window in which the next things happen."""
        self.session = name
        if project:
            self.project = self.env["CLAUDE_PROJECT_DIR"] = project

    def assertHandsOver(self, name="git.md"):
        told = self.prompt()
        self.assertEqual("", told.person)
        self.assertIn(name, told.claude)
        self.assertEqual(1, len(told.commands))
        return told

    def test_the_text_says_who_decides(self):
        self.lose()
        told = self.assertHandsOver()
        self.assertIn("The person has read", told.claude)
        self.assertIn("do not mention", told.claude)
        self.assertNotIn("?", told.claude)
        self.type(told.commands[0])
        self.assertEqual(TEXT.encode(), self.read(self.path))

    def test_it_comes_once(self):
        self.lose()
        self.assertHandsOver()
        for event in (self.prompt, self.stop, self.prompt, self.start, self.prompt):
            self.assertSilent(event())

    def test_after_a_restart_or_clear(self):
        for name in ("2", "3"):
            self.note("rules/git.md")
            self.prompt()
            self.lose()
            self.go_to(name)
            self.assertSilent(self.start())
            self.assertSilent(self.start())
            self.assertHandsOver()
            self.assertSilent(self.prompt())

    def test_what_a_session_start_told(self):
        os.remove(self.path)
        self.go_to("2")
        self.assertIn("git.md is gone", self.start().person)
        self.assertHandsOver()

    def test_another_window_of_the_project_does_not_take_it_away(self):
        self.lose()
        self.go_to("2")
        self.assertSilent(self.start())
        self.assertHandsOver()
        self.assertSilent(self.prompt())
        self.go_to("3")
        self.assertSilent(self.start())
        self.assertSilent(self.prompt())
        self.go_to("1")
        self.assertHandsOver()
        for name in ("1", "2", "3"):
            self.go_to(name)
            self.assertSilent(self.prompt())

    def test_put_it_back_means_the_line_in_this_window(self):
        """Nobody answered the line in window 1. Then window 2 tells of something else, at its start or after a turn."""
        other, third = self.note("rules/other.md", own("other")), self.note("rules/third.md", own("third"))
        self.prompt()
        self.lose()
        os.remove(other)
        self.go_to("2")
        self.assertIn("other.md is gone", self.start().person)
        self.assertNotIn("git.md", self.assertHandsOver("other.md").claude)
        self.lose(third)
        self.assertNotIn("other.md", self.assertHandsOver("third.md").claude)
        self.go_to("1")
        self.assertNotIn("other.md", self.assertHandsOver().claude)

    def test_a_window_that_was_open_before_does_not_hear_of_a_line_it_never_showed(self):
        for source in ("startup", "compact"):
            self.note("rules/git.md")
            self.go_to("2")
            self.start(), self.prompt()
            self.go_to("1")
            self.lose()
            self.go_to("2")
            if source == "compact":
                self.source = source
                self.start()
            self.assertSilent(self.prompt())
            self.go_to("1")
            self.assertHandsOver()

    def test_clear_after_lines_in_two_windows(self):
        other = self.note("rules/other.md", own("other"))
        self.prompt()
        self.lose()
        self.go_to("2")
        self.start()
        self.lose(other)
        for source in ("clear", "resume"):
            self.go_to("2 " + source)
            self.source = source
            self.assertSilent(self.start())
        told = self.assertHandsOver("other.md")
        self.assertNotIn("git.md", told.claude)
        self.type(told.commands[0])
        self.assertEqual((False, True), (os.path.exists(self.path), os.path.exists(other)))

    def test_a_window_of_another_project_hears_nothing(self):
        here, other = self.project, os.path.join(self.root, "another project")
        os.makedirs(other)
        self.lose()
        self.go_to("2", other)
        self.assertSilent(self.start())
        self.assertSilent(self.prompt())
        self.go_to("1", here)
        self.assertHandsOver()

    def test_a_job_does_not_take_it_away(self):
        self.lose()
        for attended in ("0", None):
            self.go_to("a job")
            if attended:
                self.env["CLAUDE_CODE_SESSION_ATTENDED"] = attended
            else:
                del self.env["CLAUDE_CODE_SESSION_ATTENDED"]
            self.assertSilent(self.start())
            self.assertSilent(self.prompt())
        self.env["CLAUDE_CODE_SESSION_ATTENDED"] = "1"
        for name in ("2", "1"):
            self.go_to(name)
            self.assertSilent(self.start())
            self.assertHandsOver()

    def test_two_lines_before_the_next_message(self):
        other = self.note("rules/other.md", own("other"))
        self.prompt()
        self.lose()
        self.lose(other)
        told = self.prompt()
        self.assertEqual(2, len(told.commands))
        self.assertLess(told.claude.index("git.md"), told.claude.index("other.md"))
        self.assertEqual(1, told.claude.count("do not mention"))
        self.assertLess(told.claude.index("Only if they ask for this one"), told.claude.index("other.md"))
        self.assertLess(told.claude.index("other.md"), told.claude.index("\"Put it back\" means this"))
        self.type(told.commands[1])
        self.assertEqual((False, True), (os.path.exists(self.path), os.path.exists(other)))
        self.assertSilent(self.prompt())

    def test_the_command_is_the_one_of_the_part_as_it_is_now(self):
        """An update puts the part into another folder."""
        part = os.path.join(self.root, "1.1.0")
        shutil.copytree(PART, part)
        self.lose()
        [command] = self.hook("UserPromptSubmit", part).commands
        self.assertIn("/1.1.0/bin/notes' undo ", command)
        self.type(command)
        self.assertEqual(TEXT.encode(), self.read(self.path))


if __name__ == "__main__":
    unittest.main()
