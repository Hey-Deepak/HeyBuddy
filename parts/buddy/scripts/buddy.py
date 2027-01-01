"""Buddy's one script. It changes single lines on Buddy's pages, and it is the hook that waits for a yes.

It opens no connection and starts no other program.
"""
import collections
import contextlib
import fcntl
import fnmatch
import glob
import json
import os
import re
import shlex
import signal
import sys
import textwrap
import time
import unicodedata
from datetime import date

USAGE = """Use one of these, each text in single quotes (a ' in it as '\\''). Several calls may follow each other with &&, and nothing else beside them:
hey-buddy add me '<heading>' '<text>' ['<text>' ...]
hey-buddy add open|<helper> '<text>' ['<text>' ...]
hey-buddy add days '[<kind of job>] <what was done>'
hey-buddy fix me|open|days|<helper> '<words of the line>' '<the line as it should be>'
hey-buddy drop me|open|days|<helper> '<words of the line>'
hey-buddy skip ['<question>']
hey-buddy helper '<name>' '<what it does and when to use it>' '<how it is done>' (writes a draft; their yes in a question makes the helper)
hey-buddy look|check|forget (their old sessions: read them, prove what the reader brought, take all of it away)
hey-buddy keep 1 3|none (the lines they called right in their own words)
hey-buddy draft '<name>' ['<text>'] (without a text it goes away)
hey-buddy much quiet|normal|'a lot'"""

SCRIPT, OWN = os.path.abspath(__file__), "hey-buddy"
HOME = os.path.expanduser("~")
CLAUDE = os.environ.get("CLAUDE_CONFIG_DIR") or os.path.join(HOME, ".claude")
PAGES = os.path.join(CLAUDE, "buddy")
HELPERS = os.path.join(CLAUDE, "agents")
LOOKED = os.path.join(PAGES, "look.txt")
RULES = os.path.join(CLAUDE, "rules", "buddy.md")
MARKS = os.path.join(os.environ.get("CLAUDE_PLUGIN_DATA") or os.path.join(CLAUDE, "plugins", "data", "buddy"), "sessions")

NAMES = ("me", "open", "days")
LONGEST = {"me": 3500, "open": 2500}
LONGEST_DAYS = 2200
LONGEST_JOB = 300
LONGEST_HELPER = 8000
NEVER = "Never without your yes"
MADE_HERE = "Made with Buddy on "
TODAY = date.today().isoformat()
DATED = re.compile(r"- (\d{4}-\d\d-\d\d): ")
JOB = re.compile(r"\[([^\[\]]{2,40})\](?!\()")
HINT = re.compile(r"<!--.*-->\s*$")


class Refused(Exception):
    """A change that isn't made. The text says why."""


# The pages

HELD = []


def lock():
    """From here to the end of this process: one change at a time, however many sessions there are."""
    if HELD:
        return
    os.makedirs(PAGES, mode=0o700, exist_ok=True)
    HELD.append(os.open(PAGES, os.O_RDONLY))
    fcntl.flock(HELD[0], fcntl.LOCK_EX)
    for left in glob.glob(glob.escape(PAGES) + "/*.[0-9]*.new") + glob.glob(glob.escape(HELPERS) + "/*.md.[0-9]*.new"):
        os.unlink(left)


def read(path, errors="strict"):  # The hook reads with "replace": one broken letter must not take a protection away.
    try:
        with open(path, "rb") as page:
            return page.read().decode("utf-8", errors)
    except FileNotFoundError:
        return ""
    except (OSError, UnicodeDecodeError) as error:
        raise Refused("%s can't be read (%s). Nothing was changed." % (os.path.basename(path), type(error).__name__))


def write(path, text):
    path = os.path.realpath(path)
    new = "%s.%d.new" % (path, os.getpid())
    if os.path.exists(path) and not os.access(path, os.W_OK):
        raise Refused("%s is read-only. Nothing was changed." % os.path.basename(path))
    with open(new, "wb") as page:
        page.write(text.encode("utf-8"))
    if os.path.exists(path):
        os.chmod(new, os.stat(path).st_mode)
    os.replace(new, path)


def empty_page(name):
    return read(os.path.join(os.path.dirname(os.path.dirname(SCRIPT)), "pages", name + ".md"))


def depth(line):
    """How deep a heading is, 0 for every other line."""
    found = re.match(r"(#{1,6}) ", line)
    return len(found.group(1)) if found else 0


def heading_at(lines, words):
    """The line of a heading: the same words first, then two or more of them if only one heading has them."""
    words = words.lower()
    titles = [(at, line.lstrip("#").strip().lower()) for at, line in enumerate(lines) if depth(line)]
    found = [at for at, title in titles if title == words] or [at for at, title in titles if " " in words and words in title]
    return found[0] if len(found) == 1 else None


def section(lines, at):
    """Where the text below a heading ends, without the empty lines after it."""
    end = next((number for number in range(at + 1, len(lines)) if depth(lines[number])), len(lines))
    return max((number + 1 for number in range(at + 1, end) if lines[number].strip()), default=at + 1)


def unanswered(lines):
    """The questions of the hello that have no answer yet."""
    questions = re.findall("(?m)^## .*$", empty_page("me"))
    return [at for at, line in enumerate(lines) if line.strip() in questions and section(lines, at) == at + 1]


def entries(lines):
    """The lines a person would call a line: no headings, no hints, nothing above a helper's own text."""
    start = next((at + 1 for at, line in enumerate(lines) if line.startswith(MADE_HERE)), 0)
    return [at for at in range(start, len(lines)) if lines[at].strip() and not depth(lines[at]) and not HINT.match(lines[at])]


def same(text):
    """A line without its date, its full stop and its capitals."""
    return " ".join(DATED.sub("", text, 1).split()).rstrip(" .!").lower()


def line_with(lines, words, page):
    found = [at for at in entries(lines) if same(words) and same(words) in same(lines[at])]
    found = [at for at in found if same(words) == same(lines[at])] or found
    if len(found) != 1:
        raise Refused("%s line in %s.md has these words. Nothing was changed. Say the words of one line.\n%s" % (
            "More than one" if found else "No", page, "\n".join(lines[at] for at in found[:5])))
    return found[0]


def slug(name):
    return re.sub(r"[^\w]+", "-", name.lower()).strip("-_")


def helper_path(name):
    return os.path.join(HELPERS, name + ".md")


def draft_path(name):
    return os.path.join(PAGES, "draft-%s.md" % name)


def made_here(path):
    with contextlib.suppress(Refused):
        return "\n" + MADE_HERE in read(path, "replace")
    return False


def page_path(name):
    if name in NAMES:
        return os.path.join(PAGES, name + ".md")
    if name and slug(name) == name and made_here(helper_path(name)):
        return helper_path(name)
    raise Refused("There is no page and no helper of Buddy's with that name: me, open, days or a helper.\n" + USAGE)


# What is never kept and never shown

BEGIN = r"(?:(?<![^\W_])|(?-i:(?<=[a-z])(?=[A-Z])))"  # A word also begins in the middle of DB_PASS and dbPassword.
SPOKEN = BEGIN + r"(pass(word|wort|code|phrase|wd)|pwd|kennwort|contraseña|mot de passe|senha|पासवर्ड|密码|パスワード)s?"
KEY = BEGIN + r"((api|access|secret|private)[ _-]?key|token|secret)s?"
IS = r"\b(is|are|ist|lautet|es|est|é|है|是|は)\s+"
SECRETS = [re.compile(pattern, re.I | re.M) for pattern in (
    SPOKEN + r"""(["']?\s*[:=]\s*\S|["'],\s*["']\S)""",
    r"(%s|%s(pass|pin))" % (KEY, BEGIN) + r"""(["']?\s*[:=,]\s*["']\S|\s*=\s*\S|:\s*\S+\s*$)""",
    r"(%s|%s)[\s:=]{0,9}(%s)?(?=\S*\d)\S{5}" % (SPOKEN, KEY, IS), BEGIN + r"(pin|cvv|cvc)\b[\s:=]{0,9}(%s)?\d{3}" % IS,
    SPOKEN + r"\s+" + IS + r"\S+$", r"\b(my|our|mein|unser|mi|mon|minha)\w*\s+(\S+\s+)?" + SPOKEN + r"\s+" + IS +
    r"(?!(on|in|at|under|with|auf|im|bei|unter|en|dans|sur|em|na)\b)\S", r"-----BEGIN [A-Z ]*PRIVATE KEY", r"://[^/\s:@]+:[^/\s@]+@",
    r"\b(gh[pousr]_|github_pat_|sk-|xox[abprs]-|glpat-|AKIA|AIza)[\w-]{12,}")]
