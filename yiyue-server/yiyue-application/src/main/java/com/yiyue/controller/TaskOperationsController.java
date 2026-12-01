package com.yiyue.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.yiyue.auth.SessionUser;
import com.yiyue.model.resp.TaskResp;
import com.yiyue.service.TaskOperationsService;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin")
@Validated
@RequiredArgsConstructor
public class TaskOperationsController {
  private final TaskOperationsService service;

  @GetMapping("/tasks")
  public IPage<TaskResp> list(
      @AuthenticationPrincipal SessionUser user,
      @RequestParam String kind,
      @RequestParam(required = false) @Positive Long taskId,
      @RequestParam(defaultValue = "1") @Min(1) @Max(100000) int page) {
    return service.list(user, kind, page, taskId);
  }

  @PostMapping("/tasks/{kind}/{id}/retry")
  public void retry(
      @AuthenticationPrincipal SessionUser user, @PathVariable String kind, @PathVariable long id) {
    service.retry(user, kind, id);
  }

  @GetMapping("/tasks/{kind}/{id}/history")
  public IPage<com.yiyue.model.resp.AuditResp> history(
      @AuthenticationPrincipal SessionUser user,
      @PathVariable String kind,
      @PathVariable long id,
      @RequestParam(defaultValue = "1") @Min(1) @Max(100000) int page) {
    return service.history(user, kind, id, page);
  }

  @GetMapping("/audit-events")
  public IPage<com.yiyue.model.resp.AuditResp> audit(
      @AuthenticationPrincipal SessionUser user,
      @RequestParam(required = false) @Size(max = 80) String action,
      @RequestParam(required = false) @Positive Long targetId,
      @RequestParam(required = false) @Positive Long actorId,
      @RequestParam(defaultValue = "1") @Min(1) @Max(100000) int page) {
    return service.audit(user, action, targetId, actorId, page);
  }
}
