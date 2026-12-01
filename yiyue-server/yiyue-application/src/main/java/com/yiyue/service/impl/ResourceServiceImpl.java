package com.yiyue.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.yiyue.auth.SessionUser;
import com.yiyue.common.BusinessException;
import com.yiyue.mapper.*;
import com.yiyue.model.entity.*;
import com.yiyue.model.req.*;
import com.yiyue.model.resp.*;
import com.yiyue.service.ResourceService;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ResourceServiceImpl implements ResourceService {
  private final ResourceDowntimeMapper downtimes;
  private final ClinicResourceMapper resources;
  private final ScheduleResourceMapper reservations;
  private final TenantMapper tenants;
  private final CampusMapper campuses;
  private final ScheduleMapper schedules;
  private final AuditEventMapper audits;
  private final Clock clock;

  private void requireResourceAdmin(SessionUser u, long resourceId) {
    if (!"ADMIN".equals(u.role()))
      throw new BusinessException(HttpStatus.FORBIDDEN, "仅管理员可维护不可用时段");
    if (!resources.exists(
        Wrappers.<ClinicResourceDO>lambdaQuery()
            .eq(ClinicResourceDO::getTenantId, u.tenantId())
            .eq(ClinicResourceDO::getId, resourceId))) throw BusinessException.missing();
  }

  public com.baomidou.mybatisplus.core.metadata.IPage<ResourceDowntimeResp> downtime(
      SessionUser u, long resourceId, int page) {
    requireResourceAdmin(u, resourceId);
    return downtimes
        .selectPage(
            new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(page, 20),
            Wrappers.<ResourceDowntimeDO>lambdaQuery()
                .eq(ResourceDowntimeDO::getTenantId, u.tenantId())
                .eq(ResourceDowntimeDO::getResourceId, resourceId)
                .orderByDesc(ResourceDowntimeDO::getStartAt)
                .orderByDesc(ResourceDowntimeDO::getId))
        .convert(ResourceDowntimeResp::from);
  }

  private boolean unavailable(
      SessionUser u, long resourceId, LocalDateTime start, LocalDateTime end) {
    return downtimes.exists(
        Wrappers.<ResourceDowntimeDO>lambdaQuery()
            .eq(ResourceDowntimeDO::getTenantId, u.tenantId())
            .eq(ResourceDowntimeDO::getResourceId, resourceId)
            .eq(ResourceDowntimeDO::getStatus, "ACTIVE")
            .lt(ResourceDowntimeDO::getStartAt, end)
            .gt(ResourceDowntimeDO::getEndAt, start));
  }

  @Transactional
  public ResourceDowntimeResp addDowntime(SessionUser u, long resourceId, ResourceDowntimeReq req) {
    requireResourceAdmin(u, resourceId);
    // 与排班发布共用机构锁，已有占用必须先通过停诊处理。
    tenants.lock(u.tenantId());
    if (req.startAt() == null
        || req.endAt() == null
        || !req.endAt().isAfter(req.startAt())
        || !req.startAt().isAfter(LocalDateTime.now(clock))
        || req.reason() == null
        || req.reason().isBlank()
        || req.reason().length() > 200)
      throw BusinessException.conflict("不可用时段须在未来、结束晚于开始，并填写200字内原因");
    if (reservations.exists(
        Wrappers.<ScheduleResourceDO>lambdaQuery()
            .eq(ScheduleResourceDO::getTenantId, u.tenantId())
            .eq(ScheduleResourceDO::getResourceId, resourceId)
            .eq(ScheduleResourceDO::getStatus, "ACTIVE")
            .lt(ScheduleResourceDO::getStartAt, req.endAt())
            .gt(ScheduleResourceDO::getEndAt, req.startAt())))
      throw BusinessException.conflict("该时段已有排班，请先处理停诊");
    if (unavailable(u, resourceId, req.startAt(), req.endAt()))
      throw BusinessException.conflict("不可用时段重叠");
    var row = new ResourceDowntimeDO();
    row.setTenantId(u.tenantId());
    row.setResourceId(resourceId);
    row.setStartAt(req.startAt());
    row.setEndAt(req.endAt());
    row.setReason(req.reason().strip());
    row.setStatus("ACTIVE");
    downtimes.insert(row);
    downtimeAudit(u, row.getId(), "RESOURCE_DOWNTIME_ADD");
    return ResourceDowntimeResp.from(row);
  }

  @Transactional
  public void cancelDowntime(SessionUser u, long resourceId, long id) {
    requireResourceAdmin(u, resourceId);
    tenants.lock(u.tenantId());
    var row =
        downtimes.selectOne(
            Wrappers.<ResourceDowntimeDO>lambdaQuery()
                .eq(ResourceDowntimeDO::getTenantId, u.tenantId())
                .eq(ResourceDowntimeDO::getResourceId, resourceId)
                .eq(ResourceDowntimeDO::getId, id));
    if (row == null) throw BusinessException.missing();
    if ("CANCELLED".equals(row.getStatus())) return;
    row.setStatus("CANCELLED");
    downtimes.updateById(row);
    downtimeAudit(u, id, "RESOURCE_DOWNTIME_CANCEL");
  }

  private void downtimeAudit(SessionUser u, long id, String action) {
    var event = new AuditEventDO();
    event.setTenantId(u.tenantId());
    event.setActorId(u.id());
    event.setTargetId(id);
    event.setAction(action);
    event.setCreatedAt(LocalDateTime.now(clock));
    audits.insert(event);
  }

  public List<ResourceResp> list(SessionUser u) {
    return resources
        .selectList(
            Wrappers.<ClinicResourceDO>lambdaQuery()
                .eq(ClinicResourceDO::getTenantId, u.tenantId())
                .orderByAsc(ClinicResourceDO::getId))
        .stream()
        .map(ResourceResp::from)
        .toList();
  }

  @Transactional
  public ResourceResp save(SessionUser u, Long id, ResourceSaveReq r) {
    if (!"ADMIN".equals(u.role())) throw new BusinessException(HttpStatus.FORBIDDEN, "仅管理员可维护资源");
    tenants.lock(u.tenantId());
    if (!List.of("ROOM", "EQUIPMENT").contains(r.kind()) || r.name().isBlank())
      throw BusinessException.conflict("资源类型或名称无效");
    if (!campuses.exists(
        Wrappers.<CampusDO>lambdaQuery()
            .eq(CampusDO::getTenantId, u.tenantId())
            .eq(CampusDO::getId, r.campusId())
            .eq(CampusDO::getEnabled, true))) throw BusinessException.conflict("院区不存在或已停用");
    var resource =
        id == null
            ? new ClinicResourceDO()
            : resources.selectOne(
                Wrappers.<ClinicResourceDO>lambdaQuery()
                    .eq(ClinicResourceDO::getTenantId, u.tenantId())
                    .eq(ClinicResourceDO::getId, id));
    if (resource == null) throw BusinessException.missing();
    // 有未来或正在进行的占用时不改变档案语义，防止排班引用失真。
    if (id != null
        && reservations.exists(
            Wrappers.<ScheduleResourceDO>lambdaQuery()
                .eq(ScheduleResourceDO::getTenantId, u.tenantId())
                .eq(ScheduleResourceDO::getResourceId, id)
                .eq(ScheduleResourceDO::getStatus, "ACTIVE")
                .gt(ScheduleResourceDO::getEndAt, LocalDateTime.now(clock))))
      throw BusinessException.conflict("资源有有效排班占用，请先处理排班");
    resource.setTenantId(u.tenantId());
    resource.setCampusId(r.campusId());
    resource.setKind(r.kind());
    resource.setName(r.name().strip());
    resource.setEnabled(r.enabled());
    if (id == null) resources.insert(resource);
    else resources.updateById(resource);
    var audit = new AuditEventDO();
    audit.setTenantId(u.tenantId());
    audit.setActorId(u.id());
    audit.setAction("RESOURCE_SAVE");
    audit.setTargetId(resource.getId());
    audit.setCreatedAt(LocalDateTime.now(clock));
    audits.insert(audit);
    return ResourceResp.from(resource);
  }

  @Transactional
  public void reserve(SessionUser u, ScheduleDO schedule, List<Long> ids) {
    tenants.lock(u.tenantId());
    if (ids == null || ids.isEmpty()) return;
    if (ids.size() > 20
        || ids.stream().anyMatch(Objects::isNull)
        || new HashSet<>(ids).size() != ids.size())
      throw BusinessException.conflict("资源最多20个且不能重复");
    // 所有写入共用机构锁；按ID排序，医生校验及资源占用处于原排班事务内。
    for (var id : ids.stream().sorted().toList()) {
      var resource =
          resources.selectOne(
              Wrappers.<ClinicResourceDO>lambdaQuery()
                  .eq(ClinicResourceDO::getTenantId, u.tenantId())
                  .eq(ClinicResourceDO::getId, id)
                  .eq(ClinicResourceDO::getCampusId, schedule.getCampusId())
                  .eq(ClinicResourceDO::getEnabled, true));
      if (resource == null) throw BusinessException.conflict("资源不存在、已停用或不属于该院区");
      // 同一事务内校验不可用区间，防止并发发布绕过维护窗口。
      if (unavailable(u, id, schedule.getStartAt(), schedule.getEndAt()))
        throw BusinessException.conflict("资源处于不可用时段：" + resource.getName());
      if (reservations.exists(
          Wrappers.<ScheduleResourceDO>lambdaQuery()
              .eq(ScheduleResourceDO::getTenantId, u.tenantId())
              .eq(ScheduleResourceDO::getResourceId, id)
              .eq(ScheduleResourceDO::getStatus, "ACTIVE")
              .lt(ScheduleResourceDO::getStartAt, schedule.getEndAt())
              .gt(ScheduleResourceDO::getEndAt, schedule.getStartAt())))
        throw BusinessException.conflict("资源已被其他排班占用：" + resource.getName());
      var row = new ScheduleResourceDO();
      row.setTenantId(u.tenantId());
      row.setResourceId(id);
      row.setScheduleId(schedule.getId());
      row.setStartAt(schedule.getStartAt());
      row.setEndAt(schedule.getEndAt());
      row.setStatus("ACTIVE");
      reservations.insert(row);
    }
  }

  @Transactional
  public void release(long tenant, long schedule) {
    tenants.lock(tenant);
    reservations.update(
        Wrappers.<ScheduleResourceDO>lambdaUpdate()
            .eq(ScheduleResourceDO::getTenantId, tenant)
            .eq(ScheduleResourceDO::getScheduleId, schedule)
            .eq(ScheduleResourceDO::getStatus, "ACTIVE")
            .set(ScheduleResourceDO::getStatus, "RELEASED"));
  }

  public List<Long> ids(long tenant, long schedule) {
    return reservations
        .selectList(
            Wrappers.<ScheduleResourceDO>lambdaQuery()
                .eq(ScheduleResourceDO::getTenantId, tenant)
                .eq(ScheduleResourceDO::getScheduleId, schedule)
                .orderByAsc(ScheduleResourceDO::getResourceId))
        .stream()
        .map(ScheduleResourceDO::getResourceId)
        .toList();
  }

  public List<ResourceResp> assigned(SessionUser u, long schedule) {
    if (!schedules.exists(
        Wrappers.<ScheduleDO>lambdaQuery()
            .eq(ScheduleDO::getTenantId, u.tenantId())
            .eq(ScheduleDO::getId, schedule))) throw BusinessException.missing();
    var ids = ids(u.tenantId(), schedule);
    if (ids.isEmpty()) return List.of();
    return resources
        .selectList(
            Wrappers.<ClinicResourceDO>lambdaQuery()
                .eq(ClinicResourceDO::getTenantId, u.tenantId())
                .in(ClinicResourceDO::getId, ids))
        .stream()
        .map(ResourceResp::from)
        .toList();
  }

  private void calendarRange(SessionUser user, LocalDate from, LocalDate to) {
    if (!"ADMIN".equals(user.role()))
      throw new BusinessException(HttpStatus.FORBIDDEN, "仅管理员可查询调度日历");
    if (from == null || to == null || !to.isAfter(from) || to.isAfter(from.plusDays(7)))
      throw BusinessException.conflict("日历查询需为1至7天半开区间");
  }

  public com.baomidou.mybatisplus.core.metadata.IPage<ScheduleResp> calendarSchedules(
      SessionUser user, LocalDate from, LocalDate to, Long campusId, int page) {
    calendarRange(user, from, to);
    return schedules
        .selectPage(
            new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(page, 20),
            Wrappers.<ScheduleDO>lambdaQuery()
                .eq(ScheduleDO::getTenantId, user.tenantId())
                .eq(campusId != null, ScheduleDO::getCampusId, campusId)
                .lt(ScheduleDO::getStartAt, to.atStartOfDay())
                .gt(ScheduleDO::getEndAt, from.atStartOfDay())
                .orderByAsc(ScheduleDO::getStartAt)
                .orderByAsc(ScheduleDO::getId))
        .convert(ScheduleResp::from);
  }

  public com.baomidou.mybatisplus.core.metadata.IPage<ResourceCalendarResp> calendar(
      SessionUser user, LocalDate from, LocalDate to, Long campusId, int page) {
    calendarRange(user, from, to);
    var allowed =
        resources.selectList(
            Wrappers.<ClinicResourceDO>lambdaQuery()
                .eq(ClinicResourceDO::getTenantId, user.tenantId())
                .eq(campusId != null, ClinicResourceDO::getCampusId, campusId));
    if (allowed.isEmpty())
      return new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(page, 20, 0);
    var byId =
        allowed.stream()
            .collect(java.util.stream.Collectors.toMap(ClinicResourceDO::getId, r -> r));
    var result =
        reservations.selectPage(
            new com.baomidou.mybatisplus.extension.plugins.pagination.Page<ScheduleResourceDO>(
                page, 20),
            Wrappers.<ScheduleResourceDO>lambdaQuery()
                .eq(ScheduleResourceDO::getTenantId, user.tenantId())
                .in(ScheduleResourceDO::getResourceId, byId.keySet())
                .lt(ScheduleResourceDO::getStartAt, to.atStartOfDay())
                .gt(ScheduleResourceDO::getEndAt, from.atStartOfDay())
                .orderByAsc(ScheduleResourceDO::getStartAt)
                .orderByAsc(ScheduleResourceDO::getId));
    var scheduleIds =
        result.getRecords().stream().map(ScheduleResourceDO::getScheduleId).distinct().toList();
    var bySchedule = new java.util.HashMap<Long, ScheduleDO>();
    if (!scheduleIds.isEmpty())
      for (var schedule :
          schedules.selectList(
              Wrappers.<ScheduleDO>lambdaQuery()
                  .eq(ScheduleDO::getTenantId, user.tenantId())
                  .in(ScheduleDO::getId, scheduleIds))) bySchedule.put(schedule.getId(), schedule);
    return result.convert(
        row -> {
          var resource = byId.get(row.getResourceId());
          var schedule = bySchedule.get(row.getScheduleId());
          return new ResourceCalendarResp(
              row.getId(),
              resource.getId(),
              resource.getName(),
              resource.getKind(),
              resource.getCampusId(),
              row.getScheduleId(),
              schedule.getDoctorId(),
              row.getStartAt(),
              row.getEndAt(),
              row.getStatus());
        });
  }
}
