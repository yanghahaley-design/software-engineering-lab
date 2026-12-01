# 需求—设计—代码—测试 对照表

本文件用于检查《需求规格说明书》中的用例是否都有对应的设计、代码和测试，也方便答辩时快速定位。

> 测试编号说明：`UT-` 为组件测试（见 `docs/TEST.md` 表 4-1 基本路径法、表 4-2 等价类划分），
> `IT-W` 为接口契约测试，`IT-C` 为并发测试，`IT-` 为手工接口测试。

---

## 1. 核心用例覆盖情况

需求说明书中的用例编号为 1~6、17（中间编号未使用）。下表按原编号对照。

| 需求编号 | 用例 | 设计文档中的位置 | 代码位置 | 接口 | 测试 | 状态 |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | 用户注册（密码加密） | 2.2.1 用户模块 | `user/UserService.java`、`user/dto/RegisterRequest.java` | `POST /api/auth/register` | UT-01、UT-02、等价类表“密码/用户名” | 已完成 |
| 2 | 用户登录（Token） | 2.2.1 用户模块 | `user/UserService.java`、`common/JwtUtil.java`、`common/AuthInterceptor.java` | `POST /api/auth/login` | UT-01、UT-03、IT-01、IT-02、IT-W01、IT-W02 | 已完成 |
| 3 | 开户 | 2.2.1 账户模块 | `account/AccountService.openAccount` | `POST /api/accounts/open` | UT-13、IT-03 | 已完成 |
| 4 | 存款 | 2.2.1 存款序列图 | `transaction/TransactionService.deposit` | `POST /api/transactions/deposit` | UT-04、UT-T01、UT-T03、UT-T04、UT-T05、IT-04、IT-16 | 已完成 |
| 5 | 取款（校验余额） | 2.2.1 取款序列图 | `transaction/TransactionService.withdraw` | `POST /api/transactions/withdraw` | UT-05、UT-06、UT-T02、IT-05、IT-C01 | 已完成 |
| 6 | 转账（校验余额 + 风控） | 2.2.1 转账序列图、活动图 | `transaction/TransactionService.transfer`、`risk/RiskService.java` | `POST /api/transactions/transfer` | UT-07、UT-08、UT-09、UT-T06 ~ UT-T12、IT-06、IT-07、IT-11、IT-17 | 已完成 |
| 17 | 交易流水查询 | 2.2.1 交易模块 | `transaction/TransactionService.history` | `GET /api/transactions` | UT-12、UT-T13、IT-13、IT-23 | 已完成 |
| 补充 | 管理员冻结 / 解冻账户 | 需求“系统管理员”角色 | `account/AccountService.freeze/unfreeze` | `POST /api/admin/accounts/{id}/freeze`、`/unfreeze` | UT-09、UT-10、`freezeShouldRecordReasonAndUnfreezeShouldClearIt`、IT-10、IT-12 | 已完成 |
| 补充 | 风控拦截（三条规则） | 设计图“金额 > 5000 拦截” | `risk/RiskService.java`、`risk/TransferStatsPort.java` | 转账接口内部调用 | UT-T10（单笔）、UT-T11（单日累计）、UT-T12（1 分钟频次） | 已完成 |
| 补充 | 防重复提交（幂等） | 11.2 资金接口幂等 | `transaction/IdempotencyService.java`、`t_idempotency` | 存款/取款/转账的 `requestId` 字段 | UT-T05、UT-T06、IT-17 | 已完成 |
| 补充 | 查看当前用户 | 用户模块 | `user/UserController.me` | `GET /api/users/me` | IT-01 后验证 | 已完成 |

---

## 2. 非功能需求覆盖情况

| 非功能需求 | 实现方式 | 验证 |
| --- | --- | --- |
| 核心接口 2 秒内返回 | 单表查询、索引、简单业务逻辑 | 手工测试均在 1 秒内；25 线程并发取款 3 秒内跑完；未做正式压测 |
| 并发不得超扣、不得单边账 | `@Transactional` + 悲观锁（`select ... for update`）+ 余额校验，转账按账户 ID 升序加锁 | IT-C01：25 线程各取 500，余额 + 成功取款总额 = 初始余额；UT-09 冻结转入账户后转账失败余额不变 |
| 金额精度 | `normalizeAmount` + `@Digits(integer=16, fraction=2)` + `DECIMAL(18,2)` | UT-T03（100.005 被拒绝）、UT-T04、IT-16 |
| 密码加密 | BCrypt（`BCryptPasswordEncoder`） | UT-01 断言密文以 `$2` 开头 |
| 弱口令防护 | 8~30 位且含字母与数字，用户名限定字母数字下划线 | 等价类表“密码/用户名”行 |
| Token 鉴权 | JWT + `AuthInterceptor` | IT-W01、IT-W02 |
| 统一返回 `{code,message,data}` | `common/Result.java` + `GlobalExceptionHandler` | IT-W01 ~ IT-W08 全部断言 `code` 字段 |
| 异常不得吞成 500 | 补齐 404 / 405 / 400 分支 | IT-W03、IT-W04、IT-W05 |
| Controller-Service-Mapper 三层、模块内聚 | Service 是模块唯一出口，风控通过 `TransferStatsPort` 端口反向依赖 | DESIGN.md 11.1；`TransactionService` 不再注入 `AccountRepository` |
| 配置安全（不硬编码口令/密钥） | 口令、`JWT_SECRET`、`app.seed.enabled` 全部改为环境变量 + profile | DESIGN.md 11.5 |
| 持续集成 | `.github/workflows/backend-ci.yml`（JDK 17 + mvn test + 打包 + 上传报告） | push/PR 自动执行 |
| JDK17 + MySQL8 + Node18 | 后端 Java 17，MySQL 8，前端测试 Node 18+ | 本机与 CI 验证 |
| 不强制 Docker | 提供 Maven 运行与 jar 运行两种方式 | DEPLOY.md |

