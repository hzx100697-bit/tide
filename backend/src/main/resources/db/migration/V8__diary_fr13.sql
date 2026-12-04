-- ---------------------------------------------------------------------
-- V8：FR-13 DIY 日记编辑器的字段补齐
-- ---------------------------------------------------------------------
--
-- 需求书 FR-13 要求：
--   富文本（字体/字号/加粗/颜色/对齐/列表/引用/分隔线）、表情面板、
--   纸张背景（8~12 种预设）、图片/语音/手绘附件、每 30 秒自动保存草稿、
--   可关联当天心情色彩、单篇导出图片或 PDF。
--
-- 现有 diary_entry 只有 title / content / entry_date，缺三样：
--   1 背景   —— 这是个视觉选择，但必须存下来，否则用户下次打开变成白纸
--   2 草稿态 —— 「每 30 秒自动保存草稿」要求草稿与已完成的日记共存于同一张表，
--               用状态区分，而不是先存到 localStorage 再合并（换设备就丢了）
--   3 字数   —— 列表页要显示「约 300 字」，每次都去数一遍 HTML 里的字符既慢又不准
--
-- 【content 存 HTML 而不是 Markdown】
-- 需求书要的是所见即所得（字体、颜色、对齐这些 Markdown 表达不了）。
-- 存之前必须过一遍白名单过滤——富文本是 XSS 最主要的入口，
-- 这一点写在 Service 里，不靠存储层。
-- ---------------------------------------------------------------------

ALTER TABLE diary_entry
    ADD COLUMN background VARCHAR(32) NOT NULL DEFAULT 'plain' COMMENT '纸张背景预设键' AFTER content,
    ADD COLUMN status VARCHAR(16) NOT NULL DEFAULT 'PUBLISHED' COMMENT 'DRAFT/PUBLISHED' AFTER background,
    ADD COLUMN word_count INT NOT NULL DEFAULT 0 COMMENT '正文字数，由后端算' AFTER status,
    ADD COLUMN draft_saved_at DATETIME(3) DEFAULT NULL COMMENT '最后一次草稿保存时间' AFTER word_count;

-- 草稿查询：一个用户同一天可能有多篇，也可能只有一份草稿。
-- 按 (user_id, status, updated_at) 取最近的草稿，不需要额外索引列。
ALTER TABLE diary_entry
    ADD INDEX idx_user_status (user_id, status, updated_at DESC);

-- FR-13「日历中显示为『有日记』角标」：按日期查当天有没有已发布日记。
-- 已有 idx_user_date，够用；这里不重复加。
