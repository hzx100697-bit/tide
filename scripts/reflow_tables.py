# -*- coding: utf-8 -*-
"""按内容宽度重算每个表格的分隔行 dash，使 pandoc 产出合理列宽"""
import io, re, sys, unicodedata

DEFAULT = r"C:/Users/Hezhuoxia/WorkBuddy/2026-12-02-15-51-03/tide-cbt/docs/需求分析说明书.md"
P = sys.argv[1] if len(sys.argv) > 1 else DEFAULT
print("目标文件：" + P)
TOTAL = 130          # dash 总宽，须 > pandoc --columns
MINPCT = {2: 0.16, 3: 0.11, 4: 0.09, 5: 0.07, 6: 0.06, 7: 0.06, 8: 0.05, 9: 0.05, 10: 0.04}

def disp_w(s):
    s = re.sub(r"\*\*|`|~~|\*", "", s)
    s = re.sub(r"\[([^\]]*)\]\([^)]*\)", r"\1", s)
    w = 0.0
    for ch in s:
        w += 2 if unicodedata.east_asian_width(ch) in ("W", "F") else 1
    return w

def split_row(line):
    t = line.strip()
    if t.startswith("|"): t = t[1:]
    if t.endswith("|"): t = t[:-1]
    out, buf, tick = [], [], 0
    for ch in t:
        if ch == "`": tick ^= 1
        if ch == "|" and not tick:
            out.append("".join(buf)); buf = []
        else:
            buf.append(ch)
    out.append("".join(buf))
    return [c.strip() for c in out]

def is_sep(line):
    t = line.strip()
    return bool(t) and t.startswith("|") and re.fullmatch(r"[|\s:\-]+", t) is not None and "-" in t

s = io.open(P, encoding="utf-8").read()
L = s.split("\n")

i, n_tbl = 0, 0
while i < len(L) - 1:
    if L[i].strip().startswith("|") and is_sep(L[i + 1]):
        head = split_row(L[i]); n = len(head)
        j = i + 2
        while j < len(L) and L[j].strip().startswith("|"):
            j += 1
        rows = [split_row(L[i])] + [split_row(x) for x in L[i + 2:j]]

        # 每列 80 分位显示宽度；短标签列（如术语名、字段名）改用最大值，
        # 否则 80 分位会把「水平越权」这类少数长词压到换行，词条被拆断
        weights = []
        for c in range(n):
            vals = sorted(disp_w(r[c]) for r in rows if c < len(r))
            if not vals: vals = [4]
            k = min(len(vals) - 1, int(0.8 * (len(vals) - 1) + 0.5))
            w80 = max(vals[k], 4)
            wmax = max(vals[-1], 4)
            base = wmax if wmax <= 14 else w80
            weights.append(base ** 0.85)

        tot = sum(weights)
        p = [w / tot for w in weights]
        lo = MINPCT.get(n, 0.04)
        # 迭代抬升低于下限的列，按比例压缩其他列
        for _ in range(12):
            low = [k for k in range(n) if p[k] < lo]
            if not low: break
            need = sum(lo - p[k] for k in low)
            high = [k for k in range(n) if p[k] > lo]
            room = sum(p[k] - lo for k in high)
            if room <= 0: break
            for k in low: p[k] = lo
            for k in high: p[k] -= need * (p[k] - lo) / room
        # 单列不超过 72%，超出部分匀给其他列（下限已保证其他列可读）
        for _ in range(6):
            over = [k for k in range(n) if p[k] > 0.72]
            if not over: break
            need = sum(p[k] - 0.72 for k in over)
            rest = [k for k in range(n) if p[k] <= 0.72]
            ssum = sum(p[k] for k in rest)
            for k in over: p[k] = 0.72
            for k in rest: p[k] += need * p[k] / ssum if ssum else 0

        dashes = [max(3, int(round(p[k] * TOTAL))) for k in range(n)]
        aligns = []
        for c in split_row(L[i + 1]):
            c = c.strip()
            aligns.append("center" if (c.startswith(":") and c.endswith(":")) else
                          "right" if c.endswith(":") else "left")
        aligns += ["left"] * (n - len(aligns))
        L[i + 1] = "|" + "|".join(
            ((":" if aligns[k] == "center" else "") + "-" * dashes[k] +
             (":" if aligns[k] in ("center", "right") else ""))
            for k in range(n)) + "|"
        n_tbl += 1
        i = j
    else:
        i += 1

io.open(P, "w", encoding="utf-8", newline="\n").write("\n".join(L))
print("处理表格：", n_tbl)
