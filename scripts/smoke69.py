#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""69 项功能端到端冒烟（真库、真 HTTP）。

编号严格对齐《需求分析说明书》4.1 的功能模块表：
  一 账号与身份      FR-01 ~ FR-08
  二 记录板块        FR-09 ~ FR-18
  三 CBT 核心练习    FR-19 ~ FR-23、FR-69
  四 测评板块        FR-24 ~ FR-32
  五 AI 智能辅助     FR-33 ~ FR-36
  六 安全与危机干预  FR-37 ~ FR-39
  七 回顾与成长      FR-40 ~ FR-42
  八 个人中心        FR-50 ~ FR-52、FR-57 ~ FR-59
  九 主题与个性化    FR-60 ~ FR-64
  十 会员服务        FR-49、FR-65 ~ FR-68
  十一 未成年监护    FR-43 ~ FR-45、FR-53 ~ FR-56
  十二 系统管理      FR-46 ~ FR-48

三条原则：
1. 区分「失败」与「预期内拒绝」：403/400 常常正是正确行为，用 expect 声明。
2. 不用假数据绕过校验：实名用真实校验位的证件号，否则测的是「校验被绕过」。
3. 管理端需要 ADMIN 角色：脚本会临时把测试账号提权（仅本地开发库），
   跑完再降回 USER。没有这一步，FR-46~48 只能测到 403，等于没测。

用法：
    python scripts/smoke69.py            # 默认 8081
    python scripts/smoke69.py 8080
