package com.yiyue.model.resp;

public record MapperTimingResp(
    String statementId,
    long calls,
    long failures,
    long slowCalls,
    double meanMillis,
    double maxMillis) {}
