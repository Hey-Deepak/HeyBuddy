"""A note is judged by its text, in its own places, and comes back as a whole. Most of these cases were found in everyday use."""

import os
import shutil
import subprocess
import sys
import unittest

from home import NOTES, TEXT, Home, own


def rules(first, last):
    return "".join("- Rule %02d: whoever changes number %d has to ask the owner of %d before.\n" % (number, number, number)
                   for number in range(first, last))


class ByText(Home):
    def setUp(self):
        super().setUp()
        self.path = self.project_note("CLAUDE.md", "# Our shop\n\n" + rules(0, 40))
        self.note("CLAUDE.md", "still here")
        self.start()

    def test_split_with_other_headings(self):
        self.project_note("CLAUDE.md", "# Our shop\n\nThe rules are in .claude/rules.\n")
        self.project_note(".claude/rules/one.md", "# One\n\n" + rules(0, 20))
        self.project_note(".claude/rules/two.md", "# Two\n\n" + rules(20, 40).replace("- Rule", "1. **Rule**"))
        self.assertSilent(self.stop())

    def test_overwritten_by_a_longer_text(self):
        self.write(self.path, own("generated") + own("line"))
        answer = self.stop()
        self.assertEqual("notes-keeper: %s was mostly rewritten. The old text is kept." % self.path, answer.person)
        self.type(self.assertOnlyInforms(answer, "CLAUDE.md was mostly rewritten").commands[0])
        self.assertEqual("# Our shop\n\n" + rules(0, 40), self.read(self.path).decode())

    def test_written_anew_and_a_part_moved(self):
        self.write(self.path, own("new"))
        self.project_note(".claude/rules/more.md", rules(0, 25))
        self.assertSilent(self.stop())

    def test_several_written_anew(self):
        paths = [self.note("rules/%d.md" % number, own("old %d" % number)) for number in range(12)]
        self.stop()
        for path in paths:
            self.write(path, own("new " + os.path.basename(path)))
        self.assertOnlyInforms(self.stop(), "12 notes in ~/.claude/rules were mostly rewritten")

    def test_what_a_line_names_its_command_puts_back(self):
        """One is gone, and of one all the text stands elsewhere. What was written anew has a command of its own."""
        path, copied = self.note("rules/git.md", own("git")), self.note("rules/copied.md", own("copy"))
        self.note("agents/copy.md", own("copy"))
        self.stop()
        os.remove(path)
        os.remove(copied)
        self.write(self.path, own("new") + own("newer"))
        answer = self.stop()
        self.assertIn("rules/git.md is gone. Say \"put them back\" if that was not wanted. /", answer.person)
        self.assertTrue(answer.person.endswith("CLAUDE.md was mostly rewritten. The old text is kept."), answer.person)
        told = self.assertTells(answer, "git.md is gone", "copied.md is gone, but all", "CLAUDE.md was mostly rewritten")
        meant, asked = told.claude.index("\"Put it back\" means this"), told.claude.index("Only if they ask for this one")
        self.assertLess(asked, told.claude.index("git.md is gone"))
        self.assertLess(told.claude.index("git.md is gone"), meant)
        for command, text in zip(reversed(told.commands), (own("new") + own("newer"), "# Our shop\n\n" + rules(0, 40))):
            self.type(command)
            self.assertEqual([own("git"), own("copy"), text], [self.read(each).decode() for each in (path, copied, self.path)])
        self.assertSilent(self.stop())

    def test_a_heading_that_is_gone_is_no_lost_text(self):
        """lessons.md and teachers.md become a part of CLAUDE.md, in one turn or in two."""
        for turns in (1, 2):
            paths = [self.note("rules/%s.md" % name, "# %s\n\n%s" % (name.title(), own(name))) for name in ("lessons", "teachers")]
            self.stop()
            self.note("CLAUDE.md", "still here\n## Lessons\n" + own("lessons") + own("teachers"))
            if turns == 2:
                self.assertSilent(self.stop())
            for path in paths:
                os.remove(path)
            if turns == 1:
                self.assertSilent(self.stop())
            else:
                told = self.assertOnlyInforms(self.stop(), "2 notes in ~/.claude/rules are gone, but all of their text stands in ~/.claude/CLAUDE.md")
                self.type(told.commands[0])
                self.assertTrue(all(map(os.path.exists, paths)))

    def test_a_note_that_consists_mostly_of_headings(self):
        headings = "".join("## Never forget number %d of the list\n" % number for number in range(20))
        path = self.note("rules/list.md", headings + "See the calendar.\n")
        self.stop()
        os.remove(path)
        self.note("CLAUDE.md", "still here\nSee the calendar.\n")
        self.type(self.assertTells(self.stop(), "list.md is gone").commands[0])
        self.assertIn(b"number 19", self.read(path))
        self.note("rules/list.md", "See the calendar.\n")
        self.assertIn("list.md was cut to a small part. Say", self.stop().person)

    def test_a_long_paragraph_in_which_some_sentences_change(self):
        sentences = ["Sentence %d says what nobody may forget about number %d." % (number, number) for number in range(20)]
        self.write(self.path, " ".join(sentences))
        self.stop()
        sentences[::2] = ["Another one, %d, says something else now." % number for number in range(10)]
        self.write(self.path, " ".join(sentences))
        self.assertSilent(self.stop())

    def test_sentences_that_end_without_a_space(self):
        for language, sentence in enumerate(("第%d条规则：改数据库之前必须先问负责人。", "पहला नियम %d: बदलने से पहले मालिक से पूछना ज़रूरी है।", "قاعدہ %d: بدلنے سے پہلے مالک سے پوچھنا ضروری ہے۔")):
            sentences = [sentence % number for number in range(30)]
            path = self.note("rules/long.md", "".join(sentences))
            self.stop()
            self.write(path, "".join(sentences).replace("7", "70"))
            self.assertSilent(self.stop())
            os.remove(path)
            self.note("agents/%d one.md" % language, "".join(sentences[:15]).replace("7", "70"))
            self.note("agents/%d two.md" % language, "".join(sentences[15:]).replace("7", "70"))
            self.assertSilent(self.stop())

    def test_the_head_of_a_note_is_no_lost_text(self):
        """Three notes of memory are put together, and each had a head that is longer than its text."""
        heads = ["---\nname: %s\ndescription: %s\nmetadata:\n  type: project\n---\n\n" % (name, "How we do the thing with %s. " % name * 3) for name in "abcd"]
        for body in ("Thing %d belongs to somebody.\n", "这是第%d条。"):
            paths = [self.note("projects/shop/memory/%d.md" % number, heads[number] + body % number) for number in range(3)]
            self.stop()
            for path in paths:
                os.remove(path)
            self.note("projects/shop/memory/all of %d.md" % len(body), heads[3] + "".join(body % number for number in range(3)))
            self.assertSilent(self.stop())

    def test_the_text_below_the_head_is_gone(self):
        head = "---\nname: git\ndescription: %s\n---\n" % ("How we work with git, and what nobody may forget about it. " * 5)
        path = self.note("skills/git/SKILL.md", head + rules(0, 4))
        self.stop()
        self.write(path, head)
        self.type(self.assertTells(self.stop(), "git/SKILL.md was ").commands[0])
        self.assertEqual(head + rules(0, 4), self.read(path).decode())

    def test_a_head_with_little_or_nothing_below_it(self):
        head = "---\nname: git\ndescription: %s\n---\n" % ("How we work with git, and what nobody may forget about it. " * 2)
        headings = "".join("## Never forget number %d\n" % number for number in range(10))
        path, other = self.note("skills/git/SKILL.md", head + headings), self.note("skills/other/SKILL.md", head.replace("git", "svn"))
        self.stop()
        self.write(path, head)
        os.remove(other)
        self.assertTells(self.stop(), "git/SKILL.md was cut", "other/SKILL.md is gone")

    def test_two_lines_of_dashes_are_not_always_a_head(self):
        path = self.note("rules/git.md", "---\n%s---\nSee the wiki.\n" % own("git"))
        self.stop()
        self.write(path, "See the wiki.\n")
        self.assertIn("git.md was cut to a small part. Say", self.stop().person)

    def test_a_note_without_the_head_it_had(self):
        """Without it, Claude Code does not know an agent any more."""
        head = "---\nname: tester\ndescription: Tests all\n---\n"
        said = "agents/tester.md has no head any more (the part between two ---)"
        for end in ("\n", "\r\n"):
            text = (head + rules(0, 30)).replace("\n", end).encode()
            path = self.note("agents/tester.md", text)
            self.stop()
            for rest in (rules(0, 30), "# Tester\n" + rules(0, 31), text.decode()[3:]):
                self.write(path, rest)
                answer = self.stop()
                self.assertEqual("notes-keeper: ~/.claude/%s. Say \"put it back\" if that was not wanted." % said, answer.person)
                self.type(self.assertTells(answer, said).commands[0])
                self.assertEqual(text, self.read(path))
                self.assertSilent(self.stop())

    def test_a_head_that_changes_or_is_taken_away_on_purpose(self):
        text = rules(0, 30)
        path = self.note("agents/tester.md", "---\nname: tester\ndescription: Tests all\n---\n" + text)
        self.stop()
        self.write(path, "---\nname: checker\ndescription: Looks at everything\n---\n" + text)
        self.assertSilent(self.stop())
        self.write(path, text)
        self.assertIn("no head any more", self.stop().person)
        self.prompt()
        for more in range(3):
            self.write(path, text + "One line more.\n" * more)
            self.assertSilent(self.stop())

    def test_many_notes_without_their_heads(self):
        paths = [self.note("agents/%d.md" % number, "---\nname: agent %d\n---\n%s" % (number, own(number))) for number in range(12)]
        self.stop()
        for number, path in enumerate(paths):
            self.write(path, own(number))
        self.type(self.assertTells(self.stop(), "12 notes in ~/.claude/agents have no head any more (the part between two ---)").commands[0])
        self.assertTrue(all(self.read(path).startswith(b"---") for path in paths))
        self.stop()
        self.write(paths[0], own(0))
        for path in paths[1:]:
            self.write(path, "See the wiki.\n")
        self.assertIn("12 notes in ~/.claude/agents were cut short. Say", self.stop().person)

    def test_the_same_sentence_about_something_else_is_another_one(self):
        path = self.note("agents/strict.md", rules(0, 20).replace("owner", "strict owner"))
        self.stop()
        os.remove(path)
        self.note("agents/kind.md", rules(0, 20).replace("owner", "kind owner"))
        self.assertIn("strict.md is gone. Say", self.stop().person)

    def test_one_of_twelve_rules_is_left_out_when_a_note_moves(self):
        path = self.note("rules/git.md", rules(100, 112))
        self.stop()
        os.remove(path)
        self.note("agents/git.md", rules(101, 112))
        self.assertTells(self.stop(), "rules/git.md is gone, but 91% of its text stands in ~/.claude/agents/git.md too")

    def test_written_anew_with_a_part_of_the_old_rules(self):
        self.write(self.path, rules(0, 18) + own("new"))
        self.assertSilent(self.stop())
        self.write(self.path, rules(0, 40))
        self.stop()
        self.write(self.path, rules(0, 8) + own("new") * 2 + own("newer"))
        self.assertOnlyInforms(self.stop(), "CLAUDE.md was mostly rewritten")

    def test_a_text_from_an_old_computer(self):
        text = rules(0, 40).replace("owner", "Eigentümer").encode("latin-1")
        path = self.note("rules/old.md", text)
        self.stop()
        os.remove(path)
        self.type(self.assertTells(self.stop(), "old.md is gone").commands[0])
        self.assertEqual(text, self.read(path))

    def test_what_is_left_in_the_note_itself_is_no_other_place(self):
        line = "Name of the client, of the street and of the town in which the shop is\n"
        self.write(self.path, "".join(sign + line for sign in ("+ ", "- ", "> ", "* ", "1. ")))
        self.stop()
        self.write(self.path, "> " + line + "- " + line)
        self.assertRegex(self.stop().person, "was cut to about a third. Say")

    def test_copied_before_and_then_cut_or_written_anew(self):
        paths = [self.note("rules/%02d.md" % number, own("old %d" % number)) for number in range(24)]
        for path in paths:
            self.note("agents/" + os.path.basename(path), self.read(path))
        self.stop()
        for path in paths[:12]:
            self.write(path, "See the agents.\n")
        for path in paths[12:]:
            self.write(path, own("new " + os.path.basename(path)))
        answer = self.stop()
        self.assertOnlyInforms(answer, "12 notes in ~/.claude/rules were cut short, but all", "12 notes in ~/.claude/rules were mostly rewritten, but all")

    def test_cleaned_of_what_stood_in_it_three_times(self):
        self.write(self.path, rules(0, 40) * 3)
        self.stop()
        self.write(self.path, rules(0, 40))
        self.assertSilent(self.stop())


