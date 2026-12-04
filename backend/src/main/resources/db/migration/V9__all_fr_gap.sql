-- =====================================================================
-- 潮汐 Tide · V9 补齐 69 项功能所需结构
-- 原则：能复用 V1 的 46 张表就复用，只补真正缺的列与表。
-- 执行：mysql -u root -p -P 3308 --default-character-set=utf8mb4 < V9__all_fr_gap.sql
-- =====================================================================

USE tide;
SET NAMES utf8mb4;

-- ---------------------------------------------------------------------
-- FR-12 纪念日：图标 / 底色 / 备注
-- ---------------------------------------------------------------------
ALTER TABLE calendar_event
  ADD COLUMN icon     VARCHAR(32) DEFAULT NULL COMMENT '内置图标 key',
  ADD COLUMN bg_color CHAR(7)     DEFAULT NULL COMMENT '单元格底色',
  ADD COLUMN note     VARCHAR(512) DEFAULT NULL;

-- ---------------------------------------------------------------------
-- FR-15 / FR-16 睡眠：把「上床 / 入睡 / 醒来」三段分开，才能算潜伏期
-- ---------------------------------------------------------------------
ALTER TABLE sleep_log
  ADD COLUMN sleep_time DATETIME(3) DEFAULT NULL COMMENT '真正入睡时刻',
  ADD COLUMN awaken_min INT         NOT NULL DEFAULT 0 COMMENT '夜间清醒总分钟',
  ADD COLUMN latency_min INT        DEFAULT NULL COMMENT '入睡潜伏期（分钟）';

-- ---------------------------------------------------------------------
-- FR-22 行为激活：类型 / 难度 / 完成后情绪分
-- ---------------------------------------------------------------------
ALTER TABLE activity_plan
  ADD COLUMN activity_type VARCHAR(16) NOT NULL DEFAULT 'PLEASURE' COMMENT 'PLEASURE/MASTERY/BOTH',
  ADD COLUMN difficulty    TINYINT     NOT NULL DEFAULT 2 COMMENT '1~5',
  ADD COLUMN note          VARCHAR(512) DEFAULT NULL;

-- ---------------------------------------------------------------------
-- FR-23 情景练习：预期 / 实际焦虑、计划日期、风险声明确认
-- ---------------------------------------------------------------------
ALTER TABLE scenario_step
  ADD COLUMN expect_anxiety TINYINT DEFAULT NULL COMMENT '0~100',
  ADD COLUMN actual_anxiety TINYINT DEFAULT NULL COMMENT '0~100',
  ADD COLUMN plan_date      DATE    DEFAULT NULL,
  ADD COLUMN ack_notice     TINYINT NOT NULL DEFAULT 0 COMMENT '已读「不替代专业治疗」声明';

-- ---------------------------------------------------------------------
-- FR-58 通知与提醒偏好
-- ---------------------------------------------------------------------
ALTER TABLE user_setting
  ADD COLUMN daily_remind_time  VARCHAR(5) NOT NULL DEFAULT '21:00',
  ADD COLUMN weekly_remind_time VARCHAR(5) NOT NULL DEFAULT '20:00',
  ADD COLUMN notify_anniversary TINYINT NOT NULL DEFAULT 1,
  ADD COLUMN notify_activity    TINYINT NOT NULL DEFAULT 1,
  ADD COLUMN notify_assessment  TINYINT NOT NULL DEFAULT 1,
  ADD COLUMN channel_webpush    TINYINT NOT NULL DEFAULT 0,
  ADD COLUMN quiet_start        VARCHAR(5) NOT NULL DEFAULT '23:00',
  ADD COLUMN quiet_end          VARCHAR(5) NOT NULL DEFAULT '07:00',
  ADD COLUMN login_protect      TINYINT NOT NULL DEFAULT 1 COMMENT 'FR-57 新设备登录需短信验证';

-- ---------------------------------------------------------------------
-- FR-59 隐私：匿名统计默认关
-- ---------------------------------------------------------------------
ALTER TABLE user_setting
  ADD COLUMN anonymous_stats TINYINT NOT NULL DEFAULT 0;

-- ---------------------------------------------------------------------
-- FR-50 昵称修改频控（7 天 2 次）
-- ---------------------------------------------------------------------
ALTER TABLE user_profile
  ADD COLUMN nickname_change_count INT         NOT NULL DEFAULT 0,
  ADD COLUMN nickname_changed_at   DATETIME(3) DEFAULT NULL;

-- ---------------------------------------------------------------------
-- FR-61~64 主题：背景四模式互斥、壁纸参数、自动与情绪跟随
-- ---------------------------------------------------------------------
ALTER TABLE user_theme
  ADD COLUMN background_mode   VARCHAR(16) NOT NULL DEFAULT 'DEFAULT' COMMENT 'DEFAULT/DARK/CUSTOM/WALLPAPER',
  ADD COLUMN wallpaper_opacity INT         NOT NULL DEFAULT 100,
  ADD COLUMN wallpaper_blur    INT         NOT NULL DEFAULT 0,
  ADD COLUMN wallpaper_fit     VARCHAR(16) NOT NULL DEFAULT 'COVER' COMMENT 'COVER/CONTAIN/REPEAT/CENTER',
  ADD COLUMN auto_switch       TINYINT     NOT NULL DEFAULT 0,
  ADD COLUMN emotion_follow    TINYINT     NOT NULL DEFAULT 0,
  ADD COLUMN day_preset        VARCHAR(32) DEFAULT NULL,
  ADD COLUMN night_preset      VARCHAR(32) DEFAULT NULL,
  ADD COLUMN switch_at         VARCHAR(5)  NOT NULL DEFAULT '19:00';

