package com.lazy.examsystem.organization.persistence;

import com.lazy.examsystem.organization.model.PlatformAuditEvent;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/** 保存平台变更记录，并提供跨机构的最小审计投影。 */
@Mapper
public interface PlatformAuditMapper {
  @Insert("""
      INSERT INTO platform_audit_event(id, actor_account_id, action, target_id, request_id)
      VALUES(#{id}, #{actor}, #{action}, #{target}, #{requestId})
      """)
  void insert(String id, String actor, String action, String target, String requestId);

  @Select("""
      SELECT id, org_id, actor_account_id, action, target_id, occurred_at, request_id FROM (
        SELECT id, org_id, actor_account_id, action, target_id, occurred_at, request_id FROM audit_event
        UNION ALL
        SELECT id, NULL AS org_id, actor_account_id, action, target_id, occurred_at, request_id
        FROM platform_audit_event
      ) events ORDER BY occurred_at DESC, id DESC LIMIT #{limit} OFFSET #{offset}
      """)
  List<PlatformAuditEvent> page(int limit, int offset);
}
