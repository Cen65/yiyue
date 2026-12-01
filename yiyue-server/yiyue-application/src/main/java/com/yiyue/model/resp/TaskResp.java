package com.yiyue.model.resp;

import java.time.LocalDateTime;

public record TaskResp(
    Long id,
    String kind,
    String status,
    long attempts,
    String lastError,
    LocalDateTime createdAt) {}
