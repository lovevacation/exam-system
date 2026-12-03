package com.lazy.examsystem.organization.model;

import java.time.LocalDateTime;

/** 平台审计列表中的操作坐标。平台级变更没有机构编号。 */
public record PlatformAuditEvent(
    String id, String orgId, String actorAccountId, String action,
    String targetId, LocalDateTime occurredAt, String requestId) {}
