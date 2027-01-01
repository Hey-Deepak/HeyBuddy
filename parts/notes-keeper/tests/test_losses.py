"""When a note counts as lost, who is told, and how often."""

import os
import shutil
import threading
import time
import unittest

from home import TEXT, Answer, Home, own

HALF = TEXT[:480]  # of 25 lines, 12 are left


class OneNote(Home):
    def setUp(self):
        super().setUp()
        self.path = self.note("rules/git.md")
        self.other = self.note("rules/other.md", "Another note.\n")
        self.prompt()

    def test_a_note_that_is_gone_is_told_and_comes_back(self):
        os.remove(self.path)
        answer = self.stop()
        told = self.assertTells(answer, "~/.claude/rules/git.md", "gone")
        self.assertIn('Say "put it back"', answer.person)
        self.assertIn("Do not write the text yourself", told.claude)
        [command] = told.commands
        self.type(command)
        self.assertEqual(TEXT.encode(), self.read(self.path))
        self.assertSilent(self.stop())

    def test_a_note_cut_to_less_than_half_is_told_and_comes_back(self):
        self.note("rules/git.md", HALF)
        answer = self.stop()
        told = self.assertTells(answer, "~/.claude/rules/git.md was cut to about half")
        [command] = told.commands
        self.type(command)
        self.assertEqual(TEXT.encode(), self.read(self.path))
        self.assertSilent(self.stop())

    def test_a_note_that_lost_less_than_half_is_no_loss(self):
        self.note("rules/git.md", TEXT[:520])
        self.assertSilent(self.stop())

    def test_an_emptied_note_is_told(self):
        self.note("rules/git.md", "")
        self.assertTells(self.stop(), "~/.claude/rules/git.md")

    def test_a_note_written_anew_is_one_line_and_no_question(self):
        for text in (own("new")[:1000], own("newer") * 2):
            old = self.read(self.path)
            self.note("rules/git.md", text)
            answer = self.stop()
            self.assertEqual("notes-keeper: ~/.claude/rules/git.md was mostly rewritten. The old text is kept.", answer.person)
            self.assertEqual(1, len(self.prompt().commands))
            self.assertSilent(self.stop())
            [_, before, *_] = self.versions(self.path)
            self.assertEqual(old, self.notes("show", self.path, before[0]))

    def test_a_stub_that_is_filled_or_a_sentence_that_is_corrected(self):
        for text in ("Not yet written.\n", "Always answer in English, and as short as you can.\n", "Always answer in German, and as short as you can.\n", TEXT):
            self.note("rules/other.md", text)
            self.assertSilent(self.stop())

    def test_a_renamed_or_moved_note_is_no_loss(self):
        for new in ("rules/renamed.md", "skills/git/SKILL.md", "rules/deep/down/git.md"):
            new = os.path.join(self.claude, new)
            os.makedirs(os.path.dirname(new), exist_ok=True)
            os.rename(self.path, new)
            self.assertSilent(self.prompt())
            self.assertSilent(self.stop())
            self.path = new
        self.project_note("AGENTS.md", "so that the project is known")
        self.stop()
        os.rename(self.path, os.path.join(self.project, "CLAUDE.md"))
        self.assertSilent(self.stop())

    def test_a_cut_note_whose_text_is_still_in_another_note_is_no_loss(self):
        self.note("rules/copy.md")
        self.note("rules/git.md", "See copy.md\n")
        self.assertSilent(self.stop())

    def test_a_copy_that_was_there_before_hides_no_loss(self):
        self.note("rules/copy.md")
        self.stop()
        self.note("rules/git.md", "")
        self.assertSays(self.stop(), "but all of the missing text stands in ~/.claude/rules/copy.md.")
        self.note("rules/git.md")
        self.stop()
        os.remove(self.path)
        self.assertSays(self.stop(), "git.md is gone, but all of its text stands in ~/.claude/rules/copy.md.")

    def assertSays(self, answer, line):
        """The person reads a line and is asked nothing, because no text is missing."""
        self.assertTrue(answer.person.endswith(line), answer.person)
        self.assertEqual(1, len(self.prompt().commands))
        self.assertSilent(self.stop())
        self.assertSilent(self.start())

    def test_two_equal_notes_that_become_one(self):
        self.note("rules/same.md")
        self.stop()
        for name in ("git.md", "same.md"):
            os.remove(os.path.join(self.claude, "rules", name))
        self.note("rules/new.md", "# In one place\n" + TEXT)
        self.assertSilent(self.stop())

    def test_a_name_that_only_changed_its_capitals_is_no_loss(self):
        new = os.path.join(self.claude, "rules", "GIT.md")
        os.rename(self.path, new)
        if not os.path.exists(self.path):
            self.skipTest("here, these are two different names")
        self.write(new, TEXT + "And one line more.\n")
        self.assertSilent(self.stop())
        self.assertEqual((TEXT + "And one line more.\n").encode(), self.notes("show", new))

    def test_a_name_that_changed_its_capitals_while_the_note_was_cut(self):
        new = os.path.join(self.claude, "rules", "GIT.md")
        os.rename(self.path, new)
        self.write(new, "cut\n")
        answer = self.stop()
        told = self.assertTells(answer, "rules/git.md")
        self.type(told.commands[0])
        self.assertEqual(TEXT.encode(), self.read(self.path))
        self.assertSilent(self.stop())

    def test_a_name_that_changed_its_capitals_with_a_new_text(self):
        """The same file with a new text of the same size. That is no loss."""
        new = os.path.join(self.claude, "rules", "GIT.md")
        if not os.path.exists(new):
            self.skipTest("here, these are two files")
        os.rename(self.path, new)
        self.write(new, TEXT.replace("tests", "check"))
        self.assertSilent(self.stop())
        os.remove(new)
        self.assertTells(self.stop(), "rules/GIT.md is gone")

    def test_an_empty_note_that_is_gone_is_no_loss(self):
        empty = self.note("skills/a/__init__.py", "")
        self.prompt()
        os.remove(empty)
        self.assertSilent(self.stop())

    def test_a_note_that_grew_too_big_or_became_a_picture(self):
        self.note("rules/git.md", TEXT * 1100)
        self.assertSilent(self.stop())
        path = self.note("rules/list.txt")
        self.prompt()
        os.remove(path)
        self.assertTells(self.stop(), "~/.claude/rules/list.txt is gone")
        self.note("rules/git.md", b"\x00" * 5000)
        self.assertTells(self.stop(), "~/.claude/rules/git.md is no plain text any more")

    def test_each_loss_is_told_once(self):
        os.remove(self.path)
        self.assertTells(self.stop(), "git.md")
        self.assertSilent(self.stop())
        self.assertSilent(self.prompt())
        self.assertSilent(self.stop())
        self.assertSilent(self.start())
        self.env["CLAUDE_PROJECT_DIR"] = os.path.join(self.root, "another project")
        self.assertSilent(self.start())

    def test_a_cut_note_that_is_edited_later_is_not_told_again(self):
        self.note("rules/git.md", TEXT[:400])
        self.assertTells(self.stop(), "git.md")
        for text in (TEXT[:360] + "One line is new.\n", TEXT[:360] + "One line is newer.\n", TEXT[:280]):
            self.note("rules/git.md", text)
            self.assertSilent(self.prompt())
            self.assertSilent(self.stop())

    def test_a_note_that_came_back_and_is_gone_again_is_a_new_loss(self):
        os.remove(self.path)
        self.assertTells(self.stop(), "git.md")
        self.note("rules/git.md")
        self.assertSilent(self.stop())
        os.remove(self.path)
        self.assertTells(self.stop(), "git.md")

    def test_a_note_deleted_between_two_turns_is_told_after_the_next(self):
        self.stop()
        os.remove(self.path)
        self.assertSilent(self.prompt())
        self.assertTells(self.stop(), "git.md")
        self.assertSilent(self.stop())

    def test_a_loss_in_a_turn_that_was_killed_is_told_after_the_next(self):
        self.note("rules/git.md", "cut\n")
        self.assertSilent(self.prompt())
        answer = self.stop()
        told = self.assertTells(answer, "git.md")
        self.type(told.commands[0])
        self.assertEqual(TEXT.encode(), self.read(self.path))

    def test_a_loss_is_told_when_a_session_starts(self):
        self.stop()
        os.remove(self.path)
        answer = self.start()
        told = self.assertTells(answer, "~/.claude/rules/git.md", "gone")
        self.assertIn("Do not write the text yourself", told.claude)
        self.type(told.commands[0])
        self.assertEqual(TEXT.encode(), self.read(self.path))
        self.assertSilent(self.start())

    def test_the_newest_text_comes_back(self):
        self.stop()
        self.note("rules/git.md", TEXT + "Added by hand.\n")
        self.prompt()
        os.remove(self.path)
        self.stop()
        self.type(self.prompt().commands[0])
        self.assertEqual((TEXT + "Added by hand.\n").encode(), self.read(self.path))

    def test_a_note_cut_after_it_grew_by_hand_is_told(self):
        self.stop()
        self.note("rules/git.md", TEXT + own("one") + own("two"))
        self.prompt()
        self.note("rules/git.md", TEXT)
        self.stop()
        self.type(self.prompt().commands[0])
        self.assertEqual((TEXT + own("one") + own("two")).encode(), self.read(self.path))

    def test_a_note_cut_in_two_steps_is_told_although_another_session_kept_the_step_between(self):
        self.stop()
        self.note("rules/git.md", TEXT[:600])
        self.assertSilent(self.prompt())
        self.note("rules/git.md", TEXT[:400])
        answer = self.stop()
        told = self.assertTells(answer, "git.md was cut to about a third")
        self.type(told.commands[0])
        self.assertEqual(TEXT.encode(), self.read(self.path))

    def test_a_command_still_brings_back_the_lost_text_after_later_changes(self):
        self.note("rules/git.md", "cut\n")
        self.stop()
        [command] = self.prompt().commands
        self.note("rules/git.md", "cut, and something added\n")
        self.prompt()
        self.type(command)
        self.assertEqual(TEXT.encode(), self.read(self.path))
        self.type(command)
        self.assertEqual(TEXT.encode(), self.read(self.path))

    def test_an_older_short_text_put_back_on_purpose_is_no_loss(self):
        self.note("rules/other.md", TEXT)
        self.prompt()
        self.notes("restore", self.other, "1")
        self.assertEqual(b"Another note.\n", self.read(self.other))
        self.assertSilent(self.stop())

    def test_a_note_nobody_may_read_is_not_gone(self):
        if os.geteuid() == 0:
            self.skipTest("the superuser may read everything")
        os.chmod(self.path, 0)
        os.remove(self.other)
        answer = self.stop()
        told = self.assertTells(answer, "other.md")
        self.assertNotIn("git.md", told.claude)
        self.assertIn(b"~/.claude/rules/git.md", self.notes("status"))
        os.chmod(self.path, 0o644)
        os.remove(self.path)
        self.assertTells(self.stop(), "git.md")

    def test_the_notes_in_a_folder_nobody_may_read_are_not_gone(self):
        if os.geteuid() == 0:
            self.skipTest("the superuser may read everything")
        kept = self.note("CLAUDE.md", "one")
        os.chmod(os.path.dirname(self.path), 0)
        self.assertSilent(self.stop())
        self.assertEqual(b"one", self.notes("show", kept))
        self.assertIn(b"~/.claude/rules", self.notes("status"))

    def test_a_note_that_became_a_folder(self):
        os.remove(self.path)
        inside = self.note("rules/git.md/inside.md", "in the folder")
        answer = self.stop()
        told = self.assertTells(answer, "~/.claude/rules/git.md")
        said = self.type(told.commands[0])
        self.assertEqual(TEXT.encode(), self.read(self.path))
        self.assertIn("git.md.folder", said)
        self.assertEqual(b"in the folder", self.read(os.path.join(self.path + ".folder", "inside.md")))
        self.assertSilent(self.stop())
        self.assertEqual(b"in the folder", self.notes("show", inside))

    def test_a_link_whose_text_is_gone(self):
        target = self.write(os.path.join(self.home, "dotfiles", "team.md"), "from the team")
        link = os.path.join(self.claude, "rules", "team.md")
        os.symlink(target, link)
        self.prompt()
        shutil.rmtree(os.path.dirname(target))
        answer = self.stop()
        told = self.assertTells(answer, "~/.claude/rules/team.md")
        self.type(told.commands[0])
        self.assertTrue(os.path.islink(link))
        self.assertEqual(b"from the team", self.read(target))

    def test_a_file_an_editor_needs_for_a_moment_is_no_note(self):
        for name in ("git.md~", "#git.md#", ".#git.md", ".git.md.swp", "git.md.tmp", "git.md.tmp.4711.1700000000000"):
            path = self.note("rules/" + name, "half a no")
            self.prompt()
            os.remove(path)
            self.assertSilent(self.stop())

    def test_notes_of_another_project_are_not_gone(self):
        self.project_note("CLAUDE.md", TEXT)
        self.project_note(".claude/rules/a.md", TEXT + "a")
        self.prompt()
        self.env["CLAUDE_PROJECT_DIR"] = os.path.join(self.root, "another project")
        self.assertSilent(self.start())
        self.assertSilent(self.prompt())
        self.assertSilent(self.stop())

    def test_ones_own_notes_stay_ones_own_after_working_in_the_home_folder(self):
        path = self.note("CLAUDE.md", own("mine"))
        self.env["CLAUDE_PROJECT_DIR"] = self.home
        self.stop()
        self.env["CLAUDE_PROJECT_DIR"] = self.project
        os.remove(path)
        self.assertTells(self.stop(), "~/.claude/CLAUDE.md is gone")

    def test_other_files_in_claudes_folder_are_not_gone_after_working_there(self):
        self.env["CLAUDE_PROJECT_DIR"] = self.claude
        self.note("AGENTS.md")
        self.note(".claude/rules/a.md", TEXT + "a")
        self.prompt()
        self.env["CLAUDE_PROJECT_DIR"] = self.project
        self.assertSilent(self.stop())


