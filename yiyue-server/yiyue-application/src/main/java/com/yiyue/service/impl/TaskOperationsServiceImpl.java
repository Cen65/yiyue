package com.yiyue.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.yiyue.auth.SessionUser;
import com.yiyue.common.BusinessException;
import com.yiyue.mapper.*;
import com.yiyue.model.entity.*;
import com.yiyue.model.resp.*;
import com.yiyue.service.TaskOperationsService;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class TaskOperationsServiceImpl implements TaskOperationsService {
  private static final int MAX_FAILURES = 3;
  private final NotificationEventMapper events;
  private final PaymentOrderMapper orders;
  private final AuditEventMapper audits;
  private final TenantMapper tenants;
  private final Clock clock;

  private void admin(SessionUser user) {
    if (!"ADMIN".equals(user.role()))
      throw new BusinessException(HttpStatus.FORBIDDEN, "仅管理员可管理任务与查询审计");
  }

  private void kind(String kind) {
    if (!List.of("NOTIFICATION", "REFUND").contains(kind))
      throw BusinessException.conflict("不支持的任务类型");
  }

  private String action(String kind, String suffix) {
    return "TASK_" + kind + "_" + suffix;
  }

  private long failures(long tenant, String kind, long id) {
    kind(kind);
    var reset =
        audits
            .selectPage(
                new Page<>(1, 1),
                Wrappers.<AuditEventDO>lambdaQuery()
                    .eq(AuditEventDO::getTenantId, tenant)
                    .eq(AuditEventDO::getTargetId, id)
                    .in(
                        AuditEventDO::getAction,
                        List.of(action(kind, "RETRY"), action(kind, "SUCCESS")))
                    .orderByDesc(AuditEventDO::getId))
            .getRecords();
    return audits.selectCount(
        Wrappers.<AuditEventDO>lambdaQuery()
            .eq(AuditEventDO::getTenantId, tenant)
            .eq(AuditEventDO::getTargetId, id)
            .eq(AuditEventDO::getAction, action(kind, "FAILED"))
            .gt(
                !reset.isEmpty(),
                AuditEventDO::getId,
                reset.isEmpty() ? 0 : reset.getFirst().getId()));
  }

  public boolean runnable(long tenant, String kind, long id) {
    return failures(tenant, kind, id) < MAX_FAILURES;
  }

  private void owned(SessionUser user, String kind, long id) {
    kind(kind);
    boolean exists =
        "NOTIFICATION".equals(kind)
            ? events.exists(
                Wrappers.<NotificationEventDO>lambdaQuery()
                    .eq(NotificationEventDO::getTenantId, user.tenantId())
                    .eq(NotificationEventDO::getId, id))
            : orders.exists(
                Wrappers.<PaymentOrderDO>lambdaQuery()
                    .eq(PaymentOrderDO::getTenantId, user.tenantId())
                    .eq(PaymentOrderDO::getId, id)
                    .in(PaymentOrderDO::getStatus, List.of("REFUND_PENDING", "REFUNDED")));
    if (!exists) throw BusinessException.missing();
  }

  public IPage<TaskResp> list(SessionUser user, String kind, int page, Long taskId) {
    admin(user);
    kind(kind);
    if ("NOTIFICATION".equals(kind))
      return events
          .selectPage(
              new Page<>(page, 20),
              Wrappers.<NotificationEventDO>lambdaQuery()
                  .eq(NotificationEventDO::getTenantId, user.tenantId())
                  .eq(taskId != null, NotificationEventDO::getId, taskId)
                  .orderByDesc(NotificationEventDO::getId))
          .convert(
              e ->
                  view(
                      user.tenantId(),
                      kind,
                      e.getId(),
                      Boolean.TRUE.equals(e.getDelivered()),
                      e.getCreatedAt()));
    return orders
        .selectPage(
            new Page<>(page, 20),
            Wrappers.<PaymentOrderDO>lambdaQuery()
                .eq(PaymentOrderDO::getTenantId, user.tenantId())
                .eq(taskId != null, PaymentOrderDO::getId, taskId)
                .in(PaymentOrderDO::getStatus, List.of("REFUND_PENDING", "REFUNDED"))
                .orderByDesc(PaymentOrderDO::getId))
        .convert(
            o ->
                view(
                    user.tenantId(),
                    kind,
                    o.getId(),
                    "REFUNDED".equals(o.getStatus()),
                    o.getCreatedAt()));
  }

  private TaskResp view(long tenant, String kind, long id, boolean done, LocalDateTime created) {
    // 完成任务的周期已结束，不再为每条完成记录读取重置事件和计数。
    if (done) return new TaskResp(id, kind, "DONE", 0, null, created);
    long count = failures(tenant, kind, id);
    return new TaskResp(
        id,
        kind,
        done ? "DONE" : count >= MAX_FAILURES ? "PAUSED" : "PENDING",
        count,
        count == 0 ? null : "执行失败，请核对任务及服务日志；不展示异常载荷",
        created);
  }

  @Transactional
  public void retry(SessionUser user, String kind, long id) {
    admin(user);
    tenants.lock(user.tenantId());
    owned(user, kind, id);
    boolean done =
        "NOTIFICATION".equals(kind)
            ? Boolean.TRUE.equals(events.selectById(id).getDelivered())
            : "REFUNDED".equals(orders.selectById(id).getStatus());
    if (done || failures(user.tenantId(), kind, id) == 0)
      throw BusinessException.conflict("仅可重试未完成的失败任务");
    record(user.tenantId(), user.id(), kind, id, "RETRY");
  }

  @Transactional
  public void failed(long tenant, long actor, String kind, long id) {
    tenants.lock(tenant);
    record(tenant, actor, kind, id, "FAILED");
  }

  @Transactional
  public void succeeded(long tenant, long actor, String kind, long id) {
    record(tenant, actor, kind, id, "SUCCESS");
  }

  private void record(long tenant, long actor, String kind, long id, String suffix) {
    kind(kind);
    var row = new AuditEventDO();
    row.setTenantId(tenant);
    row.setActorId(actor);
    row.setTargetId(id);
    row.setAction(action(kind, suffix));
    row.setCreatedAt(LocalDateTime.now(clock));
    audits.insert(row);
  }

  public IPage<com.yiyue.model.resp.AuditResp> audit(
      SessionUser user, String action, Long targetId, Long actorId, int page) {
    admin(user);
    return audits
        .selectPage(
            new Page<>(page, 20),
            Wrappers.<AuditEventDO>lambdaQuery()
                .eq(AuditEventDO::getTenantId, user.tenantId())
                .eq(action != null && !action.isBlank(), AuditEventDO::getAction, action)
                .eq(targetId != null, AuditEventDO::getTargetId, targetId)
                .eq(actorId != null, AuditEventDO::getActorId, actorId)
                .orderByDesc(AuditEventDO::getId))
        .convert(AuditResp::from);
  }

  public IPage<com.yiyue.model.resp.AuditResp> history(
      SessionUser user, String kind, long id, int page) {
    admin(user);
    owned(user, kind, id);
    return audits
        .selectPage(
            new Page<>(page, 20),
            Wrappers.<AuditEventDO>lambdaQuery()
                .eq(AuditEventDO::getTenantId, user.tenantId())
                .eq(AuditEventDO::getTargetId, id)
                .in(
                    AuditEventDO::getAction,
                    List.of(action(kind, "FAILED"), action(kind, "SUCCESS"), action(kind, "RETRY")))
                .orderByDesc(AuditEventDO::getId))
        .convert(AuditResp::from);
  }
}
