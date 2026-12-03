-- =====================================================================
-- 潮汐 Tide · 数据库初始化脚本 V1
-- 依据：系统设计说明书 6.2 节表清单 / 6.3 节字段约定
--
-- 五条强制规则：
--   1 主键 BIGINT AUTO_INCREMENT，对外用 biz_no
--   2 时间 DATETIME(3)，updated_at 由 ON UPDATE 维护
--   3 软删除 deleted TINYINT DEFAULT 0，唯一索引须含 deleted
--   4 并发编辑表加 version INT DEFAULT 0
--   5 不建数据库外键，由应用层校验 + 索引保证
-- =====================================================================

CREATE DATABASE IF NOT EXISTS tide
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_0900_ai_ci;

USE tide;

SET NAMES utf8mb4;

-- ---------------------------------------------------------------------
-- 一、账号与身份（5 张）
-- ---------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS `user` (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  username      VARCHAR(64)  NOT NULL COMMENT '登录名',
  phone         VARCHAR(128) DEFAULT NULL COMMENT '加密存储',
  password_hash VARCHAR(100) NOT NULL COMMENT 'BCrypt，cost>=10',
  nickname      VARCHAR(64)  DEFAULT NULL,
  avatar_url    VARCHAR(512) DEFAULT NULL,
  role          VARCHAR(16)  NOT NULL DEFAULT 'USER' COMMENT 'USER/GUARDIAN/ADMIN',
  verify_status VARCHAR(16)  NOT NULL DEFAULT 'UNVERIFIED' COMMENT 'UNVERIFIED/VERIFIED/PENDING',
  age_group     VARCHAR(16)  NOT NULL DEFAULT 'UNKNOWN' COMMENT 'UNDER14/14_17/18_24/25_PLUS/UNKNOWN',
  status        VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE/SUSPENDED/CLOSED',
  created_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  deleted       TINYINT      NOT NULL DEFAULT 0,
  version       INT          NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_username (username, deleted),
  KEY idx_phone (phone),
  KEY idx_created (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='账号主体';

CREATE TABLE IF NOT EXISTS user_identity (
  id            BIGINT       NOT NULL AUTO_INCREMENT,
  user_id       BIGINT       NOT NULL,
  real_name_enc VARCHAR(256) DEFAULT NULL COMMENT 'AES-256-GCM 密文',
  id_card_enc   VARCHAR(256) DEFAULT NULL COMMENT 'AES-256-GCM 密文，不存明文',
  birth_date    DATE         DEFAULT NULL COMMENT '年龄判定只派生此列',
  verify_status VARCHAR(16)  NOT NULL DEFAULT 'UNVERIFIED',
  verify_at     DATETIME(3)  DEFAULT NULL,
  reject_reason VARCHAR(256) DEFAULT NULL,
  created_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  deleted       TINYINT      NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_user (user_id, deleted),
  KEY idx_verify (verify_status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='实名信息（加密）';

CREATE TABLE IF NOT EXISTS consent_record (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  user_id       BIGINT      NOT NULL,
  consent_type  VARCHAR(32) NOT NULL COMMENT 'TERMS/PRIVACY/GUARDIAN/MINOR',
  version_no    VARCHAR(32) NOT NULL COMMENT '同意的协议版本',
  agreed        TINYINT     NOT NULL DEFAULT 1,
  guardian_name VARCHAR(64) DEFAULT NULL,
  guardian_phone VARCHAR(128) DEFAULT NULL,
  ip            VARCHAR(64) DEFAULT NULL,
  user_agent    VARCHAR(512) DEFAULT NULL,
  created_at    DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_user_type (user_id, consent_type, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='知情同意留痕';

CREATE TABLE IF NOT EXISTS login_device (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  user_id       BIGINT      NOT NULL,
  device_name   VARCHAR(128) DEFAULT NULL,
  device_finger VARCHAR(128) DEFAULT NULL COMMENT '刷新令牌指纹',
  ip            VARCHAR(64) DEFAULT NULL,
  last_active   DATETIME(3) DEFAULT NULL,
  revoked       TINYINT     NOT NULL DEFAULT 0,
  created_at    DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_user_active (user_id, last_active DESC),
  KEY idx_finger (device_finger)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='登录设备与令牌指纹';

CREATE TABLE IF NOT EXISTS phone_verify (
  id         BIGINT      NOT NULL AUTO_INCREMENT,
  phone      VARCHAR(128) NOT NULL,
  code_hash  VARCHAR(100) NOT NULL,
  scene      VARCHAR(32) NOT NULL COMMENT 'LOGIN/RESET/BIND',
  used       TINYINT     NOT NULL DEFAULT 0,
  expire_at  DATETIME(3) NOT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_phone_scene (phone, scene, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='短信验证码（生产建议放 Redis）';

-- ---------------------------------------------------------------------
-- 二、个人中心（2 张）
-- ---------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS user_profile (
  id         BIGINT      NOT NULL AUTO_INCREMENT,
  user_id    BIGINT      NOT NULL,
  nickname   VARCHAR(64) DEFAULT NULL,
  avatar_url VARCHAR(512) DEFAULT NULL,
  bio        VARCHAR(512) DEFAULT NULL,
  gender     VARCHAR(16) DEFAULT NULL,
  birthday   DATE        DEFAULT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  deleted    TINYINT     NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_user (user_id, deleted)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='可展示资料';

CREATE TABLE IF NOT EXISTS user_setting (
  id              BIGINT      NOT NULL AUTO_INCREMENT,
  user_id         BIGINT      NOT NULL,
  notify_daily    TINYINT     NOT NULL DEFAULT 1,
  notify_weekly   TINYINT     NOT NULL DEFAULT 1,
  notify_safety   TINYINT     NOT NULL DEFAULT 1,
  privacy_guardian TINYINT    NOT NULL DEFAULT 1 COMMENT '是否允许家长看概览',
  font_scale      DECIMAL(3,2) NOT NULL DEFAULT 1.00,
  high_contrast   TINYINT     NOT NULL DEFAULT 0,
  updated_at      DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='通知与隐私偏好';

-- ---------------------------------------------------------------------
-- 三、记录（6 张）
-- ---------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS mood_record (
  id          BIGINT      NOT NULL AUTO_INCREMENT,
  user_id     BIGINT      NOT NULL,
  record_date DATE        NOT NULL COMMENT '不晚于今天',
  mood_score  TINYINT     NOT NULL COMMENT '1~10，1 最低 10 最高',
  intensity   TINYINT     NOT NULL DEFAULT 5 COMMENT '1~10 感受强度，与分数独立',
  note        VARCHAR(1000) DEFAULT NULL,
  created_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  deleted     TINYINT     NOT NULL DEFAULT 0,
  version     INT         NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_user_date (user_id, record_date, deleted),
  KEY idx_user_created (user_id, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='每日心情';

CREATE TABLE IF NOT EXISTS mood_color (
  id           BIGINT      NOT NULL AUTO_INCREMENT,
  user_id      BIGINT      NOT NULL,
  mood_record_id BIGINT    DEFAULT NULL,
  color_hex    CHAR(7)     NOT NULL,
  color_name   VARCHAR(32) DEFAULT NULL COMMENT '用户自定义命名',
  mix_config   JSON        DEFAULT NULL COMMENT '混合比例',
  created_at   DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted      TINYINT     NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_user (user_id, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='心情色彩混合';

CREATE TABLE IF NOT EXISTS diary_entry (
  id             BIGINT      NOT NULL AUTO_INCREMENT,
  user_id        BIGINT      NOT NULL,
  mood_record_id BIGINT      DEFAULT NULL,
  title          VARCHAR(128) DEFAULT NULL,
  content        MEDIUMTEXT  DEFAULT NULL COMMENT '不落日志原文',
  entry_date     DATE        NOT NULL,
  created_at     DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at     DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  deleted        TINYINT     NOT NULL DEFAULT 0,
  version        INT         NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_user_created (user_id, created_at DESC),
  KEY idx_user_date (user_id, entry_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='日记';

CREATE TABLE IF NOT EXISTS diary_attachment (
  id           BIGINT      NOT NULL AUTO_INCREMENT,
  diary_id     BIGINT      NOT NULL,
  user_id      BIGINT      NOT NULL,
  file_name    VARCHAR(256) NOT NULL,
  file_key     VARCHAR(512) NOT NULL COMMENT '对象存储 key',
  file_size    BIGINT      NOT NULL,
  mime_type    VARCHAR(128) NOT NULL COMMENT '校验真实 MIME，不靠扩展名',
  created_at   DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted      TINYINT     NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_diary (diary_id),
  KEY idx_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='附件元信息';

CREATE TABLE IF NOT EXISTS calendar_event (
  id          BIGINT      NOT NULL AUTO_INCREMENT,
  user_id     BIGINT      NOT NULL,
  event_type  VARCHAR(16) NOT NULL DEFAULT 'ANNIVERSARY' COMMENT 'ANNIVERSARY/COUNTDOWN/CUSTOM',
  title       VARCHAR(128) NOT NULL,
  event_date  DATE        NOT NULL,
  repeat_yearly TINYINT   NOT NULL DEFAULT 0,
  remind_days INT         DEFAULT NULL,
  created_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted     TINYINT     NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_user_date (user_id, event_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='纪念日与倒计时';

CREATE TABLE IF NOT EXISTS sleep_log (
  id             BIGINT      NOT NULL AUTO_INCREMENT,
  user_id        BIGINT      NOT NULL,
  sleep_date     DATE        NOT NULL,
  bed_time       DATETIME(3) DEFAULT NULL,
  wake_time      DATETIME(3) DEFAULT NULL,
  duration_min   INT         DEFAULT NULL,
  efficiency     DECIMAL(5,2) DEFAULT NULL COMMENT '入睡时长/卧床时长',
  awaken_count   INT         DEFAULT NULL,
  quality        TINYINT     DEFAULT NULL,
  note           VARCHAR(500) DEFAULT NULL,
  created_at     DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted        TINYINT     NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_user_date (user_id, sleep_date, deleted)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='睡眠日志';

-- ---------------------------------------------------------------------
-- 四、CBT 练习（5 张）
-- ---------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS thought_record (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  user_id       BIGINT      NOT NULL,
  situation     VARCHAR(1000) NOT NULL COMMENT '七栏第 1 栏',
  auto_thought  VARCHAR(1000) NOT NULL COMMENT '七栏第 3 栏',
  evidence_for  VARCHAR(1000) DEFAULT NULL,
  evidence_against VARCHAR(1000) DEFAULT NULL,
  alternative   VARCHAR(1000) DEFAULT NULL,
  outcome       VARCHAR(1000) DEFAULT NULL,
  distortion_codes VARCHAR(256) DEFAULT NULL COMMENT '逗号分隔，如 allornothing,filter',
  ai_suggested  TINYINT     NOT NULL DEFAULT 0 COMMENT '是否经 AI 识别',
  created_at    DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at    DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  deleted       TINYINT     NOT NULL DEFAULT 0,
  version       INT         NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_user_created (user_id, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='七栏思维记录';

CREATE TABLE IF NOT EXISTS emotion_item (
  id                BIGINT      NOT NULL AUTO_INCREMENT,
  thought_record_id BIGINT      NOT NULL,
  emotion_name      VARCHAR(32) NOT NULL,
  intensity         TINYINT     NOT NULL COMMENT '0~100',
  created_at        DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_record (thought_record_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='思维记录下的情绪条目';

CREATE TABLE IF NOT EXISTS distortion_tag (
  id          BIGINT      NOT NULL AUTO_INCREMENT,
  code        VARCHAR(32) NOT NULL,
  name        VARCHAR(64) NOT NULL,
  definition  VARCHAR(512) NOT NULL,
  example     VARCHAR(512) DEFAULT NULL,
  practice    VARCHAR(512) DEFAULT NULL,
  sort_no     INT         NOT NULL DEFAULT 0,
  enabled     TINYINT     NOT NULL DEFAULT 1,
  PRIMARY KEY (id),
  UNIQUE KEY uk_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='认知扭曲字典（10 类）';

CREATE TABLE IF NOT EXISTS activity_plan (
  id          BIGINT      NOT NULL AUTO_INCREMENT,
  user_id     BIGINT      NOT NULL,
  title       VARCHAR(128) NOT NULL,
  planned_at  DATETIME(3) DEFAULT NULL,
  completed   TINYINT     NOT NULL DEFAULT 0,
  completed_at DATETIME(3) DEFAULT NULL,
  mood_before TINYINT     DEFAULT NULL,
  mood_after  TINYINT     DEFAULT NULL,
  created_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted     TINYINT     NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_user_planned (user_id, planned_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='行为激活';

CREATE TABLE IF NOT EXISTS scenario_step (
  id          BIGINT      NOT NULL AUTO_INCREMENT,
  user_id     BIGINT      NOT NULL,
  scenario    VARCHAR(128) NOT NULL,
  level       TINYINT     NOT NULL COMMENT '1~5 级，1 最轻',
  description VARCHAR(512) DEFAULT NULL,
  done        TINYINT     NOT NULL DEFAULT 0,
  done_at     DATETIME(3) DEFAULT NULL,
  created_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted     TINYINT     NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_user_scenario (user_id, scenario, level)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='渐进式情景练习';
-- =====================================================================
-- 潮汐 Tide · 数据库初始化 V1 · 第二部分
-- 测评 / AI / 安全 / 未成年人 / 会员 / 主题 / 运营 / 系统
-- =====================================================================

USE tide;

-- ---------------------------------------------------------------------
-- 五、测评（3 张，量表题目并入 JSON 列）
-- ---------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS scale_definition (
  id           BIGINT      NOT NULL AUTO_INCREMENT,
  code         VARCHAR(32) NOT NULL COMMENT 'PHQ9/GAD7/PSQI/MBTI/RIASEC',
  name         VARCHAR(128) NOT NULL,
  category     VARCHAR(32) NOT NULL COMMENT 'MENTAL/PERSONALITY/CAREER',
  description  VARCHAR(1024) DEFAULT NULL,
  item_count   INT         NOT NULL DEFAULT 0,
  scoring_rule JSON        DEFAULT NULL COMMENT '计分与分级规则',
  items_json   JSON        DEFAULT NULL COMMENT '题目与选项，避免为题目单独建表',
  disclaimer   VARCHAR(1024) DEFAULT NULL COMMENT '必须展示的免责声明',
  age_min      INT         NOT NULL DEFAULT 0,
  enabled      TINYINT     NOT NULL DEFAULT 1,
  sort_no      INT         NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='量表定义（配置）';

CREATE TABLE IF NOT EXISTS assessment (
  id          BIGINT      NOT NULL AUTO_INCREMENT,
  user_id     BIGINT      NOT NULL,
  scale_code  VARCHAR(32) NOT NULL,
  status      VARCHAR(16) NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT/SUBMITTED/ABANDONED',
  started_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  submitted_at DATETIME(3) DEFAULT NULL,
  deleted     TINYINT     NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_user_scale_time (user_id, scale_code, started_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='一次测评';

CREATE TABLE IF NOT EXISTS assessment_answer (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  assessment_id BIGINT      NOT NULL,
  item_no       INT         NOT NULL,
  answer_value  INT         NOT NULL,
  created_at    DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_assessment_item (assessment_id, item_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='逐题作答';

CREATE TABLE IF NOT EXISTS assessment_result (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  assessment_id BIGINT      NOT NULL,
  user_id       BIGINT      NOT NULL,
  scale_code    VARCHAR(32) NOT NULL,
  total_score   INT         NOT NULL,
  level_code    VARCHAR(32) NOT NULL,
  level_label   VARCHAR(64) NOT NULL,
  detail_json   JSON        DEFAULT NULL COMMENT '各成分分与解读快照',
  risk_flag     TINYINT     NOT NULL DEFAULT 0 COMMENT '第 9 题等特殊项触发',
  created_at    DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_assessment (assessment_id),
  KEY idx_user_scale_time (user_id, scale_code, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='测评结果';
-- ---------------------------------------------------------------------
-- 六、AI（5 张）
-- ---------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS chat_session (
  id         BIGINT      NOT NULL AUTO_INCREMENT,
  user_id    BIGINT      NOT NULL,
  scene      VARCHAR(32) NOT NULL DEFAULT 'CHAT',
  title      VARCHAR(128) DEFAULT NULL,
  last_msg_at DATETIME(3) DEFAULT NULL,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted    TINYINT     NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_user_lastmsg (user_id, last_msg_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI 会话';

-- 消息表是全库增长最快的表，索引设计以「按会话按时间取」为唯一主路径
CREATE TABLE IF NOT EXISTS chat_message (
  id              BIGINT      NOT NULL AUTO_INCREMENT,
  session_id      BIGINT      NOT NULL,
  user_id         BIGINT      NOT NULL,
  role            VARCHAR(16) NOT NULL COMMENT 'user/assistant',
  content         MEDIUMTEXT  DEFAULT NULL COMMENT '不落日志原文',
  input_tokens    INT         DEFAULT NULL,
  output_tokens   INT         DEFAULT NULL,
  model           VARCHAR(64) DEFAULT NULL,
  flagged         TINYINT     NOT NULL DEFAULT 0 COMMENT '命中安全规则',
  created_at      DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted         TINYINT     NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_session_created (session_id, created_at),
  KEY idx_user_created (user_id, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI 消息明细';

CREATE TABLE IF NOT EXISTS ai_audit (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  user_id       BIGINT      NOT NULL,
  scene         VARCHAR(32) NOT NULL,
  session_id    BIGINT      DEFAULT NULL,
  model         VARCHAR(64) DEFAULT NULL,
  input_tokens  INT         DEFAULT NULL,
  output_tokens INT         DEFAULT NULL,
  elapsed_ms    INT         DEFAULT NULL,
  result_code   VARCHAR(32) NOT NULL COMMENT 'OK/TIMEOUT/ERROR/BLOCKED',
  risk_level    TINYINT     NOT NULL DEFAULT 0 COMMENT '只记等级，不记内容原文',
  created_at    DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_user_created (user_id, created_at DESC),
  KEY idx_scene_time (scene, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='AI 调用审计（不含内容原文，保留 24 个月）';

CREATE TABLE IF NOT EXISTS knowledge_base (
  id         BIGINT      NOT NULL AUTO_INCREMENT,
  title      VARCHAR(256) NOT NULL,
  category   VARCHAR(64) DEFAULT NULL,
  source_url VARCHAR(512) DEFAULT NULL,
  chunk_count INT        NOT NULL DEFAULT 0,
  enabled    TINYINT     NOT NULL DEFAULT 1,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  deleted    TINYINT     NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_category (category)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='知识库文档';

CREATE TABLE IF NOT EXISTS knowledge_chunk (
  id         BIGINT      NOT NULL AUTO_INCREMENT,
  base_id    BIGINT      NOT NULL,
  chunk_no   INT         NOT NULL,
  content    TEXT        NOT NULL COMMENT '300~500 字语义段',
  embedding  JSON        DEFAULT NULL COMMENT '向量，数据量 20 万以内用 MySQL 存',
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_base_chunk (base_id, chunk_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='知识库切片';

CREATE TABLE IF NOT EXISTS prompt_config (
  id          BIGINT      NOT NULL AUTO_INCREMENT,
  scene       VARCHAR(32) NOT NULL,
  version_no  INT         NOT NULL DEFAULT 1,
  content     TEXT        NOT NULL COMMENT '含 {{占位符}}',
  enabled     TINYINT     NOT NULL DEFAULT 1,
  traffic_pct INT         NOT NULL DEFAULT 100 COMMENT '灰度分流比例',
  remark      VARCHAR(256) DEFAULT NULL,
  created_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_scene_version (scene, version_no),
  KEY idx_scene_enabled (scene, enabled)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='提示词版本';
-- ---------------------------------------------------------------------
-- 七、安全与关怀（2 张）
-- ---------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS safety_event (
  id          BIGINT      NOT NULL AUTO_INCREMENT,
  user_id     BIGINT      NOT NULL,
  level       TINYINT     NOT NULL COMMENT '1 明确高危 / 2 疑似',
  state       VARCHAR(16) NOT NULL DEFAULT 'DETECTED' COMMENT 'DETECTED/NOTIFIED/ACKNOWLEDGED/ESCALATED/HANDLED/CLOSED',
  channel     VARCHAR(16) NOT NULL DEFAULT 'RULE' COMMENT 'RULE/MODEL',
  keyword     VARCHAR(64) DEFAULT NULL COMMENT '命中的关键词，不存原文',
  action      VARCHAR(256) DEFAULT NULL,
  handled_by  BIGINT      DEFAULT NULL,
  handled_at  DATETIME(3) DEFAULT NULL,
  created_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_user_level_time (user_id, level, created_at DESC),
  KEY idx_state_time (state, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='危机事件（只记等级与处置，不记自伤细节）';

CREATE TABLE IF NOT EXISTS safety_plan (
  id             BIGINT      NOT NULL AUTO_INCREMENT,
  user_id        BIGINT      NOT NULL,
  warning_signs  VARCHAR(1024) DEFAULT NULL,
  coping_skills  VARCHAR(1024) DEFAULT NULL,
  reasons_alive  VARCHAR(1024) DEFAULT NULL,
  trusted_people VARCHAR(1024) DEFAULT NULL COMMENT 'JSON: 姓名+电话',
  env_safety     VARCHAR(1024) DEFAULT NULL,
  created_at     DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at     DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='安全计划（应在平稳期预先填写）';

-- ---------------------------------------------------------------------
-- 八、未成年人保护（4 张）
-- ---------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS guardian_binding (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  guardian_id   BIGINT      NOT NULL,
  child_id      BIGINT      NOT NULL,
  state         VARCHAR(24) NOT NULL DEFAULT 'REQUESTED' COMMENT 'REQUESTED/CHILD_CONSENTED/ACTIVE/SUSPENDED/REVOKED',
  relation      VARCHAR(32) DEFAULT NULL,
  consent_at    DATETIME(3) DEFAULT NULL COMMENT '孩子同意时间',
  revoked_at    DATETIME(3) DEFAULT NULL,
  created_at    DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted       TINYINT     NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_guardian_child (guardian_id, child_id, deleted),
  KEY idx_child_state (child_id, state)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家长绑定（需孩子同意）';

CREATE TABLE IF NOT EXISTS guardian_view_log (
  id          BIGINT      NOT NULL AUTO_INCREMENT,
  guardian_id BIGINT      NOT NULL,
  child_id    BIGINT      NOT NULL,
  data_category VARCHAR(32) NOT NULL COMMENT 'MOOD_TREND/COMPLETION/RISK_LEVEL',
  ip          VARCHAR(64) DEFAULT NULL,
  created_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_child_time (child_id, created_at DESC),
  KEY idx_guardian_time (guardian_id, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='家长查看留痕（孩子可见）';

CREATE TABLE IF NOT EXISTS content_filter_rule (
  id         BIGINT      NOT NULL AUTO_INCREMENT,
  rule_type  VARCHAR(16) NOT NULL COMMENT 'KEYWORD/REGEX',
  pattern    VARCHAR(512) NOT NULL,
  level      TINYINT     NOT NULL DEFAULT 2,
  scene      VARCHAR(32) DEFAULT NULL,
  enabled    TINYINT     NOT NULL DEFAULT 1,
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_type_enabled (rule_type, enabled)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='内容分级规则';

CREATE TABLE IF NOT EXISTS usage_stat (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  user_id       BIGINT      NOT NULL,
  stat_date     DATE        NOT NULL,
  total_minutes INT         NOT NULL DEFAULT 0,
  ai_calls      INT         NOT NULL DEFAULT 0,
  night_minutes INT         NOT NULL DEFAULT 0 COMMENT '22:00~06:00',
  updated_at    DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_user_date (user_id, stat_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='按日聚合的时长统计';

CREATE TABLE IF NOT EXISTS appeal_record (
  id          BIGINT      NOT NULL AUTO_INCREMENT,
  user_id     BIGINT      NOT NULL,
  current_group VARCHAR(16) NOT NULL,
  claim_group VARCHAR(16) NOT NULL,
  evidence    VARCHAR(512) DEFAULT NULL,
  state       VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED',
  reviewer_id BIGINT      DEFAULT NULL,
  review_note VARCHAR(512) DEFAULT NULL,
  created_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  reviewed_at DATETIME(3) DEFAULT NULL,
  PRIMARY KEY (id),
  KEY idx_state_time (state, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='年龄误判申诉';

-- ---------------------------------------------------------------------
-- 九、会员与权益（4 张）
-- ---------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS vip_plan (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  code          VARCHAR(32) NOT NULL COMMENT 'MONTHLY/YEARLY/STUDENT_MONTHLY/STUDENT_YEARLY',
  name          VARCHAR(64) NOT NULL,
  price_cent    INT         NOT NULL COMMENT '分为单位，避免浮点误差',
  duration_days INT         NOT NULL,
  student_only  TINYINT     NOT NULL DEFAULT 0,
  enabled       TINYINT     NOT NULL DEFAULT 1,
  PRIMARY KEY (id),
  UNIQUE KEY uk_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='套餐定义';

CREATE TABLE IF NOT EXISTS vip_order (
  id           BIGINT      NOT NULL AUTO_INCREMENT,
  order_no     VARCHAR(64) NOT NULL COMMENT '对外唯一编号，回调幂等靠它',
  user_id      BIGINT      NOT NULL,
  plan_code    VARCHAR(32) NOT NULL,
  amount_cent  INT         NOT NULL,
  state        VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/PAID/CLOSED/REFUNDING/REFUNDED',
  channel      VARCHAR(16) DEFAULT NULL,
  paid_at      DATETIME(3) DEFAULT NULL,
  created_at   DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at   DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_order_no (order_no) COMMENT '幂等的最后一道保险，无竞态',
  KEY idx_user_time (user_id, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='会员订单';

CREATE TABLE IF NOT EXISTS vip_membership (
  id          BIGINT      NOT NULL AUTO_INCREMENT,
  user_id     BIGINT      NOT NULL,
  order_no    VARCHAR(64) DEFAULT NULL,
  start_at    DATETIME(3) NOT NULL,
  end_at      DATETIME(3) NOT NULL COMMENT '权益判定以此时刻为准，实时算，不靠定时任务',
  source      VARCHAR(16) NOT NULL DEFAULT 'PURCHASE' COMMENT 'PURCHASE/GIFT/TRIAL',
  created_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_user_end (user_id, end_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='会员生效区间';

CREATE TABLE IF NOT EXISTS vip_feature (
  id         BIGINT      NOT NULL AUTO_INCREMENT,
  code       VARCHAR(64) NOT NULL,
  name       VARCHAR(128) NOT NULL,
  vip_only   TINYINT     NOT NULL DEFAULT 1,
  free_limit INT         DEFAULT NULL COMMENT '免费用户上限，如配色 6 套',
  vip_limit  INT         DEFAULT NULL,
  description VARCHAR(512) DEFAULT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uk_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='权益项与开关';
-- ---------------------------------------------------------------------
-- 十、主题与外观（4 张）
-- ---------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS theme_preset (
  id         BIGINT      NOT NULL AUTO_INCREMENT,
  code       VARCHAR(32) NOT NULL,
  name       VARCHAR(64) NOT NULL,
  tokens     JSON        NOT NULL COMMENT 'CSS 变量键值对，如 {"--tide-primary":"#4A90D9"}',
  dark       TINYINT     NOT NULL DEFAULT 0,
  enabled    TINYINT     NOT NULL DEFAULT 1,
  sort_no    INT         NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='内置主题';

CREATE TABLE IF NOT EXISTS wallpaper (
  id         BIGINT      NOT NULL AUTO_INCREMENT,
  name       VARCHAR(128) NOT NULL,
  file_key   VARCHAR(512) NOT NULL,
  thumb_key  VARCHAR(512) DEFAULT NULL,
  vip_only   TINYINT     NOT NULL DEFAULT 1,
  enabled    TINYINT     NOT NULL DEFAULT 1,
  uploaded_by BIGINT     DEFAULT NULL COMMENT '用户上传时为该用户 id，内置为 NULL',
  created_at DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted    TINYINT     NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_vip_enabled (vip_only, enabled)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='壁纸';

CREATE TABLE IF NOT EXISTS user_theme (
  id          BIGINT      NOT NULL AUTO_INCREMENT,
  user_id     BIGINT      NOT NULL,
  preset_code VARCHAR(32) DEFAULT NULL,
  dark_mode   TINYINT     NOT NULL DEFAULT 0,
  font_scale  DECIMAL(3,2) NOT NULL DEFAULT 1.00,
  wallpaper_id BIGINT     DEFAULT NULL,
  updated_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户当前主题';

CREATE TABLE IF NOT EXISTS custom_palette (
  id            BIGINT      NOT NULL AUTO_INCREMENT,
  user_id       BIGINT      NOT NULL,
  name          VARCHAR(64) DEFAULT NULL,
  base_hue      INT         NOT NULL COMMENT '0~360',
  tokens        JSON        NOT NULL,
  contrast_pass TINYINT     NOT NULL DEFAULT 1 COMMENT '对比度校验是否通过',
  created_at    DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  deleted       TINYINT     NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_user (user_id, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='自定义配色（免费 6 套 / VIP 20 套）';

-- ---------------------------------------------------------------------
-- 十一、运营与系统（3 张）
-- ---------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS checkin_record (
  id          BIGINT      NOT NULL AUTO_INCREMENT,
  user_id     BIGINT      NOT NULL,
  checkin_date DATE       NOT NULL,
  mood_score  TINYINT     DEFAULT NULL,
  created_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_user_date (user_id, checkin_date),
  KEY idx_user_time (user_id, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='快速打卡';

CREATE TABLE IF NOT EXISTS admin_operation_log (
  id          BIGINT      NOT NULL AUTO_INCREMENT,
  admin_id    BIGINT      NOT NULL,
  action      VARCHAR(64) NOT NULL,
  target_type VARCHAR(32) DEFAULT NULL,
  target_id   VARCHAR(64) DEFAULT NULL,
  detail      VARCHAR(1024) DEFAULT NULL COMMENT '不记录用户内容原文',
  ip          VARCHAR(64) DEFAULT NULL,
  created_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_admin_time (admin_id, created_at DESC),
  KEY idx_action_time (action, created_at DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='后台操作日志';

CREATE TABLE IF NOT EXISTS sys_config (
  id          BIGINT      NOT NULL AUTO_INCREMENT,
  cfg_key     VARCHAR(128) NOT NULL,
  cfg_value   VARCHAR(1024) NOT NULL,
  remark      VARCHAR(256) DEFAULT NULL,
  updated_at  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_key (cfg_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='需热更新的业务参数';