class NothingLost(Home):
    """A week of ordinary work. Each line would be a false alarm."""

    LINES = ["Rule %d: %s\n" % (number, "x" * (30 + number)) for number in range(60)]

    def setUp(self):
        super().setUp()
        self.path = self.project_note("CLAUDE.md", "".join(self.LINES))
        self.start()

    def test_moved_to_the_other_place_claude_code_reads(self):
        os.makedirs(os.path.join(self.project, ".claude"))
        os.rename(self.path, os.path.join(self.project, ".claude", "CLAUDE.md"))
        self.assertSilent(self.stop())
        os.remove(os.path.join(self.project, ".claude", "CLAUDE.md"))
        self.assertTells(self.stop(), ".claude/CLAUDE.md")

    def test_renamed_and_changed_a_little(self):
        os.remove(self.path)
        self.project_note(".claude/rules/ours.md", "# Our rules\n" + "".join(self.LINES[1:]))
        self.assertSilent(self.stop())

    def test_split_into_several(self):
        self.write(self.path, "See .claude/rules\n")
        for part in range(3):
            self.project_note(".claude/rules/%d.md" % part, "".join(self.LINES[part * 20:part * 20 + 20]))
        self.assertSilent(self.stop())

    def test_a_part_stays_and_the_rest_moves(self):
        self.write(self.path, "".join(self.LINES[:20]))
        self.project_note(".claude/rules/more.md", "".join(self.LINES[20:]))
        self.assertSilent(self.stop())

    def test_only_written_in_another_way(self):
        self.write(self.path, "".join("%s%s\n" % (" " * 99, line) for line in self.LINES))
        self.assertSilent(self.stop())
        self.write(self.path, "".join(self.LINES))
        self.assertSilent(self.stop())

    def test_split_and_half_of_it_lost(self):
        self.write(self.path, "See .claude/rules\n")
        self.project_note(".claude/rules/0.md", "".join(self.LINES[:20]))
        self.assertTells(self.stop(), "CLAUDE.md")

    def test_what_a_skill_makes_for_itself_in_another_folder_for_claude_code(self):
        self.claude = self.env["CLAUDE_CONFIG_DIR"] = os.path.join(self.home, ".claude-work")
        log, skill = self.note("skills/sync/run.log", own("log")), self.note("skills/sync/SKILL.md", own("skill"))
        self.stop()
        os.remove(log)
        self.assertSilent(self.stop())
        os.remove(skill)
        self.assertTells(self.stop(), "SKILL.md is gone")

    def test_what_a_skill_makes_for_itself(self):
        for folder in (os.path.join(self.claude, "skills"), os.path.join(self.project, ".claude", "skills")):
            log = self.write(os.path.join(folder, "sync", "state", "run.log"), "yesterday " + TEXT)
            dist = [self.write(os.path.join(folder, "sync", "dist", "%d.js" % number), "%d %s" % (number, TEXT)) for number in range(4)]
            self.write(os.path.join(folder, "sync", "SKILL.md"), TEXT)
            self.prompt()
            self.write(log, "a new day\n")
            for path in dist:
                os.remove(path)
            self.assertSilent(self.stop())
            self.assertSilent(self.start())
            self.assertIn(b"yesterday", self.notes("show", log, "%d" % (int(self.versions(log)[0][0]) - 1)))
            self.notes("restore", dist[0])
            self.assertEqual(("0 " + TEXT).encode(), self.read(dist[0]))


