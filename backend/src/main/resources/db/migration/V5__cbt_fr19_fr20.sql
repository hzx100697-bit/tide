-- ---------------------------------------------------------------------
-- V5：FR-19 七栏思维记录的字段补齐，FR-20/FR-21 扭曲词典对齐需求书
-- ---------------------------------------------------------------------
--
-- 需求书 FR-19「字段」原文：
--   ①情境 ②自动思维 ③情绪及强度 ④支持证据 ⑤反对证据 ⑥认知扭曲 ⑦平衡思维
--   附加：情绪前后强度、来源、发生时间
--
-- 已有表覆盖了七栏中的六栏，缺三样东西：
--   1 情绪的「前后强度」——第 3 栏只有 intensity，没有后来的值
--   2 「来源」——这条记录是用户自己写的、从模板开始的、还是 AI 建议过
--   3 「发生时间」——created_at 是写入时间，不等于事发时间
--
-- 这三样都不是可有可无的装饰：
--   前后强度是「情绪 80 → 55」这条唯一可量化收益的来源（需求书 2.3 节价值锚点）；
--   发生时间决定了「昨晚的事今早才写」这类记录在趋势图里落到哪一天。
-- ---------------------------------------------------------------------

-- 情绪的「后来强度」。为空表示用户还没回头补，不是 0
ALTER TABLE emotion_item
    ADD COLUMN intensity_after TINYINT DEFAULT NULL COMMENT '情绪后来的强度，用于前后对比' AFTER intensity;

-- 记录来源：USER 用户自己写 / TEMPLATE 从场景模板开始 / AI AI 辅助过
ALTER TABLE thought_record
    ADD COLUMN source VARCHAR(16) NOT NULL DEFAULT 'USER' COMMENT 'USER/TEMPLATE/AI' AFTER ai_suggested,
    ADD COLUMN occurred_at DATETIME(3) DEFAULT NULL COMMENT '事情实际发生的时间，可空' AFTER source;

-- 列表页按发生时间倒序，需要索引；回落到 created_at 由 ORDER BY 保证
ALTER TABLE thought_record
    ADD INDEX idx_user_occurred (user_id, occurred_at DESC);

-- ---------------------------------------------------------------------
-- 扭曲名称对齐需求书 FR-20 的枚举用词
-- ---------------------------------------------------------------------
-- 原种子用的是一组常见译名（非黑即白/以偏概全/灾难化叫「放大与缩小」…），
-- 与需求书 FR-20「10 类扭曲」表格里的写法不完全一致。
-- 概念相同，但既然需求书把名字写死了，界面与文档就该用同一套词——
-- 用户在需求书、学习库、识别结果里看到三个不同的名字，会以为是三种东西。
UPDATE distortion_tag SET name = '全或无思维', definition = '把事情分成完全成功或彻底失败两类，没有中间地带'
WHERE code = 'allornothing';
UPDATE distortion_tag SET name = '过度概括', definition = '把一次的结果当成永远的规律'
WHERE code = 'overgeneral';
UPDATE distortion_tag SET name = '灾难化', definition = '把可能的后果想到最坏，并当成即将发生'
WHERE code = 'magnify';
UPDATE distortion_tag SET name = '应该式思维', definition = '用「必须」「应该」要求自己或他人'
WHERE code = 'should';
UPDATE distortion_tag SET name = '个人化', definition = '把不由自己控制的事算成自己的责任'
WHERE code = 'blame';

-- 三类自查问句（FR-21 要求每类 3 个可回答的问句，FR-69 索引二也复用这份内容）。
-- 存 JSON 而不拆表：只整体读、从不按问句查询。
ALTER TABLE distortion_tag
    ADD COLUMN questions JSON DEFAULT NULL COMMENT '3 个自查问句' AFTER practice;

UPDATE distortion_tag SET questions = JSON_ARRAY(
    '如果这件事只做到 80%，它算失败吗？',
    '有没有「部分做到」的中间状态被我忽略了？',
    '换一个人遇到同样的事，我会说他彻底失败吗？'
) WHERE code = 'allornothing';

UPDATE distortion_tag SET questions = JSON_ARRAY(
    '有没有哪怕一次不是这样的？',
    '「总是」这个词，能换成「这次」吗？',
    '过去一个月里，这种情况发生过几次？'
) WHERE code = 'overgeneral';

UPDATE distortion_tag SET questions = JSON_ARRAY(
    '这段时间里还有别的事发生吗？',
    '如果只记录事实、不挑重点，会写下哪几件？',
    '我记住的是全部，还是最扎人的那一句？'
) WHERE code = 'filter';

UPDATE distortion_tag SET questions = JSON_ARRAY(
    '这件事里，我做了什么？',
    '如果换成朋友做到，我会说这是运气吗？',
    '把「只是」去掉，这句话还成立吗？'
) WHERE code = 'discount';

UPDATE distortion_tag SET questions = JSON_ARRAY(
    '有哪些是事实，哪些是我的推测？',
    '除了我猜的这个原因，还有别的可能吗？',
    '如果不知道答案，我能忍受「还不知道」吗？'
) WHERE code = 'jump';

UPDATE distortion_tag SET questions = JSON_ARRAY(
    '最坏的情况真的会发生吗？概率有多大？',
    '如果发生了，我有哪些应对办法？',
    '一年后回头看，这件事还有多大？'
) WHERE code = 'magnify';

UPDATE distortion_tag SET questions = JSON_ARRAY(
    '这条规则是谁定的？',
    '如果没做到，实际后果是什么？',
    '把它换成「我希望」，感觉有什么不同？'
) WHERE code = 'should';

UPDATE distortion_tag SET questions = JSON_ARRAY(
    '这是对我整个人的评价，还是对这一次行为的描述？',
    '如果朋友这样做，我会给他贴这个标签吗？',
    '我在别的场合也这样吗？'
) WHERE code = 'label';

UPDATE distortion_tag SET questions = JSON_ARRAY(
    '这件事里，哪些部分是我能控制的？',
    '还有谁参与了这件事？',
    '如果责任是 100%，我占多少？'
) WHERE code = 'blame';

UPDATE distortion_tag SET questions = JSON_ARRAY(
    '感觉很强，但支持这个结论的证据有哪些？',
    '上一次有同样的感觉时，事情真的变糟了吗？',
    '如果情绪平复一半，我会怎么判断？'
) WHERE code = 'emotional';
