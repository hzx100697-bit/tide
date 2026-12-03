-- =====================================================================
-- 潮汐 Tide · V4 迁移
-- 目的：落地 FR-10 心情色彩混合与命名
--
-- 三条改动：
--   1. mood_color 增加 auto_name（系统匹配的色名）
--      —— 必须与 color_name（用户自定义）分开存。
--         若只留一个字段，用户改一次名字就把系统结果覆盖了，
--         之后再想「恢复原名」就没有依据了。
--   2. mood_color.mix_config 改为存完整配方（原为「混合比例」注释）
--      —— 用户下周回来问「我这杯紫色怎么调出来的」，只给一个 HEX 等于没回答。
--   3. 补 idx_record 索引
--      —— 列表页按 mood_record_id 批量取色，没有索引会全表扫。
--
-- 继续遵循「新增列带默认值」原则，存量数据可平移。
-- =====================================================================

USE tide;

SET NAMES utf8mb4;

-- ---------------------------------------------------------------------
-- 1. 系统色名与用户改名分离
-- ---------------------------------------------------------------------
ALTER TABLE mood_color
  ADD COLUMN auto_name VARCHAR(32) DEFAULT NULL
    COMMENT '系统按 Lab 色差匹配到的色名，如「竹青」'
    AFTER color_name;

ALTER TABLE mood_color
  MODIFY COLUMN color_name VARCHAR(32) DEFAULT NULL
    COMMENT '用户自定义命名，如「雨后的青苔色」。非空时优先展示';

ALTER TABLE mood_color
  MODIFY COLUMN mix_config JSON DEFAULT NULL
    COMMENT '混合配方：[{"hex":"#e8a87c","weight":1},...]';

-- ---------------------------------------------------------------------
-- 2. 按记录 id 批量取值需要索引
-- ---------------------------------------------------------------------
ALTER TABLE mood_color
  ADD INDEX idx_record (mood_record_id, deleted);

-- ---------------------------------------------------------------------
-- 3. 自检：确认列已加上
--    注意 MySQL 8 的 ADD COLUMN 重复执行会报 1060，
--    重跑本脚本前先确认列不存在，或忽略该错误。
-- ---------------------------------------------------------------------
SELECT
  COLUMN_NAME,
  COLUMN_TYPE,
  IS_NULLABLE,
  COLUMN_COMMENT
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = 'tide'
  AND TABLE_NAME = 'mood_color'
ORDER BY ORDINAL_POSITION;
