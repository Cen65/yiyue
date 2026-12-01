package com.yiyue;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TaskOperationsIntegrationTest {
  @Autowired AutowireCapableBeanFactory factory;
  @Autowired TaskOperationsService tasks;
  @Autowired WaitlistService waitlist;
  @Autowired PaymentService payments;
  @Autowired NotificationEventMapper events;
  @Autowired PaymentOrderMapper orders;
  @Autowired ScheduleMapper schedules;
  @MockitoSpyBean InboxMessageMapper messages;
  @MockitoSpyBean MockPaymentReceiptMapper receipts;
  BookingIntegrationTest f;

  @BeforeEach
  void seed() {
    f = new BookingIntegrationTest();
    factory.autowireBean(f);
    f.seed();
  }

  private NotificationEventDO event() {
    var n = new NotificationEventDO();
    n.setTenantId(f.tenantId);
    n.setUserId(f.patient.id());
    n.setEventKey(UUID.randomUUID().toString());
    n.setMessage("虚构任务通知");
    n.setDelivered(false);
    n.setCreatedAt(java.time.LocalDateTime.now());
    events.insert(n);
    return n;
  }

  @Test
  void failedNotificationPausesAndManualRetryRecovers() {
    var e = event();
    doThrow(new IllegalStateException("模拟投递异常"))
        .when(messages)
        .insert(
            org.mockito.ArgumentMatchers.<InboxMessageDO>argThat(
                m -> m != null && m.getEventId().equals(e.getId())));
    for (int i = 0; i < 4; i++) waitlist.poll();
    var row = tasks.list(f.admin, "NOTIFICATION", 1).getRecords().getFirst();
    assertThat(row.status()).isEqualTo("PAUSED");
    assertThat(row.attempts()).isEqualTo(3);
    assertThat(events.selectById(e.getId()).getDelivered()).isFalse();
    assertThat(
            messages.selectCount(
                Wrappers.<InboxMessageDO>lambdaQuery().eq(InboxMessageDO::getEventId, e.getId())))
        .isZero();
    tasks.retry(f.admin, "NOTIFICATION", e.getId());
    reset(messages);
    waitlist.poll();
    assertThat(events.selectById(e.getId()).getDelivered()).isTrue();
    assertThat(tasks.history(f.admin, "NOTIFICATION", e.getId(), 1).getTotal()).isEqualTo(5);
    assertThat(tasks.list(f.admin, "NOTIFICATION", 1).getRecords().getFirst().status())
        .isEqualTo("DONE");
    assertThatThrownBy(() -> tasks.retry(f.admin, "NOTIFICATION", e.getId()))
        .isInstanceOf(BusinessException.class);
  }

  @Test
  void failedRefundPausesWithoutChangingReceiptThenRetries() {
    long schedule = f.slots.selectById(f.slotId).getScheduleId();
    schedules.update(
        Wrappers.<ScheduleDO>lambdaUpdate()
            .eq(ScheduleDO::getId, schedule)
            .set(ScheduleDO::getFeeCents, 100));
    var order = payments.create(f.patient, new PaymentCreateReq(f.slotId, null, "task-order"));
    var paid = payments.mockPay(f.patient, order.id());
    f.booking.cancel(f.patient, paid.appointmentId());
    doThrow(new IllegalStateException("模拟退款异常"))
        .when(receipts)
        .updateById(
            org.mockito.ArgumentMatchers.<MockPaymentReceiptDO>argThat(
                r -> r != null && r.getOrderId().equals(order.id())));
    for (int i = 0; i < 4; i++) payments.poll();
    assertThat(tasks.list(f.admin, "REFUND", 1).getRecords().getFirst().status())
        .isEqualTo("PAUSED");
    assertThat(orders.selectById(order.id()).getStatus()).isEqualTo("REFUND_PENDING");
    assertThat(
            receipts
                .selectOne(
                    Wrappers.<MockPaymentReceiptDO>lambdaQuery()
                        .eq(MockPaymentReceiptDO::getOrderId, order.id()))
                .getRefunded())
        .isFalse();
    tasks.retry(f.admin, "REFUND", order.id());
    reset(receipts);
    payments.poll();
    assertThat(orders.selectById(order.id()).getStatus()).isEqualTo("REFUNDED");
    assertThat(tasks.history(f.admin, "REFUND", order.id(), 1).getTotal()).isEqualTo(5);
  }

  @Test
  void permissionsAndTenantBoundary() {
    var e = event();
    tasks.failed(f.tenantId, f.patient.id(), "NOTIFICATION", e.getId());
    assertThatThrownBy(() -> tasks.list(f.patient, "NOTIFICATION", 1))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> tasks.retry(f.patient, "NOTIFICATION", e.getId()))
        .isInstanceOf(BusinessException.class);
    var other = new BookingIntegrationTest();
    factory.autowireBean(other);
    other.seed();
    assertThat(tasks.list(other.admin, "NOTIFICATION", 1).getTotal()).isZero();
    assertThatThrownBy(() -> tasks.retry(other.admin, "NOTIFICATION", e.getId()))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> tasks.history(other.admin, "NOTIFICATION", e.getId(), 1))
        .isInstanceOf(BusinessException.class);
  }

  @Test
  void paginationAuditFiltersAndHistorySurviveServiceCalls() {
    for (int i = 0; i < 21; i++) event();
    var first = tasks.list(f.admin, "NOTIFICATION", 1);
    assertThat(first.getTotal()).isEqualTo(21);
    assertThat(first.getRecords()).hasSize(20);
    assertThat(tasks.list(f.admin, "NOTIFICATION", 2).getRecords()).hasSize(1);
    long id = first.getRecords().getFirst().id();
    assertThat(tasks.list(f.admin, "NOTIFICATION", 1, id).getTotal()).isEqualTo(1);
    tasks.failed(f.tenantId, f.patient.id(), "NOTIFICATION", id);
    assertThat(tasks.audit(f.admin, "TASK_NOTIFICATION_FAILED", id, f.patient.id(), 1).getTotal())
        .isEqualTo(1);
    tasks.retry(f.admin, "NOTIFICATION", id);
    assertThat(tasks.runnable(f.tenantId, "NOTIFICATION", id)).isTrue();
    assertThat(tasks.history(f.admin, "NOTIFICATION", id, 1).getRecords())
        .extracting(r -> r.action())
        .containsExactly("TASK_NOTIFICATION_RETRY", "TASK_NOTIFICATION_FAILED");
  }

  @Test
  void retryRejectsInvalidKindsAndUnfailedTasks() {
    var e = event();
    assertThatThrownBy(() -> tasks.retry(f.admin, "NOTIFICATION", e.getId()))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(() -> tasks.list(f.admin, "INVALID", 1))
        .isInstanceOf(BusinessException.class);
  }
}