class WhereItStands(Home):
    """Between a loss and a move: one line says how much of the text still stands, and where."""

    SHARED = "".join("Rule %02d for everybody: keep answers short, and name every file that you changed.\n" % number for number in range(20))

    def agent(self, name, own=16):
        return self.SHARED + "".join("Only {0} knows {1:02}, which {0} may not {0} change without {0}.\n".format(name, number) for number in range(own))

    def lines(self, first, last):
        return "".join("Rule %02d: keep this line, it matters.\n" % number for number in range(first, last))

    def setUp(self):
        super().setUp()
        self.note("CLAUDE.md", "still here")
        self.path = self.note("agents/payments.md", self.agent("payments"))
        self.start()

    def assertSays(self, answer, line):
        self.assertEqual("notes-keeper: " + line, answer.person)
        self.assertEqual(1, len(self.prompt().commands))
        self.assertSilent(self.stop())

    def test_deleted_while_another_is_written_from_the_same_template(self):
        os.remove(self.path)
        self.note("agents/shipping.md", self.agent("shipping"))
        answer = self.stop()
        told = self.assertTells(answer, "payments.md is gone, but 54% of its text stands in ~/.claude/agents/shipping.md too")
        self.type(told.commands[0])
        self.assertEqual(self.agent("payments").encode(), self.read(self.path))

    def test_deleted_while_another_is_renamed(self):
        omega = self.note("agents/omega.md", self.agent("omega"))
        self.stop()
        os.remove(self.path)
        os.rename(omega, os.path.join(self.claude, "agents", "zeta.md"))
        answer = self.stop()
        self.assertTells(answer, "payments.md is gone")
        self.assertNotIn("omega.md", answer.person)

    def test_three_become_one_and_lose_a_part(self):
        paths = [self.path] + [self.note("agents/%s.md" % name, self.agent(name)) for name in ("alpha", "beta")]
        self.stop()
        for path in paths:
            os.remove(path)
        self.note("agents/all.md", self.agent("alpha"))
        answer = self.stop()
        self.assertTells(answer, "payments.md", "beta.md")
        self.assertNotIn("alpha.md", answer.person)

    def test_less_than_half_is_not_worth_a_word(self):
        self.write(self.path, self.agent("payments", 60))
        self.stop()
        os.remove(self.path)
        self.note("agents/shipping.md", self.agent("shipping"))
        self.assertIn("payments.md is gone. Say", self.stop().person)

    def test_copied_in_one_turn_and_deleted_in_the_next(self):
        self.note("agents/money.md", self.agent("payments"))
        self.assertSilent(self.stop())
        os.remove(self.path)
        self.assertSays(self.stop(), "~/.claude/agents/payments.md is gone, but all of its text stands in ~/.claude/agents/money.md.")

    def test_copied_to_several_and_cut_in_the_next(self):
        path = self.note("rules/all.md", self.lines(0, 40))
        self.stop()
        for part in range(2):
            self.note("rules/%d.md" % part, self.lines(20 * part, 20 * part + 20))
        self.assertSilent(self.stop())
        self.write(path, "See the others.\n")
        self.assertSays(self.stop(), "~/.claude/rules/all.md was cut to a small part, but all of the missing text stands in other notes.")

    def test_copied_but_not_quite(self):
        path = self.note("rules/all.md", self.lines(0, 40))
        self.stop()
        self.note("rules/new.md", self.lines(1, 40))
        self.stop()
        os.remove(path)
        self.assertTells(self.stop(), "~/.claude/rules/all.md is gone, but 97% of its text stands in ~/.claude/rules/new.md too")

    def test_a_line_that_stands_everywhere_does_not_hide_the_place(self):
        self.note("rules/old.md", "model: sonnet\n")
        self.note("rules/all.md", "model: sonnet\n" + self.lines(0, 40))
        self.stop()
        os.remove(os.path.join(self.claude, "rules", "all.md"))
        self.note("rules/new.md", self.lines(0, 30))
        self.assertTells(self.stop(), "but 74% of its text stands in ~/.claude/rules/new.md too")

    def test_its_own_lines_do_not_count_as_found(self):
        path = self.note("rules/same.md", TEXT)
        self.stop()
        self.write(path, TEXT[:400])
        self.assertIn("was cut to about a third. Say", self.stop().person)

    def test_a_copy_in_a_project_that_was_never_seen_before(self):
        for first in (self.start, self.prompt):
            self.note("agents/payments.md", self.agent("payments"))
            self.stop()
            os.remove(self.path)
            self.env["CLAUDE_PROJECT_DIR"] = other = os.path.join(self.root, first.__name__)
            path = self.write(os.path.join(other, "CLAUDE.md"), self.agent("payments"))
            answer = first() if first == self.start else first() and self.start()
            self.assertSays(answer, "~/.claude/agents/payments.md is gone, but all of its text stands in %s." % path)
            os.remove(path)
            self.stop()

    def test_an_old_copy_that_was_changed_in_the_same_turn(self):
        copy = self.note("rules/copy.md", self.agent("payments"))
        self.stop()
        os.remove(self.path)
        self.write(copy, "One line more.\n" + self.agent("payments"))
        self.assertSays(self.stop(), "~/.claude/agents/payments.md is gone, but all of its text stands in ~/.claude/rules/copy.md.")

    def test_a_folder_that_was_copied_before(self):
        for number in range(3):
            self.note("skills/a/%d.md" % number, "%d %s" % (number, TEXT))
        self.stop()
        shutil.copytree(os.path.join(self.claude, "skills", "a"), os.path.join(self.claude, "skills", "b"))
        self.stop()
        shutil.rmtree(os.path.join(self.claude, "skills", "a"))
        self.assertSays(self.stop(), "3 notes in ~/.claude/skills/a are gone, but all of their text stands in other notes.")

    def test_three_that_were_copied_into_one(self):
        for number in range(3):
            self.note("skills/a/%d.md" % number, own(number))
        self.note("rules/all.md", "".join(map(own, range(3))))
        self.stop()
        shutil.rmtree(os.path.join(self.claude, "skills", "a"))
        self.assertSays(self.stop(), "3 notes in ~/.claude/skills/a are gone, but all of their text stands in ~/.claude/rules/all.md.")

    def test_twelve_that_became_one_and_lost_a_part(self):
        for number in range(12):
            self.note("rules/%d.md" % number, self.lines(20 * number, 20 * number + 20))
        self.stop()
        shutil.rmtree(os.path.join(self.claude, "rules"))
        self.note("CLAUDE.md", "".join(self.lines(20 * number, 20 * number + 15) for number in range(12)))
        self.assertTells(self.stop(), "12 notes in ~/.claude/rules are gone, but 75% of their text stands in ~/.claude/CLAUDE.md too")

    def test_several_that_were_cut_after_most_of_it_was_copied(self):
        paths = [self.note("rules/%d.md" % number, self.lines(50 * number, 50 * number + 50)) for number in range(11)]
        self.stop()
        self.note("agents/all.md", "".join(self.lines(50 * number, 50 * number + 40) for number in range(11)))
        self.stop()
        for path in paths:
            self.write(path, "See all.md.\n")
        self.assertTells(self.stop(), "11 notes in ~/.claude/rules were cut short, but 80% of the missing text stands in ~/.claude/agents/all.md too")

    def test_one_is_missing_and_another_stands_elsewhere(self):
        copied = self.note("rules/copied.md", self.lines(0, 40))
        self.note("rules/copy.md", self.lines(0, 40))
        self.stop()
        os.remove(copied)
        os.remove(self.path)
        answer = self.stop()
        self.assertIn("copied.md is gone, but all", answer.person)
        self.assertIn('Say "put them back"', answer.person)
        self.type(self.assertTells(answer, "payments.md is gone", "copied.md is gone").commands[0])
        self.assertTrue(os.path.exists(self.path))
        self.assertTrue(os.path.exists(copied))

    def test_a_folder_of_which_only_one_note_stands_elsewhere(self):
        for name in "123":
            self.note("rules/%s.md" % name, own(name))
        self.note("commands/copy.md", own("1"))
        self.stop()
        shutil.rmtree(os.path.join(self.claude, "rules"))
        answer = self.stop()
        self.assertIn("rules/1.md is gone, but all of its text stands in ~/.claude/commands/copy.md", answer.person)
        self.type(self.assertTells(answer, "2 notes in ~/.claude/rules are gone", "1.md is gone").commands[0])
        self.assertEqual(["1.md", "2.md", "3.md"], sorted(os.listdir(os.path.join(self.claude, "rules"))))

    def test_a_project_folder_that_is_gone_is_not_judged(self):
        """A worktree at the end of its work, a folder with a new name, a disk that is not there."""
        self.project_note("CLAUDE.md", self.lines(0, 40))
        self.stop()
        away = self.project + " away"
        os.rename(self.project, away)
        self.assertSilent(self.stop())
        self.assertSilent(self.start())
        os.makedirs(self.project)
        self.assertTells(self.stop(), "CLAUDE.md is gone")


