package com.childcare.demo.parent;

import com.childcare.demo.admin.SystemConfigService;
import com.childcare.demo.common.CurrentUser;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class NotificationService {
    private final JdbcTemplate jdbc;
    private final SystemConfigService configService;

    public NotificationService(JdbcTemplate jdbc, SystemConfigService configService) {
        this.jdbc = jdbc;
        this.configService = configService;
    }

    public void notifyParents(Long childId, String type, String title, String content, String bizType, Long bizId) {
        if (childId == null) {
            return;
        }
        List<Long> parentIds = jdbc.queryForList(
                "SELECT parent_id FROM child_binding WHERE child_id=?", Long.class, childId);
        if (parentIds.isEmpty()) {
            return;
        }
        String safeTitle = title == null ? "提醒" : title.substring(0, Math.min(title.length(), 120));
        String safeContent = content == null ? "" : content.substring(0, Math.min(content.length(), 600));
        String safeType = type == null || type.isBlank() ? "APPOINTMENT" : type;
        for (Long parentId : parentIds) {
            jdbc.update("INSERT INTO notification(parent_id,child_id,notice_type,title,content,biz_type,biz_id) "
                            + "VALUES (?,?,?,?,?,?,?)",
                    parentId, childId, safeType, safeTitle, safeContent, bizType, bizId);
        }
    }

    public int unread(Long parentId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM notification WHERE parent_id=? AND is_read=0", Integer.class, parentId);
        return count == null ? 0 : count;
    }

    public List<Map<String, Object>> list(Long parentId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT n.id, n.child_id AS childId, c.name AS childName, n.notice_type AS noticeType, "
                        + "COALESCE(d.dict_label, n.notice_type) AS typeLabel, n.title, n.content, "
                        + "n.biz_type AS bizType, n.biz_id AS bizId, n.is_read AS isRead, "
                        + "DATE_FORMAT(n.created_at,'%Y-%m-%d %H:%i') AS createdAt, "
                        + "DATE_FORMAT(n.read_at,'%Y-%m-%d %H:%i') AS readAt "
                        + "FROM notification n LEFT JOIN child_archive c ON c.id=n.child_id "
                        + "LEFT JOIN sys_data_dict d ON d.dict_type='notice_type' AND d.dict_code=n.notice_type "
                        + "AND d.status=1 WHERE n.parent_id=? ORDER BY n.is_read, n.created_at DESC, n.id DESC LIMIT 100",
                parentId);
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>(row);
            item.put("isRead", ((Number) row.get("isRead")).intValue() == 1);
            result.add(item);
        }
        return result;
    }

    @Transactional
    public void markRead(Long parentId, Long id) {
        jdbc.update("UPDATE notification SET is_read=1, read_at=NOW() WHERE id=? AND parent_id=?",
                id, parentId);
    }

    @Transactional
    public int markAllRead(Long parentId) {
        return jdbc.update("UPDATE notification SET is_read=1, read_at=NOW() WHERE parent_id=? AND is_read=0",
                parentId);
    }

    public boolean medicationReminderEnabled() {
        return configService.boolParam("medication_reminder_enabled", true);
    }

    public int followupDays() {
        return configService.intParam("followup_reminder_days", 3, 1, 30);
    }
}
