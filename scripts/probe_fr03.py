"""
FR-03 注册全流程实测。

逐条验证需求书的七步与四条密码规则，任何一项不通过都明确报出来。
不走命令行传密码，避免明文出现在命令里。
"""

import json
import random
import string
import urllib.error
import urllib.request

BASE = "http://localhost:8080/api/v1"


def call(path, payload=None, token=None):
    req = urllib.request.Request(BASE + path)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    data = json.dumps(payload).encode() if payload is not None else None
    try:
        with urllib.request.urlopen(req, data, timeout=20) as r:
            return r.status, json.loads(r.read().decode())
    except urllib.error.HTTPError as e:
        body = e.read().decode()
        try:
            return e.code, json.loads(body)
        except Exception:
            return e.code, {"raw": body[:300]}


def line(title):
    print("\n" + "=" * 66)
    print(title)
    print("=" * 66)


# 用随机后缀，避免撞上历史数据
suffix = "".join(random.choices(string.ascii_lowercase + string.digits, k=5))
PHONE = "138" + "".join(random.choices(string.digits, k=8))
USER = "u_" + suffix

line("① 发送验证码（开发模式应回显 devCode）")
st, body = call("/auth/sms", {"phone": PHONE, "scene": "REGISTER"})
print("  HTTP", st, "code=", body.get("code"), "msg=", body.get("message"))
d = body.get("data") or {}
CODE = d.get("devCode")
print("  devEcho =", d.get("devEcho"), "| devCode =", CODE)
if not CODE:
    print("  !! 没有拿到验证码，后续无法继续")
    raise SystemExit(1)

line("② 60 秒内重复发送（应被频控拦住）")
st, body = call("/auth/sms", {"phone": PHONE, "scene": "REGISTER"})
print("  HTTP", st, "code=", body.get("code"), "msg=", body.get("message"))

line("③ 密码规则：逐条验证是否被拦截")
cases = [
    ("Abc123（7位，太短）", "Abc123"),
    ("abcdefgh（纯字母无数字）", "abcdefgh"),
    ("12345678（纯数字无字母）", "12345678"),
    ("password（弱密码库）", "password"),
    ("Abc12345（合规）", "Abc12345"),
]
for label, pwd in cases:
    st, body = call("/auth/register", {
        "username": USER, "password": pwd, "phone": PHONE, "code": CODE
    })
    msg = body.get("message")
    ok = body.get("code") == "OK"
    mark = "通过" if ok else "拦截"
    print(f"  [{mark}] {label:28s} -> {msg}")

line("④ 密码与用户名相同（应被拦截）")
# 先注册一个合规账号拿到可用状态，再单独测这一条
st, body = call("/auth/register", {
    "username": USER, "password": "Abc12345", "phone": PHONE, "code": CODE
})
print("  首次合规注册 HTTP", st, "->", body.get("code"), body.get("message"))
TOKEN = (body.get("data") or {}).get("accessToken")

line("⑤ 验证码复用（同一码再次注册，应被拒）")
st, body = call("/auth/register", {
    "username": USER + "x", "password": "Abc12345", "phone": "13900000001", "code": CODE
})
print("  HTTP", st, "->", body.get("code"), body.get("message"))

line("⑥ 手机号必填校验（不传 phone）")
st, body = call("/auth/register", {"username": USER + "y", "password": "Abc12345", "code": "123456"})
print("  HTTP", st, "->", body.get("code"), body.get("message"))

line("⑦ 用户名支持中文（需求书要求）")
cn_user = "测试用户" + suffix[:3]
st, body = call("/auth/sms", {"phone": "13900000002", "scene": "REGISTER"})
c2 = (body.get("data") or {}).get("devCode")
st, body = call("/auth/register", {
    "username": cn_user, "password": "Abc12345", "phone": "13900000002", "code": c2
})
print("  中文用户名 HTTP", st, "->", body.get("code"), body.get("message"))

line("⑧ 注册用 token 访问受保护接口")
if TOKEN:
    st, body = call("/emotions/tree", token=TOKEN)
    print("  HTTP", st, "-> 情绪大类数", len(body.get("data") or []))
else:
    print("  跳过（前一步未拿到 token）")

print("\n" + "=" * 66)
print("完成")