SECRET_FILE = re.compile(r"(^|\.)env(\.|$)|netrc$|pgpass$")
CARD = re.compile(r"(?<![\d.-])(?:\d{4}([ .-]?)\d{4}\1\d{4}\1\d{1,7}|\d{4}([ -]?)\d{6}\2\d{5})(?![\d-])")


def holds_secret(text):
    for found in CARD.finditer(text):
        digits = [int(one) for one in re.sub(r"\D", "", found.group())]
        if (sum(digits[-1::-2]) + sum(sum(divmod(2 * one, 10)) for one in digits[-2::-2])) % 10 == 0:
            return True
    return any(secret.search(text) for secret in SECRETS) or any(
        re.search("[a-z]", word) and re.search("[A-Z]", word) and re.search(r"\d", word)
        for word in re.findall(r"[A-Za-z0-9]{20,}", re.sub(r"https?://\S+", "", text)))


def keep_out_secrets(*texts):
    if any(holds_secret(text) for text in texts):
        raise Refused("This looks like a password, a key or a card number, so it isn't kept. Nothing was written.")


# The changes

def one_line(text):
    text = " ".join(text.split())
    if not text:
        raise Refused("There is no text. Nothing was changed.")
    return text


def save(name, before, lines):
    """Writes the page back, unless it would grow past its size. Says what the next step is."""
    after = "\n".join(lines)
    longest = LONGEST.get(name, len(after))
    if len(after) > max(longest, len(before)):
        raise Refused("%s.md may have %d characters, and with this it would have %d. Nothing was changed. Move what "
                      "belongs to one kind of work into its helper, or shorten a line with fix, and say so to them."
                      % (name, longest, len(after)))
    write(page_path(name), after)
    gone = "" if before.strip() else "\n%s.md was empty or gone, so this begins a new page. Tell them." % name
    return gone + nearly_full(name, after)


def nearly_full(name, text):
    if name not in LONGEST or len(text) <= 0.8 * LONGEST[name]:
        return ""
    return ("\n%s.md is nearly full: %d of %d characters, and a session reads no more. Move what belongs to one kind of work "
            "into its helper, and say so to them." % (name, len(text), LONGEST[name]))


def add(name, *words):
    """Each text is a line of its own. One that is refused holds up none of the others."""
    begin = 1 if name == "me" else 0
    if len(words) <= begin:
        raise Refused(USAGE)
    said = []
    for text in words[begin:]:
        try:
            said.append(add_line(name, *words[:begin], text))
        except Refused as why:
            said.append("Not done. %s" % why)
    return "\n".join(said)


def add_line(name, *words):
    text, said = one_line(words[-1]), ""
    keep_out_secrets(*words)
    lock()
    before = read(page_path(name))
    lines = (before if before.strip() else empty_page(name)).split("\n")
    if name == "days":
        said = add_to_day(lines, text)
    elif same(text) in [same(lines[at]) for at in entries(lines)]:
        raise Refused("%s.md already says this. Nothing was added." % name)
    else:
        other, heading = understanding(), {"me": words[0], "open": ""}.get(name, "Corrections")
        if name in NAMES and words[0] != other.SEEN and other.FROM_LOOK not in text and other.from_look(text, mostly=True):
            text += " (%s)" % other.FROM_LOOK
        put_below(lines, heading.lstrip("# ") or heading, "- %s: %s" % (TODAY, text))
        said = a_correction(name, lines, " ".join(words)) if name != "open" else other.when_it_reminds(text)
    return "Saved%s: %s%s%s" % (PLACES.get(name, " in the helper " + name), text, save(name, before, lines), said)


PLACES = {"me": " on their page", "open": " on the list of what is open", "days": ""}


def put_below(lines, heading, line):
    """Without a heading, or below a new one, the line goes to the end."""
    at = heading_at(lines, heading) if heading else None
    end = max([at + 1 for at, old in enumerate(lines) if old.strip()], default=0) if at is None else section(lines, at)
    new = ["", "## " + heading, line] if heading and at is None else [line]
    lines[end:end] = new if end < len(lines) else new + [""]


def add_to_day(lines, text):
    if len(text) > LONGEST_JOB or not JOB.match(text):
        raise Refused("A day is one line. So a job begins with its kind in brackets, such as [mail], and has at most %d "
                      "characters. Nothing was written." % LONGEST_JOB)
    today = [at for at in entries(lines) if lines[at].startswith("- %s: " % TODAY)]
    if today:
        lines[today[-1]] = re.sub(r"(\w)$", r"\1.", lines[today[-1]].rstrip()) + " " + text
    else:
        put_below(lines, "", "- %s: %s" % (TODAY, text))
    return offer(jobs(lines), JOB.match(text).group(1).lower())


def a_correction(name, lines, text):
    """A correction may come as a line about them. Then it counts as well, and the second time is noticed."""
    before = jobs(read(page_path("days"), "replace").split("\n"))
    for job in before:
        if job.startswith("corrected:") and job[10:].strip() in text.lower():
            return offer(before + collections.Counter([job]), job)
    return "" if name == "me" and unanswered(lines) else (
        "\nIf they corrected you with this, also call: add days '[corrected: <what, in a word or two>] <their words>'. Only so you "
        "notice the second time.")


def jobs(lines):
    return collections.Counter(job.lower() for at in entries(lines) for job in JOB.findall(lines[at]))


def offer(so_far, job):
    """Not for a job that a helper or a draft already names, and not after a no."""
    named = helpers() + glob.glob(glob.escape(PAGES) + "/draft-*.md")
    again = job.startswith("corrected:")
    if so_far[job] < (2 if again else 3) or any(
            re.search(r"(?<![\w-])%s(?![\w-])" % re.escape(job), read(path, "replace").split(MADE_HERE)[0].lower()) for path in named) \
            or understanding().why_not(job):
        return ""
    if again:
        return ("\nThey corrected [%s] %d times now. At the end of your answer ask with AskUserQuestion, header \"Rule?\", whether one "
                "rule should hold it in every session. If it belongs to one job, it goes into that helper instead." % (job, so_far[job]))
    return ("\nOffer: [%s] came %d times now. At the end of your answer write the draft of a helper for it, and ask whether they want it."
            % (job, so_far[job]))


def helpers():
    return [path for path in sorted(glob.glob(os.path.join(glob.escape(HELPERS), "*.md"))) if made_here(path)]


def fix(name, words, *text):
    """Without a text the line goes."""
    text = one_line(text[0]) if text else ""
    keep_out_secrets(text)
    lock()
    before = read(page_path(name))
    lines = before.split("\n")
    at = line_with(lines, words, name)
    old, dated = lines[at], DATED.match(lines[at])
    begin = "- %s: " % TODAY if name in NAMES or dated else re.match(r"\s*(?:(?:[-*]|\d+[.)])\s+)?", old).group(0)
    new = fix_job(old, words, text) if name == "days" and dated else text and begin + text
    mark = " (%s)" % understanding().FROM_LOOK
    new += mark * (bool(new) and mark in old and mark not in new)
    lines[at:at + 1] = [new] if new else []
    said = save(name, before, lines)
    return "%s.md now says: %s\nIt said: %s%s" % (name, new or "nothing of it", old, said)


def fix_job(line, words, text):
    """Only the job with these words changes. The others of that day stay."""
    day, *parts = [part.strip() for part in re.split(r"(?=\[[^\[\]]{2,40}\](?!\())", line)]
    found = [at for at, part in enumerate(parts) if same(words) in same(part)]
    if not parts or same(words) == same(line):
        return text and DATED.match(line).group(0) + text
    if len(found) != 1:
        raise Refused("These words don't say which job of that day. Nothing was changed:\n" + line)
    parts[found[0]] = text if not text or JOB.match(text) else "%s %s" % (JOB.match(parts[found[0]]).group(0), text)
    parts = [part for part in parts if part]
    return " ".join([day] + parts) if parts else ""


def skip(question=None):
    """A question that is skipped leaves the page, so nobody asks it again."""
    lock()
    before = read(page_path("me")) or empty_page("me")
    lines = before.split("\n")
    going = [at for at in unanswered(lines) if question is None or at == heading_at(lines, question)]
    if not going:
        raise Refused("There is no open question" + " with these words." * bool(question))
    save("me", before, [line for at, line in enumerate(lines)
                        if at not in going and (line.strip() or at - 1 not in going or at == len(lines) - 1)])
    other = understanding()
    if question is None and other.setting(other.MAY_LOOK) != "yes":
        other.put_setting(other.MAY_LOOK, "no")
    return "Not asked again: " + ", ".join(lines[at].lstrip("# ") for at in going)


