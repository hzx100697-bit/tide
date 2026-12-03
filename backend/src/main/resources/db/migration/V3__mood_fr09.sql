-- =====================================================================
-- 潮汐 Tide · V3 迁移
-- 目的：把心情记录从「单一分数」调整为严格对齐 FR-09 的
--       「大类 + 细分情绪词 + 强度 0~100 + 备注」四维模型
--
-- 为什么单独出 V3 而不改 V1：
--   V1 已经被执行过（本地库已建 46 张表）。直接改 V1 只会让
--   「新环境正确、老环境错误」，而两者的差异要到运行期才暴露。
--   迁移脚本的价值就在于「已经存在的库也能升上来」。
--
-- 五条强制规则继续适用，新增列均带默认值，保证存量数据可平移。
-- =====================================================================

USE tide;

SET NAMES utf8mb4;

-- ---------------------------------------------------------------------
-- 1. 情绪字典：大类 + 细分词（FR-09 维度 ①②）
--    单表自引用形成两层结构：parent_id IS NULL 为大类，否则为细分词。
--    用一张表而不是两张，是因为「大类」与「细分词」的字段完全一致，
--    拆两张表会带来两边都要维护的冗余。
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS emotion_dict (
  id         BIGINT      NOT NULL AUTO_INCREMENT,
  parent_id  BIGINT      DEFAULT NULL COMMENT 'NULL 表示大类',
  code       VARCHAR(32) NOT NULL,
  name       VARCHAR(32) NOT NULL COMMENT '展示名，如「焦虑」「心慌」',
  valence    TINYINT     DEFAULT NULL COMMENT '效价 1~5，1 很不愉快 5 很愉快（对应 Mood Meter 横轴）',
  arousal    TINYINT     DEFAULT NULL COMMENT '唤醒度 1~5，1 很低 5 很高（对应 Mood Meter 纵轴）',
  sort_no    INT         NOT NULL DEFAULT 0,
  enabled    TINYINT     NOT NULL DEFAULT 1,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_code (code),
  KEY idx_parent (parent_id, sort_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='情绪字典（大类+细分词）';

-- ---------------------------------------------------------------------
-- 2. mood_record 扩展
--    原 mood_score 语义是「心情分数」，现改作「大类 id」。
--    不能直接复用：分数是连续量，大类是离散枚举，两者含义不同。
--    因此新增 emotion_id 承载大类，mood_score 保留为「效价折算分」，
--    以便旧的趋势图逻辑不失效（由大类折算到 1~10）。
-- ---------------------------------------------------------------------
ALTER TABLE mood_record
  ADD COLUMN emotion_id BIGINT DEFAULT NULL COMMENT '情绪大类 id，指向 emotion_dict' AFTER record_date,
  ADD COLUMN emotion_word VARCHAR(32) DEFAULT NULL COMMENT '细分情绪词，如「心慌」' AFTER emotion_id,
  ADD COLUMN slot VARCHAR(16) NOT NULL DEFAULT 'DAY' COMMENT '时段 MORNING/NOON/EVENING/DAY' AFTER emotion_word,
  ADD COLUMN is_primary TINYINT NOT NULL DEFAULT 1 COMMENT '同一时段是否为该时段主记录';

-- 强度语义从 1~10 改为 0~100（FR-09 明确要求）
ALTER TABLE mood_record
  MODIFY COLUMN intensity TINYINT NOT NULL DEFAULT 50 COMMENT '强度 0~100';

-- 旧唯一键「一天一条」与新规则「一天可多条」冲突，必须先拆
ALTER TABLE mood_record
  DROP INDEX uk_user_date;

-- 新唯一性：同一用户 + 同一日期 + 同一时段 + 未删除 只允许一条
-- 保留 deleted 在唯一键里，是为了软删除后能在同一时段重建
ALTER TABLE mood_record
  ADD UNIQUE KEY uk_user_date_slot (user_id, record_date, slot, deleted);

ALTER TABLE mood_record
  ADD KEY idx_user_emotion (user_id, emotion_id);

-- ---------------------------------------------------------------------
-- 3. 种子：8 个情绪大类（FR-09 要求 8~10 类）
--    valence/arousal 采用 Yale Mood Meter 的二维定位，
--    为后续 FR-10 色彩混合提供理论一致的坐标。
-- ---------------------------------------------------------------------
INSERT INTO emotion_dict (parent_id, code, name, valence, arousal, sort_no) VALUES
(NULL, 'JOY',      '愉快', 5, 4, 1),
(NULL, 'CALM',     '平静', 4, 2, 2),
(NULL, 'LOW',      '低落', 2, 2, 3),
(NULL, 'IRRITATE', '烦躁', 2, 4, 4),
(NULL, 'ANXIETY',  '焦虑', 2, 5, 5),
(NULL, 'TIRED',    '疲惫', 3, 1, 6),
(NULL, 'ANGRY',    '愤怒', 1, 5, 7),
(NULL, 'SHAME',    '羞耻', 1, 3, 8);

-- ---------------------------------------------------------------------
-- 4. 种子：每个大类下 6~8 个细分词（FR-09 要求每类 6~10 个）
--    用子查询取 parent_id，避免硬编码自增 id（换库时 id 可能不同）
-- ---------------------------------------------------------------------
INSERT INTO emotion_dict (parent_id, code, name, valence, arousal, sort_no)
SELECT p.id, v.code, v.name, v.valence, v.arousal, v.sort_no FROM (
  SELECT 'JOY' AS pcode UNION ALL SELECT 'CALM' UNION ALL SELECT 'LOW'
  UNION ALL SELECT 'IRRITATE' UNION ALL SELECT 'ANXIETY' UNION ALL SELECT 'TIRED'
  UNION ALL SELECT 'ANGRY' UNION ALL SELECT 'SHAME'
) AS p0
JOIN (SELECT code, id FROM emotion_dict WHERE parent_id IS NULL) AS p ON p.code = p0.pcode
JOIN (
  SELECT 'JOY' AS pcode, 'JOY_HAPPY' AS code, '开心' AS name, 5 AS valence, 4 AS arousal, 1 AS sort_no
  UNION ALL SELECT 'JOY', 'JOY_EXCITED', '兴奋', 5, 5, 2
  UNION ALL SELECT 'JOY', 'JOY_CONTENT', '满足', 4, 3, 3
  UNION ALL SELECT 'JOY', 'JOY_GRATEFUL', '感激', 5, 3, 4
  UNION ALL SELECT 'JOY', 'JOY_HOPEFUL', '有希望', 4, 4, 5
  UNION ALL SELECT 'JOY', 'JOY_RELIEVED', '松了一口气', 4, 2, 6
  UNION ALL SELECT 'JOY', 'JOY_PROUD', '自豪', 5, 4, 7

  UNION ALL SELECT 'CALM', 'CALM_PEACEFUL', '安宁', 4, 1, 1
  UNION ALL SELECT 'CALM', 'CALM_NEUTRAL', '没什么感觉', 3, 2, 2
  UNION ALL SELECT 'CALM', 'CALM_RELAXED', '放松', 4, 2, 3
  UNION ALL SELECT 'CALM', 'CALM_SECURE', '踏实', 4, 2, 4
  UNION ALL SELECT 'CALM', 'CALM_BLANK', '麻木', 3, 1, 5
  UNION ALL SELECT 'CALM', 'CALM_DETACHED', '抽离', 3, 2, 6

  UNION ALL SELECT 'LOW', 'LOW_SAD', '难过', 2, 2, 1
  UNION ALL SELECT 'LOW', 'LOW_DOWN', '低落', 2, 2, 2
  UNION ALL SELECT 'LOW', 'LOW_LONELY', '孤独', 2, 2, 3
  UNION ALL SELECT 'LOW', 'LOW_EMPTY', '空虚', 2, 1, 4
  UNION ALL SELECT 'LOW', 'LOW_DISAPPOINTED', '失望', 2, 2, 5
  UNION ALL SELECT 'LOW', 'LOW_HELPLESS', '无力', 1, 2, 6
  UNION ALL SELECT 'LOW', 'LOW_MEANINGLESS', '没意义', 1, 1, 7

  UNION ALL SELECT 'IRRITATE', 'IRR_AGITATED', '心烦', 2, 4, 1
  UNION ALL SELECT 'IRRITATE', 'IRR_IMPATIENT', '不耐烦', 2, 4, 2
  UNION ALL SELECT 'IRRITATE', 'IRR_RESTLESS', '坐不住', 2, 5, 3
  UNION ALL SELECT 'IRRITATE', 'IRR_OVERWHELMED', '喘不过气', 2, 5, 4
  UNION ALL SELECT 'IRRITATE', 'IRR_PRESSURED', '有压力', 2, 4, 5
  UNION ALL SELECT 'IRRITATE', 'IRR_BORED', '无聊', 3, 3, 6

  UNION ALL SELECT 'ANXIETY', 'ANX_NERVOUS', '紧张', 2, 5, 1
  UNION ALL SELECT 'ANXIETY', 'ANX_PANIC', '心慌', 2, 5, 2
  UNION ALL SELECT 'ANXIETY', 'ANX_WORRY', '担心', 2, 4, 3
  UNION ALL SELECT 'ANXIETY', 'ANX_FEAR', '害怕', 1, 5, 4
  UNION ALL SELECT 'ANXIETY', 'ANX_INSOMNIA', '脑子停不下来', 2, 5, 5
  UNION ALL SELECT 'ANXIETY', 'ANX_DREAD', '不安', 2, 4, 6
  UNION ALL SELECT 'ANXIETY', 'ANX_AVOID', '想逃避', 2, 4, 7

  UNION ALL SELECT 'TIRED', 'TIRED_PHYSICAL', '身体累', 3, 1, 1
  UNION ALL SELECT 'TIRED', 'TIRED_MENTAL', '心累', 3, 1, 2
  UNION ALL SELECT 'TIRED', 'TIRED_SLEEPY', '困', 3, 2, 3
  UNION ALL SELECT 'TIRED', 'TIRED_BURNOUT', '撑不住', 2, 1, 4
  UNION ALL SELECT 'TIRED', 'TIRED_SLOW', '动作变慢', 3, 1, 5
  UNION ALL SELECT 'TIRED', 'TIRED_WORN', '憔悴', 3, 1, 6

  UNION ALL SELECT 'ANGRY', 'ANG_FURIOUS', '火大', 1, 5, 1
  UNION ALL SELECT 'ANGRY', 'ANG_RESENT', '憋屈', 1, 4, 2
  UNION ALL SELECT 'ANGRY', 'ANG_WRONGED', '不甘心', 1, 4, 3
  UNION ALL SELECT 'ANGRY', 'ANG_HATRED', '厌恶', 1, 4, 4
  UNION ALL SELECT 'ANGRY', 'ANG_RAGE', '暴躁', 1, 5, 5
  UNION ALL SELECT 'ANGRY', 'ANG_DEFENSIVE', '被冒犯', 1, 4, 6

  UNION ALL SELECT 'SHAME', 'SHAME_ASHAMED', '丢脸', 1, 3, 1
  UNION ALL SELECT 'SHAME', 'SHAME_GUILTY', '内疚', 1, 3, 2
  UNION ALL SELECT 'SHAME', 'SHAME_SELFBLAME', '自责', 1, 3, 3
  UNION ALL SELECT 'SHAME', 'SHAME_INFERIOR', '不如人', 1, 2, 4
  UNION ALL SELECT 'SHAME', 'SHAME_HIDE', '想消失', 1, 2, 5
  UNION ALL SELECT 'SHAME', 'SHAME_EMBARRASSED', '尴尬', 1, 3, 6
) AS v ON v.pcode = p.code;

-- ---------------------------------------------------------------------
-- 5. 存量数据平移
--    已有记录没有 emotion_id，按原 mood_score 折算到最接近的大类，
--    保证老数据在日历上仍能正常着色，而不是变成「无分类」。
--    intensity 从 1~10 放大到 0~100（乘 10），保持相对强弱不变。
-- ---------------------------------------------------------------------
UPDATE mood_record
SET intensity = LEAST(100, intensity * 10)
WHERE intensity <= 10;

UPDATE mood_record m
JOIN emotion_dict e ON e.parent_id IS NULL
SET m.emotion_id = e.id
WHERE m.emotion_id IS NULL
  AND e.code = CASE
    WHEN m.mood_score >= 9 THEN 'JOY'
    WHEN m.mood_score >= 7 THEN 'CALM'
    WHEN m.mood_score >= 5 THEN 'TIRED'
    WHEN m.mood_score >= 3 THEN 'LOW'
    ELSE 'SHAME'
  END;