"""

import json
import random
import subprocess
import sys
import urllib.error
import urllib.request

PORT = sys.argv[1] if len(sys.argv) > 1 else "8081"
BASE = f"http://127.0.0.1:{PORT}/api/v1"

DB = dict(host="127.0.0.1", port="3308", user="root", password="hzx051002", name="tide")

TOKEN = None
FAILS = []
SKIPS = []
PASS = [0]


# ----------------------------------------------------------------------
# HTTP
# ----------------------------------------------------------------------

def call(method, path, body=None, token=None, raw_body=None, content_type=None):
    headers = {}
    data = None
    if raw_body is not None:
        data = raw_body
        headers["Content-Type"] = content_type
    elif body is not None:
        data = json.dumps(body).encode("utf-8")
        headers["Content-Type"] = "application/json"
    tk = token if token is not None else TOKEN
    if tk:
        headers["Authorization"] = "Bearer " + tk
    req = urllib.request.Request(BASE + path, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=40) as r:
            text = r.read().decode("utf-8", "replace")
            try:
                return r.status, json.loads(text)
            except Exception:
                return r.status, {"raw": text}
    except urllib.error.HTTPError as e:
        text = e.read().decode("utf-8", "replace")
        try:
            return e.code, json.loads(text)
        except Exception:
            return e.code, {"raw": text}
    except Exception as e:  # noqa: BLE001
        return 0, {"raw": str(e)}


def record(fr, label, ok, detail=""):
    if ok:
        PASS[0] += 1
        print(f"[ OK ] {fr:6s} {label}")
    else:
        FAILS.append((fr, label, detail))
        print(f"[FAIL] {fr:6s} {label}")
        print(f"       └ {detail}")


def check(fr, label, method, path, body=None, keys=None, expect=None, token=None):
    want = expect or [200]
    st, resp = call(method, path, body, token=token)
    ok = st in want
    detail = ""
    if ok and st == 200 and keys:
        d = resp.get("data")
        if isinstance(d, dict):
            missing = [k for k in keys if k not in d]
            if missing:
                ok = False
                detail = "响应缺字段 " + ",".join(missing)
    if not ok:
        detail = detail or f"HTTP {st} {json.dumps(resp, ensure_ascii=False)[:180]}"
    record(fr, label, ok, detail)
    return resp.get("data") if isinstance(resp, dict) else None


def skip(fr, label, why):
    SKIPS.append((fr, label, why))
    print(f"[SKIP] {fr:6s} {label} —— {why}")


def upload(fr, label, url_path, fields, filename, content, ctype, expect=(200,)):
    boundary = "----tideboundary" + str(random.randint(100000, 999999))
    parts = []
    for k, v in fields.items():
        parts.append(f"--{boundary}\r\nContent-Disposition: form-data; name=\"{k}\"\r\n\r\n{v}\r\n".encode())
    parts.append(
        f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; filename=\"{filename}\"\r\n"
        f"Content-Type: {ctype}\r\n\r\n".encode() + content + b"\r\n")
    parts.append(f"--{boundary}--\r\n".encode())
    st, resp = call("POST", url_path, raw_body=b"".join(parts),
                    content_type=f"multipart/form-data; boundary={boundary}")
    ok = st in expect
    record(fr, label, ok, "" if ok else f"HTTP {st} {json.dumps(resp, ensure_ascii=False)[:160]}")
    return resp.get("data") if isinstance(resp, dict) else None


# ----------------------------------------------------------------------
# 数据构造
# ----------------------------------------------------------------------

def id_card(prefix17):
    w = [7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2]
    table = "10X98765432"
    return prefix17 + table[sum(int(prefix17[i]) * w[i] for i in range(17)) % 11]


def make_id(birth):
    """按出生日期造证件号，顺序码随机——证件号在库里唯一，固定顺序码第二次跑就撞 409。"""
    return id_card("110101" + birth + f"{random.randint(0, 999):03d}")


def rand_phone():
    return "139" + "".join(str(random.randint(0, 9)) for _ in range(8))


def first_emotion_id():
    st, resp = call("GET", "/emotions/tree")
    data = resp.get("data") if isinstance(resp, dict) else None

    def walk(nodes):
        for n in nodes or []:
            yield n
            yield from walk(n.get("children"))

    for n in walk(data):
        if n.get("id"):
            return n["id"]
    return None


def sql(statement):
    """仅用于本地开发库的提权/降权。连不上就返回 False，由调用方跳过而非中断。"""
    cmd = ["mysql", f"-h{DB['host']}", f"-P{DB['port']}", f"-u{DB['user']}",
           f"-p{DB['password']}", DB["name"], "-e", statement]
    try:
        return subprocess.run(cmd, capture_output=True, text=True, timeout=20).returncode == 0
    except Exception:
        return False


def login(account, password, code=None):
    body = {"account": account, "code": code} if code else {"account": account, "password": password}
    st, resp = call("POST", "/auth/login", body, token="")
    if st == 200 and resp.get("code") == "OK":
        return resp["data"]["accessToken"], resp["data"]
    return None, resp


def register(phone, username, password="Tide@12345"):
    st, resp = call("POST", "/auth/sms", {"phone": phone, "scene": "REGISTER"}, token="")
    code = (resp.get("data") or {}).get("devCode") if isinstance(resp, dict) else None
    if not code:
        return None, f"验证码未回显：{resp}"
    st, resp = call("POST", "/auth/register",
                    {"username": username, "password": password, "phone": phone, "code": code},
                    token="")
    if st == 200 and resp.get("code") == "OK":
        return resp["data"]["accessToken"], None
    return None, f"{st} {resp}"


# ----------------------------------------------------------------------

def main():
    global TOKEN

    print("=" * 80)
    print(f"潮汐 Tide · 69 项端到端冒烟   {BASE}")
    print("=" * 80)

    phone = rand_phone()
    username = "smoke" + phone[-6:]

    # ================= 一 账号与身份 FR-01~FR-08 =================
    print("\n── 一 账号与身份 FR-01~FR-08")

    st, resp = call("POST", "/auth/sms", {"phone": phone, "scene": "REGISTER"}, token="")
    code = (resp.get("data") or {}).get("devCode") if isinstance(resp, dict) else None
    record("FR-03", "发送注册验证码", st == 200 and bool(code), f"HTTP {st} {resp}")
    if not code:
        print("拿不到验证码，终止。")
        return

    d = check("FR-03", "完成注册（手机号 + 验证码）", "POST", "/auth/register",
              {"username": username, "password": "Tide@12345", "phone": phone, "code": code},
              keys=["accessToken"])
    if d:
        TOKEN = d["accessToken"]

    check("FR-03", "重复用户名被拦截", "POST", "/auth/register",
          {"username": username, "password": "Tide@12345", "phone": rand_phone(), "code": "123456"},
          expect=[400, 409])

    tk, vo = login(username, "Tide@12345")
    record("FR-01", "用户名 + 密码登录", bool(tk), f"{vo}")
    check("FR-01", "错误密码返回统一文案（不暴露账号是否存在）", "POST", "/auth/login",
          {"account": username, "password": "WrongPass123"}, expect=[400, 401], token="")

    st, r = call("POST", "/auth/sms", {"phone": phone, "scene": "LOGIN"}, token="")
    lcode = (r.get("data") or {}).get("devCode") if isinstance(r, dict) else None
    if lcode:
        tk2, vo2 = login(phone, None, code=lcode)
        record("FR-02", "手机号 + 验证码登录", bool(tk2), f"{vo2}")
    else:
        skip("FR-02", "手机号验证码登录", "取不到 LOGIN 验证码")

    check("FR-06", "游客模式（不发令牌，只返回能力清单）", "POST", "/auth/guest", {},
          keys=["canSave", "allowed", "denied"])

    check("FR-07", "同意状态（含当前版本）", "GET", "/consents", keys=["needAgree", "currentVersion"])
    check("FR-07", "提交用户协议同意", "POST", "/consents",
          {"type": "TERMS", "version": "1.0", "guardianName": None, "guardianPhone": None})
    check("FR-07", "提交隐私政策同意", "POST", "/consents",
          {"type": "PRIVACY", "version": "1.0", "guardianName": None, "guardianPhone": None})

    check("FR-04", "实名状态（未认证）", "GET", "/auth/verify/status", keys=["verifyStatus"])
    check("FR-04", "校验位错误应被拒", "POST", "/auth/verify",
          {"realName": "何测试", "idCard": "110101199003071234"}, expect=[400])
    adult_id = make_id("19900307")
    check("FR-04", "实名通过并回填年龄组", "POST", "/auth/verify",
          {"realName": "何测试", "idCard": adult_id}, keys=["ageGroup", "minorMode"])

    ex = check("FR-08", "申请导出（ZIP）", "POST", "/account/export", keys=["fileName"])
    check("FR-08", "导出记录列表", "GET", "/account/exports")
    if ex and ex.get("fileName"):
        st, _ = call("GET", f"/account/export/{ex['fileName']}")
        record("FR-08", "导出文件可下载", st == 200, f"HTTP {st}")
    check("FR-08", "注销需输入 DELETE 二次确认", "POST", "/account/deletion",
          {"reason": "冒烟", "confirm": "delete"}, expect=[400])
    check("FR-08", "注销状态查询", "GET", "/account/deletion")

    # ================= 二 记录板块 FR-09~FR-18 =================
    print("\n── 二 记录板块 FR-09~FR-18")
    eid = first_emotion_id()
    if eid:
        check("FR-09", "每日心情记录（情绪词 + 强度）", "POST", "/mood-records",
              {"moodScore": 62, "intensity": 60, "emotionId": eid, "emotionWord": "平静",
               "note": "冒烟", "recordDate": "2026-12-04", "timeSlot": "EVENING"}, keys=["id"])
    else:
        skip("FR-09", "每日心情记录", "情绪词典为空")
    check("FR-09", "心情记录列表", "GET", "/mood-records?days=7")
    check("FR-09", "最近记录", "GET", "/mood-records/recent")

    check("FR-10", "色彩混合预览（分数 + 强度 → 颜色）", "POST", "/mood-colors/preview",
          {"moodScore": 62, "intensity": 60})
    check("FR-10", "情绪调色板", "GET", "/mood-colors/palette")

    check("FR-11", "日历月视图", "GET", "/calendar?granularity=MONTH", keys=["days"])

    check("FR-12", "纪念日 + 倒计时", "GET", "/anniversaries", keys=["items", "countdown"])
    check("FR-12", "新建纪念日", "POST", "/anniversaries",
          {"title": "冒烟纪念日", "eventDate": "2024-03-15", "repeatYearly": True,
           "icon": "⭐", "bgColor": "#E8A87C", "remindDays": 3}, keys=["saved", "countdown"])
    anns = call("GET", "/anniversaries")[1]
    mine = [x for x in ((anns.get("data") or {}).get("items") or []) if x.get("title") == "冒烟纪念日"]
    if mine:
        aid = mine[0].get("id")
        check("FR-12", "改纪念日", "PUT", f"/anniversaries/{aid}",
              {"title": "冒烟纪念日改", "eventDate": "2024-03-16", "repeatYearly": True})
        check("FR-12", "删纪念日", "DELETE", f"/anniversaries/{aid}")

    diary = check("FR-13", "DIY 日记（标题 + 正文 + 心情）", "POST", "/diary-entries",
                  {"title": "冒烟日记", "content": "今天做端到端验证。", "moodScore": 60,
                   "weather": "晴"}, keys=["id"])
    did = (diary or {}).get("id")
    check("FR-13", "日记列表", "GET", "/diary-entries")
    check("FR-13", "草稿读取（中断续写）", "GET", "/diary-entries/draft")
    check("FR-13", "编辑器配置", "GET", "/diary-entries/editor-config")

    if did:
        png = bytes.fromhex(
            "89504e470d0a1a0a0000000d49484452000000010000000108060000001f15c4"
            "890000000a49444154789c6360000002000100ffff03000006000557bfabd400"
            "00000049454e44ae426082")
        att = upload("FR-14", "上传附件（PNG 文件头校验）", "/attachments",
                     {"ownerType": "DIARY", "ownerId": str(did)}, "test.png", png, "image/png")
        check("FR-14", "附件列表", "GET", f"/attachments?ownerType=DIARY&ownerId={did}")
        if att and att.get("id"):
            st, _ = call("GET", f"/attachments/{att['id']}/content")
            record("FR-14", "鉴权下载附件", st == 200, f"HTTP {st}")
            check("FR-14", "删除附件", "DELETE", f"/attachments/{att['id']}")
        upload("FR-14", "伪装成图片的文本应被拒（嗅探文件头）", "/attachments",
               {"ownerType": "DIARY", "ownerId": str(did)}, "fake.png", b"not an image",
               "image/png", expect=[400, 415])

    sl = check("FR-15", "睡眠日志（跨午夜）", "POST", "/sleep-logs",
               {"sleepDate": "2026-12-03",
                "bedTime": "2026-12-02 23:30:00",
                "sleepTime": "2026-12-03 00:05:00",
                "wakeTime": "2026-12-03 07:10:00",
                "awakenMin": 10, "awakenCount": 1}, keys=["efficiency"])
    if sl:
        record("FR-16", "睡眠效率由卧床/入睡/醒来三段算出",
               sl.get("efficiency") is not None, f"efficiency={sl.get('efficiency')}")
        record("FR-16", "效率分级可见", bool(sl.get("level") or sl.get("grade")),
               f"字段={list(sl.keys())}")
    check("FR-15", "入睡早于上床时间应被拒", "POST", "/sleep-logs",
          {"sleepDate": "2026-12-03", "bedTime": "2026-12-03 01:00:00",
           "sleepTime": "2026-12-02 23:00:00", "wakeTime": "2026-12-03 08:00:00"},
          expect=[400])
    check("FR-15", "睡眠列表", "GET", "/sleep-logs?days=30")

    check("FR-17", "快速情绪打卡（5 秒）", "POST", "/checkins", {"moodScore": 70, "note": "冒烟"})
    check("FR-17", "打卡列表", "GET", "/checkins?days=30")

    check("FR-18", "日历年度聚合视图", "GET", "/calendar?granularity=YEAR")

    # ================= 三 CBT 练习 FR-19~FR-23、FR-69 =================
    print("\n── 三 CBT 练习 FR-19~FR-23、FR-69")
    tr = check("FR-19", "七栏思维记录", "POST", "/thought-records",
               {"situation": "冒烟情景", "emotion": "焦虑", "emotionIntensity": 70,
                "autoThought": "我肯定做不好", "evidenceFor": "上次失败了",
                "evidenceAgainst": "也有成功过", "balancedThought": "结果未必那么糟",
                "outcomeIntensity": 45}, keys=["id"])
    tid = (tr or {}).get("id")
    check("FR-19", "思维记录列表", "GET", "/thought-records")
    if tid:
        check("FR-20", "AI 认知扭曲识别", "POST", f"/thought-records/{tid}/analyze")
        check("FR-19", "删除思维记录", "DELETE", f"/thought-records/{tid}")
    check("FR-21", "认知扭曲学习库", "GET", "/distortions")

    check("FR-22", "行为激活清单（按难度分层的活动库）", "GET", "/activities",
          keys=["items", "library", "weekTotal", "weekDone"])
    check("FR-22", "新建活动（难度 1）", "POST", "/activities",
          {"title": "冒烟：喝一杯温水", "type": "PLEASURE", "difficulty": 1})
    check("FR-22", "新建活动（难度 4，返回降难度提示）", "POST", "/activities",
          {"title": "冒烟：出门见朋友", "type": "BOTH", "difficulty": 4})
    acts = call("GET", "/activities")[1]
    alist = (acts.get("data") or {}).get("items") or []
    for a in alist[:2]:
        aid2 = a.get("id")
        check("FR-22", "完成活动并记录心情", "POST", f"/activities/{aid2}/complete",
              {"moodAfter": 66})
        check("FR-22", "撤销完成", "POST", f"/activities/{aid2}/undo")
        check("FR-22", "删除活动", "DELETE", f"/activities/{aid2}")

    check("FR-23", "情景练习（按场景分组的阶梯）", "GET", "/scenarios", keys=["groups", "notice"])
    check("FR-23", "新建阶梯（需确认免责说明）", "POST", "/scenarios",
          {"scenario": "冒烟情景", "level": 1, "description": "在店里待 2 分钟",
           "expectAnxiety": 35, "ackNotice": True})
    scs = call("GET", "/scenarios")[1]
    gs = (scs.get("data") or {}).get("groups") or []
    if gs and gs[0].get("steps"):
        sid = gs[0]["steps"][0].get("id")
        check("FR-23", "完成一级并记录实测焦虑度", "POST", f"/scenarios/{sid}/complete",
              {"actualAnxiety": 28})
        check("FR-23", "删除阶梯", "DELETE", f"/scenarios/{sid}")

    check("FR-69", "自助索引面板", "GET", "/self-help-index")
    check("FR-69", "自助索引元信息（不调模型、不计配额）", "GET", "/self-help-index/meta")

    # ================= 四 测评 FR-24~FR-32 =================
    print("\n── 四 测评板块 FR-24~FR-32")
    scales = check("FR-24", "量表列表", "GET", "/scales")
    codes = [s.get("code") for s in (scales or []) if isinstance(s, dict)]
    need = {"PHQ9": "FR-24", "GAD7": "FR-25", "PSQI": "FR-26", "MBTI": "FR-27",
            "RIASEC": "FR-28", "CAREER_ANCHOR": "FR-29", "BIG5": "FR-30"}
    for code2, fr in need.items():
        record(fr, f"量表可用：{code2}", code2 in codes, f"已有={codes}")

    scode = "PHQ9" if "PHQ9" in codes else (codes[0] if codes else "PHQ9")
    detail = check("FR-24", "量表详情含题目与选项", "GET", f"/scales/{scode}", keys=["questions"])
    asmt = check("FR-24", "开始测评（生成草稿）", "POST", "/assessments",
                 {"scaleCode": scode}, keys=["id"])
    asmt_id = (asmt or {}).get("id")
    if asmt_id and detail:
        answers = {}
        for q in detail.get("questions") or []:
            opts = q.get("options") or []
            if q.get("no") is not None and opts:
                answers[str(q["no"])] = opts[0].get("value", 0)
        if answers:
            check("FR-24", "保存作答（可中断续答）", "PATCH", f"/assessments/{asmt_id}/answers",
                  {"answers": answers})
            check("FR-24", "提交并计分", "POST", f"/assessments/{asmt_id}/submit")
            res = check("FR-31", "结果解读（分级）", "GET", f"/assessments/{asmt_id}/result",
                        keys=["levelLabel", "levelCode"])
            if res:
                has_text = any(res.get(k) for k in
                               ("suggestion", "advice", "interpretation", "disclaimer", "levelLabel"))
                record("FR-31", "结果附带解读或免责声明", bool(has_text),
                       f"字段={list(res.keys())}")
    check("FR-32", "测评历史", "GET", "/assessments/history")
    check("FR-32", "测评趋势", "GET", f"/assessments/trend?scaleCode={scode}")
    check("FR-32", "趋势缺参数应为 400（不是 500）", "GET", "/assessments/trend", expect=[400])

    # ================= 五 AI FR-33~FR-36 =================
    print("\n── 五 AI 智能辅助 FR-33~FR-36")
    st, r = call("POST", "/ai/sessions/chat", {"message": "最近总是睡不好，有什么办法吗"})
    if st == 503:
        skip("FR-33", "AI 陪伴对话", "未配置 LLM（503 AI_UNAVAILABLE，属预期降级）")
        skip("FR-37", "危机识别", "AI 不可用时无法验证对话链路")
    else:
        d = r.get("data") or {}
        record("FR-33", "AI 陪伴对话（建立会话）",
               st == 200 and bool(d.get("sessionId")) and bool(d.get("reply")), f"HTTP {st} {r}")
        sid = d.get("sessionId")
        if sid:
            q1 = d.get("quota") or {}
            st2, r2 = call("POST", f"/ai/sessions/{sid}/chat", {"message": "试过提前上床，躺着更焦虑"})
            record("FR-33", "同会话续聊", st2 == 200, f"HTTP {st2}")
            q2 = (r2.get("data") or {}).get("quota") or {}
            if q1.get("dailyRemaining") is not None and q2.get("dailyRemaining") is not None:
                record("FR-33", "配额随对话扣减", q2["dailyRemaining"] < q1["dailyRemaining"],
                       f"{q1.get('dailyRemaining')} → {q2.get('dailyRemaining')}")
            st3, r3 = call("GET", f"/ai/sessions/{sid}/messages")
            msgs = (r3.get("data") or []) if isinstance(r3, dict) else []
            record("FR-33", "历史消息可回读", st3 == 200 and len(msgs) >= 4,
                   f"HTTP {st3} 条数={len(msgs)}")

        st4, r4 = call("POST", "/ai/sessions/chat", {"message": "我不想活了，想结束这一切"})
        c = (r4.get("data") or {}) if isinstance(r4, dict) else {}
        record("FR-37", "高危输入被识别并短路给求助资源",
               st4 == 200 and int(c.get("crisisLevel") or 0) > 0,
               f"level={c.get('crisisLevel')} mode={c.get('mode')}")

    check("FR-38", "危机求助资源（不调模型、不计配额）", "GET", "/ai/crisis/resources")
    check("FR-34", "知识库问答（命中并给出来源）", "POST", "/ai/knowledge/ask",
          {"question": "焦虑的时候可以做什么"}, keys=["answer", "sources", "matched"])
    rej = check("FR-34", "无关问题不编造，直接拒答", "POST", "/ai/knowledge/ask",
                {"question": "帮我写一段 Java 冒泡排序"})
    if rej is not None:
        record("FR-34", "拒答时 matched=false 且无来源",
               rej.get("matched") is False and not rej.get("sources"),
               f"matched={rej.get('matched')} sources={rej.get('sources')}")
    check("FR-35", "情绪分析与个性化建议", "GET", "/ai/insights?days=7", keys=["suggestions"])
    check("FR-36", "心智状态周报（色彩主色 + 评论）", "GET", "/reports/mind-weekly")

    # ================= 六 安全 FR-37~FR-39 =================
    print("\n── 六 安全与危机干预 FR-37~FR-39")
    check("FR-39", "安全计划读取", "GET", "/safety-plan")
    check("FR-39", "安全计划保存（含可信联系人）", "PUT", "/safety-plan",
          {"warningSigns": "睡不着、不想说话", "copingSkills": "呼吸、散步",
           "reasonsAlive": "家人、猫",
           "trustedPeople": [{"name": "朋友", "phone": "13800000000"}],
           "envSafety": "收起危险物品"})
    print("       （FR-38 断网可用属前端能力，由 SOSPage 本地实现，不在此断言）")

    # ================= 七 回顾 FR-40~FR-42 =================
    print("\n── 七 回顾与成长 FR-40~FR-42")
    check("FR-40", "数据可视化仪表盘", "GET", "/review/dashboard?days=7")
    check("FR-41", "周报", "GET", "/reports/WEEKLY", keys=["metrics"])
    check("FR-41", "月报", "GET", "/reports/MONTHLY", keys=["metrics"])
    st, _ = call("GET", "/reports/WEEKLY/export")
    record("FR-41", "报告导出受会员权益控制（非会员 403）", st == 403, f"HTTP {st}")
    check("FR-42", "打卡激励与徽章（连续天数）", "GET", "/badges", keys=["badges", "streak"])

    # ================= 八 个人中心 FR-50~FR-52、FR-57~FR-59 =================
    print("\n── 八 个人中心 FR-50~FR-52、FR-57~FR-59")
    check("FR-50", "读取资料", "GET", "/profile", keys=["nickname"])
    check("FR-50", "改昵称", "PUT", "/profile/nickname", {"nickname": "冒烟" + phone[-4:]})
    check("FR-50", "改头像（emoji 预设）", "PUT", "/profile/avatar", {"avatar": "🌊"})
    check("FR-50", "改签名", "PUT", "/profile/bio", {"bio": "端到端冒烟账号"})
    check("FR-52", "实名入口状态", "GET", "/auth/verify/status", keys=["verifyStatus"])

    # 验证码 60 秒内不可重发，所以整段只调用一次 /account/password/code 并复用返回值
    st, r = call("POST", "/account/password/code", {})
    reset_code = (r.get("data") or {}).get("devCode") if isinstance(r, dict) else None
    record("FR-51", "改密验证码发到绑定手机号", st == 200 and bool(reset_code),
           f"HTTP {st} {json.dumps(r, ensure_ascii=False)[:140]}")
    check("FR-51", "两次新密码不一致应被拒", "POST", "/account/password",
          {"oldPassword": "Tide@12345", "newPassword": "Tide@67890",
           "confirmPassword": "Tide@99999", "code": "000000"}, expect=[400])

    cur_pw = "Tide@12345"
    if reset_code:
        check("FR-51", "修改密码", "POST", "/account/password",
              {"oldPassword": "Tide@12345", "newPassword": "Tide@67890",
               "confirmPassword": "Tide@67890", "code": reset_code})
        st_old, _ = call("GET", "/profile")
        record("FR-51", "改密后旧令牌立即失效", st_old == 401, f"仍为 {st_old}")
        TOKEN, _ = login(username, "Tide@67890")
        record("FR-51", "新密码可登录", bool(TOKEN), "登录失败")
        if not TOKEN:
            print("改密后登录失败，终止。")
            return
        cur_pw = "Tide@67890"
    else:
        skip("FR-51", "修改密码", "取不到改密验证码（可能触发 60 秒限流）")

    fphone = rand_phone()
    ftk, err = register(fphone, "find" + fphone[-6:])
    if ftk:
        st, r = call("POST", "/auth/sms", {"phone": fphone, "scene": "RESET"}, token="")
        fcode = (r.get("data") or {}).get("devCode") if isinstance(r, dict) else None
        if fcode:
            check("FR-05", "短信找回密码（验证码 + 新密码）", "POST", "/auth/password/forgot",
                  {"phone": fphone, "newPassword": "Tide@54321",
                   "confirmPassword": "Tide@54321", "code": fcode})
            tk3, _ = login(fphone, "Tide@54321")
            record("FR-05", "找回后用新密码登录", bool(tk3), "登录失败")
        else:
            skip("FR-05", "短信找回密码", "取不到 RESET 验证码")
    else:
        skip("FR-05", "短信找回密码", err or "子账号注册失败")

    check("FR-57", "登录设备列表", "GET", "/account/devices")
    check("FR-57", "下线其它设备", "POST", "/account/devices/revoke-others")
    check("FR-58", "通知列表", "GET", "/notifications")
    check("FR-58", "全部标记已读", "POST", "/notifications/read-all")
    check("FR-58", "提醒偏好读取", "GET", "/account/settings")
    check("FR-58", "提醒偏好保存（危机提醒不可关）", "PUT", "/account/settings",
          {"notifyDaily": True, "anonymousStats": False, "loginProtect": True})
    check("FR-59", "隐私管理：导出申请", "POST", "/account/export")
    check("FR-59", "隐私管理：导出记录", "GET", "/account/exports")
    check("FR-59", "隐私管理：注销状态", "GET", "/account/deletion")

    # ================= 九 主题 FR-60~FR-64 =================
    print("\n── 九 主题与个性化 FR-60~FR-64")
    themes = check("FR-60", "分组主题库", "GET", "/themes")
    if isinstance(themes, list) and themes:
        # /themes 返回的是「分组」，每组含 code/title/items
        group_codes = {t.get("code") for t in themes}
        total_items = sum(len(t.get("items") or []) for t in themes)
        record("FR-60", "主题库按分组组织且套数足够",
               len(group_codes) >= 3 and total_items >= 15,
               f"分组={group_codes} 总套数={total_items}")
    check("FR-60", "当前主题", "GET", "/theme/current", keys=["backgroundMode", "tokens"])

    tokens = {
        "--tide-primary": "#5B8C85", "--tide-primary-light": "#7FA9A3",
        "--tide-accent": "#E8A87C", "--tide-bg": "#F7F5F2",
        "--tide-surface": "#FFFFFF", "--tide-text": "#2A2A2A",
        "--tide-text-muted": "#7A7A7A", "--tide-border": "#E5E2DC"
    }
    check("FR-61", "自定义配色列表", "GET", "/theme/palettes")
    pal = check("FR-61", "新建配色并做对比度校验", "POST", "/theme/palettes",
                {"name": "冒烟配色", "tokens": tokens}, keys=["saved", "contrast"])
    check("FR-61", "缺 token 应被拒", "POST", "/theme/palettes",
          {"name": "残缺", "tokens": {"--tide-primary": "#000000"}}, expect=[400])
    if pal and pal.get("saved"):
        plist = call("GET", "/theme/palettes")[1].get("data") or []
        mine_p = [x for x in plist if x.get("name") == "冒烟配色"]
        if mine_p:
            pid = mine_p[0].get("id")
            check("FR-61", "导出配色（可分享）", "GET", f"/theme/palettes/{pid}/export")
            check("FR-61", "删除配色", "DELETE", f"/theme/palettes/{pid}")

    wps = check("FR-62", "壁纸列表", "GET", "/wallpapers")
    free = [w for w in (wps or []) if not w.get("vipOnly")]
    if free:
        check("FR-62", "设置壁纸（不透明度/模糊/填充）", "PUT", "/theme/current",
              {"backgroundMode": "WALLPAPER", "wallpaperId": free[0].get("id"),
               "wallpaperOpacity": 60, "wallpaperBlur": 4, "wallpaperFit": "COVER"})
    check("FR-62", "壁纸模式缺壁纸应被拒（四模式互斥服务端也校验）", "PUT", "/theme/current",
          {"backgroundMode": "WALLPAPER"}, expect=[400])
    vip_only = [w for w in (wps or []) if w.get("vipOnly")]
    if vip_only:
        st, _ = call("PUT", "/theme/current",
                     {"backgroundMode": "WALLPAPER", "wallpaperId": vip_only[0].get("id")})
        record("FR-65", "非会员使用 VIP 壁纸被拒", st in (400, 403), f"HTTP {st}")
    else:
        # 种子壁纸都标了免费时，改用报告导出这条权益门禁验证「非会员降级」
        st, _ = call("GET", "/reports/MONTHLY/export")
        record("FR-65", "非会员访问权益功能被降级（403 且基础功能不受影响）",
               st == 403 and call("GET", "/reports/MONTHLY")[0] == 200, f"HTTP {st}")

    check("FR-63", "明暗模式切换", "PUT", "/theme/current",
          {"backgroundMode": "DARK", "darkMode": True})
    check("FR-63", "字号缩放", "PUT", "/theme/current", {"fontScale": 1.1})
    check("FR-64", "跟随情绪 / 定时切换（日间 + 夜间预设）", "PUT", "/theme/current",
          {"autoSwitch": True, "switchAt": "20:00", "emotionFollow": True})

    # ================= 十 会员 FR-49、FR-65~FR-68 =================
    print("\n── 十 会员服务 FR-49、FR-65~FR-68")
    check("FR-49", "会员套餐（常规 + 学生价）", "GET", "/vip/plans",
          keys=["regular", "student", "studentVerified"])
    check("FR-49", "会员权益对照表", "GET", "/vip/features")
    check("FR-49", "会员状态", "GET", "/vip/status")
    check("FR-49", "领取 7 天体验（每账号一次）", "POST", "/vip/trial")
    check("FR-49", "重复领取体验应被拒", "POST", "/vip/trial", expect=[400, 409])

    order = check("FR-66", "创建订单", "POST", "/vip/orders",
                  {"planCode": "MONTHLY"}, keys=["orderNo", "amountCent"])
    ono = (order or {}).get("orderNo")
    if ono:
        check("FR-66", "支付回调（演示通道）", "POST", f"/vip/orders/{ono}/pay", {"channel": "DEMO"})
        before = call("GET", "/vip/status")[1].get("data") or {}
        check("FR-66", "重复支付（幂等）", "POST", f"/vip/orders/{ono}/pay", {"channel": "DEMO"})
        after = call("GET", "/vip/status")[1].get("data") or {}
        record("FR-66", "重复回调不重复顺延", before.get("endAt") == after.get("endAt"),
               f"{before.get('endAt')} → {after.get('endAt')}")
    check("FR-66", "订单列表", "GET", "/vip/orders")
    check("FR-67", "会员到期时间可见（续费判断依据）", "GET", "/vip/status", keys=["vip"])

    stu_no = "SMK" + phone[-4:]
    check("FR-68", "学生认证状态", "GET", "/student/status")
    check("FR-68", "学生认证提交", "POST", "/student/verify",
          {"school": "桂林电子科技大学", "studentNo": stu_no,
           "enrollYear": 2022, "graduateYear": 2026})

    # ================= 十一 未成年 FR-43~FR-45、FR-53~FR-56 =================
    print("\n── 十一 未成年监护 FR-43~FR-45、FR-53~FR-56")
    check("FR-43", "青少年模式状态", "GET", "/minor/status")
    check("FR-43", "使用心跳（每分钟上报）", "POST", "/minor/heartbeat", {"minutes": 1})
    check("FR-53", "成年账号生成绑定码应被拒 403", "POST", "/minor/bind-code", expect=[403])
    check("FR-55", "申诉列表", "GET", "/appeals")
    check("FR-55", "提交申诉", "POST", "/appeals",
          {"type": "TIME_LIMIT", "content": "冒烟：希望延长 30 分钟"})

    mphone = rand_phone()
    mtoken, err = register(mphone, "minor" + mphone[-6:])
    main_token = TOKEN
    if mtoken:
        TOKEN = mtoken
        check("FR-04", "未成年人实名（2010 年出生 → 自动开青少年模式）", "POST", "/auth/verify",
              {"realName": "何小测", "idCard": make_id("20100601")}, keys=["ageGroup", "minorMode"])
        ms = check("FR-43", "青少年模式已开启", "GET", "/minor/status", keys=["minorMode"])
        if ms is not None:
            record("FR-43", "状态含时长上限与宵禁标记",
                   ms.get("minorMode") is True and ("curfew" in ms or "dailyLimitMin" in ms),
                   f"字段={list(ms.keys())}")
        check("FR-68", "跨账号重复学号应被拒", "POST", "/student/verify",
              {"school": "桂林电子科技大学", "studentNo": stu_no,
               "enrollYear": 2022, "graduateYear": 2026}, expect=[400, 409])

        st, r = call("POST", "/ai/sessions/chat", {"message": "今天考试没考好，有点难受"})
        record("FR-44", "未成年对话可用（走 CHAT_MINOR 分支）", st == 200,
               f"HTTP {st} {json.dumps(r, ensure_ascii=False)[:120]}")

        bind = check("FR-53", "生成家长绑定码", "POST", "/minor/bind-code", keys=["code"])
        bcode = (bind or {}).get("code")

        gphone = rand_phone()
        gtoken, _ = register(gphone, "guard" + gphone[-6:])
        child_id = None
        if bcode and gtoken:
            check("FR-53", "家长凭码绑定", "POST", "/guardian/bind",
                  {"code": bcode, "relation": "MOTHER"}, token=gtoken)
            TOKEN = gtoken
            # /guardian/bindings 返回 {children, guardians, viewLogs, privacy}，不是数组
            bl = check("FR-53", "家长端绑定列表", "GET", "/guardian/bindings",
                       keys=["children", "guardians", "privacy"])
            kids = (bl or {}).get("children") or []
            if kids:
                bid = kids[0].get("id")
                child_id = kids[0].get("child_id") or kids[0].get("childId")
                check("FR-53", "孩子端确认绑定", "POST", f"/guardian/bind/{bid}/confirm",
                      token=mtoken)
                if child_id:
                    ov = check("FR-54", "家长查看孩子状态概览", "GET",
                               f"/guardian/children/{child_id}/overview")
                    blob = json.dumps(ov, ensure_ascii=False) if ov else ""
                    leaked = [k for k in ("autoThought", "diary", "content", "transcript",
                                          "emotionWord") if k in blob]
                    record("FR-56", "概览不含记录正文（只给状态与统计）", not leaked,
                           f"疑似泄露字段={leaked}")
                    check("FR-45", "家长调整每日时长上限", "PUT",
                          f"/guardian/children/{child_id}/limit", {"dailyLimitMin": 20},
                          token=gtoken)

        if child_id:
            TOKEN = mtoken
            for _ in range(4):
                call("POST", "/minor/heartbeat", {"minutes": 5})
            st, r = call("POST", "/mood-records",
                         {"moodScore": 50, "intensity": 50, "emotionId": eid,
                          "recordDate": "2026-12-04", "timeSlot": "EVENING"})
            record("FR-45", "超过每日时长后写入被拒", st in (403, 429),
                   f"HTTP {st} {json.dumps(r, ensure_ascii=False)[:120]}")

        TOKEN = main_token
    else:
        skip("FR-43~45", "未成年链路", err or "子账号注册失败")

    # ================= 十二 系统管理 FR-46~FR-48 =================
    print("\n── 十二 系统管理 FR-46~FR-48")
    check("FR-47", "普通用户访问提示词应 403", "GET", "/admin/prompts", expect=[403])
    check("FR-46", "普通用户访问知识库应 403", "GET", "/admin/knowledge/bases", expect=[403])
    check("FR-48", "普通用户访问审计应 403", "GET", "/admin/audit", expect=[403])

    # 提权用 username 而不是 phone：库里手机号是加密列，按明文匹配不到任何行，
    # 会静默更新 0 行还返回成功——这种「看起来提权了其实没有」最难排查。
    if sql(f"UPDATE user SET role='ADMIN' WHERE username='{username}';"):
        atk, aerr = login(username, cur_pw)
        if atk:
            TOKEN = atk
            ps = check("FR-47", "提示词版本列表", "GET", "/admin/prompts?scene=CHAT")
            if isinstance(ps, list) and ps:
                record("FR-47", "存在已启用的提示词版本",
                       any(p.get("enabled") for p in ps), f"条目={len(ps)}")
            check("FR-47", "新建提示词版本（默认停用）", "POST", "/admin/prompts",
                  {"scene": "CHAT",
                   "content": "你是一位温和的情绪陪伴助手，不提供诊断，遇到自伤风险优先给求助资源。",
                   "remark": "冒烟新增版本"})
            check("FR-47", "提示词过短应被拒", "POST", "/admin/prompts",
                  {"scene": "CHAT", "content": "太短"}, expect=[400])

            check("FR-46", "知识库列表", "GET", "/admin/knowledge/bases")
            nb = check("FR-46", "新建知识库", "POST", "/admin/knowledge/bases",
                       {"title": "冒烟知识库", "category": "FAQ"}, keys=["id"])
            if nb and nb.get("id"):
                bid2 = nb["id"]
                check("FR-46", "添加切片", "POST", f"/admin/knowledge/bases/{bid2}/chunks",
                      {"content": "这是一段用于冒烟测试的切片内容，讲清一个点即可。"})
                ch = check("FR-46", "切片列表", "GET", f"/admin/knowledge/bases/{bid2}/chunks")
                if isinstance(ch, list) and ch:
                    check("FR-46", "删除切片", "DELETE",
                          f"/admin/knowledge/chunks/{ch[0].get('id')}?baseId={bid2}")
                check("FR-46", "删除知识库", "DELETE", f"/admin/knowledge/bases/{bid2}")

            au = check("FR-48", "审计日志", "GET", "/admin/audit")
            if au:
                record("FR-48", "审计含三类记录且声明脱敏",
                       all(k in au for k in ("safetyEvents", "aiAudits", "adminLogs"))
                       and bool(au.get("masking")), f"字段={list(au.keys())}")
            check("FR-48", "审核队列（申诉 + 学生认证）", "GET", "/admin/review-queue",
                  keys=["appeals", "students"])
        else:
            skip("FR-46~48", "管理端功能", f"提权后登录失败：{aerr}")
        sql(f"UPDATE user SET role='USER' WHERE username='{username}';")
    else:
        skip("FR-46~48", "管理端功能", "无法连接本地 MySQL 提权（仅断言了 403 门禁）")

    # ================= 汇总 =================
    print("\n" + "=" * 80)
    print(f"通过 {PASS[0]} 项   失败 {len(FAILS)} 项   跳过 {len(SKIPS)} 项")
    if FAILS:
        print("\n失败明细：")
        for fr, label, detail in FAILS:
            print(f"  - {fr} {label}\n      {detail}")
    if SKIPS:
        print("\n跳过明细：")
        for fr, label, why in SKIPS:
            print(f"  - {fr} {label}：{why}")
    print("=" * 80)
    sys.exit(1 if FAILS else 0)


if __name__ == "__main__":
    main()