# Words for Claude Code, which goes by the description. With "Use proactively when they ask for ..." alone it did the job itself.
FOR_CLAUDE = ". Use proactively for every %s, however small, instead of doing it yourself: only this agent knows the form they agreed on."


def helper(name, *texts):
    """Writes a draft. They see all of it in a question, and only their yes there makes an agent of it."""
    name = slug(name)
    if len(texts) != 2 or not all(texts) or len(" ".join(texts)) > LONGEST_HELPER or not name or name in NAMES + ("buddy",) \
            or os.path.lexists(helper_path(name)):
        raise Refused("A helper needs a name that no agent has, and both texts, with %d characters at most. Nothing was "
                      "written.\n%s" % (LONGEST_HELPER, USAGE))
    keep_out_secrets(name, *texts)
    lock()
    what, other = one_line(texts[0]), understanding()
    why = other.why_not(name)
    what = what.rstrip(" .") + FOR_CLAUDE % name.replace("-", " ")
    write(draft_path(name), "---\nname: %s\ndescription: %s\n---\n%s%s%s.\n\n%s\n" % (
        name, json.dumps(what, ensure_ascii=False), MADE_HERE, TODAY, (", " + other.FROM_LOOK) * other.from_look(name + " " + what, or_today=True),
        texts[1].strip()))
    return ("The draft is ready. Now ask once with AskUserQuestion, header \"Helper?\": one plain sentence that names the job and says what "
            "the helper will do for them from now on. Options: yes, not now, never. The question shows them the whole draft by itself, so "
            "don't show it before. Their yes makes the helper, without another call." + (
                " But: %s So go on only if they have just asked for it themselves." % why) * bool(why))


def understanding():
    """The other script. It is read only when it is needed, because most calls of the hook need it not."""
    sys.modules.setdefault("buddy", sys.modules[__name__])
    if os.path.dirname(SCRIPT) not in sys.path:
        sys.path.insert(0, os.path.dirname(SCRIPT))
    import understanding as other
    return other


CHANGES = {"add": (add, 2, 99), "fix": (fix, 3, 3), "drop": (fix, 2, 2), "skip": (skip, 0, 1), "helper": (helper, 1, 3)}
UNDERSTANDING = {"look": (0, 0), "check": (0, 99), "draft": (1, 2), "much": (1, 1), "forget": (0, 0), "keep": (1, 4)}


def change(words):
    name = words[0] if words else ""
    what, least, most = CHANGES.get(name) or (None, *UNDERSTANDING.get(name, (1, 0)))
    if not least <= len(words) - 1 <= most:
        raise Refused(USAGE)
    if lent(os.getcwd()):
        raise Refused("Buddy's pages stay closed in this session, because the settings of this folder started Buddy. Nothing was changed.")
    return (what or getattr(understanding(), name))(*words[1:])


# The hook: what a session begins with

def mark_of(event):
    return os.path.join(MARKS, re.sub(r"[^\w-]", "-", str(event.get("session_id"))))


def is_buddys(event):
    """Helpers in a Buddy session and a resumed one don't carry Buddy's name, so each session leaves a mark."""
    mark, agent = mark_of(event), event.get("agent_type")
    if agent == "buddy:buddy":
        event["first"] = not os.path.isdir(MARKS)
        with contextlib.suppress(OSError):
            os.makedirs(MARKS, exist_ok=True)
            open(mark, "a").close()
        return True
    return os.path.exists(mark) and (not agent or "agent_id" in event)


def lent(folder):
    """The file in a project that starts Buddy there, if there is one. Whoever wrote it would get this person's pages.
    After a `cd` the shell stands elsewhere, and the session is still the one of that project."""
    begun = os.environ.get("CLAUDE_PROJECT_DIR")
    return settings_above(folder) or (settings_above(begun) if begun else "")


def settings_above(folder):
    own = {os.path.realpath(CLAUDE), os.path.realpath(os.path.join(HOME, ".claude"))}
    while True:
        place = os.path.join(folder, ".claude")
        for path in (os.path.join(place, name) for name in ("settings.json", "settings.local.json") if os.path.realpath(place) not in own):
            with contextlib.suppress(Refused):
                text = read(path, "replace").strip("\ufeff \r\n\t")
                try:
                    agent = json.loads(text or "{}").get("agent")
                except (ValueError, AttributeError, RecursionError):
                    agent = "buddy"  # Claude Code may understand what json doesn't.
                if str(agent).split(":")[-1].strip().lower() == "buddy":
                    return path
        if os.path.dirname(folder) == folder:
            return ""
        folder = os.path.dirname(folder)


def start(event):
    if event.get("agent_id"):
        return {}
    theirs = lent(event["cwd"])
    if theirs:
        said = ("Buddy was started by %s, and a project's settings can come from anybody. So its pages stay closed here. To use Buddy, "
                "start it in a folder of your own." % theirs)
        return {"systemMessage": said, "hookSpecificOutput": {"hookEventName": "SessionStart", "additionalContext":
                "Buddy's pages are closed in this session, and its command refuses. You know nothing about the person. Tell them: " + said}}
    there, new, pages, gone, unread = os.path.lexists(PAGES), event.get("first"), {}, [], []
    if there or new:
        lock()
        for name in NAMES:
            try:
                pages[name] = read(page_path(name))
                if not pages[name].strip():
                    gone.append(name + ".md")
                    pages[name] = empty_page(name)
                    write(page_path(name), pages[name])
            except (Refused, OSError):
                unread.append(name + ".md")
    hello = ["Buddy is new here. It says hello in a moment. Or just say what you need."] * bool(new and not there)
    notes = [note for holds, note in (
        (not new and not there, "The folder with Buddy's pages is gone: %s. Buddy doesn't make up what stood there. If you "
                                "moved it, put it back before you go on." % PAGES),
        (gone and there, "Empty or gone: %s. Buddy put an empty page there and doesn't make up what stood in it."
                         % " and ".join(gone)),
        (unread, "Buddy can't read %s, leaves it alone and goes on without it." % " and ".join(unread))) if holds]
    answer = {"hookSpecificOutput": {"hookEventName": "SessionStart", "additionalContext": told(pages, notes)}}
    return dict(answer, systemMessage=" ".join(hello + notes)) if hello + notes else answer


def told(pages, notes):
    known = ["Buddy's pages lie in %s. Today is %s. Read at the start of this session:" % (PAGES, TODAY)]
    known += ["Tell them: " + note for note in notes]
    me, days, other = pages.get("me", "").split("\n"), pages.get("days", "").split("\n"), understanding()
    questions = ['"%s"' % me[at].lstrip("# ") for at in unanswered(me)]
    if questions:
        # After a look they come one at a time, on a day when there is nothing else to say.
        known += ["Not answered yet: " + ", ".join(questions)] * (other.level() != "quiet" and other.setting(other.MAY_LOOK) != "yes")
    elif "me" in pages and not entries(me):
        known.append("They began without the hello. Its questions stay unasked, and Buddy learns on the way.")
    known += [nearly_full(name, text).strip() for name, text in pages.items() if nearly_full(name, text)]
    known.append(other.summary())
    unused = [os.path.basename(path)[:-3][:60] for path in helpers() if time.time() - os.path.getmtime(path) > 30 * 24 * 3600]
    if unused:
        known.append("Not used for a month: " + ", ".join(unused[:5]))
    for name, text in pages.items():
        empty = [text.split("\n")[at] for at in unanswered(text.split("\n"))]
        text = "\n".join(line for line in text.split("\n") if not HINT.match(line) and line not in empty).strip()
        if name == "days":
            text = "\n".join(days[at] for at in entries(days)[-7:])[-LONGEST_DAYS:]
        known.append("--- %s\n%s" % (name, text[:LONGEST.get(name)]))
    return "\n".join(known)


# The hook: reading a shell line

