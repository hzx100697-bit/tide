-- ---------------------------------------------------------------------
-- V6：量表题目（FR-24 ~ FR-26）与两个新增量表定义（FR-29 / FR-30）
-- ---------------------------------------------------------------------
--
-- 【为什么题目要写进迁移脚本】
-- scale_definition 的注释写着「题目与规则以 JSON 存储，新增量表只需插一条配置，
-- 不改代码」。这条设计只有题目真的在库里时才成立——V2 只插了量表外壳，
-- items_json 全为 NULL，结果就是前端只能把题目写死在组件里：
-- 换题库要改代码、加量表要发版，而「配置化」三个字等于没实现。
--
-- 【统一的数据形状】
--   {"optionSet":[{"text":"…","value":0},…],        ← 全卷共用的选项
--    "items":[{"no":1,"text":"…","dim":"…"}]}        ← 逐题
--
-- 选项提到顶层而不是每题重复：PHQ-9 的 9 道题共用同一组四档选项，
-- 重复 9 遍既臃肿又必然在某处写错一档分值。
-- 单题需要独立选项时，在 item 里写自己的 "options"，优先于 optionSet。
--
-- 【PSQI 的一处如实偏离】
-- FR-26 的 19 个条目里有 4 项是时间（上床时间、入睡耗时、起床时间、睡眠时长）。
-- answer_value 是整数列，存不下「23:40」。这里把这 4 项改为**区间选择**
-- （如「16~30 分钟」「6~7 小时」），成分分照常可算。
-- 精确时间记录由 FR-15 睡眠日志承担，那边有 bed_time/wake_time 字段。
-- 这个偏离写在注释里，而不是悄悄做成「看起来一样」。
-- ---------------------------------------------------------------------

-- ---------------------------------------------------------------------
-- 一、心理健康类量表：PHQ-9
-- ---------------------------------------------------------------------
UPDATE scale_definition SET items_json = '{
  "optionSet": [
    {"text": "完全没有", "value": 0},
    {"text": "有几天", "value": 1},
    {"text": "一半以上的天数", "value": 2},
    {"text": "几乎每天", "value": 3}
  ],
  "items": [
    {"no": 1, "text": "做事时提不起劲或没有兴趣"},
    {"no": 2, "text": "感到心情低落、沮丧或绝望"},
    {"no": 3, "text": "入睡困难、睡不安稳或睡得过多"},
    {"no": 4, "text": "感觉疲倦或没有活力"},
    {"no": 5, "text": "食欲不振或吃得太多"},
    {"no": 6, "text": "觉得自己很糟，或觉得自己很失败，或让自己、家人失望"},
    {"no": 7, "text": "对事物专注有困难，例如看报纸或看电视时"},
    {"no": 8, "text": "动作或说话速度缓慢到别人已经察觉；或正好相反——烦躁、坐立不安、动得比平时多"},
    {"no": 9, "text": "有不如死掉或用某种方式伤害自己的念头"}
  ]
}' WHERE code = 'PHQ9';

-- ---------------------------------------------------------------------
-- 二、GAD-7
-- ---------------------------------------------------------------------
UPDATE scale_definition SET items_json = '{
  "optionSet": [
    {"text": "完全没有", "value": 0},
    {"text": "有几天", "value": 1},
    {"text": "一半以上的天数", "value": 2},
    {"text": "几乎每天", "value": 3}
  ],
  "items": [
    {"no": 1, "text": "感到紧张、焦虑或急切"},
    {"no": 2, "text": "无法停止或控制担忧"},
    {"no": 3, "text": "对各种事情担忧过多"},
    {"no": 4, "text": "很难放松下来"},
    {"no": 5, "text": "由于不安而无法静坐"},
    {"no": 6, "text": "变得容易烦恼或易被激怒"},
    {"no": 7, "text": "感到似乎将有可怕的事情发生而害怕"}
  ]
}' WHERE code = 'GAD7';