class TidyingUp(Home):
    """Who puts notes together also gives their lines other signs: a list, another level of headings."""

    CLIENTS = """# Clients

The bakery: warm, family words. Never say artisan.
The bike shop: facts first, then a joke.
The garden centre: seasons matter, name the month.
"""
    TONE = """# Tone

1. Friendly, a little dry. No exclamation marks.
2. Say what the thing does before you say how nice it is.
3. No more than one adjective for each noun.
4. No questions in **headlines**.
"""
    BOTH = """# My rules

- Ask me before you change a price.

## Clients

- The bakery: warm, family words. Never say artisan.
- The bike shop: facts first, then a joke.
- The garden centre: seasons matter, name the month.

## Tone

- Friendly, a little dry. No exclamation marks.
- Say what the thing does before you say how nice it is.
- No more than one adjective for each noun.
- No questions in headlines.
"""

    def setUp(self):
        super().setUp()
        self.mine = self.note("CLAUDE.md", "# My rules\n\n- Ask me before you change a price.\n")
        self.paths = [self.note("rules/clients.md", self.CLIENTS), self.note("rules/tone.md", self.TONE)]
        self.start()

    def delete(self):
        for path in self.paths:
            os.remove(path)

    def test_all_rules_in_one_file(self):
        self.delete()
        self.write(self.mine, self.BOTH)
        self.assertSilent(self.stop())
        self.assertEqual(self.TONE.encode(), self.notes("show", self.paths[1]))

    def test_first_put_together_and_deleted_in_the_next_turn(self):
        self.write(self.mine, self.BOTH)
        self.assertSilent(self.stop())
        self.delete()
        self.assertOnlyInforms(self.stop(), "2 notes in ~/.claude/rules are gone, but all of their text stands in ~/.claude/CLAUDE.md")

    def test_a_rule_that_was_left_out(self):
        self.delete()
        self.write(self.mine, self.BOTH.replace("- No more than one adjective for each noun.\n", ""))
        self.assertTells(self.stop(), "rules/tone.md is gone, but 7", "% of its text stands in ~/.claude/CLAUDE.md too")

    def test_two_of_which_something_was_left_out(self):
        self.delete()
        self.write(self.mine, self.BOTH.replace("- No more than one adjective for each noun.\n", "").replace("- The bike shop: facts first, then a joke.\n", ""))
        self.assertTells(self.stop(), "2 notes in ~/.claude/rules are gone, but 7", "% of their text stands in ~/.claude/CLAUDE.md too")

    def test_every_sign_a_line_can_have(self):
        for dressed in ("- %s", "* %s", "+ %s", "• %s", "1. %s", "12) %s", "# %s", "#### %s", "> %s", "> - %s", "  %s  ", "\t%s",
                        "**%s**", "`%s`", "_%s_", "- **%s**", "1. `%s`", "## 3. %s"):
            path = self.note("rules/plain.md", "".join("Rule %d: Ärger with the Bike shop\n" % number for number in range(9)))
            self.stop()
            os.remove(path)
            new = self.note("rules/new.md", "".join(dressed % ("Rule %d:  ärger with THE bike shop" % number) + "\n" for number in range(9)))
            self.assertSilent(self.stop())
            os.remove(new)
            self.stop()

    def test_lines_that_differ_in_more_than_signs(self):
        for old, new in (("3.5 mm", "2.5 mm"), ("2026-10-01", "2026-10-02"), ("call 5", "call 6"), ("10.20.30", "20.30")):
            path = self.note("rules/old.md", "".join("%s%d\n" % (old, number) for number in range(9)))
            self.stop()
            os.remove(path)
            new = self.note("rules/new.md", "".join("%s%d\n" % (new, number) for number in range(9)))
            self.assertTells(self.stop(), "rules/old.md is gone")
            os.remove(new)
            self.stop()

    def test_a_template_whose_lines_differ_only_in_their_signs(self):
        """Nine lines are more than one, even if they are the same without their signs."""
        path = self.note("rules/template.md", "".join(sign + "Name of the client\n" for sign in (
            "# ", "## ", "### ", "- ", "* ", "> ", "1. ", "2. ", "")))
        self.stop()
        os.remove(path)
        self.write(self.mine, self.read(self.mine).decode() + "Name of the client\n")
        self.assertIn("template.md is gone. Say", self.stop().person)

    def test_a_note_of_nothing_but_signs(self):
        for signs in ("---\n***\n> >\n", "1.\n2.\n", "```\n```\n", "#\n##\n###\n"):
            path = self.note("rules/signs.md", signs * 9)
            self.stop()
            os.remove(path)
            self.write(self.mine, self.read(self.mine).decode() + "One more rule.\n")
            self.assertIn("signs.md is gone. Say", self.stop().person)


