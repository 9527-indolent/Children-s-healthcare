package com.childcare.demo.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * MySQL 8.0 不支持 ADD COLUMN IF NOT EXISTS，演示库已存在时在这里做幂等的增量升级。
 * 新库由 schema.sql 直接建好全部字段。
 */
@Component
@Order(0)
public class SchemaMigrator implements CommandLineRunner {
    private static final Logger log = LoggerFactory.getLogger(SchemaMigrator.class);
    private final JdbcTemplate jdbc;

    public SchemaMigrator(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(String... args) {
        boolean childDeptAdded = ensureColumn("child_archive", "dept_id", "BIGINT NOT NULL DEFAULT 1");
        ensureColumn("drug_dose_rule", "review_status", "TINYINT NOT NULL DEFAULT 1");
        ensureColumn("drug_dose_rule", "reviewed_by", "BIGINT NULL");
        ensureColumn("drug_dose_rule", "reviewed_at", "DATETIME NULL");
        if (childDeptAdded) {
            // 旧演示库升级时，把既有儿童按演示科室归属补齐。
            jdbc.update("UPDATE child_archive SET dept_id=1 WHERE dept_id IS NULL");
            jdbc.update("UPDATE child_archive SET dept_id=2 WHERE id=4 AND name='苏糖糖'");
        }
    }

    private boolean ensureColumn(String table, String column, String ddl) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA=DATABASE() "
                        + "AND TABLE_NAME=? AND COLUMN_NAME=?",
                Integer.class, table, column);
        if (count != null && count > 0) {
            return false;
        }
        jdbc.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + ddl);
        log.info("SchemaMigrator added {}.{}", table, column);
        return true;
    }
}
