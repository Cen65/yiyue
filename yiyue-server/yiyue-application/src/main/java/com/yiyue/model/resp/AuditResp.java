package com.yiyue.model.resp;

import com.yiyue.model.entity.AuditEventDO;
import java.time.LocalDateTime;

public record AuditResp(
    Long id, Long actorId, String action, Long targetId, LocalDateTime createdAt) {
  public static AuditResp from(AuditEventDO e) {
    return new AuditResp(
        e.getId(), e.getActorId(), e.getAction(), e.getTargetId(), e.getCreatedAt());
  }
}