-- ---------------------------------------------------------------------
-- 三、PSQI：19 个自评条目 → 7 个成分
-- ---------------------------------------------------------------------
-- component 字段指向上面的 7 个成分（C1~C7），由 ScoringService 聚合。
UPDATE scale_definition SET items_json = '{
  "optionSet": [
    {"text": "很好", "value": 1},
    {"text": "较好", "value": 2},
    {"text": "较差", "value": 3},
    {"text": "很差", "value": 4}
  ],
  "items": [
    {"no": 1, "component": "C4", "text": "过去一个月，你通常几点上床睡觉",
     "options": [
       {"text": "21 点前", "value": 1}, {"text": "21~23 点", "value": 2},
       {"text": "23~1 点", "value": 3}, {"text": "1 点后", "value": 4}
     ]},
    {"no": 2, "component": "C2", "text": "过去一个月，你通常需要多久才能入睡",
     "options": [
       {"text": "15 分钟以内", "value": 1}, {"text": "16~30 分钟", "value": 2},
       {"text": "31~60 分钟", "value": 3}, {"text": "60 分钟以上", "value": 4}
     ]},
    {"no": 3, "component": "C4", "text": "过去一个月，你通常几点起床",
     "options": [
       {"text": "5 点前", "value": 1}, {"text": "5~7 点", "value": 2},
       {"text": "7~9 点", "value": 3}, {"text": "9 点后", "value": 4}
     ]},
    {"no": 4, "component": "C3", "text": "过去一个月，你每晚实际睡着的时间大约多久",
     "options": [
       {"text": "7 小时以上", "value": 1}, {"text": "6~7 小时", "value": 2},
       {"text": "5~6 小时", "value": 3}, {"text": "5 小时以下", "value": 4}
     ]},
    {"no": 5, "component": "C5", "text": "过去一个月，你因为「躺下 30 分钟内睡不着」而睡不好的频率",
     "options": [
       {"text": "没有", "value": 0}, {"text": "每周不到 1 次", "value": 1},
       {"text": "每周 1~2 次", "value": 2}, {"text": "每周 3 次以上", "value": 3}
     ]},
    {"no": 6, "component": "C5", "text": "…因为「夜里或凌晨醒来」而睡不好的频率",
     "options": [
       {"text": "没有", "value": 0}, {"text": "每周不到 1 次", "value": 1},
       {"text": "每周 1~2 次", "value": 2}, {"text": "每周 3 次以上", "value": 3}
     ]},
    {"no": 7, "component": "C5", "text": "…因为「需要起床上厕所」而睡不好的频率",
     "options": [
       {"text": "没有", "value": 0}, {"text": "每周不到 1 次", "value": 1},
       {"text": "每周 1~2 次", "value": 2}, {"text": "每周 3 次以上", "value": 3}
     ]},
    {"no": 8, "component": "C5", "text": "…因为「呼吸不畅」而睡不好的频率",
     "options": [
       {"text": "没有", "value": 0}, {"text": "每周不到 1 次", "value": 1},
       {"text": "每周 1~2 次", "value": 2}, {"text": "每周 3 次以上", "value": 3}
     ]},
    {"no": 9, "component": "C5", "text": "…因为「咳嗽或打鼾」而睡不好的频率",
     "options": [
       {"text": "没有", "value": 0}, {"text": "每周不到 1 次", "value": 1},
       {"text": "每周 1~2 次", "value": 2}, {"text": "每周 3 次以上", "value": 3}
     ]},
    {"no": 10, "component": "C5", "text": "…因为「感觉冷」而睡不好的频率",
     "options": [
       {"text": "没有", "value": 0}, {"text": "每周不到 1 次", "value": 1},
       {"text": "每周 1~2 次", "value": 2}, {"text": "每周 3 次以上", "value": 3}
     ]},
    {"no": 11, "component": "C5", "text": "…因为「感觉热」而睡不好的频率",
     "options": [
       {"text": "没有", "value": 0}, {"text": "每周不到 1 次", "value": 1},
       {"text": "每周 1~2 次", "value": 2}, {"text": "每周 3 次以上", "value": 3}
     ]},
    {"no": 12, "component": "C5", "text": "…因为「做噩梦」而睡不好的频率",
     "options": [
       {"text": "没有", "value": 0}, {"text": "每周不到 1 次", "value": 1},
       {"text": "每周 1~2 次", "value": 2}, {"text": "每周 3 次以上", "value": 3}
     ]},
    {"no": 13, "component": "C5", "text": "…因为「疼痛」而睡不好的频率",
     "options": [
       {"text": "没有", "value": 0}, {"text": "每周不到 1 次", "value": 1},
       {"text": "每周 1~2 次", "value": 2}, {"text": "每周 3 次以上", "value": 3}
     ]},
    {"no": 14, "component": "C5", "text": "…因为其他原因而睡不好的频率（想到别的烦心事等）",
     "options": [
       {"text": "没有", "value": 0}, {"text": "每周不到 1 次", "value": 1},
       {"text": "每周 1~2 次", "value": 2}, {"text": "每周 3 次以上", "value": 3}
     ]},
    {"no": 15, "component": "C1", "text": "过去一个月，你对自己整体睡眠质量的评价",
     "options": [
       {"text": "很好", "value": 0}, {"text": "较好", "value": 1},
       {"text": "较差", "value": 2}, {"text": "很差", "value": 3}
     ]},
    {"no": 16, "component": "C6", "text": "过去一个月，你需要用药物才能入睡的频率",
     "options": [
       {"text": "没有", "value": 0}, {"text": "每周不到 1 次", "value": 1},
       {"text": "每周 1~2 次", "value": 2}, {"text": "每周 3 次以上", "value": 3}
     ]},
    {"no": 17, "component": "C7", "text": "过去一个月，你感到困倦、难以保持清醒的频率（如开车、吃饭、与人交谈时）",
     "options": [
       {"text": "没有", "value": 0}, {"text": "每周不到 1 次", "value": 1},
       {"text": "每周 1~2 次", "value": 2}, {"text": "每周 3 次以上", "value": 3}
     ]},
    {"no": 18, "component": "C7", "text": "过去一个月，你感到精力不足、难以完成事情的频率",
     "options": [
       {"text": "没有", "value": 0}, {"text": "偶尔有", "value": 1},
       {"text": "有时有", "value": 2}, {"text": "经常有", "value": 3}
     ]},
    {"no": 19, "component": "C2", "text": "过去一个月，你上床后「躺了很久却睡不着」的感受程度",
     "options": [
       {"text": "没有困扰", "value": 0}, {"text": "轻微", "value": 1},
       {"text": "比较明显", "value": 2}, {"text": "非常明显", "value": 3}
     ]}
  ]
}' WHERE code = 'PSQI';

