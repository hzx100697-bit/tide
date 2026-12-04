-- =====================================================================
-- 潮汐 Tide · V13 主题库与壁纸库种子
-- 覆盖 FR-60（分组主题库 18 套）、FR-62（免费 12 + VIP 30 张壁纸）
--
-- token 命名与前端 tokens.css 对齐（--tide-*）。
-- 壁纸用 CSS 渐变表达而不是图片文件：渐变本身就是可渲染的背景，
-- 不需要 CDN 与存储成本，也让「换壁纸」在离线时仍可用。
-- 生产环境换成真实图片时，只需把 file_key 的前缀从 gradient: 改成对象存储 key。
-- =====================================================================

USE tide;
SET NAMES utf8mb4;

-- ---------------------------------------------------------------------
-- 一、主题分组字段
-- ---------------------------------------------------------------------
ALTER TABLE theme_preset
  ADD COLUMN group_code     VARCHAR(32) DEFAULT NULL COMMENT 'TIDE/INK/NIGHT/SEASON',
  ADD COLUMN group_title    VARCHAR(64) DEFAULT NULL,
  ADD COLUMN group_subtitle VARCHAR(128) DEFAULT NULL,
  ADD COLUMN description    VARCHAR(256) DEFAULT NULL;

-- 已有 4 套补齐 8 个 token，并归入分组
UPDATE theme_preset SET tokens = JSON_OBJECT(
  '--tide-primary', '#3B7EA1', '--tide-primary-light', '#5B9BBC',
  '--tide-accent', '#6BA8A9', '--tide-bg', '#F7FAFC',
  '--tide-surface', '#FFFFFF', '--tide-text', '#1A202C',
  '--tide-text-muted', '#5A6B7B', '--tide-border', '#DDE7EC'),
  group_code = 'TIDE', group_title = '潮汐初遇', group_subtitle = '像第一次看见海，安静而开阔',
  description = '低饱和的蓝，适合长时间阅读'
WHERE code = 'ocean';

UPDATE theme_preset SET tokens = JSON_OBJECT(
  '--tide-primary', '#D98E73', '--tide-primary-light', '#E8A98F',
  '--tide-accent', '#E8B4A0', '--tide-bg', '#FDF9F5',
  '--tide-surface', '#FFFFFF', '--tide-text', '#2D2A26',
  '--tide-text-muted', '#7A6A5F', '--tide-border', '#F0E2D8'),
  group_code = 'TIDE', group_title = '潮汐初遇', group_subtitle = '像第一次看见海，安静而开阔',
  description = '日出时的暖调，适合清晨使用'
WHERE code = 'dawn';

UPDATE theme_preset SET tokens = JSON_OBJECT(
  '--tide-primary', '#4A7C59', '--tide-primary-light', '#6B9A78',
  '--tide-accent', '#89B39A', '--tide-bg', '#F5F9F5',
  '--tide-surface', '#FFFFFF', '--tide-text', '#1F2A22',
  '--tide-text-muted', '#5A6B5F', '--tide-border', '#DCE8DF'),
  group_code = 'SEASON', group_title = '四季情绪', group_subtitle = '把一年四季戴在身上',
  description = '林间的绿，克制但不冷'
WHERE code = 'forest';

UPDATE theme_preset SET tokens = JSON_OBJECT(
  '--tide-primary', '#6B8CAE', '--tide-primary-light', '#88A6C4',
  '--tide-accent', '#8FA9C4', '--tide-bg', '#1A1F26',
  '--tide-surface', '#232A33', '--tide-text', '#E2E8F0',
  '--tide-text-muted', '#93A3B5', '--tide-border', '#33404D'),
  group_code = 'NIGHT', group_title = '夜色宁静', group_subtitle = '灯关掉之后，屏幕也该暗下来',
  description = '深色底，适合睡前记录'
WHERE code = 'midnight';

-- ---------------------------------------------------------------------
-- 二、新增 14 套，共 18 套
-- ---------------------------------------------------------------------
INSERT INTO theme_preset (code, name, tokens, dark, enabled, sort_no,
                          group_code, group_title, group_subtitle, description) VALUES
