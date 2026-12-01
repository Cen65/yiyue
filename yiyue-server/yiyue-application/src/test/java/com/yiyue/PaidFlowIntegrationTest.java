package com.yiyue;

import static org.assertj.core.api.Assertions.*;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.yiyue.auth.SessionUser;
import com.yiyue.common.BusinessException;
import com.yiyue.mapper.*;
import com.yiyue.model.entity.*;
import com.yiyue.model.req.*;
import com.yiyue.service.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PaidFlowIntegrationTest {
  @Autowired AutowireCapableBeanFactory factory;
  @Autowired PaymentService payments;
  @Autowired WaitlistService waitlist;
  @Autowired ScheduleChangeService changes;
  @Autowired PaymentOrderMapper orders;
  @Autowired WaitlistEntryMapper entries;
  @Autowired ScheduleMapper schedules;
  BookingIntegrationTest f;
  SessionUser next;
  Long appointmentId;
  long scheduleId;

  @BeforeEach
  void seed() {
    f = new BookingIntegrationTest();
    factory.autowireBean(f);
    f.seed();
    next = f.user("next", "PATIENT");
    scheduleId = f.slots.selectById(f.slotId).getScheduleId();
    schedules.update(
        Wrappers.<ScheduleDO>lambdaUpdate()
            .eq(ScheduleDO::getId, scheduleId)
            .set(ScheduleDO::getFeeCents, 2000));
    var o = payments.create(f.patient, new PaymentCreateReq(f.slotId, null, "original"));
    appointmentId = payments.mockPay(f.patient, o.id()).appointmentId();
  }

  private long offer() {
    var entry = waitlist.join(next, f.slotId, null);
    f.booking.cancel(f.patient, appointmentId);
    return entry.getId();
  }

  private com.yiyue.model.resp.ChangeItemResp change() {
    var original = schedules.selectById(scheduleId);
    var doctor = new DoctorDO();
    doctor.setTenantId(f.tenantId);
    doctor.setDepartmentId(original.getDepartmentId());
    doctor.setName("虚构替诊");
    doctor.setTitle("测试");
    doctor.setSpecialty("演示");
    f.doctors.insert(doctor);
    var job =
        changes.create(
            f.admin, scheduleId, new ScheduleChangeReq("调整", "SUBSTITUTE", doctor.getId()));
    changes.process(f.admin, job.id());
    return changes.mine(f.patient).getFirst();
  }

  private long targetSlot(com.yiyue.model.resp.ChangeItemResp item) {
    return f.slots
        .selectList(
            Wrappers.<SlotDO>lambdaQuery().eq(SlotDO::getScheduleId, item.targetScheduleId()))
        .getFirst()
        .getId();
  }

  @Test
  void paidWaitlistTransfersCapacityOnce() {
    long id = offer();
    var expires = entries.selectById(id).getExpiresAt();
    var order = payments.fromWaitlist(next, id);
    assertThat(order.expiresAt()).isEqualTo(expires);
    assertThat(payments.fromWaitlist(next, id).id()).isEqualTo(order.id());
    assertThat(f.slots.selectById(f.slotId).getReserved()).isEqualTo(1);
    assertThat(waitlist.join(next, f.slotId, null).getId()).isEqualTo(id);
    assertThatThrownBy(() -> waitlist.accept(next, id)).isInstanceOf(BusinessException.class);
    var paid = payments.mockPay(next, order.id());
    assertThat(entries.selectById(id).getStatus()).isEqualTo("ACCEPTED");
    assertThat(entries.selectById(id).getAppointmentId()).isEqualTo(paid.appointmentId());
    assertThat(f.slots.selectById(f.slotId).getReserved()).isEqualTo(1);
  }

  @Test
  void expiredWaitlistPaymentPromotesNextAndLatePaymentCannotSteal() {
    var first = waitlist.join(next, f.slotId, null);
    var last = f.user("last", "PATIENT");
    var second = waitlist.join(last, f.slotId, null);
    f.booking.cancel(f.patient, appointmentId);
    var order = payments.fromWaitlist(next, first.getId());
    orders.update(
        Wrappers.<PaymentOrderDO>lambdaUpdate()
            .eq(PaymentOrderDO::getId, order.id())
            .set(PaymentOrderDO::getExpiresAt, java.time.LocalDateTime.now().minusDays(1)));
    payments.poll();
    assertThat(entries.selectById(first.getId()).getStatus()).isEqualTo("CLOSED");
    assertThat(entries.selectById(second.getId()).getStatus()).isEqualTo("OFFERED");
    assertThat(payments.mockPay(next, order.id()).status()).isEqualTo("REFUND_PENDING");
    payments.poll();
    assertThat(f.slots.selectById(f.slotId).getReserved()).isEqualTo(1);
  }

  @Test
  void paidChangeCreatesLinkedAppointmentAndEnforcesOwner() {
    var item = change();
    long slot = targetSlot(item);
    assertThatThrownBy(() -> payments.fromChange(next, item.id(), slot))
        .isInstanceOf(BusinessException.class);
    var order = payments.fromChange(f.patient, item.id(), slot);
    assertThat(payments.fromChange(f.patient, item.id(), slot).id()).isEqualTo(order.id());
    assertThat(changes.mine(f.patient).getFirst().decision()).isEqualTo("PAYMENT_PENDING");
    var paid = payments.mockPay(f.patient, order.id());
    assertThat(changes.mine(f.patient).getFirst().newAppointmentId())
        .isEqualTo(paid.appointmentId());
    assertThat(changes.mine(f.patient).getFirst().decision()).isEqualTo("ACCEPTED");
  }

  @Test
  void closedChangeCanRetryAndOldPaymentCannotOverwrite() {
    var item = change();
    long slot = targetSlot(item);
    var old = payments.fromChange(f.patient, item.id(), slot);
    payments.cancel(f.patient, old.id());
    assertThat(changes.mine(f.patient).getFirst().paymentOrderId()).isNull();
    var retry = payments.fromChange(f.patient, item.id(), slot);
    payments.mockPay(f.patient, old.id());
    assertThat(changes.mine(f.patient).getFirst().paymentOrderId()).isEqualTo(retry.id());
    assertThat(changes.mine(f.patient).getFirst().decision()).isEqualTo("PAYMENT_PENDING");
    assertThat(f.slots.selectById(slot).getReserved()).isEqualTo(1);
  }

  @Test
  void fullTargetRollsBackChangeDecision() {
    var item = change();
    long slot = targetSlot(item);
    payments.create(next, new PaymentCreateReq(slot, null, "fill"));
    assertThatThrownBy(() -> payments.fromChange(f.patient, item.id(), slot))
        .isInstanceOf(BusinessException.class);
    assertThat(changes.mine(f.patient).getFirst().decision()).isEqualTo("PENDING");
  }

  @Test
  void stoppedTargetClosesLinkedWaitlistOrder() {
    long id = offer();
    var order = payments.fromWaitlist(next, id);
    changes.create(f.admin, scheduleId, new ScheduleChangeReq("再次停诊", "STOP", null));
    assertThat(orders.selectById(order.id()).getStatus()).isEqualTo("CLOSED");
    assertThat(entries.selectById(id).getStatus()).isEqualTo("CLOSED");
    assertThat(f.slots.selectById(f.slotId).getReserved()).isZero();
  }

  @Test
  void concurrentPaymentCreationReturnsSameOrder() throws Exception {
    long id = offer();
    try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
      var latch = new java.util.concurrent.CountDownLatch(1);
      var a =
          pool.submit(
              () -> {
                latch.await();
                return payments.fromWaitlist(next, id);
              });
      var b =
          pool.submit(
              () -> {
                latch.await();
                return payments.fromWaitlist(next, id);
              });
      latch.countDown();
      assertThat(a.get().id()).isEqualTo(b.get().id());
    }
    assertThat(f.slots.selectById(f.slotId).getReserved()).isEqualTo(1);
  }

  @Test
  void normalOrderCannotBypassOwnOfferedReservation() {
    long id = offer();
    assertThatThrownBy(() -> payments.create(next, new PaymentCreateReq(f.slotId, null, "bypass")))
        .isInstanceOf(BusinessException.class)
        .hasMessageContaining("候补确认入口");
    var order = payments.fromWaitlist(next, id);
    assertThatThrownBy(() -> waitlist.cancel(next, id)).isInstanceOf(BusinessException.class);
    payments.cancel(next, order.id());
    assertThat(f.slots.selectById(f.slotId).getReserved()).isZero();
  }
}
