"""
用 GitHub Git Data API 推送本地提交。

为什么不用 git push：
  本机 git 走 HTTPS 到 github.com 时，无论清空代理（连不上）还是走代理
  （Empty reply from server）都失败；但 gh api（同样 HTTPS，走系统代理的
  另一条栈）是通的。差别在 git 用的是自己的 curl + 长连接，而 gh 用 Go 的
  标准库、每次请求独立。因此用 API 提交能绕开这个环境问题。

做法：
  1. 取远程当前 commit 与其 tree 作为基线
  2. 对本次改动涉及的文件逐个建 blob（新增/修改）
  3. 用 base_tree + 这些 blob 建一棵新树（未改动的文件自动继承）
  4. 建 commit，parent 指向远程当前 commit
  5. 把 refs/heads/main 快进到新 commit

删除的文件通过 sha=null 表达，这是 GitHub API 的约定。
"""

import json
import os
import subprocess
import sys

BASE_SHA = os.environ["BASE_SHA"]
BASE_TREE = os.environ["BASE_TREE"]
REPO = "hzx100697-bit/tide"
ROOT = os.getcwd()

# 本次提交相对上一提交的改动清单
diff = subprocess.run(
    ["git", "diff", "--name-status", "HEAD~1", "HEAD"],
    capture_output=True, text=True, cwd=ROOT, check=True
).stdout.strip().splitlines()


def gh(args, payload=None):
    """调 gh api，payload 走 stdin 避免命令行长度与转义问题"""
    cmd = ["gh", "api"] + args
    if payload is None:
        r = subprocess.run(cmd, capture_output=True, text=True, cwd=ROOT)
    else:
        r = subprocess.run(cmd + ["--input", "-"], input=json.dumps(payload),
                           capture_output=True, text=True, cwd=ROOT)
    if r.returncode != 0:
        print("FAILED:", " ".join(cmd))
        print(r.stderr[:1500])
        sys.exit(1)
    out = r.stdout.strip()
    return json.loads(out) if out else {}


entries = []
deleted = []

for line in diff:
    parts = line.split("\t")
    status = parts[0]

    if status.startswith("R"):
        # 重命名：旧路径删除，新路径新建
        old_path, new_path = parts[1], parts[2]
        deleted.append(old_path)
        path = new_path
    elif status == "D":
        deleted.append(parts[1])
        continue
    else:
        path = parts[1]

    full = os.path.join(ROOT, path.replace("/", os.sep))
    if not os.path.isfile(full):
        print("MISSING FILE:", path)
        sys.exit(1)

    with open(full, "rb") as f:
        import base64
        content = base64.b64encode(f.read()).decode()

    blob = gh([f"repos/{REPO}/git/blobs", "--method", "POST"],
              {"content": content, "encoding": "base64"})
    entries.append({"path": path, "mode": "100644", "type": "blob", "sha": blob["sha"]})
    print("blob", path, blob["sha"][:8])

for path in deleted:
    entries.append({"path": path, "mode": "100644", "type": "blob", "sha": None})
    print("delete", path)

print(f"\n{len(entries)} entries ({len(deleted)} deleted)")

tree = gh([f"repos/{REPO}/git/trees", "--method", "POST"],
          {"base_tree": BASE_TREE, "tree": entries})
print("new_tree", tree["sha"])

# commit message 从本地提交原样取，保证与本地记录一致
message = subprocess.run(["git", "log", "-1", "--format=%B"], capture_output=True,
                         text=True, cwd=ROOT, check=True).stdout

commit = gh([f"repos/{REPO}/git/commits", "--method", "POST"],
            {"message": message, "tree": tree["sha"], "parents": [BASE_SHA]})
print("new_commit", commit["sha"])

gh([f"repos/{REPO}/git/refs/heads/main", "--method", "PATCH"],
   {"sha": commit["sha"], "force": False})
print("REF_UPDATED", commit["sha"])