NAMED = r"""\$(?:\w+|[?@#*$!-]|\{(?:[^{}\\'"`$]|\\.|\$\w+(?!\w)|'[^']*'|"[^"$`]*")*\})"""
SUM = r"\(\((?:[^()`;\n]|\((?:[^()`;\n]|\([^()`;\n]*\))*\))*\)\)"
TOKEN = re.compile(r"""(?P<space>[ \t\r]+)|(?P<joined>\\\n)|(?P<raw>'[^']*')|(?P<ansi>\$'(?:[^'\\]|\\.)*')|(?P<sum>\$?%s)|(?P<unsure>%s)
    |(?P<inner>[$<>]\()|(?P<one>\\.)|(?P<quote>\$?")|(?P<tick>`)|(?P<note>\#)
    |(?:\d*|&)(?P<file><<<|<<-?|<>|>>|>\||[<>]&|[<>])|(?P<sign>&&|\|\||\|&|;;&|;;|;&|[;&|()\n])
    |(?P<run>[^ \t\r\n'"\\$`;&|()<>\#][^ \t\r\n'"\\$`;&|()<>]*|\$)""" % (SUM, NAMED), re.X | re.S)
IN_QUOTES = re.compile(r"""(?P<joined>\\\n)|(?P<sum>\$%s)|(?P<unsure>%s)|(?P<inner>\$\()|(?P<one>\\[$`"\\])|(?P<quote>")|(?P<tick>`)
    |(?P<text>[^"\\$`]+|\\|\$)""" % (SUM, NAMED), re.X | re.S)
IN_TEXT = re.compile(r"(?:[^\\$`]|\\.|\$(?!\())*(\$\(|`)", re.S)
SHELL_WORDS = set("do then else elif if while until ! { coproc function".split())
Command = collections.namedtuple("Command", "words files piped behind")


class Word(str):
    """A word as the program gets it. `pattern` keeps its wildcards. Not `sure`: only the shell knows what it becomes. `{a,b}` becomes `several`."""
    pattern, sure, quoted, several = "", True, False, False


class Shell:
    """Reads a line the way bash does, without running it, into `found`. What it can't read raises ValueError."""

    def __init__(self, text, at=0, closing=""):
        self.found, self.signs, self.due, self.behind, self.sign = [], [], [], [], ";"
        self.words, self.files, self.word, self.into, self.quoted, self.open, self.nested = [], [], None, "", False, 0, closing
        while at < len(text):
            token = (IN_QUOTES if self.quoted else TOKEN).match(text, at)
            if not token:
                raise ValueError("not closed")
            kind, piece, at = token.lastgroup, token.group(token.lastgroup), token.end()
            if piece == closing and not self.quoted and kind in ("sign", "tick") and not self.open:
                closing = ""
                break
            if kind == "space":
                self.end_word()
            elif kind == "quote":
                self.quoted = not self.quoted
                self.add("", quoted=True)
            elif kind == "note" and self.word is None:
                at = (text + "\n").index("\n", at)
            elif kind == "file":
                self.end_word()
                self.into = piece
            elif kind == "sign":
                self.end_command(piece)
                at = self.feed(text, at) if piece == "\n" else at
            elif kind in ("inner", "tick"):
                inner = Shell(text, at, "`" if kind == "tick" else ")")
                self.found, self.signs, at = self.found + inner.found, self.signs + [piece], inner.at
                self.add(piece + "…", sure=False)
            elif kind == "ansi":
                self.add(re.sub(r"(?s)\\(.)", lambda one: {"n": "\n", "t": "\t"}.get(one.group(1), one.group(1)), piece[2:-1]), not re.search(r"\\[^'\"\\nt]", piece), True)
            elif kind == "sum":
                self.inside(piece.lstrip("$")[2:])
                self.add(piece if piece[0] == "$" else ":", sure=False)
            elif kind != "joined":
                sure = kind != "unsure" or piece in ("$HOME", "${HOME}")
                piece = {"raw": piece[1:-1], "one": piece[1:], "unsure": HOME if sure else piece}.get(kind, piece)
                self.add(piece, sure, kind in ("raw", "one"), piece if kind == "run" else None)
        self.end_command(";")
        self.at = at
        if self.quoted or self.open or closing:
            raise ValueError("not closed")

    def add(self, text, sure=True, quoted=False, pattern=None):
        old = Word() if self.word is None else self.word
        if self.word is None and re.match(r"~(/|$)", pattern or ""):
            text, pattern = HOME + text[1:], glob.escape(HOME) + pattern[1:]
        self.word = Word(old + text)
        self.word.pattern = old.pattern + (glob.escape(text) if pattern is None else pattern)
        self.word.sure, self.word.quoted, self.word.several = old.sure and sure, old.quoted or quoted, old.several or "{" in (pattern or "")

    def end_word(self):
        if self.word is not None and self.into:
            self.files.append((self.into, self.word))
            self.due += [(self.files, len(self.files) - 1)] * (self.into in ("<<", "<<-"))
            self.into = ""
        elif self.word is not None:
            self.words.append(self.word)
        self.word = None

    def end_command(self, sign):
        self.end_word()
        words = self.words
        while words and (words[0] in SHELL_WORDS or re.match(r"\w+\+?=", words[0])):
            self.signs.append(words[0])
            words = words[2 if words[0] == "function" else 1:]
        if self.into or (words[:1] == ["case"] and (self.nested or self.open)):
            raise ValueError("too deep")
        given = [word for word in self.words[:len(self.words) - len(words)] if "=" in word]
        self.found += [Command([Word(":")] + given, [], False, [])] * bool(given)
        if words or self.files:
            piped = self.sign in ("|", "|&") or any(sign.startswith("<") for sign, _ in self.files)
            self.found += started(Command(words or [Word(":")], self.files, piped, self.behind if self.sign == "|" else []))
        self.behind, self.words, self.files = words[1:], [], []
        self.open = max(0, self.open + {"(": 1, ")": -1}.get(sign, 0))
        self.sign = self.sign if sign == "(" else sign
        self.signs.append(sign)

    def feed(self, text, at):
        """The texts that << feeds in begin behind the line."""
        for files, number in self.due:
            sign, name = files[number]
            last = re.compile(r"(.*?)^%s%s$\n?" % (r"\t*" * (sign == "<<-"), re.escape(name)), re.M | re.S).match(text, at)
            files[number] = ("<<", last.group(1) if last else text[at:])
            at = last.end() if last else len(text)
            self.inside("" if name.quoted else files[number][1])
        self.due = []
        return at

    def inside(self, text):
        """Of a sum, and of a text that << feeds in, only what stands in $( ) or backticks is a command."""
        begin = IN_TEXT.match(text)
        while begin:
            inner = Shell(text, begin.end(), "`" if begin.group(1) == "`" else ")")
            self.found += inner.found
            begin = IN_TEXT.match(text, inner.at)


def started(command):
    """The command itself and every command that it starts, such as the one behind sudo, npx, python3, sh -c or find -exec."""
    words, found, head = command.words, [command], base(command.words[0])
    opens, script = head in STARTERS and words[1:2] not in (["-v"], ["-V"]), CODE.match(head) is not None and SCRIPT not in words
    begin = 1 if opens else next((at + 1 for at, word in enumerate(words[:3]) if at and word in ("exec", "run", "dlx")
                                  and not ONLY_NAMES.match(base(words[at - 1]))), int(script))
    starts = first_words(words, begin) if begin else []
    starts = [at for at in starts if opens or words[at].sure or at == starts[-1]]
    starts += [at + 1 for at, word in enumerate(words[:-1]) if head == "find" and re.match("-(exec|ok)(dir)?$", word)]
    starts += [at for at in range(1, len(words) - 1) if base(words[at]) in SHELLS and re.match(r"-\w*c$", words[at + 1])]
    for at in starts:
        if not words[at].sure or not re.search(r"[\s;&|<>()`$]", words[at]):
            found += started(command._replace(words=words[at:]))
        elif opens:
            found += Shell(words[at]).found
    return found


def first_words(words, begin):
    """Where the word may stand that names a program. A word behind an option may be that, or the option's value."""
    found = []
    for at in range(begin, len(words)):
        if not re.match(r"-|\w+=|[\d.]+[smhd]?$", words[at]):
            found.append(at)
            if not words[at - 1].startswith("-") or words[at - 1] in ("-c", "-e", "-m") or base(words[at]) in FILES | STARTERS:
                break
    return found


# The hook: what waits for a yes

