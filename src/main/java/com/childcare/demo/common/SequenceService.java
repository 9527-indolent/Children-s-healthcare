package com.childcare.demo.common;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class SequenceService {
    private final JdbcTemplate jdbc;

    public SequenceService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public long next(String name) {
        List<Long> values = jdbc.queryForList("SELECT seq_value FROM sys_sequence WHERE seq_name=? FOR UPDATE",
                Long.class, name);
        if (values.isEmpty()) {
            jdbc.update("INSERT INTO sys_sequence(seq_name, seq_value) VALUES (?,?)", name, 1L);
            return 1L;
        }
        long next = values.get(0) + 1;
        jdbc.update("UPDATE sys_sequence SET seq_value=? WHERE seq_name=?", next, name);
        return next;
    }
}
