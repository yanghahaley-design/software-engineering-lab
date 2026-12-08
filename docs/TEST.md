# 测试说明与测试报告

## 1. 测试目标

验证数字银行核心业务是否满足《需求规格说明书》中的用例与《设计规格说明书》中的约束：

1. 用户注册（密码加密）、登录（Token 鉴权）
2. 开户、查询自己的账户
3. 存款、取款、转账（含余额校验、账户状态校验、风控拦截）
4. 并发情况下不得出现超扣、单边账
5. 管理员冻结 / 解冻账户（可记录冻结原因）
6. 交易流水查询（本人 / 管理员权限）
7. 统一返回结构 `{code, message, data}` 与异常提示

---

## 2. 测试环境

| 项目 | 内容 |
| --- | --- |
| 操作系统 | Windows 11 |
| JDK | 17（构建与 CI 均以 17 为准，本机 21 亦可运行） |
| 后端 | Spring Boot 4.1.1 + Spring Data JPA |
| 测试数据库 | H2 内存数据库（MySQL 兼容模式） |
| 测试框架 | JUnit 5 + Spring Boot Test + MockMvc |
| 前端测试 | Node.js 内置 `node:test` |

测试使用独立的 `test` profile（`backend/digital-bank/src/test/resources/application-test.properties`），
不连接本机 MySQL，不污染演示数据。

---

## 3. 测试策略

| 层次 | 方法 | 对应文件 |
| --- | --- | --- |
| 组件测试（业务逻辑） | 基本路径法 + 等价类划分 | `TransactionServiceTest`、`AccountServiceTest`、`UserServiceTest` |
| 接口契约测试 | MockMvc，断言 HTTP 状态码 + 响应体 code | `WebApiContractTest` |
| 并发测试 | 多线程 + 真实提交事务，验证悲观锁 | `ConcurrentWithdrawTest` |
| 冒烟测试 | Spring 容器启动 | `DigitalBankApplicationTests` |
| 手工接口测试 | Swagger / `test.http` 顺序执行 | 见第 6 节 |

### 3.1 基本路径法（表 4-1）

对转账方法 `TransactionService.transfer` 与取款方法 `TransactionService.withdraw` 画控制流图后，
用基本路径法算出关键独立路径（判定节点：参数校验、幂等回放、账户加锁与归属校验、状态校验、
余额校验、风控校验），并为每条路径设计用例：

| 编号 | 路径标识 | 测试方法 | 输入 / 触发条件 | 期望输出 | 实际输出 | 发现问题 | 测试结果 | 测试时间 | 测试人 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| UT-T01 | P1：金额合法 → 归属校验通过 → 状态正常 → 加余额 | `TransactionServiceTest.depositShouldIncreaseBalance` | 存款 100.00 | 余额 100.00，1 条 DEPOSIT 流水 | 与期望一致 | 无 | 通过 | 2026-12-01 | 杨佳乐 |
| UT-T02 | P2：余额比较 `< 0` 成立（余额不足分支） | `TransactionServiceTest.withdrawWithInsufficientBalanceShouldFail` | 余额 100.00，取 200.00 | 抛“余额不足”，余额与流水不变 | 与期望一致 | 无 | 通过 | 2026-12-01 | 杨佳乐 |
| UT-T05 | P3：requestId 命中幂等记录 → 直接回放 | `TransactionServiceTest.duplicateDepositWithSameRequestIdShouldReplay` | 同一 requestId 连续两次存款 100.00 | 两次返回同一 transactionId，只 1 条流水 | 与期望一致 | 无 | 通过 | 2026-12-01 | 杨佳乐 |
| UT-T06 | P4：转账幂等回放（不重复扣款） | `TransactionServiceTest.duplicateTransferWithSameRequestIdShouldReplay` | 同一 requestId 连续两次转账 200.00 | 只产生转出 + 转入 2 条流水 | 与期望一致 | 无 | 通过 | 2026-12-01 | 杨佳乐 |
| UT-T07 | P5：按账号定位收款人 → 双账户加锁 → 全部校验通过 | `TransactionServiceTest.transferByAccountNoShouldSucceed` | 存 500.00，按 toAccountNo 转 120.00 | 转出 380.00，转入 120.00 | 与期望一致 | 无 | 通过 | 2026-12-01 | 杨佳乐 |
| UT-T08 | P6：账号查不到 → 404 分支 | `TransactionServiceTest.transferToUnknownAccountNoShouldReturn404` | toAccountNo = 6222999999999999 | 抛 404“收款账号不存在” | 与期望一致 | 无 | 通过 | 2026-12-01 | 杨佳乐 |
| UT-T09 | P7：收款人 = 自己 → 提前拒绝 | `TransactionServiceTest.transferToSelfShouldFail` | toAccountNo 为自己的卡号 | 抛“不能给自己转账” | 与期望一致 | 无 | 通过 | 2026-12-01 | 杨佳乐 |
| UT-T13 | P8：查询路径按角色分支 | `TransactionServiceTest.historyPermissionShouldBeConsistent` | 本人 USER / 他人 ADMIN / 他人 USER | 前两者 200，第三者 403 | 与期望一致 | 无 | 通过 | 2026-12-01 | 杨佳乐 |