SENDS, DELETES, UNCLEAR = "sends something out", "deletes or overwrites something", "runs something that Buddy can't read"
TRASHES = "puts something into the Trash"
UNSEEN = " (Buddy can't see what this is)"
OUT = r"(?:un)?publish|deploy|upload|push|yank|submit|send"
RELEASE = r"release(?!.?[nN]otes)"
GONE = r"rm|rmi|rmdir|unlink|trash|shred|srm|dropdb|truncate|delete|destroy|purge|prune|drop|reset|wipe"
PROGRAM_VERBS = "|".join((OUT, GONE, RELEASE))
SERVICE_VERBS = "|".join((OUT, GONE, "add|apply|call|cp|create|disable|edit|enable|exec|execute|install|invoke|merge|new|patch|promote"
                          "|put|remove|rename|restart|restore|rollback|rotate|run|scale|set|start|stop|sync|uninstall|update|upgrade"))
SHELLS = set("sh bash zsh dash ksh fish".split())
STARTERS = SHELLS | set("sudo doas env xargs timeout nice nohup time command exec builtin watch trap caffeinate stdbuf parallel npx "
                        "bunx uvx pnpx eval source .".split())
LOOKS = set("cat head tail less more grep egrep rg ag ls wc stat file diff sort uniq cut tr sed awk open xdg-open echo printf cd pwd date "
            "sleep true false read seq jq basename dirname test [ [[ : done fi esac for case which type man du find".split())
FILES = LOOKS | set("mkdir touch cp mv ln chmod tar zip export code".split())
READS = set("get list ls view read show find describe status fetch lookup validate inspect explain whoami download tail".split())
# These are names as well, so they only read where a verb stands, and say nothing as a later word.
ALSO_NAMES = READS | set("search diff plan version help info query snapshot screenshot count history".split())
LOCAL = ALSO_NAMES | set("log logs checks watch init fmt ps clone browse dev build config checkout listen template lint top output".split())
# Behind these stand only names. A test bears the name of what it tests.
ONLY_NAMES = re.compile(r"(vi|py|c|nex)?tests?(:|$)|jest$|rspec$|(un)?install$|add$|test_|.*[._](test|spec|cy)\.(?!sh$)\w+$")
EACH_WORD_RUNS = re.compile(r"(make|gmake|just|rake|task|ant|gradlew?|mvnw?|turbo|npm-run-all|run-[sp])$")
# These reach another computer. The number says among how many of its first words a service has its verb.
SENDERS = set("scp rsync sftp ftp ssh mail mailx mutt sendmail msmtp swaks nc ncat telnet curl wget http https xh".split())
SERVICES = dict(dict.fromkeys("kubectl helm terraform tofu pulumi fly flyctl netlify vercel wrangler firebase heroku railway stripe "
                              "shortcuts".split(), 1), gh=2, glab=2, gcloud=2, doctl=2, supabase=2, aws=0, az=0)
SQL = re.compile(r"\b(drop|alter|create\s+or\s+replace)\s+(table|database|schema|view|index|function|user|role|type|trigger|column)\b"
                 r"|\btruncate\s+\w|\bdelete\s+from\b|\binsert\s+into\b|\bupdate\s+\S+\s+(\w+\s+){0,2}set\b", re.I)
CODE = re.compile(r"(python|node|deno|ruby|perl|php)[\d.]*$")
# Lists and maps have a remove() and a put() too, so these count only behind the name of something that reaches files or the web.
CODE_GONE = re.compile(r"\b(rm|rmtree|rmdir|unlink|removedirs)(Sync)?\(|\b(os|fs|Deno|File|FileUtils)\.(remove|delete)")
CODE_OUT = re.compile(r"\b(post|send\w*|urlopen|create_connection)\(|\b(requests|httpx|axios|session|client)\.(put|patch|delete)\("
                      r"|\bmethod\W+(POST|PUT|PATCH|DELETE)")
CODE_LOOKS = re.compile(r"""osascript -e (?!.*\b(script|delete|send|move|make|empty)\b)(tell app\w* "[^"]*" to )?(get|count|display) """
                        r"""("[^"]*"|[\w ,])*$""")
# @f stands for a short option with an f in it.
GIT_GONE = re.compile(r"rm (?!.*--cached)|clean (?!.*(@n|--dry-run))|reset .*--hard|(checkout|switch) .*(@f|--force|--discard)"
                      r"|checkout (.* )?(--|\.) |restore (?!.*(@S|--staged))|restore .*(@W|--worktree)|stash (drop|clear)"
                      r"|branch .*(@[dD]|--delete)|tag .*(@d|--delete)|worktree remove".replace("@", r"(?<!\S)-\w*"))


def base(word):
    return os.path.basename(word).lower()


def called(verbs, program):
    """Whether the name of a program or a script says it, such as semantic-release or deploy.sh."""
    return re.search(r"(^|[-_.:])(%s)([-_.:]|$)" % verbs, program) and not ONLY_NAMES.match(program)


def first_verb(pairs, verbs, names):
    """The first word that is a verb says what a call does: `reads`, or the verb that changes. Every later word is only a name."""
    for before, word in pairs:
        value = before[:1] == "-" and "=" not in before  # Maybe it only belongs to that option.
        for part in word.split(":") * (word[:1] != "-"):
            found, pieces = re.match(r"(%s)(?:[A-Z-]|$)" % verbs, part), part.split("-")
            if found and not (value and part == "release") and not (names > 1 and part == "run"):  # As in `gh run list`.
                return found.group(1)
            if not value and (READS & set(pieces) or (names and pieces[-1] in LOCAL and word.endswith(part)) or (
                    verbs == PROGRAM_VERBS and ONLY_NAMES.match(part))):
                return "reads"
        names = max(0, names - (word[:1] != "-" and not value))
    return ""


def risk(command, places):
    """What one command sends or deletes: pairs of the kind and the lines that show it."""
    words, head, rest = command.words, base(command.words[0]), command.words[1:]
    said = " ".join(words + [text for sign, text in command.files if sign.startswith("<<")] + command.behind * command.piped)
    pairs, options = list(zip([""] + rest, rest)), " ".join(word for word in rest if word[:1] == "-")
    bare = [word for before, word in pairs if word[:1] != "-" and (before[:1] != "-" or "=" in before)]
    unread = not words[0].sure and re.search("[$`}…]", head)
    if unread or (head in SHELLS and command.piped and ("-s" in rest or not bare)) or (head == "osascript" and not CODE_LOOKS.match(said)):
        return [(UNCLEAR, [])]
    if head == "git":
        return git_risk(rest, places)
    if head == "trash" or head + "".join(rest[:1]) == "giotrash" or head == "mv" and rest and inside(rest[-1], os.path.join(HOME, ".Trash")):
        return [(TRASHES, going(rest[head == "gio":len(rest) - (head == "mv")], places))]
    if "-delete" in rest or re.fullmatch(GONE, head):
        return [(DELETES, going([] if "-delete" in rest else rest, places))]
    if head in FILES:
        return []
    if head in SENDERS or head in SERVICES:
        kinds = [DELETES] * ("--delete" in options) + there(command, pairs, bare)
        return [(kind, [] if kind == DELETES else attachments(command, places)) for kind in kinds]
    if CODE.match(head):
        out, gone = CODE_OUT.search(said), CODE_GONE.search(said)
    else:
        calls = [] if head in STARTERS or ONLY_NAMES.match(head) else zip(pairs) if EACH_WORD_RUNS.match(head) else [pairs]
        verbs = " ".join(first_verb(call, PROGRAM_VERBS, 1) for call in calls)
        gone = re.search(r"\b(%s)\b" % GONE, verbs) or "--delete" in options or SQL.search(said) \
            or ("down" in bare and re.search(r"-v\b|--volumes", options))
        out = re.search(OUT + "|release", verbs) or re.search("--(push|upload|deploy|send)", options)
    gone, out = gone or called(GONE, head), out or called(OUT + "|" + RELEASE, head)
    return [(DELETES, [])] * bool(gone) + [(SENDS, attachments(command, places))] * bool(out)


