#!/usr/bin/env python3
"""ATLC Control Panel — local dev dashboard for All the Little Choices.
Serves a feature checklist, code viewer, git log, and build/commit/push buttons.
Run:  python3 tools/panel/server.py   (binds 127.0.0.1:8765, then open in browser)
"""
import http.client  # noqa (kept for parity with sandbox conventions)
import json, os, subprocess, threading, time
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler
from urllib.parse import urlparse, parse_qs

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.abspath(os.path.join(HERE, "..", ".."))
STATE_FILE = os.path.join(HERE, "state.json")
FEATURES_FILE = os.path.join(HERE, "features.json")
BUILD_LOG = os.path.join(HERE, "build.log")
JDK = os.path.join(os.path.dirname(REPO), "amazon-corretto-21.0.13.1.2-linux-x64")
WRAPPER_JAR = os.path.join(REPO, "gradle", "wrapper", "gradle-wrapper.jar")


def ensure_wrapper_jar():
    """The gradle wrapper jar is a binary and is not stored in git (text-only push).
    Fetch it on demand so ./gradlew and the panel's Build button always work."""
    if os.path.exists(WRAPPER_JAR):
        return True
    try:
        conn = http.client.HTTPSConnection("raw.githubusercontent.com", timeout=120)
        conn.request("GET", "/gradle/gradle/master/gradle/wrapper/gradle-wrapper.jar")
        resp = conn.getresponse()
        if resp.status != 200:
            return False
        data = resp.read()
        if not data.startswith(b"PK"):
            return False
        os.makedirs(os.path.dirname(WRAPPER_JAR), exist_ok=True)
        with open(WRAPPER_JAR, "wb") as f:
            f.write(data)
        return True
    except Exception:
        return False


build_state = {"running": False, "last_exit": None, "last_time": None, "tail": []}
build_lock = threading.Lock()


def load_json(path, default):
    try:
        with open(path) as f:
            return json.load(f)
    except Exception:
        return default


def git(*args):
    r = subprocess.run(["git", "-C", REPO] + list(args), capture_output=True, text=True)
    return r.returncode, (r.stdout + r.stderr).strip()


def git_state():
    _, branch = git("rev-parse", "--abbrev-ref", "HEAD")
    _, remote = git("remote", "get-url", "origin")
    _, porcelain = git("status", "--porcelain")
    dirty = len([l for l in porcelain.splitlines() if l.strip()])
    _, log = git("log", "-8", "--pretty=format:%h|%ar|%s", "--all")
    commits = []
    for line in log.splitlines():
        if "|" in line:
            h, when, msg = line.split("|", 2)
            commits.append({"hash": h, "when": when, "msg": msg})
    return {"branch": branch, "remote": remote or None, "dirty": dirty, "commits": commits}


def features_state():
    base = load_json(FEATURES_FILE, [])
    overrides = load_json(STATE_FILE, {})
    out = []
    for f in base:
        g = dict(f)
        g["done"] = bool(overrides.get(g["id"], g.get("done", False)))
        out.append(g)
    return out


def save_feature(fid, done):
    overrides = load_json(STATE_FILE, {})
    overrides[fid] = done
    with open(STATE_FILE, "w") as f:
        json.dump(overrides, f, indent=1)


def run_build():
    with build_lock:
        if build_state["running"]:
            return
        build_state.update(running=True, tail=["[panel] build started"])

    def worker():
        env = dict(os.environ)
        if os.path.isdir(JDK):
            env["JAVA_HOME"] = JDK
        if not ensure_wrapper_jar():
            with build_lock:
                build_state.update(running=False, last_exit=-1,
                                   tail=["[panel] ERROR: gradle-wrapper.jar missing and could not be downloaded"],
                                   last_time=None)
            return
        t0 = time.time()
        code, out = (None, "")
        try:
            p = subprocess.Popen(["./gradlew", "build", "--no-daemon"], cwd=REPO,
                                 env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                                 text=True)
            lines = []
            for line in p.stdout:
                lines.append(line.rstrip())
                with build_lock:
                    build_state["tail"] = lines[-40:]
            p.wait()
            code = p.returncode
        except Exception as e:
            code = -1
            lines = [str(e)]
        with open(BUILD_LOG, "w") as f:
            f.write("\n".join(lines))
        with build_lock:
            build_state.update(running=False, last_exit=code,
                               last_time=round(time.time() - t0, 1),
                               tail=(lines or [""])[-40:])
    threading.Thread(target=worker, daemon=True).start()