-- ---------------------------------------------------------------------
-- 四、新增两个量表定义（FR-29 职业锚、FR-30 大五）
-- ---------------------------------------------------------------------
-- V2 只插了 5 个量表，缺 FR-29 与 FR-30。这里补上外壳，题目在 V7。
INSERT INTO scale_definition
    (code, name, category, description, item_count, scoring_rule, disclaimer, age_min, sort_no)
VALUES
('CAREER_ANCHOR', '职业锚（Schein 八锚）', 'CAREER',
 '基于 Schein 职业锚理论，判定你的主导职业价值观', 40,
 '{"type":"TRAIT","dims":["TF","GM","AU","SE","EC","SV","CH","LS"]}',
 '本结果仅供职业探索参考，不构成职业建议。职业锚是倾向而非限制。', 18, 6),
('BIG5', '大五人格（OCEAN 简版）', 'PERSONALITY',
 '学术界认可度较高的人格模型，五个维度各 4 题', 20,
 '{"type":"TRAIT","dims":["O","C","E","A","N"]}',
 '本结果仅供自我探索参考，不构成心理诊断。量表为简版，维度分数用于自我观察而非与他人比较。', 16, 7)
ON DUPLICATE KEY UPDATE name = VALUES(name), description = VALUES(description),
  item_count = VALUES(item_count), scoring_rule = VALUES(scoring_rule),
  disclaimer = VALUES(disclaimer), sort_no = VALUES(sort_no);
