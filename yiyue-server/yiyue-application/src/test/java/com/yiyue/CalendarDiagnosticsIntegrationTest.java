package com.yiyue;

import static org.assertj.core.api.Assertions.*;

import com.yiyue.common.BusinessException;
import com.yiyue.mapper.*;
import com.yiyue.model.entity.*;
import com.yiyue.model.req.*;
import com.yiyue.service.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CalendarDiagnosticsIntegrationTest {
  @Autowired AutowireCapableBeanFactory factory;
  @Autowired ResourceService resources;
  @Autowired DiagnosticsService diagnostics;
  @Autowired ScheduleMapper schedules;
  @Autowired ScheduleChangeService changes;
  @Autowired TenantMapper tenants;
  @Autowired TransactionTemplate tx;
  BookingIntegrationTest f;

  @BeforeEach
  void seed() {
    f = new BookingIntegrationTest();
    factory.autowireBean(f);
    f.seed();
  }

  @Test
  void downtimeBlocksReservationAndCancellationRestoresAvailability() {
    var base = schedules.selectById(f.slots.selectById(f.slotId).getScheduleId());
    var start = base.getStartAt().plusDays(3);
    var room =
        resources.save(f.admin, null, new ResourceSaveReq(f.campusId, "EQUIPMENT", "维护设备", true));
    var req = new ResourceDowntimeReq(start, start.plusHours(1), "虚构维护");
    var down = resources.addDowntime(f.admin, room.id(), req);
    assertThatThrownBy(() -> resources.addDowntime(f.admin, room.id(), req))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> resources.downtime(f.patient, room.id(), 1))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(
            () ->
                resources.addDowntime(
                    f.admin, room.id(), new ResourceDowntimeReq(start, start, "无效")))
        .isInstanceOf(BusinessException.class);
    var other = new BookingIntegrationTest();
    factory.autowireBean(other);
    other.seed();
    assertThatThrownBy(() -> resources.cancelDowntime(other.admin, room.id(), down.id()))
        .isInstanceOf(BusinessException.class);
    var schedule = new ScheduleDO();
    schedule.setId(base.getId());
    schedule.setTenantId(f.admin.tenantId());
    schedule.setCampusId(f.campusId);
    schedule.setStartAt(start);
    schedule.setEndAt(start.plusMinutes(30));
    assertThatThrownBy(() -> resources.reserve(f.admin, schedule, List.of(room.id())))
        .isInstanceOf(BusinessException.class);
    resources.cancelDowntime(f.admin, room.id(), down.id());
    resources.cancelDowntime(f.admin, room.id(), down.id());
    resources.reserve(f.admin, schedule, List.of(room.id()));
    assertThatThrownBy(() -> resources.addDowntime(f.admin, room.id(), req))
        .isInstanceOf(BusinessException.class);
    assertThat(resources.downtime(f.admin, room.id(), 1).getRecords().getFirst().status())
        .isEqualTo("CANCELLED");
  }

  @Test
  void calendarIncludesReleasedHistoryAndIsTenantScoped() {
    var base = schedules.selectById(f.slots.selectById(f.slotId).getScheduleId());
    var start = base.getStartAt().plusDays(2);
    var room = resources.save(f.admin, null, new ResourceSaveReq(f.campusId, "ROOM", "日历诊室", true));
    var s =
        f.scheduling.create(
            f.admin,
            new ScheduleCreateReq(
                f.campusId,
                f.doctorId,
                start,
                start.plusHours(1),
                30,
                1,
                null,
                0,
                List.of(room.id())));
    var day = start.toLocalDate();
    assertThat(resources.calendar(f.admin, day, day.plusDays(1), f.campusId, 1).getTotal())
        .isEqualTo(1);
    assertThat(resources.calendarSchedules(f.admin, day, day.plusDays(1), null, 1).getRecords())
        .extracting(r -> r.id())
        .containsExactly(s.getId());
    changes.create(f.admin, s.getId(), new ScheduleChangeReq("日历停诊", "STOP", null));
    assertThat(
            resources
                .calendar(f.admin, day, day.plusDays(1), null, 1)
                .getRecords()
                .getFirst()
                .status())
        .isEqualTo("RELEASED");
    assertThat(
            resources
                .calendarSchedules(f.admin, day, day.plusDays(1), null, 1)
                .getRecords()
                .getFirst()
                .status())
        .isEqualTo("STOPPED");
    var other = new BookingIntegrationTest();
    factory.autowireBean(other);
    other.seed();
    assertThat(resources.calendar(other.admin, day, day.plusDays(1), null, 1).getTotal()).isZero();
  }

  @Test
  void calendarRejectsInvalidWindowAndPatient() {
    var day = java.time.LocalDate.now();
    assertThatThrownBy(() -> resources.calendar(f.patient, day, day.plusDays(1), null, 1))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> resources.calendar(f.admin, day, day.plusDays(8), null, 1))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> resources.calendarSchedules(f.admin, day, day, null, 1))
        .isInstanceOf(BusinessException.class);
  }

  @Test
  void diagnosticsReportsPoolAndMapperIdsWithoutParameters() {
    diagnostics.snapshot(f.admin);
    var snapshot = diagnostics.snapshot(f.admin);
    assertThat(snapshot.mapperTimings())
        .extracting(t -> t.statementId())
        .contains("com.yiyue.mapper.DiagnosticsMapper.snapshot");
    assertThat(snapshot.poolTotal()).isGreaterThan(0);
    assertThat(snapshot.database().getLockWaiters()).isGreaterThanOrEqualTo(0);
    assertThat(snapshot.mapperTimings()).isNotEmpty();
    assertThat(snapshot.mapperTimings())
        .allSatisfy(
            t -> {
              assertThat(t.statementId()).startsWith("com.yiyue.mapper.");
              assertThat(t.calls()).isPositive();
              assertThat(t.meanMillis()).isGreaterThanOrEqualTo(0);
            });
    assertThatThrownBy(() -> diagnostics.snapshot(f.patient)).isInstanceOf(BusinessException.class);
  }

  @Test
  void diagnosticsObservesRealLockWaitAndSlowMapper() throws Exception {
    var locked = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    var pool = Executors.newFixedThreadPool(2);
    try {
      // 与业务使用相同机构行锁，只阻塞本测试租户，不修改数据库参数。
      var holder =
          pool.submit(
              () ->
                  tx.execute(
                      status -> {
                        tenants.lock(f.admin.tenantId());
                        locked.countDown();
                        try {
                          if (!release.await(10, TimeUnit.SECONDS))
                            throw new IllegalStateException("演练未释放锁");
                        } catch (InterruptedException e) {
                          Thread.currentThread().interrupt();
                          throw new IllegalStateException(e);
                        }
                        return null;
                      }));
      assertThat(locked.await(5, TimeUnit.SECONDS)).isTrue();
      var writer =
          pool.submit(
              () ->
                  resources.save(
                      f.admin,
                      null,
                      new ResourceSaveReq(f.campusId, "EQUIPMENT", "虚构锁等待设备", true)));
      long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
      boolean observed = false;
      while (System.nanoTime() < deadline) {
        if (diagnostics.snapshot(f.admin).database().getLockWaiters() > 0) {
          observed = true;
          break;
        }
        Thread.sleep(20);
      }
      assertThat(observed).isTrue();
      // 保持超过采样阈值，验证锁等待真实计入Mapper耗时，而非伪造统计。
      Thread.sleep(250);
      release.countDown();
      holder.get(5, TimeUnit.SECONDS);
      assertThat(writer.get(5, TimeUnit.SECONDS).id()).isPositive();
      assertThat(diagnostics.snapshot(f.admin).mapperTimings())
          .anySatisfy(
              t -> {
                assertThat(t.statementId()).isEqualTo("com.yiyue.mapper.TenantMapper.lock");
                assertThat(t.slowCalls()).isPositive();
                assertThat(t.maxMillis()).isGreaterThanOrEqualTo(200);
              });
    } finally {
      release.countDown();
      pool.shutdownNow();
    }
  }
}
