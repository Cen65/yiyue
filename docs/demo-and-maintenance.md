# 演示、重置与维护

## 独立演示实例

先安装 Java 21、Maven、Node、PostgreSQL 17 和 Redis，首次执行 Setup-Env.ps1 生成本地随机凭证。不要上传 .env、.local 或测试截图中的真实数据。

```powershell
Set-Location D:\IDEA_WORK\yiyue
# 后端打包前停止使用该JAR的实例，避免Windows文件锁。
mvn.cmd -f yiyue-server/pom.xml -DskipTests package
# 创建独立数据目录、Redis和全新演示库；前端使用构建产物预览。
.\scripts\Start-Local.ps1 -InstanceName acceptance -FreshDemo -ProductionWeb -PostgresPort 55435 -RedisPort 56380 -ServerPort 18081 -WebPort 15174
```

打开 http://127.0.0.1:15174；密码仍取项目 .env。`-ProductionWeb` 使用 Vite preview 验证构建产物与 API 代理，正式服务器仍使用 compose.yml 中的 Nginx。

停止独立实例：`scripts/Stop-Local.ps1 -InstanceName acceptance`。再次使用相同启动参数并去掉 `-FreshDemo`，继续使用该实例上次的数据库。保留 `-FreshDemo` 则生成新的 `yiyue_demo_<随机ID>` 数据库，重新迁移并创建虚构医院与诊所数据。旧库不删除，便于排查；磁盘会增长，应由维护者按 database.txt 记录人工清理确定不再使用的旧演示库。此功能不提供生产数据清空接口。

每个实例拥有独立PostgreSQL目录与Redis进程；每个数据库拥有独立Session命名空间，重置前的会话不能继续操作新库。实例名只能是小写字母、数字和连字符。默认实例拒绝 `-FreshDemo`，避免误切换日常开发库。

验收脚本 `python scripts/demo_reset_acceptance.py` 只操作上述acceptance实例：保留旧库、验证新库零预约和两家机构、验证预约取消与容量。运行前确保四个端口和示例参数一致。脚本会停止并重启该演示实例，不访问默认实例。

## 十分钟演示路线

1. 用hospital/admin登录，展示院区、科室、医生关联与受限医生账号；用clinic说明相同业务模型适配单门店。
2. 新建诊室与设备，发布联合排班。发布一个重叠排班，展示医生/资源冲突拦截；相邻区间允许。
3. 用患者账号建立授权家属档案，预约、取消；明确账号和就诊人的区别。
4. 用容量1排班演示队首候补、取消后保留、明确确认与超时释放。收费版本展示候补转订单，不绕过支付。
5. 展示模拟支付、订单价格快照、取消退款和对账。页面标注模拟渠道，不展示真实扣款。
6. 创建停诊或替诊，检查影响清单及患者同意流程。患者拒绝或目标满号不会被强制迁移。
7. 展示调度日历、释放后的资源历史、任务重试记录和审计筛选；失败演示使用集成测试注入，不能手工篡改生产订单状态。
8. 展示运行诊断与负载报告，说明机构锁导致的吞吐取舍。AI默认关闭，启用前完成外部接入清单。

## 本地检查与CI

- 后端：`mvn.cmd -f yiyue-server/pom.xml verify spotless:check`，使用独立测试库，绝不指向业务库。
- 前端：在yiyue-web执行 `npm.cmd ci`、`npm.cmd test`、`npm.cmd run build`。
- 浏览器：已启动演示实例后设置 `E2E_BASE_URL`，执行 `npm.cmd run test:e2e`；使用真实会话、CSRF、数据库和Redis。AI响应与特定故障界面使用明确测试桩。
- CI的demo-browser任务随机生成凭证，构建Compose全栈，再通过Nginx入口跑浏览器回归；仅失败时保留测试产物7天，不上传.env或数据库。
- CI定义写入不等于远程运行通过。实际Actions与容器运行结果需在GitHub执行后单独记录；本机无Docker时不得标记容器验收成功。

## 发布与外部接入

本地功能验收、Git提交、远程推送、发布标签和生产验收分别记录。提交使用中文；获得明确指令后才提交和推送，不因版本号到1.0自动发布。

真实支付、短信、AI医学评估、HIS及公网环境仍按 external-integration-checklist.md 末期集中介入。缺少真实商户/合作方时保持待条件，模拟和本机验收不可替代。
