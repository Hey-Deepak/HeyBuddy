"""Closing the Mac's terminal tab must end its Claude session even while the phone is attached.

Args: workdir, tmux path. The caller sets HOME (with the hey buddy rc block) and TMUX_TMPDIR (a private tmux server).
Exit 0 = passed; anything else prints why.
"""
import os
import pty
import subprocess
import sys
import threading
import time

WORKDIR, TMUX = sys.argv[1], sys.argv[2]
ENV = dict(os.environ)


def spawn(argv):
    pid, master = pty.fork()
    if pid == 0:
        os.chdir(WORKDIR)
        os.execvpe(argv[0], argv, ENV)
    # forkpty's master survives exec: a later spawn (the phone) would hold the Mac tab open after close.
    os.set_inheritable(master, False)
    # Keep reading, or a full pty buffer would stall the client.
    threading.Thread(target=drain, args=(master,), daemon=True).start()
    return pid, master


def drain(master):
    try:
        while os.read(master, 4096):
            pass
    except OSError:
        pass


def sessions():
    out = subprocess.run([TMUX, "list-sessions", "-F", "#{session_name} #{session_attached}"],
                         capture_output=True, text=True, env=ENV).stdout
    return dict(line.rsplit(" ", 1) for line in out.splitlines() if line.startswith("heybuddy-"))


def wait_for(condition, seconds, what):
    deadline = time.time() + seconds
    while time.time() < deadline:
        if condition():
            return time.time()
        time.sleep(0.05)
    print("FAIL: " + what, sessions())
    sys.exit(1)


def exited(pid):
    try:
        return os.waitpid(pid, os.WNOHANG)[0] == pid
    except ChildProcessError:
        return True


# The Mac: an interactive zsh tab where the user types claude.
mac_pid, mac_master = spawn(["/bin/zsh", "-i"])
os.write(mac_master, b"claude\r")
wait_for(lambda: len(sessions()) == 1, 10, "the wrapper started no heybuddy- session")
name = next(iter(sessions()))
print("session:", name)

# The phone attaches, then leaves: the Mac's session must stay.
phone_pid, phone_master = spawn([TMUX, "attach-session", "-t", "=" + name])
wait_for(lambda: sessions().get(name) == "2", 5, "the phone never attached")
os.close(phone_master)
wait_for(lambda: exited(phone_pid), 5, "the phone client did not leave")
time.sleep(1)
if sessions().get(name) != "1":
    print("FAIL: the phone leaving ended or changed the Mac's session", sessions())
    sys.exit(1)
print("phone left: session kept")

# The phone attaches again, then the Mac tab closes: the session must end, and the phone's client with it.
phone_pid, phone_master = spawn([TMUX, "attach-session", "-t", "=" + name])
wait_for(lambda: sessions().get(name) == "2", 5, "the phone never attached again")
closed_at = time.time()
os.close(mac_master)
gone_at = wait_for(lambda: name not in sessions(), 2, "the session outlived the Mac tab by 2 s")
wait_for(lambda: exited(phone_pid), 2, "the phone's client stayed after the session ended")
print("mac tab closed: session gone in %.2f s, phone client ended" % (gone_at - closed_at))
exited(mac_pid)
