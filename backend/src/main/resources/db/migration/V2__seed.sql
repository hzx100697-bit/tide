-- =====================================================================
-- 潮汐 Tide · 初始数据 V2
-- 认知扭曲字典 / 量表 / 套餐 / 权益项 / 主题
-- =====================================================================

USE tide;

-- 必须显式声明字符集。
-- 缺这一行时，mysql 客户端按 connection 默认字符集（常见 latin1 或 gbk）解读
-- 本文件的 UTF-8 中文，中文会被当成 2~3 倍长度的字节，报
-- ERROR 1406 Data too long for column 'definition'。
-- 注意这与「字段真的太短」是两回事：VARCHAR(512) 装 20 个汉字绰绰有余。
SET NAMES utf8mb4;

-- 10 类认知扭曲。code 与自助索引 SelfIndexService 中的 dist_* 编码保持一致，
-- 便于从索引点击直接跳到学习库详情。
INSERT INTO distortion_tag (code, name, definition, example, practice, sort_no) VALUES
('allornothing', '非黑即白', '把结果分成完全成功或彻底失败，没有中间地带',
 '「这次只考了 80 分，等于完全失败了」', '把结论改成带百分比的版本：做到了多少', 1),
('overgeneral', '以偏概全', '把一次失败当成永远的规律',
 '「我从来没做成过一件事」', '找出一个反例：有哪一次不是这样', 2),
('filter', '心理过滤', '只挑负面细节，忽略同时存在的正面信息',
 '被夸了三句，只记住那句轻微的批评', '把今天发生的三件事写下来，不分好坏', 3),
('discount', '否定正面', '把好的结果解释成运气、偶然',
 '「这次只是碰巧，不算我的能力」', '假设是朋友做到，你会怎么评价他', 4),
('jump', '妄下结论', '没有证据就推断别人怎么想、事情会怎样',
 '「他没回消息，肯定是对我有意见」', '分两列写：事实 / 我的推测', 5),
('magnify', '放大与缩小', '把自己的失误放大，把优点缩小',
 '一次小错就认定「我完了」', '用对朋友说话的语气对自己说一遍', 6),
('should', '应该式', '用「必须」「应该」要求自己或他人',
 '「我应该每天都能早起」', '把「应该」换成「我希望」，体会差别', 7),
('label', '贴标签', '把一次行为定义成整个人',
 '「我就是个废物」', '把标签换回具体行为：我这次没做到', 8),
('blame', '归罪于己', '把不由自己控制的事算成自己的责任',
 '「他们吵架都是因为我」', '画三个圈：我控制的 / 我影响的 / 我控制不了的', 9),
('emotional', '情绪化推理', '因为感觉强烈就认定事实如此',
 '「我感觉很糟，所以事情一定很糟」', '问一句：感觉是真的，结论一定成立吗', 10)
ON DUPLICATE KEY UPDATE name = VALUES(name), definition = VALUES(definition),
  example = VALUES(example), practice = VALUES(practice), sort_no = VALUES(sort_no);

-- 量表定义。题目与规则以 JSON 存储，新增量表只需插一条配置，不改代码（12.2 节扩展点）
INSERT INTO scale_definition (code, name, category, description, item_count, scoring_rule, disclaimer, age_min, sort_no) VALUES
('PHQ9', '抑郁自评（PHQ-9）', 'MENTAL',
 '9 条目抑郁筛查量表，评估近两周状态', 9,
 '{"type":"SUM","levels":[{"max":4,"code":"NONE","label":"无/极轻"},{"max":9,"code":"MILD","label":"轻度"},{"max":14,"code":"MODERATE","label":"中度"},{"max":19,"code":"MOD_SEVERE","label":"中重度"},{"max":27,"code":"SEVERE","label":"重度"}],"riskItem":9}',
 '本结果为筛查工具，不构成医学诊断。如有困扰请咨询专业医生。', 14, 1),
('GAD7', '焦虑自评（GAD-7）', 'MENTAL',
 '7 条目广泛性焦虑筛查量表，评估近两周状态', 7,
 '{"type":"SUM","levels":[{"max":4,"code":"NONE","label":"无"},{"max":9,"code":"MILD","label":"轻度"},{"max":14,"code":"MODERATE","label":"中度"},{"max":21,"code":"SEVERE","label":"重度"}]}',
 '本结果为筛查工具，不构成医学诊断。', 14, 2),
('PSQI', '睡眠质量指数（PSQI）', 'MENTAL',
 '评估近一个月睡眠质量，19 个自评条目聚合为 7 个成分', 19,
 '{"type":"COMPONENT","componentCount":7,"threshold":7}',
 '本结果为筛查工具，不构成医学诊断。', 16, 3),