class TheWholeNote(Home):
    """What comes back is the text from before the loss began, and the line names its size."""

    def setUp(self):
        super().setUp()
        self.text = rules(0, 200)
        self.path = self.note("rules/git.md", self.text)
        self.note("CLAUDE.md", "still here")
        self.start()

    def assertBack(self, answer, text=None):
        self.type(self.prompt().commands[0])
        self.assertEqual((text or self.text).encode(), self.read(self.path))
        self.assertSilent(self.stop())

    def test_cut_to_a_stub_interrupted_and_deleted(self):
        self.write(self.path, "See the wiki.\n")
        self.assertSilent(self.prompt())
        os.remove(self.path)
        answer = self.stop()
        self.assertIn("git.md is gone (it had {:,} bytes)".format(len(self.text)), answer.person)
        self.assertBack(answer)

    def test_cut_interrupted_and_cut_again(self):
        self.write(self.path, self.text[:3000])
        self.prompt()
        self.write(self.path, self.text[:300])
        self.assertBack(self.stop())

    def test_cut_by_one_job_and_deleted_by_the_next(self):
        self.env["CLAUDE_CODE_SESSION_ATTENDED"] = "0"
        for work in (lambda: self.write(self.path, "Nothing of note.\n"), lambda: os.remove(self.path)):
            self.start(), self.prompt()
            work()
            self.stop()
        self.env["CLAUDE_CODE_SESSION_ATTENDED"] = "1"
        self.assertBack(self.start())

    def test_a_little_edited_by_hand_and_then_deleted(self):
        edited = self.text.replace(rules(7, 8), "")
        self.write(self.path, edited)
        self.prompt()
        os.remove(self.path)
        answer = self.stop()
        self.assertIn("git.md is gone. Say", answer.person)
        self.type(self.prompt().commands[0])
        self.assertEqual(edited.encode(), self.read(self.path))

    def test_a_stub_that_was_filled_again(self):
        again = self.text + rules(200, 210)
        for text in ("See the wiki.\n", again):
            self.write(self.path, text)
            self.prompt()
        os.remove(self.path)
        self.stop()
        self.type(self.prompt().commands[0])
        self.assertEqual(again.encode(), self.read(self.path))

    def test_gone_after_a_restore_that_was_cut_off(self):
        os.remove(self.path)
        self.stop()
        self.open_history().execute("UPDATE notes SET settled = 1")
        self.assertIn("git.md is gone. Say", self.start().person)

    def test_a_job_that_wrote_it_a_hundred_times(self):
        self.env["CLAUDE_CODE_SESSION_ATTENDED"] = "0"
        db = self.open_history()
        self.write(self.path, "Nothing of note.\n")
        self.stop()
        db.execute("BEGIN")
        for _ in range(100):
            db.execute("INSERT INTO versions SELECT path, number + 1, time, digest, size, mode FROM versions ORDER BY number DESC LIMIT 1")
        db.execute("UPDATE notes SET newest = newest + 100 WHERE path = ?", (os.fsencode(self.path),))
        db.execute("COMMIT")
        self.env["CLAUDE_CODE_SESSION_ATTENDED"] = "1"
        self.assertBack(self.start())


