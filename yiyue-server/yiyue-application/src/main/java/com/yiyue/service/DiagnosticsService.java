package com.yiyue.service;

import com.yiyue.auth.SessionUser;
import com.yiyue.model.resp.DiagnosticsResp;

public interface DiagnosticsService {
  DiagnosticsResp snapshot(SessionUser user);
}
