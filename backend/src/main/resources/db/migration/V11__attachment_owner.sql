-- FR-14：附件要能挂在日记与思维记录上，且语音需要时长
ALTER TABLE diary_attachment
  ADD COLUMN owner_type VARCHAR(16) NOT NULL DEFAULT 'DIARY' COMMENT 'DIARY/THOUGHT',
  ADD COLUMN owner_id   BIGINT      DEFAULT NULL,
  ADD COLUMN duration_sec INT       DEFAULT NULL COMMENT '语音时长，≤60 秒';

UPDATE diary_attachment SET owner_id = diary_id WHERE owner_id IS NULL;

CREATE INDEX idx_owner ON diary_attachment (owner_type, owner_id);
