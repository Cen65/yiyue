package com.yiyue.model.entity;

import com.baomidou.mybatisplus.annotation.*;
import java.time.LocalDateTime;
import lombok.Data;

@Data
@TableName("resource_downtime")
public class ResourceDowntimeDO {
  @TableId(type = IdType.AUTO)
  private Long id;

  private Long tenantId;
  private Long resourceId;
  private LocalDateTime startAt;
  private LocalDateTime endAt;
  private String reason;
  private String status;
}