-- 潮汐初遇（5 套，含已有 2 套）
('classic_blue', '经典蓝', JSON_OBJECT(
  '--tide-primary', '#2C5F7C', '--tide-primary-light', '#4A7E9B',
  '--tide-accent', '#D9A05B', '--tide-bg', '#F7F9FA',
  '--tide-surface', '#FFFFFF', '--tide-text', '#1F2D36',
  '--tide-text-muted', '#6B7B85', '--tide-border', '#E3E9EC'), 0, 1, 1,
 'TIDE', '潮汐初遇', '像第一次看见海，安静而开阔', '最中性的一套，适合作为默认'),
('seafoam', '海沫', JSON_OBJECT(
  '--tide-primary', '#4E9A93', '--tide-primary-light', '#6FB5AE',
  '--tide-accent', '#E4B363', '--tide-bg', '#F6FBFA',
  '--tide-surface', '#FFFFFF', '--tide-text', '#1E2E2C',
  '--tide-text-muted', '#5F7570', '--tide-border', '#D9E9E6'), 0, 1, 2,
 'TIDE', '潮汐初遇', '像第一次看见海，安静而开阔', '带一点青绿的蓝'),
('shell', '贝壳', JSON_OBJECT(
  '--tide-primary', '#B07A5E', '--tide-primary-light', '#C9977E',
  '--tide-accent', '#7E9C8E', '--tide-bg', '#FBF7F3',
  '--tide-surface', '#FFFFFF', '--tide-text', '#2E2723',
  '--tide-text-muted', '#7C6C62', '--tide-border', '#EDE1D8'), 0, 1, 3,
 'TIDE', '潮汐初遇', '像第一次看见海，安静而开阔', '沙与贝壳的暖褐'),

-- 水墨国风（4 套）
('ink', '墨色', JSON_OBJECT(
  '--tide-primary', '#2F3A3F', '--tide-primary-light', '#4C5A61',
  '--tide-accent', '#9C6B4A', '--tide-bg', '#F8F7F4',
  '--tide-surface', '#FFFFFF', '--tide-text', '#1C2226',
  '--tide-text-muted', '#66706F', '--tide-border', '#DFDDD6'), 0, 1, 4,
 'INK', '水墨国风', '留白处，才有呼吸', '浓墨与宣纸'),
('bamboo', '竹青', JSON_OBJECT(
  '--tide-primary', '#789262', '--tide-primary-light', '#93A97F',
  '--tide-accent', '#B98B4E', '--tide-bg', '#F7F8F3',
  '--tide-surface', '#FFFFFF', '--tide-text', '#222A1E',
  '--tide-text-muted', '#6A7563', '--tide-border', '#E0E5D6'), 0, 1, 5,
 'INK', '水墨国风', '留白处，才有呼吸', '雨后新叶的颜色'),
('cinnabar', '朱砂', JSON_OBJECT(
  '--tide-primary', '#C3272B', '--tide-primary-light', '#D45A5D',
  '--tide-accent', '#C9A227', '--tide-bg', '#FBF8F6',
  '--tide-surface', '#FFFFFF', '--tide-text', '#2A1F1F',
  '--tide-text-muted', '#7A6666', '--tide-border', '#EEDCDA'), 0, 1, 6,
 'INK', '水墨国风', '留白处，才有呼吸', '很烈的一套，适合需要一点力气的时候'),
('moonwhite', '月白', JSON_OBJECT(
  '--tide-primary', '#5A6E7F', '--tide-primary-light', '#7B8E9D',
  '--tide-accent', '#B9A88A', '--tide-bg', '#F6F8F9',
  '--tide-surface', '#FFFFFF', '--tide-text', '#242B31',
  '--tide-text-muted', '#6C7883', '--tide-border', '#DEE5E9'), 0, 1, 7,
 'INK', '水墨国风', '留白处，才有呼吸', '像被云遮住的月亮'),