class Blink(Home):
    """An editor saves by writing a new file and swapping it in."""

    def back_soon(self, name, text, seconds=0.35):
        timer = threading.Timer(seconds, self.note, (name, text))
        timer.start()
        self.addCleanup(timer.join)
        return timer

    def test_a_note_that_is_missing_for_a_blink_is_not_gone(self):
        path = self.note("rules/git.md")
        self.prompt()
        os.remove(path)
        self.back_soon("rules/git.md", TEXT + "One line more.\n")
        self.assertSilent(self.stop())
        self.assertEqual((TEXT + "One line more.\n").encode(), self.notes("show", path))

    def test_a_note_that_is_empty_for_a_blink_is_not_cut(self):
        self.note("rules/git.md")
        self.prompt()
        self.note("rules/git.md", "")
        self.back_soon("rules/git.md", TEXT)
        self.assertSilent(self.stop())

    def test_a_blink_at_the_last_look_is_not_a_loss_either(self):
        lost, away, short = self.note("rules/lost.md"), self.note("rules/away.md", TEXT * 2), self.note("rules/short.md", TEXT * 3)
        self.prompt()
        os.remove(lost)
        db = self.occupy_history()
        process = self.launch("Stop")
        time.sleep(1.5)  # two looks are over, and it waits for the history
        os.remove(away)
        self.write(short, "cut")
        # Another session has kept something, so it looks once more.
        db.execute("INSERT INTO versions SELECT path, number + 1, time, digest, size, mode FROM versions WHERE path = ?", (os.fsencode(short),))
        db.execute("UPDATE notes SET newest = newest + 1 WHERE path = ?", (os.fsencode(short),))
        db.execute("COMMIT")
        answer = Answer(process.stdout.read(), "Stop")
        process.wait()
        told = self.assertTells(answer, "lost.md")
        self.assertNotIn("away.md", told.claude)
        self.assertNotIn("short.md", told.claude)
        self.assertEqual(1, len(self.versions(away)))
        self.assertTells(self.stop(), "away.md", "short.md")

    def test_a_folder_that_is_missing_for_a_blink(self):
        for number in range(20):
            self.note("skills/deploy/%d.md" % number, TEXT + str(number))
        self.prompt()
        folder = os.path.join(self.claude, "skills")
        os.rename(folder, folder + ".new")
        back = threading.Timer(0.35, os.rename, (folder + ".new", folder))
        back.start()
        self.assertSilent(self.start())
        back.join()


