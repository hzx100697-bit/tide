"""
FR-19 七栏思维记录 + FR-20 扭曲识别的端到端实测。

只调真实 HTTP 接口，不碰数据库、不 mock。每一步都打印实际返回，
方便对着看「响应里到底有没有这个字段」。

用法：python scripts/probe_fr19.py
"""

import json
import random
import urllib.error
import urllib.request

BASE = "http://localhost:8080/api/v1"
PASSWORD = "Tide#2026abc"


def call(path, payload=None, token=None, method=None):
    data = json.dumps(payload).encode() if payload is not None else None
    req = urllib.request.Request(BASE + path, data=data)
    req.add_header("Content-Type", "application/json")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    if method:
        req.get_method = lambda: method
    try:
        with urllib.request.urlopen(req, timeout=30) as r:
            return r.status, json.loads(r.read().decode())
    except urllib.error.HTTPError as e:
        body = e.read().decode()
        try:
            return e.code, json.loads(body)
        except Exception:
            return e.code, {"raw": body}


passed = []
failed = []


def check(name, ok, detail=""):
    (passed if ok else failed).append(name)
    print(("  PASS " if ok else "  FAIL ") + name + ((" | " + str(detail)) if detail else ""))


def new_account():
    phone = "138" + "".join(random.choice("0123456789") for _ in range(8))
    st, r = call("/auth/sms", {"phone": phone, "scene": "REGISTER"})
    if st != 200:
        raise SystemExit("短信发送失败: %s %s" % (st, r))
    code = r["data"]["devCode"]
    user = "fr19" + "".join(random.choice("0123456789") for _ in range(6))
    st, r = call("/auth/register", {
        "username": user, "password": PASSWORD, "phone": phone,
        "code": code, "nickname": "FR19",
    })
    if st != 200:
        raise SystemExit("注册失败: %s %s" % (st, r))
    return r["data"]["accessToken"], phone


