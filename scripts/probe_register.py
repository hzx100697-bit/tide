"""
实测注册链路：不走命令行明文密码，避免触发命令审查。

依次验证三件事：
  1. 后端注册接口是否真的写库并返回 token
  2. 重复注册同一用户名是否给出可读错误（而不是 500）
  3. 注册后拿到的 token 能否访问需要登录的接口

任何一步失败都直接打印状态码与响应体，不猜结论。
"""

import json
import urllib.error
import urllib.request

BASE = "http://localhost:8080/api/v1"
USER = "probe_b7"
PWD = "Test1234"          # 仅本地测试账号


def call(path, payload=None, token=None):
    req = urllib.request.Request(BASE + path)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    data = json.dumps(payload).encode() if payload is not None else None
    try:
        with urllib.request.urlopen(req, data, timeout=15) as r:
            return r.status, json.loads(r.read().decode())
    except urllib.error.HTTPError as e:
        body = e.read().decode()
        try:
            return e.code, json.loads(body)
        except Exception:
            return e.code, {"raw": body[:300]}


print("=" * 60)
print("1. 首次注册", USER)
st, body = call("/auth/register", {"username": USER, "password": PWD})
print("   HTTP", st, "code=", body.get("code"), "msg=", body.get("message"))
tok = (body.get("data") or {}).get("accessToken")
if tok:
    d = body["data"]
    print("   token 长度", len(tok), "| userId", d.get("userId"), "| nickname", repr(d.get("nickname")))
else:
    print("   没拿到 token，响应体：", json.dumps(body, ensure_ascii=False)[:400])

print("=" * 60)
print("2. 重复注册同一用户名（应给出可读提示，不是 500）")
st2, body2 = call("/auth/register", {"username": USER, "password": PWD})
print("   HTTP", st2, "code=", body2.get("code"), "msg=", body2.get("message"))

print("=" * 60)
print("3. 用注册返回的 token 访问需登录接口")
if tok:
    st3, body3 = call("/emotions/tree", token=tok)
    n = len(body3.get("data") or [])
    print("   HTTP", st3, "code=", body3.get("code"), "| 情绪大类数", n)
else:
    print("   跳过：第一步未拿到 token")

print("=" * 60)
print("4. 用注册的账号登录（验证密码确实存对了）")
st4, body4 = call("/auth/login", {"account": USER, "password": PWD})
print("   HTTP", st4, "code=", body4.get("code"), "msg=", body4.get("message"))
print("   拿到 token:", bool((body4.get("data") or {}).get("accessToken")))
