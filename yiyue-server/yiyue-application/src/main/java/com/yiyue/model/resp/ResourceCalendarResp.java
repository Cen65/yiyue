package com.yiyue.model.resp;

import java.time.LocalDateTime;

public record ResourceCalendarResp(
    Long id,
    Long resourceId,
    String name,
    String kind,
    Long campusId,
    Long scheduleId,
    Long doctorId,
    LocalDateTime startAt,
    LocalDateTime endAt,
    String status) {}