('MBTI', '16 型人格（简化版）', 'PERSONALITY',
 '基于四维度（E/I、S/N、T/F、J/P）的自我探索工具', 28,
 '{"type":"DIMENSION","dimensions":["EI","SN","TF","JP"]}',
 'MBTI 非临床心理测量工具，学术效度存在争议，结果仅供自我探索参考，不应用于招聘、升学等决策。本版本为自编简化题目，非官方 MBTI。', 16, 4),
('RIASEC', '霍兰德职业兴趣', 'CAREER',
 '六型职业兴趣测评，取最高三码组成 Holland Code', 60,
 '{"type":"HOLLAND","types":["R","I","A","S","E","C"]}',
 '本结果仅供职业探索参考，不构成职业建议。', 16, 5)
ON DUPLICATE KEY UPDATE name = VALUES(name), description = VALUES(description),
  item_count = VALUES(item_count), scoring_rule = VALUES(scoring_rule),
  disclaimer = VALUES(disclaimer), sort_no = VALUES(sort_no);

-- 套餐。价格为分，避免浮点误差
INSERT INTO vip_plan (code, name, price_cent, duration_days, student_only) VALUES
('MONTHLY', '月卡', 1500, 30, 0),
('YEARLY', '年卡', 12800, 365, 0),
('STUDENT_MONTHLY', '学生月卡', 800, 30, 1),
('STUDENT_YEARLY', '学生年卡', 9600, 365, 1)
ON DUPLICATE KEY UPDATE name = VALUES(name), price_cent = VALUES(price_cent),
  duration_days = VALUES(duration_days), student_only = VALUES(student_only);

-- 权益项。free_limit / vip_limit 表达数量型权益，vip_only 表达有无型权益
INSERT INTO vip_feature (code, name, vip_only, free_limit, vip_limit, description) VALUES
('AI_QUOTA', 'AI 对话配额', 0, 60, 200, '免费 60 次/日 + 30 次/时；VIP 200 次/日 + 60 次/时'),
('WALLPAPER_LIB', '壁纸库', 1, NULL, NULL, 'VIP 解锁全部壁纸并支持上传'),
('REPORT_EXPORT', '报告导出', 1, NULL, NULL, '支持导出 PDF 与长图'),
('CLOUD_SYNC', '数据云同步', 1, NULL, NULL, '多端同步'),
('PALETTE', '自定义配色', 0, 6, 20, '免费 6 套，VIP 20 套'),
('DEEP_REPORT', '深度测评解读', 1, NULL, NULL, '含各维度详细解读'),
('HISTORY_UNLIMITED', '历史数据无期限保留', 1, NULL, NULL, '免费用户仅保留近 12 个月'),
('NO_ADS', '去除非侵入式推广位', 1, NULL, NULL, '')
ON DUPLICATE KEY UPDATE name = VALUES(name), free_limit = VALUES(free_limit),
  vip_limit = VALUES(vip_limit), description = VALUES(description);

-- 主题。tokens 为 CSS 变量键值对，前端改 :root 上的变量即可全站生效（4.5 节）
INSERT INTO theme_preset (code, name, tokens, dark, sort_no) VALUES
('ocean', '深海', '{"--tide-primary":"#3B7EA1","--tide-bg":"#F7FAFC","--tide-text":"#1A202C","--tide-accent":"#6BA8A9"}', 0, 1),
('dawn', '晨光', '{"--tide-primary":"#D98E73","--tide-bg":"#FDF9F5","--tide-text":"#2D2A26","--tide-accent":"#E8B4A0"}', 0, 2),
('forest', '林间', '{"--tide-primary":"#4A7C59","--tide-bg":"#F5F9F5","--tide-text":"#1F2A22","--tide-accent":"#89B39A"}', 0, 3),
('midnight', '夜航', '{"--tide-primary":"#6B8CAE","--tide-bg":"#1A1F26","--tide-text":"#E2E8F0","--tide-accent":"#8FA9C4"}', 1, 4)
ON DUPLICATE KEY UPDATE name = VALUES(name), tokens = VALUES(tokens),
  dark = VALUES(dark), sort_no = VALUES(sort_no);

-- 业务参数（B.10 节：需热更新的走这里，不写配置文件）
INSERT INTO sys_config (cfg_key, cfg_value, remark) VALUES
('self.index.enabled', 'true', '自助索引开关（FR-69）'),
('mood.delete.grace-days', '7', '软删除可撤销窗口'),
('minor.daily-limit-minutes', '40', '未成年人每日使用上限'),
('minor.curfew.start', '22:00', '宵禁开始'),
('minor.curfew.end', '06:00', '宵禁结束'),
('safety.event.observe-days', '30', '安全事件观察期'),
('vip.order.timeout-minutes', '30', '订单支付超时关闭')
ON DUPLICATE KEY UPDATE cfg_value = VALUES(cfg_value), remark = VALUES(remark);
