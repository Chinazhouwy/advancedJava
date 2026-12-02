-- Demo source: immutable after insertion. No UPDATE/DELETE endpoint is exposed.
CREATE TABLE IF NOT EXISTS demo_order (
  id BIGINT PRIMARY KEY, tenant_id BIGINT NOT NULL,
  customer VARCHAR(80) NOT NULL, amount DECIMAL(18,2) NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_order_tenant_id ON demo_order(tenant_id,id);

CREATE TABLE IF NOT EXISTS export_task (
  id VARCHAR(36) PRIMARY KEY,
  filter_json CLOB NOT NULL,
  snapshot_max_id BIGINT NOT NULL,
  expected_rows BIGINT NOT NULL,
  total_shards INT NOT NULL,
  status VARCHAR(16) NOT NULL,
  merge_attempts INT DEFAULT 0 NOT NULL,
  next_run_at TIMESTAMP NOT NULL,
  file_path VARCHAR(1024),
  error_message VARCHAR(1000),
  created_at TIMESTAMP NOT NULL,
  updated_at TIMESTAMP NOT NULL
);
CREATE TABLE IF NOT EXISTS export_detail (
  id VARCHAR(36) PRIMARY KEY,
  task_id VARCHAR(36) NOT NULL REFERENCES export_task(id),
  shard_no INT NOT NULL,
  filter_json CLOB NOT NULL,
  lower_exclusive BIGINT NOT NULL,
  upper_inclusive BIGINT NOT NULL,
  status VARCHAR(16) NOT NULL,
  attempts INT DEFAULT 0 NOT NULL,
  next_run_at TIMESTAMP NOT NULL,
  row_count BIGINT DEFAULT 0 NOT NULL,
  file_path VARCHAR(1024),
  error_message VARCHAR(1000),
  updated_at TIMESTAMP NOT NULL,
  UNIQUE(task_id, shard_no)
);
CREATE INDEX IF NOT EXISTS idx_detail_dispatch ON export_detail(status,next_run_at);
CREATE INDEX IF NOT EXISTS idx_detail_task ON export_detail(task_id,status);