> 说明：P3/P4 两条路径在修复前不存在（旧代码没有幂等分支），BUG-05 修复后加入。

### 3.2 等价类划分（表 4-2）

| 输入条件 | 有效等价类 | 无效等价类 | 覆盖用例 | 结果 |
| --- | --- | --- | --- | --- |
| 金额（存款/取款/转账） | ① 0.01 ≤ x，最多两位小数（如 100.00） | ② 三位及以上小数（100.005）；③ 0；④ 负数 | ① UT-T01；② UT-T03；③④ UT-T04 | 通过 |
| requestId | ⑤ 未提供（不做幂等）；⑥ 首次提供；⑦ 重复提供同一值 | ⑧ 超过 64 位 | ⑤ UT-T01；⑥⑦ UT-T05/UT-T06；⑧ 由 `@Size(max=64)` 在接口层拦截（IT-W06 同类） | 通过 |
| 收款人标识 | ⑨ toAccountNo 正确；⑩ toAccountId 正确 | ⑪ 账号不存在；⑫ 两个都不传；⑬ 指向自己 | ⑨ UT-T07；⑩ UT-T10；⑪ UT-T08；⑬ UT-T09 | 通过 |
| 账户状态 | ⑭ 正常（status=0） | ⑮ 冻结（status=1） | ⑭ 全部资金用例；⑮ `AccountServiceTest.frozenAccountCannotDeposit`、`transferToFrozenAccountShouldFail` | 通过 |
| 登录用户与账户归属 | ⑯ 本人；⑰ 管理员查询他人 | ⑱ 他人账户做资金操作 | ⑯ UT-T01；⑰ UT-T13；⑱ `cannotOperateAnotherUsersAccount`（403） | 通过 |
| 密码（注册） | ⑲ 8~30 位且含字母与数字（Student@2026） | ⑳ 少于 8 位；㉑ 纯数字（123456）；㉒ 纯字母 | ⑲ 全部注册用例；㉑ 由 `UserService.PASSWORD_PATTERN` 拦截（见缺陷 BUG-07） | 通过 |
| 用户名（注册） | ㉓ 3~20 位字母数字下划线 | ㉔ 已存在；㉕ 含特殊字符 | ㉓ 全部注册用例；㉔ `duplicateUsernameShouldFail`（409） | 通过 |
| URL 与请求方法 | ㉖ 存在的路径 + 正确方法 | ㉗ 不存在的路径；㉘ 方法不支持；㉙ 缺参数 | ㉖ IT-W08；㉗ IT-W03；㉘ IT-W04；㉙ IT-W05 | 通过 |

---

## 4. 自动化测试结果

### 4.1 运行方法

```powershell
cd backend/digital-bank
.\mvnw.cmd test
```

报告位置：`backend/digital-bank/target/surefire-reports/`。
CI：`.github/workflows/backend-ci.yml`，push 到 `master`/`yjl` 或提 PR 时自动执行同一套命令。

### 4.2 最近一次执行结果