class TwoAccounts(Home):
    """~/.claude, and another CLAUDE_CONFIG_DIR, with one history. A session is about the notes of its own folder."""

    def setUp(self):
        super().setUp()
        self.private = self.note("rules/git.md", own("git"))
        self.note("CLAUDE.md", own("mine"))
        self.start(), self.stop()

    def use(self, folder):
        self.claude = self.env["CLAUDE_CONFIG_DIR"] = os.path.join(self.home, folder)
        self.env["CLAUDE_PLUGIN_DATA"] = os.path.join(self.claude, "plugins", "data", "notes-keeper-heybuddy")

    def test_the_notes_of_the_other_one_are_not_gone(self):
        for day in range(3):
            for folder in (".claude-work", ".claude"):
                self.use(folder)
                self.note("CLAUDE.md", own("%s on day %d" % (folder, day)) if not day else own(folder) + "day %d\n" % day)
                for event in (self.start, self.prompt, self.stop):
                    self.assertFalse("gone" in event().person)
        self.assertNotIn(b"gone", self.notes("log"))

    def test_a_loss_is_told_to_the_one_whose_note_it_was(self):
        self.use(".claude-work")
        self.note("CLAUDE.md", own("work"))
        self.start(), self.stop()
        os.remove(self.private)
        for event in (self.start, self.prompt, self.stop):
            self.assertSilent(event())
        self.use(".claude")
        told = self.assertTells(self.start(), "git.md is gone")
        self.type(told.commands[0])
        self.assertEqual(own("git").encode(), self.read(self.private))

    def test_rules_that_both_share_through_a_link(self):
        os.makedirs(os.path.join(self.home, ".claude-work"))
        os.symlink("../.claude/rules", os.path.join(self.home, ".claude-work", "rules"))
        for folder in (".claude-work", ".claude") * 2:
            self.use(folder)
            self.assertSilent(self.start())
            self.assertSilent(self.stop())
        os.remove(self.private)
        self.assertTells(self.start(), ".claude/rules/git.md is gone")

    def test_the_home_folder_as_a_project_of_the_other_account(self):
        path, project = os.path.join(self.claude, "CLAUDE.md"), self.project
        self.use(".claude-work")
        self.project = self.env["CLAUDE_PROJECT_DIR"] = self.home
        self.write(path, own("mine") + "One line more.\n")
        self.assertSilent(self.start())
        self.assertSilent(self.stop())
        self.use(".claude")
        self.project = self.env["CLAUDE_PROJECT_DIR"] = project
        os.remove(path)
        self.assertTells(self.start(), "~/.claude/CLAUDE.md is gone")

    def test_the_folder_around_all_of_them(self):
        """Like ~: one's own notes are meant, and not those of each project in it."""
        self.project_note("CLAUDE.md", own("project"))
        self.start()
        said = self.notes("log", self.root)
        self.assertEqual((True, False), (b"~/.claude/rules/git.md" in said, b"my project" in said), said)


