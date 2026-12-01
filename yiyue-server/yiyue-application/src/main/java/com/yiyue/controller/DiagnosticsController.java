package com.yiyue.controller;

import com.yiyue.auth.SessionUser;
import com.yiyue.model.resp.DiagnosticsResp;
import com.yiyue.service.DiagnosticsService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class DiagnosticsController {
  private final DiagnosticsService service;

  @GetMapping("/api/admin/diagnostics")
  public DiagnosticsResp snapshot(@AuthenticationPrincipal SessionUser user) {
    return service.snapshot(user);
  }
}