-- ---------------------------------------------------------------------
-- FR-43 / FR-45 青少年模式与时长上限
-- ---------------------------------------------------------------------
ALTER TABLE user
  ADD COLUMN minor_mode      TINYINT NOT NULL DEFAULT 0,
  ADD COLUMN daily_limit_min INT     NOT NULL DEFAULT 40;

-- ---------------------------------------------------------------------
-- FR-04 / FR-52 实名失败锁定 24 小时
-- ---------------------------------------------------------------------
ALTER TABLE user_identity
  ADD COLUMN fail_count   INT         NOT NULL DEFAULT 0,
  ADD COLUMN locked_until DATETIME(3) DEFAULT NULL;

-- ---------------------------------------------------------------------
-- FR-05 / FR-51 最近 3 次密码不可复用
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS password_history (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  user_id       BIGINT      NOT NULL,
  password_hash VARCHAR(100) NOT NULL,
  created_at    DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_user_time (user_id, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='历史密码（仅存 BCrypt 摘要）';

-- ---------------------------------------------------------------------
-- FR-08 数据导出 / 注销申请
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS data_export_request (
  id         BIGINT      NOT NULL AUTO_INCREMENT,
  user_id    BIGINT      NOT NULL,
  state      VARCHAR(16) NOT NULL DEFAULT 'DONE' COMMENT 'PENDING/DONE/FAILED',
  file_name  VARCHAR(256) DEFAULT NULL,
  file_size  BIGINT      DEFAULT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_user_time (user_id, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='数据导出记录';

CREATE TABLE IF NOT EXISTS account_deletion_request (
  id         BIGINT      NOT NULL AUTO_INCREMENT,
  user_id    BIGINT      NOT NULL,
  reason     VARCHAR(256) DEFAULT NULL,
  state      VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/PURGED/CANCELLED',
  purge_at   DATETIME(3) NOT NULL COMMENT '软删后 30 天物理删除',
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_user (user_id),
  KEY idx_purge (state, purge_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='注销申请（30 天冷静期）';

-- ---------------------------------------------------------------------
-- FR-68 学生高校认证
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS student_verification (
  id             BIGINT      NOT NULL AUTO_INCREMENT,
  user_id        BIGINT      NOT NULL,
  method         VARCHAR(16) NOT NULL COMMENT 'CHSI/EDU_EMAIL/MANUAL',
  school         VARCHAR(128) NOT NULL,
  degree         VARCHAR(16) NOT NULL COMMENT '专科/本科/硕士/博士',
  enroll_year    INT         NOT NULL,
  graduate_year  INT         NOT NULL,
  student_no     VARCHAR(64) DEFAULT NULL COMMENT '同一院校+学号不可重复认证',
  email          VARCHAR(128) DEFAULT NULL,
  evidence       VARCHAR(512) DEFAULT NULL COMMENT '人工通道材料说明，通过后 7 天清除',
  state          VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED/EXPIRED',
  reject_reason  VARCHAR(256) DEFAULT NULL,
  verify_at      DATETIME(3) DEFAULT NULL,
  expire_at      DATETIME(3) DEFAULT NULL COMMENT '认证起 12 个月',
  created_at     DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_user_time (user_id, created_at DESC),
  KEY idx_school_no (school, student_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='学生认证（反滥用：身份证 1 账号、院校+学号唯一）';

-- ---------------------------------------------------------------------
-- FR-69 索引命中留痕（用于优化排序与发现内容缺口）
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS index_hit (
  id         BIGINT      NOT NULL AUTO_INCREMENT,
  user_id    BIGINT      DEFAULT NULL,
  entry_id   VARCHAR(64) NOT NULL,
  entry_type VARCHAR(16) NOT NULL COMMENT 'EMOTION/DISTORTION/EXERCISE',
  source_pos VARCHAR(32) NOT NULL COMMENT 'MOOD_SAVED/THOUGHT_STEP4/CHAT/ HOME_CARD',
  to_ai      TINYINT     NOT NULL DEFAULT 0,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_entry_time (entry_id, created_at DESC),
  KEY idx_user_time (user_id, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='自助索引命中';

-- ---------------------------------------------------------------------
-- FR-58 站内消息
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS notification (
  id         BIGINT      NOT NULL AUTO_INCREMENT,
  user_id    BIGINT      NOT NULL,
  type       VARCHAR(24) NOT NULL COMMENT 'DAILY/WEEKLY/ANNIVERSARY/ACTIVITY/ASSESSMENT/SAFETY/SYSTEM',
  title      VARCHAR(128) NOT NULL,
  content    VARCHAR(1024) NOT NULL,
  read_at    DATETIME(3) DEFAULT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_user_time (user_id, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='站内消息';

-- ---------------------------------------------------------------------
-- FR-36 / FR-41 周报月报快照（分享卡片与 PDF 导出都靠它保证「同一份」）
-- ---------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS report_snapshot (
  id           BIGINT      NOT NULL AUTO_INCREMENT,
  user_id      BIGINT      NOT NULL,
  report_type  VARCHAR(16) NOT NULL COMMENT 'WEEKLY/MONTHLY/MIND_WEEKLY',
  period_start DATE        NOT NULL,
  period_end   DATE        NOT NULL,
  payload      JSON        NOT NULL,
  created_at   DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_user_type_period (user_id, report_type, period_start, period_end),
  KEY idx_user_time (user_id, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='周期性报告快照';

-- ---------------------------------------------------------------------
-- FR-47 提示词参数（温度 / max token 也要能配）
-- ---------------------------------------------------------------------
ALTER TABLE prompt_config
  ADD COLUMN temperature DECIMAL(3,2) NOT NULL DEFAULT 0.60,
  ADD COLUMN max_tokens  INT          NOT NULL DEFAULT 800;