class NewPlaces(Home):
    """The first note of a place is new, if somebody looked there before. What a project brings along is not."""

    def test_from_ones_own_claude_md_into_a_project_without_notes(self):
        for rest in ("See the project.\n", rules(0, 5)):
            path = self.note("CLAUDE.md", rules(0, 60))
            self.start(), self.prompt()
            self.write(path, rest)
            self.project_note("CLAUDE.md", "# Our project\n" + rules(5, 60))
            self.assertSilent(self.stop())
            os.remove(os.path.join(self.project, "CLAUDE.md"))
            self.stop(), self.prompt()

    def test_a_move_while_another_window_looks_at_its_own_project(self):
        path, here = self.project_note("CLAUDE.md", rules(0, 60)), self.project
        self.start(), self.prompt()
        self.project = self.env["CLAUDE_PROJECT_DIR"] = os.path.join(self.root, "another project")
        os.makedirs(self.project)
        self.prompt()
        self.project = self.env["CLAUDE_PROJECT_DIR"] = here
        os.rename(path, os.path.join(here, "AGENTS.md"))
        self.assertSilent(self.stop())

    def test_from_a_project_into_an_empty_claude_folder(self):
        path = self.project_note("CLAUDE.md", rules(0, 60))
        self.start(), self.prompt()
        os.rename(path, os.path.join(self.claude, "CLAUDE.md"))
        self.assertSilent(self.stop())


