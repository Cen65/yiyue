package com.yiyue.model.resp;

import lombok.Data;

@Data
public class DatabaseDiagnosticsResp {
  private Long activeConnections;
  private Long idleTransactions;
  private Long lockWaiters;
  private Long deadlocks;
}
