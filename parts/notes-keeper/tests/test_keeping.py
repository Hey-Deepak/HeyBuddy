"""What is kept, what is never kept, and where it lies."""

import os
import stat
import unittest

from home import TEXT, Home, own


class Keeping(Home):
    def test_the_text_from_before_a_message_can_be_shown_again(self):
        path = self.note("rules/git.md", "before\n")
        self.prompt()
        self.note("rules/git.md", "after\n")
        self.prompt()
        self.assertEqual(b"after\n", self.notes("show", path))
        self.assertEqual(b"before\n", self.notes("show", path, "1"))

    def test_the_copy_before_a_message_says_nothing(self):
        path = self.note("rules/git.md")
        self.assertSilent(self.prompt())
        os.remove(path)
        self.assertSilent(self.prompt())

    def test_a_note_that_did_not_change_is_not_kept_twice(self):
        path = self.note("rules/git.md")
        for _ in range(3):
            self.prompt()
            self.stop()
            self.start()
        self.assertEqual(["1"], [number for number, _ in self.versions(path)])

    def test_every_place_with_notes_is_looked_at(self):
        paths = [self.note(name, name) for name in (
            "CLAUDE.md", "rules/a.md", "rules/deep/down/b.md", "skills/deploy/SKILL.md", "skills/deploy/run.sh",
            "agents/a.md", "commands/a.md", "output-styles/a.md",
            "projects/one/memory/MEMORY.md", "projects/two/memory/deep/a.md")]
        paths += [self.project_note(name, name) for name in (
            "CLAUDE.md", "CLAUDE.local.md", "AGENTS.md", ".claude/rules/a.md", ".claude/skills/a/SKILL.md",
            ".claude/agents/a.md", ".claude/commands/deep/a.md")]
        self.prompt()
        for path in paths:
            self.assertTrue(path.encode().endswith(self.notes("show", path)), path)
        self.assertIn(b"%d notes" % len(paths), self.notes("status"))

    def test_other_files_are_not_notes(self):
        for name in (
                "settings.json", "settings.local.json", ".credentials.json", "history.jsonl", "plans/plan.md",
                "projects/one/session.jsonl", "projects/one/session/tool-results/a.txt", "file-history/1/a.md",
                "plugins/cache/heybuddy/other/1.0.0/skills/a/SKILL.md", "skills/synced/1/pdf/SKILL.md",
                "skills/.trash/old/SKILL.md", "skills/a/.git/config", "skills/a/node_modules/b/README.md",
                "skills/a/.venv/lib/c.py"):
            self.note(name, "not a note")
        for name in ("README.md", "src/main.py", ".claude/settings.json", ".claude/settings.local.json", ".mcp.json"):
            self.project_note(name, "not a note")
        self.note("CLAUDE.md", "a note")
        self.prompt()
        self.assertNeverKept(b"not a note")
        self.assertIn(b"1 note", self.notes("status"))
        self.assertNotIn(b"Not kept", self.notes("status"))

    def test_a_file_where_a_folder_with_notes_should_be_is_no_note(self):
        self.note("CLAUDE.md", "a note")
        for name in ("projects", "projects/one"):
            path = self.note(name, "not a note")
            self.prompt()
            self.assertIn(b"1 note,", self.notes("status"))
            self.assertNotIn(b"Not kept", self.notes("status"))
            os.remove(path)

    def test_the_files_of_a_plugin_do_not_count_behind_a_link_or_as_project(self):
        plugin = os.path.dirname(self.note("plugins/marketplaces/m/tool/SKILL.md", "not a note"))
        self.note("plugins/marketplaces/m/tool/CLAUDE.md", "not a note")
        os.makedirs(os.path.join(self.claude, "skills"))
        os.symlink(plugin, os.path.join(self.claude, "skills", "tool"))
        self.env["CLAUDE_PROJECT_DIR"] = plugin
        self.note("CLAUDE.md", "a note")
        self.prompt()
        self.assertNeverKept(b"not a note")

    def test_the_files_of_a_plugin_do_not_count_when_claudes_folder_is_a_link(self):
        real = os.path.join(self.home, "dotfiles", "claude")
        os.makedirs(os.path.dirname(real))
        os.rename(self.claude, real)
        os.symlink(real, self.claude)
        plugin = os.path.dirname(self.note("plugins/marketplaces/m/tool/SKILL.md", "not a note"))
        os.makedirs(os.path.join(self.claude, "skills"))
        os.symlink(plugin, os.path.join(self.claude, "skills", "tool"))
        self.note("CLAUDE.md", "a note")
        self.prompt()
        self.assertIn(b"1 note,", self.notes("status"))

    def test_settings_logins_env_files_and_keys_are_never_kept(self):
        names = (
            "settings.json", "settings.local.json", ".claude.json", ".mcp.json", ".env", ".env.local", "prod.env", ".envrc",
            ".credentials.json", "credentials.json", "credentials", ".netrc", ".npmrc", "auth.json", "tokens.json",
            "client_secret.json", "secrets.yaml", "logins.txt", "server.pem", "server.key", "id_rsa",
            "id_ed25519.pub", "api-key.txt", "API_KEY", "openai key.txt", "apikey.json", "service-account-key.json",
            "store.p12", "vault.kdbx", "settings.json.bak", "credentials-prod.json", "secrets.prod.json", "api_key_prod.txt",
            "api_key2.txt", "token.prod", "auth.json.bak", "env.local", "cookies.sqlite.txt", ".aws/config",
            ".docker/config.json", ".config/gh/hosts.yml", ".kube/config", ".ssh/config", ".secrets/prod", "my-secrets/prod")
        for name in names:
            self.note("skills/deploy/" + name, "never keep this")
        self.note("CLAUDE.md", "a note")
        self.prompt()
        self.stop()
        self.assertNeverKept(b"never keep this")
        self.assertIn(b"and %d more (hidden or named like a secret)" % (len(names) - 3), self.notes("status"))

    def test_a_link_to_a_login_or_key_is_never_kept(self):
        os.makedirs(os.path.join(self.claude, "rules"))
        for number, secret in enumerate((".ssh/id_ed25519", "work/.env", ".claude/settings.json")):
            self.write(os.path.join(self.home, secret), "never keep this")
            os.symlink(os.path.join(self.home, secret), os.path.join(self.claude, "rules", "harmless%d.md" % number))
        os.symlink(self.write(os.path.join(self.home, "work", "harmless"), "never keep this"), os.path.join(self.claude, "rules", ".env"))
        self.prompt()
        self.assertNeverKept(b"never keep this")

    def test_a_md_file_is_a_note_whatever_it_is_called(self):
        for name in ("api-keys.md", "passwords.md", "design-tokens.md", "secrets.md", "login.md", "credentials/rotate.md", ".hidden.md"):
            path = self.note("rules/" + name, name)
            self.prompt()
            self.assertEqual(name.encode(), self.notes("show", path))

    def test_names_that_only_sound_like_secrets_are_kept(self):
        for name in ("keyboard.js", "monkey.py", "environment.sh", "settings.py", "authors.txt", "pem.txt"):
            path = self.note("skills/docker/" + name, name)
            self.prompt()
            self.assertEqual(name.encode(), self.notes("show", path))

    def test_everything_that_is_left_out_is_listed(self):
        self.project_note("CLAUDE.md", "Always answer in English.\n".encode("utf-16"))
        for number in range(20):
            self.note("skills/logo/%d.png" % number, b"\x00 a picture")
        self.note("skills/deploy/token.txt")
        self.prompt()
        said = self.notes("status").decode()
        self.assertIn("Not kept: 22 files or folders.\n", said)
        self.assertIn("and 18 more (no plain text)", said)
        self.assertIn("my project/CLAUDE.md (no plain text)", said)
        self.assertIn("token.txt (hidden or named like a secret)", said)
        self.assertLess(len(said.splitlines()), 12)

    def test_text_up_to_one_megabyte_is_kept(self):
        megabyte = 1024 * 1024
        path = self.note("rules/big.md", b"x" * megabyte)
        self.note("rules/bigger.md", b"y" * (megabyte + 1))
        self.prompt()
        self.assertEqual(megabyte, len(self.notes("show", path)))
        self.assertNeverKept(b"yyyy")
        self.assertIn(b"bigger.md", self.notes("status"))

    def test_the_texts_are_packed(self):
        path = self.note("skills/sync/state.jsonl", "".join('{"id": %d, "text": "a line"}\n' % number for number in range(20000)))
        for turn in range(5):
            with open(path, "a") as file:
                file.write("%d\n" % turn)
            self.prompt()
        self.assertEqual(5, len(self.versions(path)))
        self.assertLess(os.path.getsize(os.path.join(self.history, "history.db")), os.path.getsize(path))

    def test_a_place_with_too_many_files_does_not_spoil_the_others(self):
        self.project_note("CLAUDE.md")
        rule = self.project_note(".claude/rules/git.md", own("rule"))
        first = self.project_note(".claude/rules/data/first.txt", "a line of data\n" * 25)
        agent = self.project_note(".claude/agents/a.md", own("agent"))
        for number in range(10200):
            os.link(first, os.path.join(os.path.dirname(first), "%d.txt" % number))
        self.assertSilent(self.start())
        self.assertIn("my project/.claude/rules/data (not all of it: the limit for one place is 10,000 files and 50 MB)",
                      self.notes("status").decode())
        self.assertIn(b"Not kept: 1 file or folder.\n", self.notes("status"))
        self.assertRegex(self.notes("status").decode(), "^(9,999|10,000) notes")
        for number in range(100):
            os.remove(os.path.join(os.path.dirname(first), "%d.txt" % number))
        self.assertSilent(self.stop())  # nobody can tell what was lost there
        os.remove(rule)
        os.remove(agent)
        self.assertTells(self.stop(), ".claude/rules/git.md is gone", ".claude/agents/a.md is gone")

    def test_a_place_with_too_much_text_does_not_spoil_the_others(self):
        for number in range(60):
            self.project_note(".claude/rules/%d/data.md" % number, "%d %s" % (number, "a" * (1024 * 1024 - 10)))
        rule = self.project_note(".claude/rules/git.md", "rule " + TEXT)
        self.assertSilent(self.start())
        self.assertRegex(self.notes("status").decode(), r"^5\d notes")
        self.assertIn("and 50 MB)", self.notes("status").decode())
        self.assertEqual(self.read(rule), self.notes("show", rule))
        self.assertLess(len(self.read(os.path.join(self.history, "history.db"))), 1024 * 1024)

    def test_only_text_is_kept(self):
        self.note("skills/logo/logo.png", b"\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR a picture")
        path = self.note("rules/latin.md", b"gr\xfc\xdfe\r\n")
        self.prompt()
        self.assertNeverKept(b"a picture")
        self.assertEqual(b"gr\xfc\xdfe\r\n", self.notes("show", path))

    def test_a_link_counts_with_the_text_it_leads_to(self):
        target = self.write(os.path.join(self.home, "dotfiles", "CLAUDE.md"), "one")
        rules = os.path.dirname(self.write(os.path.join(self.home, "dotfiles", "rules", "git.md"), "in a folder"))
        link = os.path.join(self.claude, "CLAUDE.md")
        os.symlink(target, link)
        os.symlink(rules, os.path.join(self.claude, "rules"))
        self.prompt()
        self.write(target, "two")
        self.prompt()
        self.assertEqual(b"one", self.notes("show", link, "1"))
        self.assertEqual(b"two", self.notes("show", link, "2"))
        self.assertEqual(b"in a folder", self.notes("show", os.path.join(self.claude, "rules", "git.md")))

    def test_a_project_behind_a_link_is_the_same_project(self):
        self.project_note("CLAUDE.md")
        self.prompt()
        self.env["CLAUDE_PROJECT_DIR"] = os.path.join(self.home, "shortcut")
        os.symlink(self.project, self.env["CLAUDE_PROJECT_DIR"])
        self.prompt()
        self.assertIn(b"1 note, 1 version,", self.notes("status"))
        self.project_note("CLAUDE.md", "new")
        self.prompt()
        self.assertIn(b"1 note, 2 versions,", self.notes("status"))

    def test_links_that_lead_nowhere_or_in_a_circle_do_no_harm(self):
        path = self.note("rules/git.md")
        folder = os.path.dirname(path)
        os.symlink(folder, os.path.join(folder, "circle"))
        os.symlink("nowhere.md", os.path.join(folder, "dead.md"))
        os.symlink("git.md/inside", os.path.join(folder, "dead.md too"))
        os.symlink("itself.md", os.path.join(folder, "itself.md"))
        self.assertSilent(self.prompt())
        self.assertSilent(self.stop())
        said = self.notes("status")
        self.assertIn(b"1 note,", said)
        self.assertNotIn(b"dead.md", said)

    def test_a_pipe_or_a_device_does_not_hang(self):
        path = self.note("rules/git.md")
        os.mkfifo(os.path.join(self.claude, "rules", "pipe.md"))
        os.symlink("/dev/zero", os.path.join(self.claude, "rules", "zero.md"))
        self.assertSilent(self.prompt())
        self.assertEqual(TEXT.encode(), self.notes("show", path))

    def test_another_folder_for_claude_code_is_respected(self):
        self.env["CLAUDE_CONFIG_DIR"] = os.path.join(self.home, ".claude-work")
        path = self.write(os.path.join(self.home, ".claude-work", "rules", "git.md"), "at work")
        self.prompt()
        self.assertEqual(b"at work", self.notes("show", path))

    def test_the_history_is_for_its_owners_eyes_only(self):
        os.makedirs(self.history)
        os.chmod(self.history, 0o777)
        old = os.umask(0)
        self.addCleanup(os.umask, old)
        self.note("rules/git.md")
        self.prompt()
        self.assertEqual(0o700, stat.S_IMODE(os.stat(self.history).st_mode))
        for name in os.listdir(self.history):
            self.assertEqual(0o600, stat.S_IMODE(os.stat(os.path.join(self.history, name)).st_mode), name)

    def test_the_history_can_be_moved(self):
        self.note("rules/git.md")
        self.env["NOTES_KEEPER_DIR"] = os.path.join(self.root, "elsewhere")
        self.prompt()
        self.assertTrue(os.listdir(self.env["NOTES_KEEPER_DIR"]))
        self.assertFalse(os.path.exists(self.history))
        self.assertIn(b"1 note", self.notes("status"))

    def test_the_setting_can_begin_with_a_tilde(self):
        path = self.note("rules/git.md")
        self.env["NOTES_KEEPER_DIR"] = "~/a history"
        self.prompt()
        self.assertEqual([], os.listdir(self.project))
        self.assertTrue(os.listdir(os.path.join(self.home, "a history")))
        self.assertEqual(TEXT.encode(), self.notes("show", path))
        os.remove(path)
        self.stop()
        [command] = self.prompt().commands
        self.type(command)
        self.assertEqual(TEXT.encode(), self.read(path))

    def test_the_setting_cannot_be_a_path_that_means_another_place_in_each_folder(self):
        self.note("rules/git.md")
        self.env["NOTES_KEEPER_DIR"] = "a history"
        said = self.prompt().person
        self.assertIn("nothing is being kept", said)
        self.assertIn('NOTES_KEEPER_DIR is "a history". It has to be a full path', said)
        self.assertIn(b"has to be a full path", self.notes("status", fails=True))
        self.assertEqual([], os.listdir(self.project))
        self.env["NOTES_KEEPER_DIR"] = os.path.join(self.project, "a history")
        self.prompt()
        self.assertIn(b"1 note", self.notes("status"))
        self.env["NOTES_KEEPER_DIR"] = "a history"
        self.assertIn(b"has to be a full path", self.notes("status", fails=True))


if __name__ == "__main__":
    unittest.main()
