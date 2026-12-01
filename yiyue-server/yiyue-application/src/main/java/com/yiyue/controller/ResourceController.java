package com.yiyue.controller;

import com.yiyue.auth.SessionUser;
import com.yiyue.model.req.*;
import com.yiyue.model.resp.*;
import com.yiyue.service.ResourceService;
import jakarta.validation.Valid;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@org.springframework.validation.annotation.Validated
@RestController
@RequiredArgsConstructor
public class ResourceController {
  private final ResourceService service;

  @GetMapping("/api/admin/resources/{resourceId}/downtime")
  public com.baomidou.mybatisplus.core.metadata.IPage<ResourceDowntimeResp> downtime(
      @AuthenticationPrincipal SessionUser u,
      @PathVariable long resourceId,
      @RequestParam(defaultValue = "1") @jakarta.validation.constraints.Min(1) int page) {
    return service.downtime(u, resourceId, page);
  }

  @PostMapping("/api/admin/resources/{resourceId}/downtime")
  public ResourceDowntimeResp addDowntime(
      @AuthenticationPrincipal SessionUser u,
      @PathVariable long resourceId,
      @Valid @RequestBody ResourceDowntimeReq req) {
    return service.addDowntime(u, resourceId, req);
  }

  @PostMapping("/api/admin/resources/{resourceId}/downtime/{id}/cancel")
  public void cancelDowntime(
      @AuthenticationPrincipal SessionUser u,
      @PathVariable long resourceId,
      @PathVariable long id) {
    service.cancelDowntime(u, resourceId, id);
  }

  @GetMapping("/api/resources")
  public List<ResourceResp> list(@AuthenticationPrincipal SessionUser u) {
    return service.list(u);
  }

  @PostMapping("/api/admin/resources")
  public ResourceResp create(
      @AuthenticationPrincipal SessionUser u, @Valid @RequestBody ResourceSaveReq r) {
    return service.save(u, null, r);
  }

  @PutMapping("/api/admin/resources/{id}")
  public ResourceResp update(
      @AuthenticationPrincipal SessionUser u,
      @PathVariable long id,
      @Valid @RequestBody ResourceSaveReq r) {
    return service.save(u, id, r);
  }

  @GetMapping("/api/schedules/{id}/resources")
  public List<ResourceResp> assigned(
      @AuthenticationPrincipal SessionUser u, @PathVariable long id) {
    return service.assigned(u, id);
  }

  @GetMapping("/api/admin/resource-calendar")
  public com.baomidou.mybatisplus.core.metadata.IPage<ResourceCalendarResp> calendar(
      @AuthenticationPrincipal SessionUser user,
      @RequestParam java.time.LocalDate from,
      @RequestParam java.time.LocalDate to,
      @RequestParam(required = false) Long campusId,
      @RequestParam(defaultValue = "1") @jakarta.validation.constraints.Min(1) int page) {
    return service.calendar(user, from, to, campusId, page);
  }

  @GetMapping("/api/admin/schedule-calendar")
  public com.baomidou.mybatisplus.core.metadata.IPage<ScheduleResp> calendarSchedules(
      @AuthenticationPrincipal SessionUser user,
      @RequestParam java.time.LocalDate from,
      @RequestParam java.time.LocalDate to,
      @RequestParam(required = false) Long campusId,
      @RequestParam(defaultValue = "1") @jakarta.validation.constraints.Min(1) int page) {
    return service.calendarSchedules(user, from, to, campusId, page);
  }
}