-- 夜色宁静（4 套，含已有 1 套）
('starnight', '星夜', JSON_OBJECT(
  '--tide-primary', '#3E4C7A', '--tide-primary-light', '#5A6A9C',
  '--tide-accent', '#C8B36A', '--tide-bg', '#141821',
  '--tide-surface', '#1D2230', '--tide-text', '#DFE4F0',
  '--tide-text-muted', '#8B94AC', '--tide-border', '#2C3448'), 1, 1, 8,
 'NIGHT', '夜色宁静', '灯关掉之后，屏幕也该暗下来', '深蓝底配一点暖金'),
('deepsea', '深海夜', JSON_OBJECT(
  '--tide-primary', '#2A4B5C', '--tide-primary-light', '#3E6579',
  '--tide-accent', '#7FA6A0', '--tide-bg', '#101A1F',
  '--tide-surface', '#18262D', '--tide-text', '#D6E3E7',
  '--tide-text-muted', '#8499A2', '--tide-border', '#26373F'), 1, 1, 9,
 'NIGHT', '夜色宁静', '灯关掉之后，屏幕也该暗下来', '最暗的一套，适合完全黑暗的房间'),
('dusk', '薄暮', JSON_OBJECT(
  '--tide-primary', '#5B4B6E', '--tide-primary-light', '#77648C',
  '--tide-accent', '#C08A6B', '--tide-bg', '#171420',
  '--tide-surface', '#201B2C', '--tide-text', '#E4DEED',
  '--tide-text-muted', '#9A90A8', '--tide-border', '#312A42'), 1, 1, 10,
 'NIGHT', '夜色宁静', '灯关掉之后，屏幕也该暗下来', '紫灰的黄昏'),
('inknight', '墨夜', JSON_OBJECT(
  '--tide-primary', '#6E7B72', '--tide-primary-light', '#8A968C',
  '--tide-accent', '#A8896A', '--tide-bg', '#151715',
  '--tide-surface', '#1E211E', '--tide-text', '#E0E4DF',
  '--tide-text-muted', '#8E958D', '--tide-border', '#2B302B'), 1, 1, 11,
 'NIGHT', '夜色宁静', '灯关掉之后，屏幕也该暗下来', '几乎无彩色的深色'),

-- 四季情绪（5 套，含已有 1 套）
('spring', '早春', JSON_OBJECT(
  '--tide-primary', '#7FA650', '--tide-primary-light', '#9BBE72',
  '--tide-accent', '#E3A5A0', '--tide-bg', '#F8FBF4',
  '--tide-surface', '#FFFFFF', '--tide-text', '#232B1B',
  '--tide-text-muted', '#6C7660', '--tide-border', '#E2EAD6'), 0, 1, 12,
 'SEASON', '四季情绪', '把一年四季戴在身上', '新芽的绿'),
('summer', '盛夏', JSON_OBJECT(
  '--tide-primary', '#E08A3C', '--tide-primary-light', '#EAA765',
  '--tide-accent', '#4E9A93', '--tide-bg', '#FFFBF5',
  '--tide-surface', '#FFFFFF', '--tide-text', '#2E251B',
  '--tide-text-muted', '#7C6C58', '--tide-border', '#F1E4D2'), 0, 1, 13,
 'SEASON', '四季情绪', '把一年四季戴在身上', '午后阳光的橙'),
('autumn', '秋分', JSON_OBJECT(
  '--tide-primary', '#A8642F', '--tide-primary-light', '#C0814D',
  '--tide-accent', '#7E8C5A', '--tide-bg', '#FBF7F2',
  '--tide-surface', '#FFFFFF', '--tide-text', '#2B2118',
  '--tide-text-muted', '#77685A', '--tide-border', '#EDE0D2'), 0, 1, 14,
 'SEASON', '四季情绪', '把一年四季戴在身上', '落叶与泥土'),
('winter', '冬至', JSON_OBJECT(
  '--tide-primary', '#5A7A96', '--tide-primary-light', '#7896B0',
  '--tide-accent', '#B9C3C9', '--tide-bg', '#F6F9FB',
  '--tide-surface', '#FFFFFF', '--tide-text', '#202932',
  '--tide-text-muted', '#66757F', '--tide-border', '#DCE6EC'), 0, 1, 15,
 'SEASON', '四季情绪', '把一年四季戴在身上', '冷而干净'),
