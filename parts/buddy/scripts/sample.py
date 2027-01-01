"""What Buddy's reader gets of somebody who typed more than it can read. This only chooses: it opens no file and changes nothing."""
import collections
import itertools
import math
import re

LONGEST_LOOK, LONGEST_WORDS, MOST_BEGINNINGS, MOST_AGAIN = 70000, 300, 550, 100


def short(text, longest=LONGEST_WORDS):
    """Of a long text the beginning and the end: what was pasted stands between them."""
    return text if len(text) <= longest else text[:longest * 2 // 3] + " … " + text[-longest // 3:]


def blocks(own, shown):
    """Sessions as the files hold them. `shown` is {session: {place: text}}."""
    return "".join("== %d · %s · %s\n" % (number + 1, own[number].begins.strftime("%a %Y-%m-%d %H:%M"), own[number].folder)
                   + "".join("| %s\n" % shown[number][at] for at in sorted(shown[number])) for number in sorted(shown))


def sample(own, numbers):
    """What the reader gets if they typed too much: the beginning of each session, then what came back after days, then the ends,
    the newest first, because what was put off stands there."""
    some = numbers[::len(numbers) // MOST_BEGINNINGS + 1]
    shown = {number: {0: own[number].words[0][:min(160, LONGEST_LOOK * 2 // 3 // len(some) - 45)]} for number in some}
    room = LONGEST_LOOK - len(blocks(own, shown))
    ends = ((number, len(own[number].words) - 1, "") for number in reversed(numbers))
    for number, at, also in itertools.chain(itertools.islice(came_back(own), MOST_AGAIN), ends):
        if also or at not in shown.get(number, {}):
            words = short(own[number].words[at], 160) + also
            room -= len(words) + 3 + 45 * (number not in shown)
            if room < 0:
                break
            shown.setdefault(number, {})[at] = words
    return shown


def came_back(own):
    """Where two words stand together again after days, more often than by chance: (session, place, the other sessions).
    So a correction is seen that comes every ten days in the middle of something else."""
    words = [[set(re.findall(r"[^\s!-/:-@[-`{-~]{3,}", text.casefold())) for text in one.words] for one in own]
    often = collections.Counter(word for texts in words for word in set().union(*texts))
    together, seen = collections.defaultdict(dict), set()
    for number, texts in enumerate(words):
        for at, text in enumerate(texts):
            rarest = sorted((often[word], word) for word in text if 3 <= often[word] <= len(own) // 4)[:12]
            for pair in itertools.combinations(rarest, 2):
                together[pair].setdefault(number, at)
    telling = {}
    for pair, found in together.items():
        came = times([own[number] for number in found])
        if came > 2:
            # A wish is short. The fixed phrases of a topic stand in texts of any length.
            length = sorted(len(words[number][at]) for number, at in found.items())[len(found) // 2]
            telling[pair] = min(came, 4) * math.log(len(found) * len(own) / pair[0][0] / pair[1][0]) / math.sqrt(length)
    for pair in sorted(telling, key=telling.get, reverse=True):
        places = list(together[pair].items())
        for number, at in {places[0], places[-1]} - seen:
            yield number, at, " (also in %s)" % ", ".join(str(other + 1) for other, _ in places[:12] if other != number)
        seen.update(places)


def times(some):
    """How often, if only what lies five days apart counts."""
    found, last = 0, 0
    for day in sorted({one.begins.toordinal() for one in some}):
        if day >= last + 5:
            found, last = found + 1, day
    return found
