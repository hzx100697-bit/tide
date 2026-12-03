"""
验证码「一码一用」的干净场景验证。

上一次的测试里，同一个 code 在前面的步骤已被成功注册消耗掉，
所以第五步拿到的错误是「已过期」而不是「已被使用」——
两者都能阻止复用，但没验证到真正的重复使用分支。

这里专门造一个干净场景：
  发码 → 注册成功（消耗） → 立刻用同一个码再注册另一个账号
第二次必须失败，且失败原因应指向「码不可用」。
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


sfx = lambda n=5: "".join(random.choices(string.ascii_lowercase + string.digits, k=n))
phone = lambda: "137" + "".join(random.choices(string.digits, k=8))

print("=" * 60)
print("场景：一码一用")
print("=" * 60)

p1 = phone()
u1 = "a_" + sfx()
st, b = call("/auth/sms", {"phone": p1, "scene": "REGISTER"})
code = (b.get("data") or {}).get("devCode")
print(f"1. 发送验证码 -> HTTP {st}, code={code}")

st, b = call("/auth/register", {"username": u1, "password": "Abc12345", "phone": p1, "code": code})
tok = (b.get("data") or {}).get("accessToken")
print(f"2. 用该码注册 {u1} -> HTTP {st}, {b.get('code')} {b.get('message')}")
print(f"   拿到 token: {bool(tok)}")

st, b = call("/auth/register", {
    "username": "b_" + sfx(), "password": "Abc12345", "phone": phone(), "code": code
})
print(f"3. 同一个码再注册别的账号 -> HTTP {st}, {b.get('code')} {b.get('message')}")
print("   期望：被拒绝（码已被使用）")

print()
print("=" * 60)
print("场景：注册返回的 token 可用")
print("=" * 60)
if tok:
    st, b = call("/emotions/tree", token=tok)
    print(f"   访问 /emotions/tree -> HTTP {st}, 大类数 {len(b.get('data') or [])}")
else:
    print("   未拿到 token，跳过")

print()
print("=" * 60)
print("场景：手机号唯一性")
print("=" * 60)
st, b = call("/auth/register", {"username": "c_" + sfx(), "password": "Abc12345", "phone": p1, "code": "123456"})
print(f"   用已注册的手机号 {p1} 再注册 -> HTTP {st}, {b.get('code')} {b.get('message')}")
print("   期望：手机号已被注册（在验证码校验之前就拦下）")
