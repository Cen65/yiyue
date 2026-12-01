package com.yiyue.model.resp;

import java.time.LocalDateTime;
import java.util.List;

public record DiagnosticsResp(
    int poolActive,
    int poolIdle,
    int poolWaiting,
    int poolTotal,
    DatabaseDiagnosticsResp database,
    List<MapperTimingResp> mapperTimings,
    LocalDateTime sampledAt) {}
