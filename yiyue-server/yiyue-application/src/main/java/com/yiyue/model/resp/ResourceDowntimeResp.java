package com.yiyue.model.resp;

import com.yiyue.model.entity.ResourceDowntimeDO;
import java.time.LocalDateTime;

public record ResourceDowntimeResp(
    Long id,
    Long resourceId,
    LocalDateTime startAt,
    LocalDateTime endAt,
    String reason,
    String status) {
  public static ResourceDowntimeResp from(ResourceDowntimeDO r) {
    return new ResourceDowntimeResp(
        r.getId(), r.getResourceId(), r.getStartAt(), r.getEndAt(), r.getReason(), r.getStatus());
  }
}