def main():
    print("=" * 70)
    print("FR-19 七栏思维记录 / FR-20 认知扭曲识别")
    print("=" * 70)

    token, phone = new_account()
    print("账号就绪 " + phone + "\n")

    # ---- 1. 扭曲字典 ----
    print("[1] 十类扭曲字典")
    st, r = call("/thought-records/distortions", token=token)
    tags = r.get("data") or []
    check("GET /thought-records/distortions 返回 200", st == 200, st)
    check("返回 10 类", len(tags) == 10, "实际 %d" % len(tags))
    if tags:
        check("每类都带中文名与定义",
              all(t.get("name") and t.get("definition") for t in tags))
        print("      首条: %s / %s" % (tags[0]["name"], tags[0]["definition"]))

    # ---- 2. 只填两栏即可保存 ----
    print("\n[2] 只填第 1、3 栏能否保存（关键设计：允许留白）")
    minimal = {
        "situation": "下午给他发消息，到晚上十点没回",
        "autoThought": "他根本不在乎我，我对他来说什么都不是",
    }
    st, r = call("/thought-records", minimal, token=token)
    check("只填两栏 → 201/200", st in (200, 201), st)
    rec = r.get("data") or {}
    check("返回 filledCount = 2", rec.get("filledCount") == 2, rec.get("filledCount"))
    first_id = rec.get("id")
    check("拿到了 id", bool(first_id))

    # ---- 3. 必填校验 ----
    print("\n[3] 缺第 3 栏应被拦住")
    st, r = call("/thought-records", {"situation": "只有情境"}, token=token)
    check("缺 autoThought → 400", st == 400, st)
    print("      提示: %s" % r.get("message"))

    # ---- 4. 完整七栏 + 情绪 + 扭曲 ----
    print("\n[4] 七栏全填 + 2 种情绪 + 2 个扭曲")
    full = {
        "situation": "下午给他发消息，到晚上十点没回",
        "autoThought": "他根本不在乎我，我对他来说什么都不是",
        "evidenceFor": "他上次也是隔了两天才回",
        "evidenceAgainst": "上周他主动约我吃饭；最近在赶项目",
        "alternative": "他可能在忙。现在还不知道，但我不是「什么都不是」",
        "outcome": "还是有点堵，但没刚才那么慌了",
        "emotions": [
            {"name": "焦虑", "intensity": 80},
            {"name": "自责", "intensity": 55},
        ],
        "distortionCodes": ["allornothing", "jump"],
        "aiSuggested": False,
    }
    st, r = call("/thought-records", full, token=token)
    check("完整创建 → 200", st in (200, 201), st)
    rec = r.get("data") or {}
    check("filledCount = 7", rec.get("filledCount") == 7, rec.get("filledCount"))
    check("情绪 2 条", len(rec.get("emotions") or []) == 2,
          [e.get("name") for e in (rec.get("emotions") or [])])
    check("扭曲 2 个且带中文名",
          len(rec.get("distortions") or []) == 2
          and all(d.get("name") for d in rec["distortions"]),
          [d.get("name") for d in (rec.get("distortions") or [])])
    full_id = rec.get("id")

    # ---- 5. 未知扭曲编码应被丢弃而非报错 ----
    print("\n[5] 传一个字典里没有的扭曲编码")
    st, r = call("/thought-records", {
        "situation": "测试未知编码",
        "autoThought": "这句话只是为了测试",
        "distortionCodes": ["allornothing", "nonexistent_code"],
    }, token=token)
    check("仍然保存成功（不因一个标签拦住整份记录）", st in (200, 201), st)
    ds = (r.get("data") or {}).get("distortions") or []
    check("只保留认识的 1 个", len(ds) == 1, [d.get("code") for d in ds])

    # ---- 6. 列表 ----
    print("\n[6] 分页列表")
    st, r = call("/thought-records?page=1&size=20", token=token)
    items = (r.get("data") or {}).get("items") or []
    check("列表返回 200", st == 200, st)
    check("能看到刚才的记录", len(items) >= 3, "实际 %d 条" % len(items))
    check("列表里每条都有 filledCount",
          all("filledCount" in i for i in items))
    check("列表里带情绪与扭曲（不是只有详情才有）",
          any(i.get("emotions") for i in items) and any(i.get("distortions") for i in items))

    # ---- 7. 编辑 ----
    print("\n[7] 编辑：补第 5 栏并改情绪")
    upd = dict(full)
    upd["evidenceAgainst"] = "上周他主动约我吃饭；他最近在赶项目，之前提过会很忙"
    upd["emotions"] = [{"name": "焦虑", "intensity": 45}]
    st, r = call("/thought-records/%s" % first_id, dict(minimal, **{
        "evidenceAgainst": "他上周还主动找我", "emotions": [{"name": "焦虑", "intensity": 45}]
    }), token=token, method="PUT")
    check("PUT 更新 → 200", st == 200, st)
    check("version 递增", (r.get("data") or {}).get("version", 0) >= 1,
          (r.get("data") or {}).get("version"))
    check("情绪被替换为新的一条", len((r.get("data") or {}).get("emotions") or []) == 1)

    # ---- 8. 越权 ----
    print("\n[8] 越权：用别人的 token 读这条记录")
    other_token, _ = new_account()
    st, r = call("/thought-records/%s" % full_id, token=other_token)
    check("读别人的记录 → 404（不暴露是否存在）", st == 404, st)

    # ---- 9. FR-20 扭曲识别（本地规则降级路径） ----
    print("\n[9] FR-20 扭曲识别")
    st, r = call("/thought-records/detect-distortion",
                 {"autoThought": "我从来没有做成过一件事，每次都一样，我应该更努力"},
                 token=token)
    check("POST detect-distortion → 200", st == 200, st)
    d = r.get("data") or {}
    check("返回 source 字段", d.get("source") in ("AI", "RULE"), d.get("source"))
    items = d.get("items") or []
    check("至少识别出 1 条", len(items) >= 1, "%s %s" % (d.get("source"), len(items)))
    check("最多 3 条", len(items) <= 3, len(items))
    for it in items:
        print("      %s（%s）: %s" % (it.get("name"), it.get("source"), it.get("reason")))
    if d.get("notice"):
        print("      降级说明: %s" % d["notice"])

    # ---- 10. 中性文本不应乱命中 ----
    print("\n[10] 中性文本不该报扭曲")
    st, r = call("/thought-records/detect-distortion",
                 {"autoThought": "今天下午和朋友吃了饭，聊了工作上的事"}, token=token)
    d = r.get("data") or {}
    check("中性描述 → 0 条", len(d.get("items") or []) == 0,
          [i.get("name") for i in (d.get("items") or [])])

    # ---- 11. 空文本 ----
    print("\n[11] 空自动思维")
    st, r = call("/thought-records/detect-distortion", {"autoThought": "   "}, token=token)
    check("空白文本 → 400", st == 400, st)

    # ---- 12. 删除 ----
    print("\n[12] 删除")
    st, r = call("/thought-records/%s" % full_id, None, token=token, method="DELETE")
    check("DELETE → 200", st == 200, st)
    st, r = call("/thought-records/%s" % full_id, token=token)
    check("删除后读 → 404", st == 404, st)

    print("\n" + "=" * 70)
    print("通过 %d 项，失败 %d 项" % (len(passed), len(failed)))
    if failed:
        print("失败项：")
        for f in failed:
            print("  - " + f)
        raise SystemExit(1)
    print("FR-19 / FR-20 端到端全部通过")


if __name__ == "__main__":
    main()
