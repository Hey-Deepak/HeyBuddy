"""Runs every test, four classes at once: /usr/bin/python3 parts/buddy/tests/all.py"""
import glob
import os
import re
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor


def classes():
    """The slow ones first, so that none of them runs alone at the end."""
    for path in sorted(glob.glob(os.path.join(os.path.dirname(os.path.abspath(__file__)), "test_*.py"))):
        with open(path, encoding="utf-8") as file:
            for name, body in re.findall(r"(?ms)^class (\w+)\(.*?\):\n(.*?)(?=^\S|\Z)", file.read()):
                if "    def test_" in body:
                    yield path, name


def run(one):
    return subprocess.run([sys.executable, one[0], one[1]], capture_output=True, text=True)


with ThreadPoolExecutor(4) as pool:
    runs = list(pool.map(run, classes()))
failed = [one for one in runs if one.returncode]
print("\n".join(one.stderr for one in failed))
count = sum(int(re.search(r"Ran (\d+) test", one.stderr).group(1)) for one in runs)
print("%d tests in %d classes, %s" % (count, len(runs), "%d classes failed" % len(failed) if failed else "all passed"))
sys.exit(1 if failed else 0)