('plum', '梅子', JSON_OBJECT(
  '--tide-primary', '#8E5A6E', '--tide-primary-light', '#A87789',
  '--tide-accent', '#C7A15B', '--tide-bg', '#FBF7F8',
  '--tide-surface', '#FFFFFF', '--tide-text', '#2A1F24',
  '--tide-text-muted', '#76636B', '--tide-border', '#EBDDE2'), 0, 1, 16,
 'SEASON', '四季情绪', '把一年四季戴在身上', '梅子熟时的紫红');

-- ---------------------------------------------------------------------
-- 三、壁纸：12 张免费 + 30 张 VIP
-- ---------------------------------------------------------------------
INSERT INTO wallpaper (name, file_key, thumb_key, vip_only, enabled) VALUES
('晨雾',   'gradient:linear-gradient(160deg,#E8EEF2,#C9D8E0)', NULL, 0, 1),
('浅滩',   'gradient:linear-gradient(150deg,#DCEFEA,#A8D5CB)', NULL, 0, 1),
('暖沙',   'gradient:linear-gradient(150deg,#F7EBDD,#E3C9AE)', NULL, 0, 1),
('纸白',   'gradient:linear-gradient(180deg,#FAFAF8,#EDEDE7)', NULL, 0, 1),
('远山',   'gradient:linear-gradient(170deg,#DDE5E8,#9FB0B8)', NULL, 0, 1),
('暮色',   'gradient:linear-gradient(160deg,#F1D9CE,#C79A8B)', NULL, 0, 1),
('青苔',   'gradient:linear-gradient(150deg,#E2EBDC,#A9BFA0)', NULL, 0, 1),
('夜海',   'gradient:linear-gradient(170deg,#1E2A35,#0E1419)', NULL, 0, 1),
('雪线',   'gradient:linear-gradient(180deg,#F4F8FA,#D3E0E8)', NULL, 0, 1),
('茶汤',   'gradient:linear-gradient(150deg,#F0E4D3,#C8A87E)', NULL, 0, 1),
('灰蓝',   'gradient:linear-gradient(165deg,#E3E9EE,#AEBEC9)', NULL, 0, 1),
('落日',   'gradient:linear-gradient(160deg,#FBDCC4,#E29A6E)', NULL, 0, 1);

DROP PROCEDURE IF EXISTS tide_seed_wallpapers;
DELIMITER $$
CREATE PROCEDURE tide_seed_wallpapers()
BEGIN
  DECLARE i INT DEFAULT 1;
  DECLARE h1 INT;
  DECLARE h2 INT;
  WHILE i <= 30 DO
    SET h1 = (i * 47) % 360;
    SET h2 = (h1 + 40 + (i * 13) % 80) % 360;
    INSERT INTO wallpaper (name, file_key, thumb_key, vip_only, enabled) VALUES (
      CONCAT('渐隐 ', LPAD(i, 2, '0')),
      CONCAT('gradient:linear-gradient(145deg, hsl(', h1, ',42%,74%), hsl(', h2, ',38%,48%))'),
      NULL, 1, 1);
    SET i = i + 1;
  END WHILE;
END$$
DELIMITER ;
CALL tide_seed_wallpapers();
DROP PROCEDURE tide_seed_wallpapers;

-- 权益项（FR-65）：按 feature_key 细分，便于单独开关
INSERT INTO vip_feature (code, name, vip_only, free_limit, vip_limit, description) VALUES
('ai.quota', 'AI 对话配额', 0, 60, 200, '免费 60 次/日、30 次/小时；VIP 200 次/日、60 次/小时'),
('wallpaper.upload', '上传壁纸', 1, 0, 999, '仅 VIP 可上传自定义壁纸'),
('report.export', '报告导出', 1, 0, 999, '仅 VIP 可导出 PDF 与长图'),
('sync.cloud', '云端同步', 1, 0, 1, '仅 VIP 多端漫游'),
('palette.save', '自定义配色保存', 0, 6, 20, '免费 6 套，VIP 20 套'),
('assessment.deep', '深度测评解读', 1, 0, 1, '仅 VIP 提供深度解读报告'),
('history.unlimited', '历史数据保留', 1, 0, 1, 'VIP 历史数据无限期保留');