```
Tests run: 45, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

| 测试类 | 用例数 | 说明 |
| --- | --- | --- |
| `DigitalBankApplicationTests` | 1 | Spring 容器能否正常启动 |
| `UserServiceTest` | 3 | 注册（BCrypt）、重复用户名、错误密码 |
| `AccountServiceTest` | 12 | 开户、存取款、转账、风控、冻结/冻结原因、越权、流水 |
| `TransactionServiceTest` | 13 | 幂等、金额精度、按账号转账、三条风控规则、流水权限 |
| `WebApiContractTest` | 8 | 401/403/404/405/400 与统一返回结构 |
| `LegacyApiContractTest` | 7 | 前端兼容层（`/api/login`、`/api/accounts`、统一入口交易、明细） |
| `ConcurrentWithdrawTest` | 1 | 25 线程并发取款，不超扣、不丢钱 |
| 合计 | 45 | 全部通过 |

### 4.3 用例明细（接口契约与并发）

| 编号 | 测试方法 | 场景 | 期望 | 结果 |
| --- | --- | --- | --- | --- |
| IT-W01 | `missingTokenShouldReturn401` | 不带 Token 访问 `/api/accounts/my` | 401 且 `code=401` | 通过 |
| IT-W02 | `invalidTokenShouldReturn401` | Token 非法 | 401 | 通过 |
| IT-W03 | `unknownPathShouldReturn404` | 访问 `/api/nope` | 404（修复前是 500，见 BUG-06） | 通过 |
| IT-W04 | `wrongMethodShouldReturn405` | 用 GET 调 `/api/transactions/deposit` | 405 | 通过 |
| IT-W05 | `missingParameterShouldReturn400` | `GET /api/transactions?accountId=abc` | 400 且提示“参数格式错误” | 通过 |
| IT-W06 | `validationErrorShouldReturn400` | 存款金额 100.005 | 400 | 通过 |
| IT-W07 | `nonAdminShouldReturn403` | 普通用户访问 `/api/admin/accounts` | 403 | 通过 |
| IT-W08 | `adminShouldPassInterceptor` | 管理员访问 `/api/admin/accounts` | 200 | 通过 |
| IT-C01 | `concurrentWithdrawShouldNotOverdraw` | 余额 10000，25 线程各取 500 | 成功次数 ≤ 20，余额 ≥ 0，余额 + 成功取款总额 = 10000 | 通过 |
| IT-L01 | `loginShouldReturnFrontendSession` | 前端登录 `POST /api/login` | 200，返回 token、`role=CUSTOMER`、`displayName`、`customerNo` | 通过 |
| IT-L02 | `loginWithWrongPasswordShouldReturnErrorBody` | 密码错误 | 401，体为 `{"error":{"code","message"}}`，不含 `data` | 通过 |
| IT-L03 | `accountsShouldUseCents` | `GET /api/accounts` | `balanceCents=1000000`、`status=ACTIVE` | 通过 |
| IT-L04 | `unifiedTransactionEndpointShouldDeposit` | `POST /api/transactions` 存款 12345 分 | 200，余额变为 1012345 分 | 通过 |
| IT-L05 | `transferToUnknownAccountShouldReturn404` | 转账收款账号不存在 | 404 且提示“收款账号不存在” | 通过 |
| IT-L06 | `ledgerShouldExposeBalanceAfter` | `GET /api/ledger` | `direction=CREDIT`，`balanceAfterCents` 与账户余额一致 | 通过 |
| IT-L07 | `missingTokenShouldBeRejected` | 不带 Token 调 `/api/accounts` | 401 | 通过 |

---

## 5. 关键测试场景说明

### 5.1 转账一致性（事务）

转账接口加了 `@Transactional`。先冻结转入账户再转账，确认接口失败、转出余额不变、没有新增流水，
说明扣款、入账、写流水在同一事务内，任意一步失败整体回滚。

### 5.2 并发不超扣（悲观锁）

`AccountService.lockForUpdate` 使用 `@Lock(PESSIMISTIC_WRITE)`（`select ... for update`），
转账时按账户 ID 升序加锁，避免两人互转时死锁。`ConcurrentWithdrawTest` 用 25 个线程各取 500 元，
断言“余额 + 成功取款总额 = 初始余额”，实测无负数余额、无单边账。

### 5.3 幂等（防重复提交）

`t_idempotency` 以 `(用户ID:requestId)` 建唯一索引。重复提交回放上次响应；
并发重复提交撞唯一键返回 409。用例 UT-T05 / UT-T06 覆盖。

### 5.4 风控规则

| 规则 | 阈值 | 测试值 | 用例 | 结果 |
| --- | --- | --- | --- | --- |
| 单笔限额 | 5000 元 | 6000 元 | UT-T10 / `transferOverSingleLimitShouldBeBlocked` | 拦截 |
| 单日累计转出 | 20000 元 | 连续 4 笔 5000 后第 5 笔 | UT-T11 / `transferOverDailyLimitShouldBeBlocked` | 拦截 |
| 1 分钟转账次数 | 5 笔 | 5 笔后第 6 笔 | UT-T12 / `transferOverMinuteLimitShouldBeBlocked` | 拦截 |

> 口径：单日累计**只统计转账转出 TRANSFER_OUT**，取款不计入（评审决策二）。
> 取款本身受余额校验约束，不再叠加转账的日累计限额。

### 5.5 权限

- 未携带 Token：401；Token 非法：401
- 普通用户调用管理员接口：403
- 操作他人账户：403
- 查询他人流水：403；管理员查询任意账户流水：200（修复前误判 403，见 BUG-04）

---

## 6. 手工接口测试

`demo` profile 启动后用 Swagger 或 `test.http` 顺序执行：

| 编号 | 操作 | 请求 | 预期 | 实际结果 |
| --- | --- | --- | --- | --- |
| IT-01 | 客户登录 | `POST /api/auth/login`，demo / Bank@2026 | 200 | 返回 token 与用户信息 |
| IT-02 | 未登录访问 | `GET /api/accounts/my` | 401 | 符合 |
| IT-03 | 查询我的账户 | `GET /api/accounts/my` | 200 | 卡号 `6222000000000001`，余额 10000.00 |
| IT-04 | 存款 100 | `POST /api/transactions/deposit` | 200 | 余额 10100.00 |
| IT-05 | 取款 30 | `POST /api/transactions/withdraw` | 200 | 余额 10070.00 |
| IT-06 | 转账 200 | `POST /api/transactions/transfer`（toAccountNo） | 200 | 转出 9870.00，转入到账 200.00 |
| IT-07 | 单笔转账 6000 | 同上 | 400 | “单笔转账金额不能超过 5000 元” |
| IT-08 | 管理员登录 | admin / Admin@2026 | 200 | 返回 ADMIN 角色 token |
| IT-09 | 管理员查看全部账户 | `GET /api/admin/accounts` | 200 | 返回账户列表 |
| IT-10 | 冻结账户 | `POST /api/admin/accounts/{id}/freeze`，body `{"reason":"可疑交易"}` | 200 | `status=1`，`freezeReason=可疑交易` |
| IT-11 | 向冻结账户转账 | `POST /api/transactions/transfer` | 400 | “转入账户已冻结，无法转账” |
| IT-12 | 解冻账户 | `POST /api/admin/accounts/{id}/unfreeze` | 200 | `status=0`，`freezeReason=null` |
| IT-13 | 查询流水 | `GET /api/transactions?accountId=1&page=1&size=10` | 200 | 分页、时间倒序 |
| IT-14 | 普通用户访问管理员接口 | `GET /api/admin/accounts` | 403 | “只有管理员可以执行该操作” |
| IT-15 | 未知路径 | `GET /api/accounts/my/extra` | 404 | 修复前为 500（BUG-06），现为 404 |
| IT-16 | 金额三位小数 | `POST /api/transactions/deposit`，amount=100.005 | 400 | 修复前 200 且账实不符（BUG-05），现为 400 |
| IT-17 | 重复转账（同 requestId） | 同一报文连发两次 | 第二次回放，余额只扣一次 | 修复前扣两次（BUG-05），现正确 |

> 表内金额是同一轮连续操作的结果；删除 `data/` 目录重启 demo，余额恢复 10000.00。

---

## 7. 缺陷记录

| 编号 | 现象 | 原因 | 处理 | 关联提交 |
| --- | --- | --- | --- | --- |
| BUG-01 | 转账测试期望 2 条流水，实际 3 条 | 测试前先存 1000 元，多出 1 条 DEPOSIT | 断言改为 3 并加注释 | 早期提交 |
| BUG-02 | 接口返回中文乱码 | Maven 未指定源码编码，Windows 按 GBK 编译 UTF-8 | pom 增加 UTF-8，响应强制 UTF-8 | 早期提交 |
| BUG-03 | 连接 MySQL 报 `Public Key Retrieval is not allowed` | MySQL 8 认证需要允许公钥检索 | JDBC URL 增加 `allowPublicKeyRetrieval=true&useSSL=false` | 早期提交 |
| BUG-04 | 管理员查流水返回 403 | `history` 的归属校验只认 userId 不认 role，与账户详情不一致 | `checkOwner` 增加 ADMIN 放行 | `c831403` |
| BUG-05 | 金额 100.005 存款：接口返回余额 10100.005，库里是 10100.01；同一转账报文连发两次被扣两次 | 金额未校验小数位（库 DECIMAL(18,2) 静默四舍五入）；资金接口无幂等键 | 新增 `normalizeAmount` + `@Digits`；新增 `t_idempotency` 与 IdempotencyService | `c831403` |
| BUG-06 | 访问不存在的接口返回 500 | `@ExceptionHandler(Exception.class)` 兜底吞掉了 `NoResourceFoundException` | 补齐 404/405/400 分支 | `c831403` |
| BUG-07 | 注册可用 `123456` 这类弱口令 | 只有长度校验，没有复杂度要求 | 密码 8~30 位且含字母数字，用户名限字母数字下划线 | `c831403` |
| BUG-08 | 风控统计把取款算进日累计，但取款从不触发风控 | 规则口径与实现不对称 | 日累计只统计 TRANSFER_OUT，并把统计口径写进注释与文档 | `a8aa611` |
| BUG-09 | 前端契约与后端不一致（`/api/login` vs `/api/auth/login`、amountCents vs BigDecimal） | 前端 mock 独立实现 | 后端保持 BigDecimal 与现有路径，输出前端改造建议文档 `docs/FRONTEND-ALIGN.md` | 文档提交 |
| BUG-10 | 配置里写死了数据库口令与 JWT 密钥，且默认写入演示账号 | 课程演示方便，但不符合安全要求 | 去掉弱默认值，新增 dev profile，密钥缺省时随机生成并告警，seed 默认关闭 | `a8aa611` |

---

## 8. 性能测试

需求要求核心接口 2 秒内返回。课程项目未引入 JMeter，采用本机手工测试：

- 登录、账户查询、存款、取款、转账在本机均 < 1 秒返回；
- 转账涉及两次账户更新（含行锁）与两条流水插入，仍在 2 秒内完成；
- `ConcurrentWithdrawTest` 的 25 线程并发取款在 3 秒内跑完（含容器启动外的执行时间），无锁超时。

后续如需正式性能报告，可用 JMeter 对 `/api/transactions/transfer` 做 50 并发压测，记录平均响应时间、TPS 与错误率。

---

## 9. 测试结论

- 后端 45 个自动化用例全部通过（组件 28 + 兼容层 7 + 接口契约 8 + 并发 1 + 冒烟 1）；
- 前端演示数据测试 3 个全部通过（`node --test tests/demo-api.test.mjs`）；
- 需求中的注册、登录、开户、存款、取款、转账、流水查询、冻结账户均有对应用例；
- 事务一致性、并发不超扣、幂等、金额精度、权限、风控三道规则均验证通过；
- 本轮评审发现的 7 个真实缺陷（BUG-04 ~ BUG-10）已修复并有回归用例；
- 系统达到课程实验验收要求；剩余待补的是 UML 源文件、演示截图/录屏与前后端联调（见 `docs/TRACEABILITY.md`）。
