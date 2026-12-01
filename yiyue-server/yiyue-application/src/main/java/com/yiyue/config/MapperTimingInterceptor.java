package com.yiyue.config;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.apache.ibatis.cache.CacheKey;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.plugin.*;
import org.apache.ibatis.session.ResultHandler;
import org.apache.ibatis.session.RowBounds;
import org.springframework.stereotype.Component;

@Component
@Intercepts({
  @Signature(
      type = Executor.class,
      method = "query",
      args = {MappedStatement.class, Object.class, RowBounds.class, ResultHandler.class}),
  @Signature(
      type = Executor.class,
      method = "query",
      args = {
        MappedStatement.class,
        Object.class,
        RowBounds.class,
        ResultHandler.class,
        CacheKey.class,
        BoundSql.class
      }),
  @Signature(
      type = Executor.class,
      method = "update",
      args = {MappedStatement.class, Object.class})
})
public class MapperTimingInterceptor implements Interceptor {
  private static final long SLOW_NANOS = 200_000_000L;
  private final ConcurrentHashMap<String, Counter> counters = new ConcurrentHashMap<>();
  private final ThreadLocal<Boolean> measuring = new ThreadLocal<>();

  private static class Counter {
    final LongAdder calls = new LongAdder(),
        failures = new LongAdder(),
        slow = new LongAdder(),
        nanos = new LongAdder();
    final AtomicLong max = new AtomicLong();
  }

  @Override
  public Object intercept(Invocation invocation) throws Throwable {
    // MP分页插件会转调六参数查询；两种入口均覆盖，嵌套转调只计一次。
    if (Boolean.TRUE.equals(measuring.get())) return invocation.proceed();
    measuring.set(true);
    var statement = (MappedStatement) invocation.getArgs()[0];
    long start = System.nanoTime();
    boolean failed = true;
    try {
      var result = invocation.proceed();
      failed = false;
      return result;
    } finally {
      measuring.remove();
      long elapsed = System.nanoTime() - start;
      // 只统计稳定的Mapper方法ID，绝不缓存或记录SQL、参数、查询结果。
      var counter = counters.computeIfAbsent(statement.getId(), id -> new Counter());
      counter.calls.increment();
      counter.nanos.add(elapsed);
      if (failed) counter.failures.increment();
      if (elapsed >= SLOW_NANOS) counter.slow.increment();
      counter.max.accumulateAndGet(elapsed, Math::max);
    }
  }

  public List<com.yiyue.model.resp.MapperTimingResp> snapshot() {
    return counters.entrySet().stream()
        .map(
            e -> {
              var c = e.getValue();
              long calls = c.calls.sum();
              return new com.yiyue.model.resp.MapperTimingResp(
                  e.getKey(),
                  calls,
                  c.failures.sum(),
                  c.slow.sum(),
                  calls == 0 ? 0 : c.nanos.sum() / 1_000_000.0 / calls,
                  c.max.get() / 1_000_000.0);
            })
        .sorted(
            Comparator.comparingDouble(com.yiyue.model.resp.MapperTimingResp::maxMillis).reversed())
        .limit(50)
        .toList();
  }
}