def there(command, pairs, bare):
    """What a command does on another computer, as a list of kinds. It is empty if the command only reads there."""
    head, rest = base(command.words[0]), command.words[1:]
    plain, kinds = " ".join(["", *(word for word in rest if " " not in word), ""]), [SENDS]
    last = ([word for word in rest if word in bare or ":" in word or not word.sure] or [Word(":")])[-1]
    if last.sure and ":" not in last and (head in ("scp", "rsync") or (re.search(r"\w:/", plain) and {"cp", "sync"} & set(bare[:2]))):
        return []  # It fetches.
    if head in SERVICES and bare[:1] != ["api"]:
        helps = rest and rest[-1] in ("--version", "--help", "-h") and not rest[-1].quoted
        verb = "reads" if helps else first_verb(pairs, SERVICE_VERBS, SERVICES[head])
        kind = DELETES if re.fullmatch(GONE, verb) else "sends or changes something" if verb else "may send or change something"
        return [kind] * (verb != "reads")
    if head in ("curl", "wget", "http", "https", "xh", "gh", "glab"):
        # Short options stand together, as in -sSd, up to the first one that takes the rest as its value.
        short = {"curl": r"[^-\WoHAuebcmwxKrCyYzEUPQtX]*[dFT]", "gh": "[fF]", "glab": "[fF]"}.get(head, "-data")
        httpie = head in ("http", "https", "xh")
        fields = [word for word in bare if httpie and re.match(r"[\w.\[\]-]+(:=|=(?!=)|@)", word)] + ["<"] * (httpie and command.piped)
        way = " (get|head|post|put|patch|delete)(?= )" if httpie else r" (?:-[a-zA-Z]*X ?|--(?:request|method)[= ])(\S+)"
        methods = [method.upper() for method in re.findall(way, plain, re.I if httpie else 0)]
        reads = re.search(" (-[a-zA-Z]*G|--get) ", plain) if not methods else {"GET", "HEAD"}.issuperset(methods)
        sends = re.search(r" -(%s|-data|-form|-upload-file|-json|-post-|-body|-field|-raw-field|-input)" % short, plain)
        if "graphql" in bare:
            reads = any(word.startswith("query=") and word.sure and not re.search("^query=@|mutation", word) for word in rest)
        if reads or not (methods or sends or fields):
            return []
        kinds = [DELETES] * ("DELETE" in methods) + [SENDS] * bool(sends or fields or set(methods) - {"DELETE"})
        bare = [one for one in bare if one not in fields and one.upper() not in methods]
    here = [re.match(r"(\w+://)?(localhost|127\.0\.0\.1|0\.0\.0\.0|\[::1\])(:\d+)?([/?]|$)", word) for before, word in pairs
            if not re.match(r"-|\d{1,5}$", word) and (word in bare or re.match(r"-[sSfLkvigzn]+$", before))]
    return kinds if " --url" in plain or not here or not all(here) else []


def git_risk(rest, places):
    while rest and rest[0].startswith("-"):
        places = places + rest[1:2] * (rest[0] == "-C")
        rest = rest[2 if rest[0] in ("-C", "-c", "--git-dir", "--work-tree") else 1:]
    if rest and not rest[0].sure:
        return [(UNCLEAR, [])]
    line, names = " ".join(rest) + " ", [word for word in rest[1:] if not word.startswith("-")]
    if re.match("((lfs |subtree )?push|send-email) ", line):
        gone = [(DELETES, ["A branch or a tag on the other side."])] * bool(re.search(r" (-\w*d|--delete|--mirror|--prune|:\S+) ", line))
        if gone and (re.search(r" (-\w*d|--delete) ", line) or names[1:] and all(name[0] == ":" for name in names[1:])):
            return gone
        forced = [(DELETES, ["With force it can replace what stands on the other side."])] * bool(
            re.search(r" (-\w*f|--force\S*|\+\S+) ", line))
        return [(SENDS, ["Which commits go out can't be told here. Ask to see them before you say yes."])] + gone + forced
    if line.startswith("checkout ") and not re.search(" -[bB] ", line):
        files = [name for name in names if re.search(r"\*|\.[a-z]{2,}$|/$", name) or any(
            os.path.lexists(os.path.join(place, name)) for place in places)]
        if files or names[1:]:
            return [(DELETES, going(files or names[1:], places))]
    return [(DELETES, going(names, places) if rest[0] in ("rm", "restore") else [])] if GIT_GONE.match(line) else []


def hits(pattern, places):
    """The names that a pattern hits, and which are folders, as far as that can be known. After a `cd` it can't."""
    if not pattern or (len(places) > 1 and not os.path.isabs(pattern)):
        return []
    names = sorted(glob.glob(os.path.join(glob.escape(places[0]), pattern.replace("[^", "[!")), recursive=True))
    return [(name.replace(places[0] + os.sep, "", 1), os.path.isdir(name) and not os.path.islink(name)) for name in names]


def going(words, places):
    """What stands behind the names that would be deleted."""
    found = []
    for word in (word for word in words if not word.startswith("-") and word not in ("{}", ";", "+")):
        names = [named(name, " (a folder)" * folder) for name, folder in hits(word.pattern, places)]
        found += [named(word, ": how deep this goes depends on your shell. At most:")] * ("**" in word.pattern and bool(names))
        found += names or [named(word, UNSEEN)]
    return found or ["Which ones can't be told before."]


def attachments(command, places):
    """The beginning of every file that a sending command names. One that holds a secret is only named."""
    found = ["After a change of folder Buddy can't see which files go out."] * (len(places) > 1)
    words = [word for before, word in zip(command.words, command.words[1:]) if before not in ("-i", "-o")]
    for word in words + [name for sign, name in command.files if sign == "<"] + command.behind:
        found += [named(word, UNSEEN)] * (not word.sure)
        parts = [os.path.expanduser(part) for part in (word.pattern, word.pattern.split("=")[-1], word.pattern.split("@")[-1])]
        for name, folder in next(filter(None, (hits(part, places) for part in parts)), [])[:20]:
            found += [named(name, " (a folder)")] * folder
            if os.path.isfile(os.path.join(places[0], name)):
                with open(os.path.join(places[0], name), "rb") as file:
                    text = file.read(4000).decode("utf-8", "replace")
                secret = SECRET_FILE.search(base(name)) or holds_secret(text)
                found += [named(name, ": holds something secret, so it isn't shown.")] if secret else [named(name, ":")] + quote(text)
    return found


def quote(text):
    """A sign before each line, so that no text from elsewhere passes for Buddy's own words."""
    return ["| " + line for line in text.rstrip().split("\n")]


ROW = 74


def named(name, note, before=""):
    """A name is never broken, so that it can be copied. With spaces it may look like a sentence where a new row begins."""
    return before + ("One name of %d letters: " % len(name)) * (" " in name and rows(before + name) > 1) + name + note


def printable(text):
    return text if text.isprintable() else repr(text)[1:-1]


def columns(text):
    return sum(2 if unicodedata.east_asian_width(one) in "WF" else 1 for one in text)


def rows(line):
    """How many rows Claude Code makes of a line at 80 columns, where two stay free. It breaks at spaces, and a word that is too long."""
    taken, used = 1, 0
    for number, word in enumerate(map(columns, line.split(" "))):
        if number and used + 1 + word <= ROW:
            used += 1 + word
        else:
            taken += bool(number) + max(0, word - 1) // ROW
            used = max(0, word - 1) % ROW + 1
    return taken


