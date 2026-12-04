-- FR-07 监护人单独同意：生成一次性确认令牌，监护人打开链接确认
ALTER TABLE consent_record
  ADD COLUMN confirm_token VARCHAR(64) DEFAULT NULL COMMENT '监护人确认令牌，一次性',
  ADD COLUMN confirmed_at  DATETIME(3) DEFAULT NULL COMMENT '监护人确认时间';

CREATE INDEX idx_confirm_token ON consent_record (confirm_token);