---

## 3. 交付物检查

| 交付物 | 状态 | 位置 / 说明 |
| --- | --- | --- |
| 项目源代码 | 已完成 | `backend/digital-bank`、`frontend` |
| 数据库建表脚本 | 已完成 | `backend/init.sql`（含 `t_idempotency`、冻结字段，与实体同步） |
| 接口文档 | 已完成 | `docs/API.md` |
| 部署文档 | 已完成 | `docs/DEPLOY.md` |
| 测试文档 / 测试报告 | 已完成 | `docs/TEST.md`（含表 4-1 基本路径法、表 4-2 等价类划分、缺陷记录） |
| 系统设计说明 | 已完成 | `docs/DESIGN.md`（含第 11 节本轮改造记录） |
| 前端接口对齐建议 | 已完成 | `docs/FRONTEND-ALIGN.md` |
| README | 已完成 | `README.md` |
| 接口调试文件 | 已完成 | `test.http`、Swagger |
| 后端 CI | 已完成 | `.github/workflows/backend-ci.yml` |
| 需求规格说明书 | 学生本地已有 | 未放入仓库，避免个人信息公开 |
| 设计规格说明书 | 学生本地已有 | 未放入仓库，避免个人信息公开 |
| UML 图源文件 | 待补充 | 设计文档中有图片，但没有 `.puml` / `.drawio` 源文件 |
| 演示截图 / 录屏 | 待补充 | 答辩前建议截取登录、转账、风控、冻结账户 4 张图（P0） |
| 4 个 Sprint 迭代记录 | 待补充 | 需求写了 4 个 Sprint，仓库还没有迭代计划/回顾文档（P1） |
| 前端直连后端 | 待补充 | 后端已给出 `docs/FRONTEND-ALIGN.md`，改造由前端组执行 |
| 性能测试报告 | 待补充 | 目前只有手工验证与并发用例，没有 JMeter 报告（P2） |

> 上面 5 项“待补充”不影响代码运行和核心用例验收，但如果课程要求提交完整过程材料，
> 建议在答辩前补齐，尤其是 **演示截图** 与 **Sprint 记录**。

---

## 4. 与设计说明书的差异

| 设计说明书写法 | 实际实现 | 是否需要改文档 |
| --- | --- | --- |
| Mapper 层 | JPA Repository | 不需要，属于实现方式差异，职责相同 |
| Vue3 + Vite + Element Plus | 原生 HTML/CSS/JS | 已在 `docs/FRONTEND-ALIGN.md` 说明改造路径 |
| 表名 `t_user` / `t_account` / `t_transaction` | 一致，另增 `t_idempotency` | 已在 DESIGN.md 6.1 补表 |
| `t_account` 只有 status | 增加 `freeze_reason`、`freeze_time` | 已在 DESIGN.md 6.1 补字段 |
| 单笔 5000 风控 | 单笔 5000 + 单日累计 20000（仅 TRANSFER_OUT）+ 每分钟 5 笔 | 已在 DESIGN.md 6.1 与 11.4 说明 |
| 部署图含 Vue 静态资源 | 当前是静态 HTML | 部署方式相同，都是静态文件 |
| 未要求幂等 | 后端增加 `requestId` 幂等（`t_idempotency`） | 已在 DESIGN.md 11.2 说明 |

---

## 5. 答辩演示建议

1. 打开 Swagger，用 `demo` 登录，`GET /api/accounts/my` 展示真实接口返回；
2. 存款 100 元，重复提交同一 `requestId`，说明**幂等**只入账一次；
3. 存款金额传 `100.005`，展示 400“最多保留两位小数”，说明**账实一致**；
4. 转账 6000 元被风控拦截；连续 4 笔 5000 元后第 5 笔被单日累计拦截；
5. 用 `admin` 登录，带 `reason` 冻结账户，再演示转账失败；解冻后恢复；
6. 用 `admin` 查询他人账户流水（200），用 `demo` 查询同一账户（403），说明**权限一致性**；
7. 访问 `/api/nope` 展示 404（而不是 500），说明异常映射完整；
8. 打开 `docs/TEST.md`，说明 38 个自动化测试全部通过、CI 自动执行；
9. 打开 `backend/init.sql`，说明三张业务表 + 幂等表、外键与索引。

演示顺序与 `docs/TEST.md` 中的 IT-01 ~ IT-17、IT-W01 ~ IT-W08 对应。