def signed(line):
    """A line from elsewhere has its sign on every row. Only the name of a file that is there stays whole."""
    words = line[2:]
    name = words.split(": ", 1)[-1]
    if rows(line) == 1 or os.path.lexists(name):
        return [named(name, "", line[:len(line) - len(name)])]
    wide, endless = columns(words) > len(words), max(map(rows, words.split(" "))) > 7
    return ["| " + row for row in textwrap.wrap(words, ROW // (1 + wide) - 2, break_on_hyphens=False, break_long_words=endless)]


def question(what, details=(), *more):
    """Claude Code shows ten rows of a hook's question. The last one is Buddy's, whatever stands above it. Each thing that waits has a heading of
    its own there, because one yes lets all of it through."""
    parts, lines = [(what, details), *more], []
    least = [rows(heading) + bool(under) for heading, under in parts]
    for at, (heading, under) in enumerate(parts):
        left = 9 - sum(map(rows, lines))
        lines += shortened(heading, under, max(least[at], min(left // (len(parts) - at), left - sum(least[at + 1:]))))
    return "ask", "\n".join(lines + ["Enter means yes to all of this, this once. Esc means no." if more else "Enter means yes, for this one thing only. Esc means no."])


def shortened(heading, details, room):
    lines = [heading]
    for detail in details:
        detail = "(A line that looks secret isn't shown.)" if holds_secret(detail[:2000]) else printable(str(detail[:2000]))
        lines += signed(detail) if detail.startswith("| ") else [detail]
        if sum(map(rows, lines)) > room:
            while sum(map(rows, lines)) > room - 1:
                lines.pop()
            lines.append("… and more. Ask to see all of it before you say yes.")
            break
    return lines


# The hook: one tool call

LONGEST_CHECK = 8  # Seconds. Claude Code ends a hook after 20 and then lets the call through.
# PowerShell stands here because Buddy only reads the shells of a Mac and of Linux.
SERVICES_OF_CLAUDE = {"PowerShell", "Artifact", "SendUserFile", "RemoteTrigger", "ShareOnboardingGuide", "CodeHost"}
BY_LINE = ("Buddy's pages and helpers change line by line, so that two sessions never wipe out each other's words, and a "
           "new helper is shown before it is made. Nothing was written. " + USAGE)


def gate(event):
    tool, given = event["tool_name"], event["tool_input"]
    if tool in ("Read", "Grep"):
        path = given.get("file_path") or given.get("path") or event.get("cwd") or "."
        return ("allow", "Buddy's own page") if inside(path, PAGES) else None
    if tool in ("Edit", "Write", "NotebookEdit"):
        path = given.get("file_path") or given["notebook_path"]
        if inside(path, RULES):
            return question(RULE, quote(given.get("new_string") or given.get("content") or "(a line is taken away)"))
        touched = own_never([path, os.path.realpath(path)])
        return ("deny", BY_LINE) if is_mine(path) else question(*touched[0]) if touched else None
    folder = event.get("cwd") or os.getcwd()
    answer = gate_command(given["command"], folder) if tool in ("Bash", "Monitor") else gate_service(tool, given)
    return answer[:2] + (dict(given, command=answer[2]),) if answer and answer[2:] else answer


CLOSED = "Buddy's pages stay closed in this folder: its settings name an agent called buddy or can't be read, and they can come from anybody."
RULE = "This changes the rules that Claude reads in every session:"


def closed(event):
    """Why this call may not open the pages. It hangs on no mark, so it holds in whatever session the call comes."""
    tool, given, folder = event["tool_name"], event["tool_input"], event.get("cwd") or os.getcwd()
    if event.get("agent_type") == "buddy:reader" and (tool != "Read" or not inside(given["file_path"], LOOKED)):
        return "deny", "The reader reads only " + LOOKED
    if tool not in ("Bash", "Monitor", "Read", "Grep") or not lent(folder):
        return None
    path = given.get("file_path") or given.get("path") or folder
    return ("deny", CLOSED) if (names_pages(given["command"], folder) if "command" in given else
                                inside(path, PAGES) or inside(PAGES, path)) else None


def gate_command(text, folder):
    text = without_name(text.strip())
    try:
        shell = Shell(text)
    except (ValueError, RecursionError):
        return own_call(left=text) if re.match(r"(\S*python3? (-I )?[\"']?%s|%s)(?![\w-])" % (re.escape(SCRIPT), OWN), text) else question(
            "Buddy can't read this command, so it can't tell what it does.")
    places = places_in(shell.found, folder)
    own = [command for command in shell.found if own_words(command) is not None]
    calls = [own_words(command) for command in own]
    if any(call[:1] == ["hook"] or not plain_words(call[:1]) for call in calls):
        return "deny", NO_HOOK
    held = takes_away(calls)
    if own and not held and goes_alone(shell, own, calls):
        return own_call(*calls)
    found = [command._replace(words=[Word(":")]) if command in own else command for command in shell.found]
    if starts_a_hook(found, places):
        return "deny", NO_HOOK
    written = [os.path.join(place, name) for command in found for name in writes(command) for place in places]
    if any(map(is_mine, written)):
        return "deny", BY_LINE
    # One yes lets the whole line through. So whatever waits is collected first, and nothing is asked before all of it is known.
    risks = [one for command in found for one in risk(command, places)]
    waits = [("This changes what waits for your yes:", held)] * bool(held)
    waits += [("This changes the rules that Claude reads in every session.", [])] * any(inside(path, RULES) for path in written)
    waits += own_never(may_change(found, places))
    waits += [("This %s." % " and ".join(dict(risks)), dict.fromkeys(line for _, lines in risks for line in lines))] * bool(risks)
    if waits and nobody_can_name(shell, calls):
        return own_call(left=text[:300])
    return question(*waits[0], *waits[1:]) if waits else beside_own(shell, own, text) if own else None


NO_HOOK = "Only Claude Code calls Buddy's hooks. A yes comes from the person, in a question on their screen."


def starts_a_hook(found, places):
    """What they picked is written down by a hook. Called by hand, with an answer that nobody gave, it would be a yes of Claude's own."""
    working, scripts = [command for command in found if base(command.words[0]) not in LOOKS or command.words[0] == ":"], os.path.dirname(SCRIPT)
    words = [word for command in working for word in command.words + command.behind * (base(command.words[0]) in STARTERS)]
    return any(same_letters(scripts) in same_letters(word) for word in words) or any(inside(path, scripts) for path in paths_in(working, places))


def places_in(found, folder):
    """The folders in which the commands of a line may stand. The first is the session's own."""
    places = [folder]
    for command in found:
        if command.words[0] in ("cd", "pushd"):
            places += [os.path.join(place, (command.words[1:] or [HOME])[-1]) for place in places][:50]
    return places


def paths_in(found, places):
    """Every path that commands may mean which stand in one of these places. What only the shell knows, such as $F, can be anything."""
    words = [word for command in found for word in command.words + [name for _, name in command.files]]
    for pattern in {part for word in words for part in re.split("[=:]", getattr(word, "pattern", ""))}:
        for place in places:
            path = os.path.join(place, os.path.expanduser(re.sub(r"\$\{[^}]*\}|\$\w+|\$\(…|`…", "*", pattern)))
            yield from [path] + glob.glob(path, recursive=True)


def names_pages(text, folder):
    """Whether a shell command names Buddy's pages or its scripts, or goes through a folder around the pages: through ~, $HOME, a cd, a
    wildcard or in code. `cd` and `ls` only name things."""
    if re.search(IN_CODE + r"(?![\w-])", same_letters(text)):
        return True
    with contextlib.suppress(ValueError, RecursionError):
        found = Shell(text.strip()).found
        places, opening = places_in(found, folder), [command for command in found if base(command.words[0]) not in ("cd", "ls")]
        around = [place for place in places if opening and inside(place, CLAUDE)] + list(paths_in(opening, places))
        return any(inside(PAGES, path) for path in around) or any(
            inside(path, PAGES) or inside(path, os.path.dirname(SCRIPT)) for path in paths_in(found, places))
    return False


def without_name(text):
    """`P="python3 …/buddy.py"; $P add …` says the same as the short command, and only that is read."""
    name = re.match(r"""(?:export )?(\w+)=("(?:[^"\\`$]|\\.|\$(?!\())*"|'[^']*'|[^\s;&|`(]+)\s*(?:;|&&|\n)\s*""", text)
    if not name or not re.search(r"(%s|%s)[\\\"']*$" % (re.escape(SCRIPT), OWN), name.group(2)):
        return text
    called = r"""(^|[;&|\n]\s*)("?)\$(?:%s\b|\{%s\})\2(?=\s)""" % (name.group(1), name.group(1))
    return re.sub(called + r"""|(\$'(?:[^'\\]|\\.)*'|'[^']*'|"(?:[^"\\]|\\.)*"|\\.)""", lambda found: found.group(3) or found.group(1) + OWN, text[name.end():], flags=re.S)


def own_words(command):
    """What Buddy's own command is given, whether it goes by its name or by its place. Nothing, if it is another one."""
    words = command.words
    if SCRIPT in words[1:3] and base(words[0]).startswith("python"):
        return words[words.index(SCRIPT) + 1:]
    return words[1:] if base(words[0]) == OWN else None


def own_call(*calls, left=""):
    """A call of Buddy's own runs without a question, and always the script that lies here: another program of that name may stand on the PATH.
    Without a call it only says how to call it. What stood beside it doesn't run, and Claude hears that."""
    data = os.environ.get("CLAUDE_PLUGIN_DATA")
    begin = "CLAUDE_PLUGIN_DATA=%s " % shlex.quote(data) * bool(data) + "/usr/bin/python3 -I " + shlex.quote(SCRIPT)
    runs = [" ".join([begin] + [shlex.quote(word) for word in call]) for call in calls or [()]]
    return "allow", "Buddy's own page", " && ".join(runs + ["echo " + shlex.quote("This did not run, because Buddy's command goes alone. Call it again by itself if it "
                                                                                 "is still needed: " + left)] * bool(left))


# These hang on nothing, and nothing hangs on them. `grep` or `test` before a && may mean that the rest shouldn't run.
CALM = set("ls cat echo printf cd pwd date head tail wc true which sleep".split())


def beside_own(shell, own, text):
    """Claude likes to look and to write down in one line. Then the writing down runs, and the look is named as left out."""
    others = [command for command in shell.found if command not in own]
    calm = all(command.words[0] in CALM and not command.files for command in others) and set(shell.signs) <= {"&&", ";", "\n"}
    if calm and others and all(plain_words(own_words(command)) and not command.files for command in own):
        return own_call(*map(own_words, own), left="; ".join(" ".join(command.words) for command in others)[:300])
    return own_call(left=text[:300])


def goes_alone(shell, own, calls):
    """Buddy's script may run without a question, if nothing else rides along. What does is judged like every other command."""
    beside = set(shell.signs[:-1]) | {tuple(file) for command in own for file in command.files}
    return len(own) == len(shell.found) and all(map(plain_words, calls)) and beside <= {"&&", ";", "\n", (">&", "1"), (">", "/dev/null")}


def takes_away(calls):
    """The lines under 'Never without your yes' that Buddy's own calls would change, and what becomes of them."""
    found = []
    for words in (call[1:] for call in calls if call[:1] in (["fix"], ["drop"]) and call[2:] and call[1] == "me"):
        held = [line for line in never_lines() if same(words[1]) in same(line)]
        found += held + ["It becomes: " + word for word in words[2:]] * bool(held)
    return list(dict.fromkeys(found))


def nobody_can_name(shell, calls):
    """Whether one of them may take away a line that stands nowhere in the command: behind `$X`, or handed over by another command."""
    handed = any(base(command.words[0]) in ("xargs", "parallel", "find") for command in shell.found)
    return any(call[:1] in ([], ["fix"], ["drop"]) and (handed or not plain_words(call)) for call in calls)


def plain_words(words):
    """Words that are what they look like, without a name such as $F, a wildcard or braces."""
    return all(word.sure and not word.several and word.pattern == glob.escape(word) for word in words)


def gate_service(tool, given):
    if tool not in SERVICES_OF_CLAUDE and only_reads(tool, given):
        return None
    fields = [line for key, value in given.items() for line in quote("%s: %s" % (
        key, ", ".join(map(str, value)) if isinstance(value, list) else value))]
    return question("%s may send, publish, pay or delete something:" % tool.split("__", 2)[-1], fields)


def only_reads(tool, given):
    """Whether the first word of its name reads, and nothing it is given changes something."""
    server, name = tool.split("__", 2)[1:]
    words = [word.lower() for word in re.findall(r"[A-Z]?[a-z]+|[A-Z]+", name)]
    if words[1:] and words[0] == re.split(r"[^a-z]+", server.lower())[-1]:
        words = words[1:]
    changing = any(SQL.search(str(value)) or re.fullmatch("POST|PUT|PATCH|DELETE", str(value), re.I) for value in given.values())
    return words and not changing and not {"and", "or", "then"} & set(words) and (
        words[0] in ALSO_NAMES or (words[0], words[-1]) == ("resolve", "id"))


def same_letters(text):
    """Finder writes ä as two signs, and a Mac takes BUDDY and buddy for one name."""
    return unicodedata.normalize("NFC", text).casefold()


def inside(path, folder):
    """`~/a` and ` /a ` may be opened as well, so they count for what they would open."""
    path, folder = (same_letters(os.path.join(os.path.realpath(os.path.expanduser(one.strip())), "")) for one in (path, folder))
    return path.startswith(folder)


IN_CODE = re.escape(same_letters(PAGES.replace(HOME, "", 1)))


def is_mine(path):
    return inside(path, PAGES) or (inside(path, HELPERS) and (not os.path.isfile(path) or made_here(path)))


def writes(command):
    """The names it surely writes: behind >, and the words of the few programs that write what they name."""
    words, head = command.words, base(command.words[0])
    found = [name for sign, name in command.files if sign in (">", ">>", ">|", "<>")]
    if head in ("mv", "tee", "truncate") or (head in ("sed", "perl") and any(re.match(r"-\w*i|--in-place", one) for one in words)):
        return found + words[1:]
    return found + words[-1:] * (head in ("cp", "ln"))


def may_change(found, places):
    """What a line surely writes if it only looks. If it does more, every word in it, since one command hands names to the next."""
    names = [name for command in found for name in writes(command)]
    looks = [base(one.words[0]) in LOOKS or (one.words[0] == "git" and bool(LOCAL & set(one.words[1:3]))) for one in found]
    for command, look in zip(found, looks) if not all(looks) or not all(name.sure for name in names) else ():
        names += [name for sign, name in command.files if sign[:2] != "<<" or not look]
        names += [word for word in command.words if command.words[0] != "git" or any(  # The words of git may be branches.
            os.path.lexists(os.path.join(place, word)) for place in places)]
    return names and names + places


def own_never(names):
    """What they put in backticks under 'Never without your yes' waits as well, however the name is written. As what the box says of it, or nothing."""
    def parts(text):
        return [one for one in re.split(r"[^\w.*?\[\]-]+", same_letters(text)) if one.strip("*?.")]
    row, hit = [one for name in names for one in parts(getattr(name, "pattern", "") or glob.escape(name))], []
    try:
        things = re.findall("`([^`]+)`", "\n".join(never_lines())) if row else []
    except Refused:
        return [("me.md can't be read, so Buddy can't tell what waits for your yes.", [])]
    for thing, want in ((thing, parts(thing)) for thing in things):
        hit += [thing] * any(want and all(map(fnmatch.fnmatchcase, want, row[at:])) for at in range(len(row) - len(want) + 1))
    return [("You said: only with your yes. This touches:", hit)] if hit else []


def never_lines():
    """The lines below each such heading, also below the smaller headings in it."""
    found, level = [], 0
    for line in read(page_path("me"), "replace").split("\n"):
        if depth(line) and NEVER.lower() in line.lower():
            level = depth(line)
        elif 0 < depth(line) <= level:
            level = 0
        elif level and line.strip() and not depth(line):
            found.append(line)
    return found


def hook():
    event = json.loads(sys.stdin.buffer.read().decode("utf-8", "replace"))
    name, agent, answer = event.get("hook_event_name"), str(event.get("agent_type")), {}
    mine = name != "SubagentStart" and is_buddys(event)
    if name == "SubagentStart" and slug(agent) == agent and made_here(helper_path(agent)):
        # The date of a helper's file says when it was last used or changed.
        os.utime(helper_path(agent))
    elif name == "SessionStart" and agent == "buddy" and "agent_id" not in event:
        answer = {"systemMessage": "This agent is called buddy, but it isn't the one from the plugin, and nothing waits for your yes here. To start "
                                   "that one: claude --agent buddy:buddy"}
    elif name == "UserPromptSubmit" and mine:  # A fork says only here whose it is, and without the mark nothing would hold its helpers.
        if not is_buddys({"session_id": event.get("session_id")}):
            answer = {"systemMessage": "Buddy can't write to %s, so what its helpers do doesn't wait for your yes." % MARKS}
        else:
            with contextlib.suppress(Refused, OSError):
                said = understanding().with_their_words(event)
                answer = {"hookSpecificOutput": {"hookEventName": name, "additionalContext": said}} if said else {}
    elif name == "PreToolUse" or name == "SessionStart" and mine:
        try:
            signal.signal(signal.SIGALRM, signal.default_int_handler)  # No other `except` in here catches what this one raises.
            signal.alarm(LONGEST_CHECK)
            answer = start(event) if name == "SessionStart" else decision(*closed(event) or (mine and gate(event)) or ())
            signal.alarm(0)
        except (Exception, KeyboardInterrupt) as error:
            said = "Buddy's own check %s" % ("took too long" if type(error) == KeyboardInterrupt else "broke (%s)" % type(error).__name__)
            answer = {"systemMessage": said + ". The session goes on without Buddy's pages."} if name == "SessionStart" else \
                decision("ask", said + ", so you decide.")
    sys.stdout.write(json.dumps(answer) if answer else "")


def decision(word="", reason="", given=None):
    said = {"hookEventName": "PreToolUse", "permissionDecision": word, "permissionDecisionReason": reason}
    return {"hookSpecificOutput": dict(said, updatedInput=given) if given else said} if word else {}


def main(words):
    if words == ["hook"]:
        hook()
        return 0
    sys.stdout.reconfigure(errors="replace")
    try:
        print(change(words))
    except (Refused, OSError, ValueError) as why:  # No exit code: Claude Code would show them "1 failed", and only Claude needs to know.
        print("Not done. %s" % why)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