class ManyNotes(Home):
    def fill(self, folder, count):
        return [self.note("%s/%d.md" % (folder, number), own("%s %d" % (folder, number))) for number in range(count)]

    def assertAllBack(self, paths):
        for path in paths:
            self.assertTrue(self.read(path).endswith(b"you commit.\n"), path)

    def test_a_folder_that_is_gone_is_one_line_with_the_number(self):
        paths = self.fill("skills/deploy", 150) + self.fill("skills/deploy/deep", 150)
        self.note("skills/other/SKILL.md", "still here")
        self.prompt()
        shutil.rmtree(os.path.join(self.claude, "skills", "deploy"))
        answer = self.stop()
        told = self.assertTells(answer, "300 notes", "~/.claude/skills/deploy")
        self.assertIn('Say "put them back"', answer.person)
        self.assertEqual(1, told.claude.count("~/.claude"))
        [command] = told.commands
        self.type(command)
        self.assertAllBack(paths)
        self.assertSilent(self.stop())

    def test_a_skill_comes_back_with_its_programs(self):
        paths = [self.note("skills/deploy/" + name, own(name)) for name in ("SKILL.md", "scripts/run.py", "reference/all.txt")]
        other = self.note("skills/other/run.log", own("other"))
        self.note("skills/other/SKILL.md", "still here")
        self.prompt()
        shutil.rmtree(os.path.dirname(paths[0]))
        os.remove(other)
        answer = self.stop()
        told = self.assertTells(answer, "3 notes in ~/.claude/skills/deploy are gone")
        self.assertNotIn("skills/other", answer.person + told.claude)
        [command] = told.commands
        self.type(command)
        self.assertAllBack(paths)
        self.assertFalse(os.path.exists(other))

    def test_a_folder_that_was_emptied_or_renamed(self):
        paths = self.fill("rules", 5)
        self.note("CLAUDE.md", "still here")
        self.prompt()
        os.rename(os.path.join(self.claude, "rules"), os.path.join(self.claude, "commands"))
        self.assertSilent(self.stop())
        os.rename(os.path.join(self.claude, "commands"), os.path.join(self.claude, "rules"))
        self.assertSilent(self.stop())
        for path in paths:
            os.remove(path)
        self.assertTells(self.stop(), "5 notes", "~/.claude/rules")

    def test_a_folder_that_was_away_for_a_moment_is_told_once(self):
        self.fill("rules", 12)
        self.note("CLAUDE.md", "still here")
        self.prompt()
        rules = os.path.join(self.claude, "rules")
        os.rename(rules, os.path.join(self.root, "away"))
        self.assertTells(self.stop(), "12 notes")
        os.rename(os.path.join(self.root, "away"), rules)
        self.assertSilent(self.stop())
        self.assertSilent(self.start())

    def test_the_line_names_three_and_says_that_there_is_more(self):
        paths = self.fill("rules", 9)
        self.prompt()
        for path in paths[:5]:
            os.remove(path)
        answer = self.stop()
        self.assertEqual(3, answer.person.count("is gone"))
        self.assertRegex(answer.person, r"0\.md is gone; .*/1\.md is gone; .*/2\.md is gone; and more\.")
        self.assertIn("and more", answer.person)
        self.assertEqual(5, self.prompt().claude.count("is gone"))
        os.remove(paths[5])
        self.assertNotIn("and more", self.stop().person)

    def test_a_folder_nobody_may_read_does_not_keep_the_others_from_coming_back(self):
        if os.geteuid() == 0:
            self.skipTest("the superuser may read everything")
        paths = self.fill("agents", 2) + self.fill("skills/a", 2) + self.fill("rules", 1)
        self.prompt()
        os.chmod(os.path.join(self.claude, "rules"), 0)
        shutil.rmtree(os.path.join(self.claude, "agents"))
        shutil.rmtree(os.path.join(self.claude, "skills"))
        self.stop()
        self.type(self.prompt().commands[0])
        os.chmod(os.path.join(self.claude, "rules"), 0o755)
        self.assertAllBack(paths)

    def test_two_folders_are_two_lines(self):
        self.fill("rules", 12)
        self.fill("agents", 3)
        self.note("CLAUDE.md", "still here")
        self.prompt()
        shutil.rmtree(os.path.join(self.claude, "rules"))
        shutil.rmtree(os.path.join(self.claude, "agents"))
        answer = self.stop()
        self.assertTells(answer, "12 notes", "~/.claude/rules", "3 notes", "~/.claude/agents")

    def test_many_notes_cut_at_once_are_one_line_with_the_number(self):
        paths = self.fill("rules", 40)
        self.note("CLAUDE.md", "still here")
        self.prompt()
        for path in paths:
            self.write(path, "")
        self.prompt()
        answer = self.stop()
        told = self.assertTells(answer, "40 notes", "~/.claude/rules")
        self.assertEqual(1, told.claude.count("~/.claude"))
        [command] = told.commands
        self.type(command)
        self.assertAllBack(paths)

    def test_many_notes_gone_here_and_there_are_one_line_for_each_owner(self):
        gone = [self.fill("skills/%d" % number, 3)[0] for number in range(25)]
        ours = [self.project_note(".claude/rules/%d.md" % number, own(number)) for number in range(13)]
        self.prompt()
        for path in gone + ours[1:]:
            os.remove(path)
        answer = self.stop()
        told = self.assertTells(answer, "25 notes", "~/.claude/skills", "12 notes", "my project")
        self.type(told.commands[0])
        self.assertAllBack(gone + ours)

    def test_a_wiped_claude_folder_is_told_once_the_plugin_is_back(self):
        paths = self.fill("rules", 20) + self.fill("projects/one/memory", 20) + [self.note("CLAUDE.md")]
        self.prompt()
        self.stop()
        shutil.rmtree(self.claude)
        os.makedirs(self.claude)
        answer = self.start()
        told = self.assertTells(answer, "41 notes", "~/.claude")
        [command] = told.commands
        self.type(command)
        self.assertAllBack(paths)
        self.assertSilent(self.stop())


if __name__ == "__main__":
    unittest.main()
