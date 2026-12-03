# -*- coding: utf-8 -*-
"""markdown 表格规范化 + 封面/目录注入"""
import io, re, sys, collections

DEFAULT = r"C:/Users/Hezhuoxia/WorkBuddy/2026-12-02-15-51-03/tide-cbt/docs/需求分析说明书.md"
P = sys.argv[1] if len(sys.argv) > 1 else DEFAULT
print("目标文件：" + P)

with io.open(P, encoding="utf-8") as f:
    s = f.read()

# ---------- 1. 修掉单元格里的 <br>（pandoc docx 不支持 raw HTML 换行） ----------
s = s.replace("月卡 ¥15 / 年卡 ¥128<br>学生价：月卡 ¥8 / 年卡 ¥96",
              "常规价：月卡 ¥15、年卡 ¥128；学生价：月卡 ¥8、年卡 ¥96")

LINES = s.split("\n")

def split_row(line):
    """按未转义/未在代码内的 | 切分，保留内容"""
    t = line.strip()
    if t.startswith("|"): t = t[1:]
    if t.endswith("|"): t = t[:-1]
    out, buf, tick = [], [], 0
    for ch in t:
        if ch == "`":
            tick ^= 1
        if ch == "|" and not tick:
            out.append("".join(buf)); buf = []
        else:
            buf.append(ch)
    out.append("".join(buf))
    return [c.strip() for c in out]

def is_sep(line):
    t = line.strip()
    return bool(t) and t.startswith("|") and re.fullmatch(r"[|\s:\-]+", t) is not None and "-" in t

stats = collections.Counter()
fixed = 0
i = 0
while i < len(LINES) - 1:
    if LINES[i].strip().startswith("|") and is_sep(LINES[i+1]):
        head = split_row(LINES[i]); n = len(head)
        j = i + 2
        while j < len(LINES) and LINES[j].strip().startswith("|"):
            j += 1
        body = LINES[i+2:j]
        # 表头行与数据行统一到 n 列
        def norm(line):
            cells = split_row(line)
            if len(cells) < n:
                cells += [""] * (n - len(cells))
            elif len(cells) > n:
                cells = cells[:n-1] + ["｜".join(cells[n-1:])]
            return "| " + " | ".join(cells) + " |"
        LINES[i] = norm(LINES[i])
        # 分隔行按列数重建（等长 dash，最终列宽由排版阶段控制）
        aligns = []
        for c in split_row(LINES[i+1]):
            c = c.strip()
            if c.startswith(":") and c.endswith(":"): aligns.append("center")
            elif c.endswith(":"): aligns.append("right")
            else: aligns.append("left")
        aligns += ["left"] * (n - len(aligns))
        LINES[i+1] = "|" + "|".join(":---:" if a == "center" else "---:" if a == "right" else "---" for a in aligns) + "|"
        for k in range(len(body)):
            orig = LINES[i+2+k]
            new = norm(orig)
            if new != orig:
                fixed += 1
            LINES[i+2+k] = new
        stats[n] += 1
        i = j
    else:
        i += 1

s = "\n".join(LINES)
print("表格数量按列数分布：", dict(sorted(stats.items())), "总计", sum(stats.values()))
print("修正的数据行数：", fixed)

with io.open(P, "w", encoding="utf-8", newline="\n") as f:
    f.write(s)
