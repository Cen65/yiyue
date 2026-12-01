package com.yiyue.service;

import com.yiyue.auth.SessionUser;
import com.yiyue.model.entity.ScheduleDO;
import com.yiyue.model.req.ResourceSaveReq;
import com.yiyue.model.resp.ResourceResp;
import java.util.*;

public interface ResourceService {
  com.baomidou.mybatisplus.core.metadata.IPage<com.yiyue.model.resp.ResourceDowntimeResp> downtime(
      SessionUser u, long resourceId, int page);

  com.yiyue.model.resp.ResourceDowntimeResp addDowntime(
      SessionUser u, long resourceId, com.yiyue.model.req.ResourceDowntimeReq req);

  void cancelDowntime(SessionUser u, long resourceId, long id);

  List<ResourceResp> list(SessionUser u);

  ResourceResp save(SessionUser u, Long id, ResourceSaveReq r);

  void reserve(SessionUser u, ScheduleDO schedule, List<Long> ids);

  void release(long tenant, long schedule);

  List<Long> ids(long tenant, long schedule);

  List<ResourceResp> assigned(SessionUser u, long schedule);

  com.baomidou.mybatisplus.core.metadata.IPage<com.yiyue.model.resp.ResourceCalendarResp> calendar(
      SessionUser user, java.time.LocalDate from, java.time.LocalDate to, Long campusId, int page);

  com.baomidou.mybatisplus.core.metadata.IPage<com.yiyue.model.resp.ScheduleResp> calendarSchedules(
      SessionUser user, java.time.LocalDate from, java.time.LocalDate to, Long campusId, int page);
}