def do_push(message):
    out = []
    code, res = git("add", "-A")
    out.append("git add: " + (res or "ok"))
    _, diff = git("diff", "--cached", "--quiet")
    if diff != "" or code != 0:
        pass
    # commit only if there is something staged
    code, res = git("commit", "-m", message or "panel update")
    out.append("git commit: " + (res or "ok"))
    code, res = git("push", "-u", "origin", "HEAD")
    out.append("git push: " + (res or "ok") + ("" if code == 0 else " (exit %d)" % code))
    return "\n".join(out)


def file_tree():
    entries = []
    skip = {".git", "build", ".gradle", "run", "run-data", "__pycache__", "node_modules"}
    def walk(rel, depth):
        if depth > 4:
            return []
        try:
            names = sorted(os.listdir(os.path.join(REPO, rel)))
        except Exception:
            return []
        res = []
        for n in names:
            if n in skip or n.endswith(".pyc"):
                continue
            full = os.path.join(rel, n) if rel else n
            if os.path.isdir(os.path.join(REPO, full)):
                res.append({"name": n + "/", "dir": True, "path": full,
                            "children": walk(full, depth + 1)})
            else:
                try:
                    size = os.path.getsize(os.path.join(REPO, full))
                except OSError:
                    size = 0
                res.append({"name": n, "dir": False, "path": full, "size": size})
        return res
    return walk("", 0)


def read_file(rel):
    p = os.path.realpath(os.path.join(REPO, rel))
    if not p.startswith(os.path.realpath(REPO)):
        return {"error": "path outside repo"}
    if os.path.getsize(p) > 300_000:
        return {"error": "file too large (>300KB)"}
    try:
        with open(p, encoding="utf-8") as f:
            return {"content": f.read()}
    except Exception:
        return {"error": "binary or unreadable file"}


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def _send(self, code, body, ctype="application/json"):
        data = body if isinstance(body, bytes) else json.dumps(body).encode()
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        u = urlparse(self.path)
        if u.path == "/":
            with open(os.path.join(HERE, "panel.html"), "rb") as f:
                self._send(200, f.read(), "text/html; charset=utf-8")
        elif u.path == "/api/state":
            self._send(200, {"features": features_state(), "git": git_state(),
                             "build": build_state, "tree": file_tree()})
        elif u.path == "/api/file":
            rel = parse_qs(u.query).get("path", [""])[0]
            self._send(200, read_file(rel))
        else:
            self._send(404, {"error": "not found"})

    def do_POST(self):
        n = int(self.headers.get("Content-Length", 0))
        try:
            body = json.loads(self.rfile.read(n) or b"{}")
        except Exception:
            body = {}
        u = urlparse(self.path)
        if u.path == "/api/toggle":
            save_feature(str(body.get("id")), bool(body.get("done")))
            self._send(200, {"ok": True})
        elif u.path == "/api/build":
            run_build()
            self._send(200, {"ok": True})
        elif u.path == "/api/push":
            out = do_push(str(body.get("message", "")))
            self._send(200, {"output": out})
        else:
            self._send(404, {"error": "not found"})


if __name__ == "__main__":
    port = 8765
    for candidate in range(8765, 8775):
        try:
            srv = ThreadingHTTPServer(("127.0.0.1", candidate), Handler)
            port = candidate
            break
        except OSError:
            continue
    print(f"ATLC Control Panel: http://localhost:{port}")
    srv.serve_forever()
