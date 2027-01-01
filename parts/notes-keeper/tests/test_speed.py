"""How long a person waits. Runs alone, or it would measure the other tests."""

import os
import shutil
import time
import unittest

from home import TEXT, Home


class Speed(Home):
    def test_it_is_quick_before_a_message_with_2000_notes(self):
        for number in range(2000):
            self.note("skills/%d/%d.md" % (number // 5, number), "%d %s" % (number, TEXT * 5))
        self.prompt()
        times = []
        # Other programs only ever add time, so the quickest run counts.
        while len(times) < 8 or min(times) > 0.3 and len(times) < 40:
            started = time.perf_counter()
            self.assertSilent(self.prompt())
            times.append(time.perf_counter() - started)
        self.assertIn(b"2,000 notes", self.notes("status"))
        times.sort()
        print("2,000 notes: %.2f seconds before a message, most often %.2f" % (times[0], times[len(times) // 2]))
        self.assertLess(times[0], 0.3)

    def test_projects_of_long_ago_cost_nothing(self):
        for number in range(100):
            self.note("rules/%d.md" % number, "%d %s" % (number, TEXT))
        before = self.quickest_stop()
        db = self.open_history()
        db.execute("BEGIN")
        for number in range(100000):
            path = b"/away/%d/CLAUDE.md" % number
            db.execute("INSERT INTO versions SELECT ?, number, time, digest, size, mode FROM versions LIMIT 1", (path,))
            db.execute("INSERT INTO notes SELECT ?, newest, settled, real, ? FROM notes LIMIT 1", (path, os.path.dirname(path)))
        db.execute("COMMIT")
        after = self.quickest_stop()
        print("after a turn: %.2f seconds, and %.2f with 100,000 notes of other projects in the history" % (before, after))
        self.assertLess(after, before + 0.1)

    def quickest_stop(self):
        times = []
        for _ in range(8):
            started = time.perf_counter()
            self.assertSilent(self.stop())
            times.append(time.perf_counter() - started)
        return min(times)

    def test_a_place_with_2000_notes_can_get_another_name(self):
        for number in range(2000):
            self.note("agents/%d/%d.md" % (number // 5, number), "".join("%d: rule %d\n" % (number, line) for line in range(100)))
        self.start()
        os.rename(os.path.join(self.claude, "agents"), os.path.join(self.claude, "commands"))
        started = time.perf_counter()
        self.assertSilent(self.stop())
        print("2,000 notes that got another name: %.1f seconds after the turn" % (time.perf_counter() - started))
        for number in range(200):
            shutil.rmtree(os.path.join(self.claude, "commands", str(number)))
        started = time.perf_counter()
        self.assertTells(self.stop(), "1,000 notes in ~/.claude/commands are gone")
        print("1,000 of them gone: %.1f seconds after the turn" % (time.perf_counter() - started))

    def test_one_sign_a_million_times(self):
        """A project can bring such notes along. They must not use up the time for one's own."""
        for name, sign in enumerate((".", "。", "1", "#", " ", "a. ", "\n---")):
            self.project_note(".claude/rules/%d.md" % name, "---\nname: a" + sign * (1000000 // len(sign.encode())))
            self.project_note(".claude/agents/%d.md" % name, sign * (1000000 // len(sign.encode())))
        path = self.note("rules/git.md")
        self.start(), self.prompt()
        os.remove(path)
        started = time.perf_counter()
        answer = self.stop()
        print("beside 14 notes with one sign a million times: %.1f seconds after the turn" % (time.perf_counter() - started))
        self.assertTells(answer, "git.md is gone")


if __name__ == "__main__":
    unittest.main()