class OtherPlaces(Home):
    def test_a_link_to_another_host_is_not_looked_at(self):
        """On some systems, a look at /net/some.host calls some.host."""
        spy = ("import os, sys\n"
               "look, asked = os.lstat, []\n"
               "def lstat(path, *rest, **more):\n    asked.append(os.fspath(path))\n    return look(path, *rest, **more)\n"
               "os.lstat, leave = lstat, os._exit\n"
               "def end(code):\n    print(sum(1 for path in asked if path.lower().startswith(('/net', '/network')) or '/docs/away/' in path), len(asked), file=sys.stderr, flush=True)\n"
               "    leave(code)\n"
               "os._exit, sys.argv = end, sys.argv[1:]\n"
               "exec(compile(open(sys.argv[0], encoding='utf-8').read(), sys.argv[0], 'exec'), {'__name__': '__main__', '__file__': sys.argv[0]})\n")
        self.project_note("docs/folder.txt", "")
        for name, target in (("docs/away", "/Net/some.host.invalid/share"), ("CLAUDE.md", "docs/away/x.md"), ("AGENTS.md", "/net/some.host.invalid/x.md"),
                             (".claude/rules", "../docs/../docs/away/x"), (".claude/skills", "/Network/Servers/some.host.invalid/x")):
            path = os.path.join(self.project, name)
            os.makedirs(os.path.dirname(path), exist_ok=True)
            os.symlink(target, path)
        done = subprocess.run([sys.executable, "-c", spy, NOTES, "hook"], env=self.env, cwd=self.project, input=self.hook_input("UserPromptSubmit"),
                              stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=30)
        [asked, all_of_them] = map(int, done.stderr.split())
        self.assertEqual((0, True), (asked, all_of_them > 10), done)
        self.assertEqual(4, self.notes("status").count(b"leads out of the project"), self.notes("status"))

    def test_links_that_lead_in_a_circle(self):
        self.project_note("AGENTS.md", TEXT)
        os.symlink("CLAUDE.local.md", os.path.join(self.project, "CLAUDE.md"))
        os.symlink("CLAUDE.md", os.path.join(self.project, "CLAUDE.local.md"))
        self.assertSilent(self.start())
        self.assertIn(b"1 note,", self.notes("status"))

    def test_a_long_chain_of_links_that_leads_out(self):
        secret = self.write(os.path.join(self.root, "outside.md"), "token-4711")
        for number in range(50):
            os.symlink("%d.md" % (number + 1) if number < 49 else secret, os.path.join(self.project, "%d.md" % number))
        os.symlink("0.md", os.path.join(self.project, "CLAUDE.md"))
        self.assertSilent(self.start())
        self.assertNeverKept(b"token-4711")

    def test_links_over_links_inside_a_project(self):
        self.project_note("docs/rules/team/a.md", TEXT)
        os.makedirs(os.path.join(self.project, ".claude"))
        os.symlink("docs/rules", os.path.join(self.project, "all"))
        os.symlink("../all/./team", os.path.join(self.project, ".claude", "rules"))
        self.start()
        path = os.path.join(self.project, ".claude", "rules", "a.md")
        self.assertEqual(TEXT.encode(), self.notes("show", path))
        os.remove(path)
        self.type(self.assertTells(self.stop(), "a.md is gone").commands[0])
        self.assertEqual(TEXT.encode(), self.read(path))

    def test_other_capitals_behind_a_linked_folder(self):
        real = os.path.join(self.home, ".dotfiles", "rules")
        self.write(os.path.join(real, "git.md"), rules(0, 60))
        os.symlink(real, os.path.join(self.claude, "rules"))
        self.start()
        os.rename(os.path.join(real, "git.md"), os.path.join(real, "Git.md"))
        if not os.path.exists(os.path.join(real, "git.md")):
            self.skipTest("here, these are two different names")
        self.write(os.path.join(real, "Git.md"), rules(0, 50))
        self.assertSilent(self.stop())

    def test_a_disk_that_is_away_gets_no_folder_in_its_place(self):
        disk = os.path.join(self.root, "disk")
        for number in range(3):
            self.write(os.path.join(disk, "skills", str(number), "SKILL.md"), own(number))
        os.symlink(os.path.join(disk, "skills"), os.path.join(self.claude, "skills"))
        self.start()
        os.rename(disk, disk + " away")
        told = self.assertTells(self.stop(), "3 notes in ~/.claude/skills are gone")
        self.assertIn("is not there now", self.type(told.commands[0], fails=True))
        self.assertFalse(os.path.exists(disk))

    def test_output_styles_of_a_project(self):
        path = self.project_note(".claude/output-styles/short.md", TEXT)
        self.start()
        os.remove(path)
        self.assertTells(self.stop(), ".claude/output-styles/short.md is gone")


if __name__ == "__main__":
    unittest.main()
