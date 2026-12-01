package com.yiyue.service.impl;

import com.yiyue.auth.SessionUser;
import com.yiyue.common.BusinessException;
import com.yiyue.config.MapperTimingInterceptor;
import com.yiyue.mapper.DiagnosticsMapper;
import com.yiyue.model.resp.DiagnosticsResp;
import com.yiyue.service.DiagnosticsService;
import com.zaxxer.hikari.HikariDataSource;
import java.time.*;
import javax.sql.DataSource;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class DiagnosticsServiceImpl implements DiagnosticsService {
  private final DataSource dataSource;
  private final DiagnosticsMapper mapper;
  private final MapperTimingInterceptor timing;
  private final Clock clock;

  public DiagnosticsResp snapshot(SessionUser user) {
    if (!"ADMIN".equals(user.role()))
      throw new BusinessException(HttpStatus.FORBIDDEN, "仅管理员可查看运行诊断");
    try {
      var database = mapper.snapshot();
      var pool = dataSource.unwrap(HikariDataSource.class).getHikariPoolMXBean();
      if (pool == null) throw new IllegalStateException();
      return new DiagnosticsResp(
          pool.getActiveConnections(),
          pool.getIdleConnections(),
          pool.getThreadsAwaitingConnection(),
          pool.getTotalConnections(),
          database,
          timing.snapshot(),
          LocalDateTime.now(clock));
    } catch (Exception ex) {
      throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "运行诊断暂时不可用");
    }
  }
}
