package com.yiyue.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.yiyue.auth.SessionUser;
import com.yiyue.model.resp.TaskResp;

public interface TaskOperationsService {
  IPage<TaskResp> list(SessionUser user, String kind, int page, Long taskId);

  default IPage<TaskResp> list(SessionUser user, String kind, int page) {
    return list(user, kind, page, null);
  }

  IPage<com.yiyue.model.resp.AuditResp> audit(
      SessionUser user, String action, Long targetId, Long actorId, int page);

  IPage<com.yiyue.model.resp.AuditResp> history(SessionUser user, String kind, long id, int page);

  void retry(SessionUser user, String kind, long id);

  boolean runnable(long tenant, String kind, long id);

  void failed(long tenant, long actor, String kind, long id);

  void succeeded(long tenant, long actor, String kind, long id);
}
