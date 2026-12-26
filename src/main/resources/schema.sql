CREATE TABLE IF NOT EXISTS user_account (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  username VARCHAR(50) NOT NULL,
  password_hash VARCHAR(255) NOT NULL,
  real_name VARCHAR(50) NOT NULL,
  role_code VARCHAR(30) NOT NULL,
  dept_id BIGINT NOT NULL DEFAULT 1,
  status TINYINT NOT NULL DEFAULT 1,
  failed_count INT NOT NULL DEFAULT 0,
  locked_until DATETIME NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_user_username (username)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS dept (
  id BIGINT PRIMARY KEY,
  name VARCHAR(60) NOT NULL,
  code VARCHAR(20) NULL,
  status TINYINT NOT NULL DEFAULT 1
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS token_session (
  token VARCHAR(64) PRIMARY KEY,
  user_id BIGINT NOT NULL,
  expires_at DATETIME NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_token_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS child_archive (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  archive_no VARCHAR(20) NOT NULL,
  name VARCHAR(40) NOT NULL,
  sex CHAR(1) NOT NULL,
  birth_date DATE NOT NULL,
  birth_week TINYINT NULL,
  guardian_name VARCHAR(40) NULL,
  guardian_phone VARCHAR(20) NULL,
  height_cm DECIMAL(5,1) NULL,
  weight_kg DECIMAL(5,2) NULL,
  status TINYINT NOT NULL DEFAULT 0 COMMENT '0待完善 1已建档 2已归档',
  dept_id BIGINT NOT NULL DEFAULT 1,
  merge_from BIGINT NULL,
  idempotency_key VARCHAR(100) NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NULL,
  UNIQUE KEY uk_archive_no (archive_no),
  UNIQUE KEY uk_archive_idem (idempotency_key),
  KEY idx_archive_name (name),
  KEY idx_archive_guardian_phone (guardian_phone)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS child_allergy (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  child_id BIGINT NOT NULL,
  allergen VARCHAR(60) NOT NULL,
  severity TINYINT NOT NULL DEFAULT 1 COMMENT '1慎用 2禁用',
  source VARCHAR(20) NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_allergy_child (child_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS medical_history (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  child_id BIGINT NOT NULL,
  disease VARCHAR(80) NOT NULL,
  diag_date DATE NULL,
  note VARCHAR(200) NULL,
  KEY idx_history_child (child_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS growth_standard (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  sex CHAR(1) NOT NULL,
  month_age SMALLINT NOT NULL,
  indicator VARCHAR(10) NOT NULL,
  p3 DECIMAL(8,2) NOT NULL,
  p50 DECIMAL(8,2) NOT NULL,
  p97 DECIMAL(8,2) NOT NULL,
  l DECIMAL(10,5) NOT NULL,
  m DECIMAL(10,3) NOT NULL,
  s DECIMAL(10,5) NOT NULL,
  version VARCHAR(20) NOT NULL,
  UNIQUE KEY uk_std (sex, month_age, indicator, version)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS growth_record (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  child_id BIGINT NOT NULL,
  measure_date DATE NOT NULL,
  age_month INT NOT NULL,
  height_cm DECIMAL(5,1) NULL,
  weight_kg DECIMAL(5,2) NULL,
  head_cm DECIMAL(4,1) NULL,
  height_z DECIMAL(6,2) NULL,
  weight_z DECIMAL(6,2) NULL,
  head_z DECIMAL(6,2) NULL,
  height_pct DECIMAL(6,2) NULL,
  weight_pct DECIMAL(6,2) NULL,
  head_pct DECIMAL(6,2) NULL,
  evaluation TEXT NULL,
  standard_ver VARCHAR(20) NULL,
  created_by BIGINT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_growth_child_date (child_id, measure_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS growth_deviation (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  child_id BIGINT NOT NULL,
  measure_date DATE NOT NULL,
  indicator VARCHAR(10) NOT NULL,
  deviation_type VARCHAR(30) NOT NULL,
  level VARCHAR(20) NOT NULL,
  basis VARCHAR(300) NULL,
  suggestion VARCHAR(300) NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_deviation_child (child_id, indicator, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS drug_info (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  drug_code VARCHAR(30) NOT NULL,
  name VARCHAR(80) NOT NULL,
  generic_name VARCHAR(80) NOT NULL,
  category VARCHAR(60) NOT NULL,
  ingredient VARCHAR(80) NOT NULL,
  spec VARCHAR(80) NULL,
  unit VARCHAR(10) NOT NULL,
  route VARCHAR(20) NOT NULL,
  status TINYINT NOT NULL DEFAULT 1,
  UNIQUE KEY uk_drug_code (drug_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS drug_dose_rule (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  drug_code VARCHAR(30) NOT NULL,
  rule_no VARCHAR(30) NOT NULL,
  age_min SMALLINT NOT NULL,
  age_max SMALLINT NOT NULL,
  route VARCHAR(20) NOT NULL,
  dose_basis VARCHAR(10) NOT NULL COMMENT 'age/weight',
  dose_max DECIMAL(10,3) NOT NULL,
  dose_min DECIMAL(10,3) NULL,
  version VARCHAR(20) NOT NULL,
  note VARCHAR(300) NULL,
  review_status TINYINT NOT NULL DEFAULT 1 COMMENT '0待审核 1已生效 2已退回',
  reviewed_by BIGINT NULL,
  reviewed_at DATETIME NULL,
  KEY idx_rule_drug (drug_code, route)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS schedule (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  doctor_id BIGINT NOT NULL,
  dept_id BIGINT NOT NULL,
  work_date DATE NOT NULL,
  period VARCHAR(20) NOT NULL,
  total SMALLINT NOT NULL DEFAULT 4,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_schedule (doctor_id, work_date, period)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS slot (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  schedule_id BIGINT NOT NULL,
  doctor_id BIGINT NOT NULL,
  dept_id BIGINT NOT NULL,
  work_date DATE NOT NULL,
  period VARCHAR(20) NOT NULL,
  total SMALLINT NOT NULL,
  remain SMALLINT NOT NULL,
  version INT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_slot_schedule_period (doctor_id, work_date, period),
  KEY idx_slot_date (work_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS appointment (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  appointment_no VARCHAR(30) NOT NULL,
  child_id BIGINT NOT NULL,
  slot_id BIGINT NOT NULL,
  doctor_id BIGINT NOT NULL,
  dept_id BIGINT NOT NULL,
  status TINYINT NOT NULL DEFAULT 1 COMMENT '1待就诊 2已签到 3就诊中 4已完成 5已取消 6爽约',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  cancelled_reason VARCHAR(200) NULL,
  cancelled_at DATETIME NULL,
  UNIQUE KEY uk_appointment_no (appointment_no),
  KEY idx_appt_child_status (child_id, status),
  KEY idx_appt_doctor (doctor_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS queue_record (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  appointment_id BIGINT NOT NULL,
  child_id BIGINT NOT NULL,
  doctor_id BIGINT NOT NULL,
  queue_no INT NOT NULL,
  status TINYINT NOT NULL DEFAULT 0 COMMENT '0候诊 1叫号中 2已完成 3过号',
  triage_level TINYINT NULL,
  temperature DECIMAL(4,1) NULL,
  heart_rate SMALLINT NULL,
  resp_rate SMALLINT NULL,
  note VARCHAR(300) NULL,
  signin_time DATETIME NOT NULL,
  called_time DATETIME NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_queue_appointment (appointment_id),
  KEY idx_queue_doctor (doctor_id, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS visit_record (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  child_id BIGINT NOT NULL,
  doctor_id BIGINT NOT NULL,
  appointment_id BIGINT NULL,
  chief_complaint VARCHAR(500) NULL,
  diagnosis VARCHAR(500) NULL,
  status TINYINT NOT NULL DEFAULT 0 COMMENT '0就诊中 1已完成',
  visit_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  completed_at DATETIME NULL,
  KEY idx_visit_child_time (child_id, visit_time),
  KEY idx_visit_doctor (doctor_id, visit_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS prescription (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  visit_id BIGINT NOT NULL,
  doctor_id BIGINT NOT NULL,
  check_level TINYINT NOT NULL COMMENT '0通过 1软提示 2硬拦截',
  rule_ver VARCHAR(20) NULL,
  override_reason VARCHAR(300) NULL,
  check_detail TEXT NULL,
  status TINYINT NOT NULL DEFAULT 1,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_presc_visit (visit_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS prescription_item (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  presc_id BIGINT NOT NULL,
  drug_code VARCHAR(30) NOT NULL,
  single_dose DECIMAL(8,3) NOT NULL,
  dose_unit VARCHAR(10) NOT NULL,
  freq_per_day TINYINT NOT NULL,
  days SMALLINT NOT NULL DEFAULT 3,
  route VARCHAR(20) NOT NULL,
  sort_no INT NOT NULL DEFAULT 0,
  KEY idx_presc_item (presc_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS child_binding (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  parent_id BIGINT NOT NULL,
  child_id BIGINT NOT NULL,
  relation VARCHAR(20) NULL,
  phone_last4 VARCHAR(4) NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_binding (parent_id, child_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS audit_log (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  operator_id BIGINT NULL,
  operator_name VARCHAR(50) NULL,
  role_code VARCHAR(30) NULL,
  event_type VARCHAR(30) NOT NULL,
  target VARCHAR(100) NULL,
  result VARCHAR(20) NULL,
  detail VARCHAR(1000) NULL,
  trace_id VARCHAR(64) NULL,
  ip VARCHAR(64) NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_audit_time_type (created_at, event_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS role_permission (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  role_code VARCHAR(30) NOT NULL,
  permission_code VARCHAR(50) NOT NULL,
  permission_name VARCHAR(80) NOT NULL,
  data_scope VARCHAR(50) NULL,
  sort_no INT NOT NULL DEFAULT 0,
  UNIQUE KEY uk_role_perm (role_code, permission_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS sys_file (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  biz_type VARCHAR(30) NOT NULL,
  biz_id BIGINT NOT NULL,
  file_name VARCHAR(200) NOT NULL,
  file_url VARCHAR(500) NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS sys_data_dict (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  dict_type VARCHAR(30) NOT NULL,
  dict_code VARCHAR(30) NOT NULL,
  dict_label VARCHAR(80) NOT NULL,
  sort_no INT NOT NULL DEFAULT 0,
  status TINYINT NOT NULL DEFAULT 1,
  UNIQUE KEY uk_dict (dict_type, dict_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS system_param (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  param_key VARCHAR(80) NOT NULL,
  param_name VARCHAR(100) NOT NULL,
  param_value VARCHAR(300) NOT NULL,
  description VARCHAR(300) NULL,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_param_key (param_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS notification (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  parent_id BIGINT NOT NULL,
  child_id BIGINT NULL,
  notice_type VARCHAR(30) NOT NULL,
  title VARCHAR(120) NOT NULL,
  content VARCHAR(600) NOT NULL,
  biz_type VARCHAR(30) NULL,
  biz_id BIGINT NULL,
  is_read TINYINT NOT NULL DEFAULT 0,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  read_at DATETIME NULL,
  KEY idx_notice_parent (parent_id, is_read, created_at),
  KEY idx_notice_child (child_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS medical_report (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  child_id BIGINT NOT NULL,
  report_no VARCHAR(30) NOT NULL,
  report_type VARCHAR(30) NOT NULL,
  title VARCHAR(120) NOT NULL,
  report_date DATE NOT NULL,
  dept_id BIGINT NULL,
  summary VARCHAR(500) NULL,
  findings VARCHAR(1000) NULL,
  conclusion VARCHAR(500) NULL,
  file_url VARCHAR(500) NULL,
  status TINYINT NOT NULL DEFAULT 1,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_report_no (report_no),
  KEY idx_report_child_date (child_id, report_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS sys_sequence (
  seq_name VARCHAR(64) PRIMARY KEY,
  seq_value BIGINT NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
