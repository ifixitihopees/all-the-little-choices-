#!/usr/bin/env python3
"""ATLC Control Panel — local dev dashboard for All the Little Choices.
Serves a feature checklist, code viewer, git log, and build/commit/push buttons.
Run:  python3 tools/panel/server.py   (binds 127.0.0.1:8765, then open in browser)
"""
import http.client  # noqa (kept for parity with sandbox conventions)
import base64
import gzip
import json, os, struct, subprocess, sys, threading, time
from http.server import ThreadingHTTPServer, BaseHTTPRequestHandler
from urllib.parse import urlparse, parse_qs

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.abspath(os.path.join(HERE, "..", ".."))
BP_DIR = os.path.join(REPO, "runs", "server", "blueprints", "atlc_gen", "structures")
sys.path.insert(0, os.path.join(REPO, "tools", "generator"))
try:
    from atlc_generator import MATERIALS as GEN_MATERIALS  # single source of truth for viewer colors/roof flags
except Exception:
    GEN_MATERIALS = {}
STATE_FILE = os.path.join(HERE, "state.json")
FEATURES_FILE = os.path.join(HERE, "features.json")
BUILD_LOG = os.path.join(HERE, "build.log")
GH_TOKEN_FILE = os.path.join(HERE, ".gh_token")       # gitignored, chmod 600
GH_CONFIG_FILE = os.path.join(HERE, ".gh_config.json") # gitignored
DEFAULT_OWNER = "ifixitihopees"
DEFAULT_REPO = "all-the-little-choices-"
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


# ---- GitHub (token stays on this machine, never in chat) ----

def gh_config():
    cfg = load_json(GH_CONFIG_FILE, {})
    cfg.setdefault("owner", DEFAULT_OWNER)
    cfg.setdefault("repo", DEFAULT_REPO)
    return cfg


def gh_token():
    try:
        with open(GH_TOKEN_FILE) as f:
            return f.read().strip() or None
    except Exception:
        return None


def ensure_remote():
    cfg = gh_config()
    url = "https://github.com/%s/%s.git" % (cfg["owner"], cfg["repo"])
    code, _ = git("remote", "get-url", "origin")
    if code != 0:
        git("remote", "add", "origin", url)
    else:
        git("remote", "set-url", "origin", url)


def gh_auth_args():
    tok = gh_token()
    if not tok:
        return []
    basic = base64.b64encode(("x-access-token:" + tok).encode()).decode()
    return ["-c", "http.extraheader=AUTHORIZATION: basic " + basic]


def gh_test():
    ensure_remote()
    code, out = git(*gh_auth_args(), "ls-remote", "origin")
    if code != 0:
        return False, out or "ls-remote failed (exit %d)" % code
    return True, "connected to origin (" + gh_config()["owner"] + "/" + gh_config()["repo"] + ")" + (" — repo is empty, first push will create main" if out == "" else "")


def do_push(message):
    ensure_remote()
    out = []
    git("add", "-A")
    code, res = git("commit", "-m", message or "panel update")
    out.append("git commit: " + (res or "ok"))
    if not gh_token():
        return "\n".join(out) + "\n\n⚠ No GitHub token saved yet — paste one in the GitHub section and hit Save & Test first."
    code, res = git(*gh_auth_args(), "push", "-u", "origin", "HEAD")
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


