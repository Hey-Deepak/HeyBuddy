"""Runs every test, four files at a time: python3 tests/run.py"""

import concurrent.futures
import glob
import os
import re
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ALONE = os.path.join(HERE, "test_speed.py")


def run(path):
    done = subprocess.run([sys.executable, "-B", path], cwd=HERE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    return path, done.returncode, done.stdout.decode(errors="replace")


def outcomes():
    together = sorted(set(glob.glob(os.path.join(HERE, "test_*.py"))) - {ALONE})
    with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
        yield from pool.map(run, together)
    yield run(ALONE)


def main():
    ran, failed = 0, []
    for path, code, output in outcomes():
        name = os.path.basename(path)
        found = re.search(r"^Ran (\d+) tests? in .*", output, re.MULTILINE)
        ran += int(found.group(1)) if found else 0
        print("%-17s %s" % (name, found.group() if found else "did not run"))
        if code or not found:
            failed.append(name)
        if code or not found or path == ALONE:
            print(output.strip())
    print("%d tests, failed: %s" % (ran, ", ".join(failed) or "none"))
    sys.exit(bool(failed))


main()