def parse_blueprint_nbt(data):
    """Parse Structurize blueprint NBT (gzip-compressed) into JSON-serializable dict."""
    pos = 0
    def read_payload(pos, tag):
        if tag == 1: return data[pos], pos+1
        if tag == 2: return struct.unpack_from('>h', data, pos)[0], pos+2
        if tag == 3: return struct.unpack_from('>i', data, pos)[0], pos+4
        if tag == 4: return struct.unpack_from('>q', data, pos)[0], pos+8
        if tag == 5: return struct.unpack_from('>f', data, pos)[0], pos+4
        if tag == 6: return struct.unpack_from('>d', data, pos)[0], pos+8
        if tag == 7:
            n = struct.unpack_from('>i', data, pos)[0]; return data[pos+4:pos+4+n], pos+4+n
        if tag == 8:
            n = struct.unpack_from('>h', data, pos)[0]; return data[pos+2:pos+2+n].decode('utf8','replace'), pos+2+n
        if tag == 9:
            et, n = struct.unpack_from('>bi', data, pos)
            out = []; p = pos+5
            for _ in range(n):
                v, p = read_payload(p, et); out.append(v)
            return out, p
        if tag == 10:
            out = {}; p = pos
            while True:
                t = data[p]; p += 1
                if t == 0: break
                n = struct.unpack_from('>h', data, p)[0]; p += 2
                name = data[p:p+n].decode('utf8','replace'); p += n
                v, p = read_payload(p, t)
                out[name] = v
            return out, p
        if tag == 11:
            n = struct.unpack_from('>i', data, pos)[0]; return list(struct.unpack_from('>%di'%n, data, pos+4)), pos+4+4*n
        if tag == 12:
            n = struct.unpack_from('>i', data, pos)[0]; return list(struct.unpack_from('>%dq'%n, data, pos+4)), pos+4+8*n
        raise ValueError(f'tag {tag}')

    t = data[0]; pos = 1
    n = struct.unpack_from('>h', data, 1)[0]; pos = 3+n
    root, pos = read_payload(pos, t)

    sx,sy,sz = root['size_x'], root['size_y'], root['size_z']

    def bs_str(p):
        # Reconstruct Java blockstate strings: 'name' or 'name[k=v,...]' (sorted)
        name = p['Name']
        props = p.get('Properties') or {}
        if props:
            return name + '[' + ','.join(k + '=' + str(v) for k, v in sorted(props.items())) + ']'
        return name

    palette = [bs_str(p) for p in root['palette']]
    packed = root['blocks']

    # Unpack: each int holds two 16-bit palette indices (high, low)
    cells = []
    for v in packed:
        hi = (v >> 16) & 0xFFFF
        lo = v & 0xFFFF
        cells.extend([hi, lo])

    # Pad to exact volume if needed
    while len(cells) < sx*sy*sz:
        cells.append(0)

    return {
        'name': root.get('name', 'unknown'),
        'size': [sx, sy, sz],
        'palette': palette,
        'blocks': cells,
        'version': root.get('version', 1),
        'mcversion': root.get('mcversion', 0)
    }


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def _send(self, code, body, ctype="application/json"):
        data = body if isinstance(body, bytes) else json.dumps(body).encode()
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(data)))
        # Dev server: never let the browser cache pages/scripts/blueprints,
        # or edited files (e.g. viewer.html wedge fix) stay stale across refreshes.
        self.send_header("Cache-Control", "no-store, no-cache, must-revalidate, max-age=0")
        self.send_header("Pragma", "no-cache")
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        u = urlparse(self.path)
        if u.path == "/":
            with open(os.path.join(HERE, "panel.html"), "rb") as f:
                self._send(200, f.read(), "text/html; charset=utf-8")
        elif u.path == "/viewer":
            with open(os.path.join(HERE, "viewer.html"), "rb") as f:
                self._send(200, f.read(), "text/html; charset=utf-8")
        elif u.path.startswith("/static/"):
            fname = u.path[8:]  # strip "/static/"
            fpath = os.path.join(HERE, "static", fname)
            if os.path.isfile(fpath):
                ctype = "application/javascript" if fname.endswith(".js") else "text/plain"
                with open(fpath, "rb") as f:
                    self._send(200, f.read(), ctype)
            else:
                self._send(404, {"error": "static file not found"})
        elif u.path == "/api/state":
            cfg = gh_config()
            self._send(200, {"features": features_state(), "git": git_state(),
                             "build": build_state, "tree": file_tree(),
                             "github": {"owner": cfg["owner"], "repo": cfg["repo"],
                                        "has_token": gh_token() is not None}})
        elif u.path == "/api/file":
            rel = parse_qs(u.query).get("path", [""])[0]
            self._send(200, read_file(rel))
        elif u.path == "/api/blueprint":
            name = parse_qs(u.query).get("name", [""])[0]
            if not name:
                self._send(400, {"error": "missing name parameter"})
                return
            bp_path = os.path.join(BP_DIR, f"{name}.blueprint")
            if not os.path.isfile(bp_path):
                self._send(404, {"error": f"blueprint '{name}' not found"})
                return
            try:
                with gzip.open(bp_path, "rb") as f:
                    data = f.read()
                parsed = parse_blueprint_nbt(data)
                self._send(200, parsed)
            except Exception as e:
                self._send(500, {"error": f"failed to parse blueprint: {e}"})
        elif u.path == "/api/blueprints":
            try:
                names = sorted(f[:-len(".blueprint")] for f in os.listdir(BP_DIR) if f.endswith(".blueprint"))
            except OSError:
                names = []
            self._send(200, {"names": names})
        elif u.path == "/api/materials":
            self._send(200, GEN_MATERIALS)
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
        elif u.path == "/api/github":
            action = body.get("action")
            if action == "save":
                tok = str(body.get("token") or "").strip()
                if tok:
                    with open(GH_TOKEN_FILE, "w") as f:
                        f.write(tok)
                    try:
                        os.chmod(GH_TOKEN_FILE, 0o600)
                    except OSError:
                        pass
                cfg = gh_config()
                cfg["owner"] = str(body.get("owner") or cfg["owner"]).strip()
                cfg["repo"] = str(body.get("repo") or cfg["repo"]).strip()
                with open(GH_CONFIG_FILE, "w") as f:
                    json.dump(cfg, f)
                ensure_remote()
                self._send(200, {"ok": True})
            elif action == "test":
                ok, msg = gh_test()
                self._send(200, {"ok": ok, "message": msg})
            else:
                self._send(404, {"error": "unknown action"})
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
