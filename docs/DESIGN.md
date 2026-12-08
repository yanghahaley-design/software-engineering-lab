# 系统设计说明

## 1. 设计目标

按照《需求规格说明书》和《设计规格说明书》，实现一个前后端分离的数字银行核心业务模拟系统，重点演示：

- 用户注册、登录与 Token 鉴权；
- 开户、存款、取款、转账、流水查询；
- 转账事务一致性；
- 简单的风控规则；
- 管理员冻结 / 解冻账户。

设计原则是“结构清楚、代码简单、能讲明白”，不引入微服务、消息队列、分布式锁等超出课程范围的技术。

---

## 2. 总体架构

采用**前后端分离 + 模块化单体**架构：

```
浏览器
  │  HTTP/JSON
  ▼
前端页面（HTML/CSS/JS，GitHub Pages 演示）
  │  fetch / REST
  ▼
Spring Boot 单体应用（端口 8081）
  ├─ Controller 层：接收参数、返回 Result
  ├─ Service 层：业务规则、事务、权限
  ├─ Repository 层：Spring Data JPA
  └─ Entity / DTO：数据库实体与返回对象
  │  JDBC
  ▼
MySQL 8.0（或 demo 模式的 H2）
```

选择单体而不是微服务的原因：

1. 课程实验规模小，四个模块放在一个进程里更容易调试和部署；
2. 转账需要强一致，单体应用加本地事务就能保证，不需要处理分布式事务；
3. 微服务会引入注册中心、网关、远程调用等问题，超出本科实验要求。

---

## 3. 代码分层与包结构

```
com.bank.digital_bank
├─ common/          公共组件
│  ├─ Result.java            统一返回结构
│  ├─ PageResult.java        分页返回结构
│  ├─ BizException.java      业务异常
│  ├─ GlobalExceptionHandler.java  全局异常处理
│  ├─ JwtUtil.java           JWT 生成与解析
│  ├─ AuthInterceptor.java   登录拦截器
│  └─ WebConfig.java         CORS、拦截器、BCrypt Bean
├─ user/            用户模块
│  ├─ User.java / UserRepository.java
│  ├─ UserService.java / UserController.java
│  └─ dto/          注册、登录、返回对象
├─ account/         账户模块
│  ├─ Account.java / AccountRepository.java
│  ├─ AccountService.java / AccountController.java
│  └─ dto/AccountVO.java
├─ transaction/     交易模块
│  ├─ Transaction.java / TransactionRepository.java
│  ├─ TransactionService.java / TransactionController.java
│  └─ dto/          请求与返回对象
├─ risk/            风控模块
│  └─ RiskService.java
└─ config/
   └─ DataInitializer.java   初始化演示账号
```

### 3.1 与设计说明书的对应关系

| 设计说明书 | 本项目实现 | 说明 |
| --- | --- | --- |
| Controller 层 | `*Controller` | 一致 |
| Service 层 | `*Service` | 一致 |
| Mapper 层 | `*Repository` | 使用 Spring Data JPA，Repository 承担 Mapper 的职责 |
| Entity 层 | `User`、`Account`、`Transaction` | 一致 |
| Common 公共包 | `common` 包 | Result、BizException、JWT 均已实现 |
| `t_user` / `t_account` / `t_transaction` | 同名表 | 一致 |

> 说明：设计文档写的是 Mapper，本项目使用 JPA Repository 实现同样的数据访问职责。这是实现方式的选择，不影响分层结构。

---

## 4. 模块设计

### 4.1 用户模块

职责：

- 注册：校验用户名、密码、姓名；
- 登录：校验密码，生成 JWT；
- 查询当前用户；
- 密码使用 BCrypt 加密存储。

关键类：

- `UserService.register(RegisterRequest)`：用户名重复抛 409；`passwordEncoder.encode()` 加密；角色固定为 `USER`。
- `UserService.login(LoginRequest)`：用户名不存在或密码错误统一返回 401，避免暴露账号是否存在；成功后生成 Token。
- `JwtUtil`：HS256 签名，subject 存用户 ID，附带 username、role，默认 24 小时过期。

### 4.2 账户模块

职责：

- 开户：为当前用户生成一个 `6222` 开头的 16 位卡号（`6222` + 12 位随机数字）；
- 查询我的账户、账户详情；
- 管理员查看全部账户；
- 冻结 / 解冻账户。

账户状态用整数表示：

| 值 | 含义 |
| --- | --- |
| 0 | 正常 |
| 1 | 冻结 |

冻结使用悲观锁 `findByIdForUpdate`，避免和正在进行的交易同时修改状态。

### 4.3 交易模块

职责：

- 存款：加余额 + 写 DEPOSIT 流水；
- 取款：校验余额 + 减余额 + 写 WITHDRAW 流水；
- 转账：扣款 + 入账 + 写两条流水；
- 流水查询：分页、按时间倒序、只能查自己的账户。

所有资金操作都加 `@Transactional`，保证余额和流水同时成功或同时失败。

### 4.4 风控模块

转账前调用 `RiskService.checkTransfer(accountId, amount)`，三条规则：

| 规则 | 阈值 | 说明 |
| --- | --- | --- |
| 单笔限额 | 5000 元 | 超过直接拒绝 |
| 单日累计转出 | 20000 元 | 统计当天 WITHDRAW + TRANSFER_OUT |
| 1 分钟转账次数 | 5 笔 | 统计 1 分钟内的 TRANSFER_OUT |

规则值集中写在 `RiskService` 的常量里，方便答辩时演示修改阈值。

---

## 5. 关键流程

### 5.1 登录流程

```
用户提交 username/password
  → UserController.login
  → UserService.login
  → UserRepository.findByUsername
  → BCrypt 校验密码
  → JwtUtil.generateToken
  → 返回 { token, user }
```

后续请求由 `AuthInterceptor` 统一拦截：

```
请求 /api/**
  → 读取 Authorization: Bearer <token>
  → JwtUtil.parseToken
  → 把 userId、username、role 放入 request attribute
  → Controller 通过 @RequestAttribute 获取当前用户
```

### 5.2 转账流程

```
POST /api/transactions/transfer
  → TransactionController.transfer
  → TransactionService.transfer
      1. 校验金额 > 0、转出账户 ≠ 转入账户
      2. 按账户 ID 从小到大加悲观锁（避免死锁）
      3. 校验转出账户属于当前用户
      4. 校验双方账户状态正常
      5. 校验转出账户余额充足
      6. RiskService.checkTransfer 风控检查
      7. 扣减转出余额、增加转入余额
      8. 写 TRANSFER_OUT、TRANSFER_IN 两条流水
  → 事务提交
  → 返回双方余额和两条流水 ID
```

任何一步抛出异常，`@Transactional` 都会回滚，余额和流水不会出现“扣了钱没记录”的情况。

### 5.3 取款流程

```
校验金额 > 0
  → 加锁读取账户
  → 校验本人、状态正常
  → 余额 >= 金额？
      否：抛“账户余额不足”
      是：扣减余额 + 写 WITHDRAW 流水
```

### 5.4 存款流程

```
校验金额 > 0
  → 加锁读取账户
  → 校验本人、状态正常
  → 增加余额 + 写 DEPOSIT 流水
```

---

## 6. 数据库设计

### 6.1 表结构

**t_user 用户表**

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| id | BIGINT | 主键 |
| username | VARCHAR(50) | 用户名，唯一 |
| password | VARCHAR(100) | BCrypt 密文 |
| real_name | VARCHAR(50) | 真实姓名 |
| role | VARCHAR(20) | USER / ADMIN |
| create_time | DATETIME | 注册时间 |

**t_account 账户表**

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| id | BIGINT | 主键 |
| account_no | VARCHAR(32) | 卡号，唯一 |
| user_id | BIGINT | 所属用户 |
| balance | DECIMAL(18,2) | 余额，>= 0 |
| status | TINYINT | 0 正常，1 冻结 |
| freeze_reason | VARCHAR(100) | 冻结原因（解冻后清空） |
| freeze_time | DATETIME | 冻结时间（解冻后清空） |

**t_transaction 流水表**

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| id | BIGINT | 主键 |
| account_id | BIGINT | 所属账户 |
| type | VARCHAR(20) | DEPOSIT / WITHDRAW / TRANSFER_IN / TRANSFER_OUT |
| amount | DECIMAL(18,2) | 金额 |
| remark | VARCHAR(255) | 备注 |
| create_time | DATETIME | 交易时间 |

**t_idempotency 幂等记录表**（本轮新增）

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| id | BIGINT | 主键 |
| idem_key | VARCHAR(128) | 幂等键 `用户ID:requestId`，唯一 |
| api | VARCHAR(32) | deposit / withdraw / transfer |
| response_json | VARCHAR(2000) | 首次成功的响应快照，用于回放 |
| create_time | DATETIME | 记录时间 |

### 6.2 索引与约束

- `t_user.username` 唯一索引；
- `t_account.account_no` 唯一索引；
- `t_account.user_id` 普通索引 + 外键；
- `t_transaction(account_id, create_time)` 联合索引，支持按账户查流水；
- `t_account.balance >= 0` 检查约束；
- 流水表通过 `account_id` 外键关联账户；
- `t_idempotency.idem_key` 唯一索引，并发重复提交时由数据库保证只有一个请求能落库。


完整建表脚本见 [`backend/init.sql`](../backend/init.sql)。

---

## 7. 接口与返回格式

统一返回：

```json
{
  "code": 200,
  "message": "操作成功",
  "data": {}
}
```

异常由 `GlobalExceptionHandler` 统一处理：

- `BizException`：业务异常，HTTP 状态码等于业务码；
- 参数校验失败：400，返回第一条校验提示；
- JSON 格式错误：400；
- 其他异常：500。

详细接口见 [`docs/API.md`](API.md)。

---

## 8. 安全设计

| 风险 | 措施 |
| --- | --- |
| 密码泄露 | BCrypt 加盐哈希，数据库不存明文 |
| 未登录访问 | JWT 拦截器校验 Token |
| 越权操作 | Service 层校验账户是否属于当前用户 |
| 管理员接口被普通用户调用 | `requireAdmin` 校验角色 |
| SQL 注入 | 使用 JPA，不拼接 SQL |
| 金额精度 | 使用 `BigDecimal`，数据库 `DECIMAL(18,2)`；入口统一校验最多两位小数，避免库静默四舍五入 |
| 并发超扣 | 悲观锁（`select ... for update`）+ 事务 + 余额校验；转账按账户 ID 升序加锁避免死锁 |
| 重复提交 | 后端幂等表 `t_idempotency`（`用户ID:requestId` 唯一），重复请求回放上次响应；并发重复提交返回 409 |
| 弱口令注册 | 密码 8~30 位且必须同时包含字母和数字，用户名限定字母数字下划线 |
| 配置泄露 | 数据库口令与 JWT 密钥不再写死默认值：改由环境变量 / `application-local.properties` / dev profile 提供；密钥缺省时启动生成临时随机密钥并告警 |
| 演示数据误入生产 | `app.seed.enabled` 默认 `false`，只有 `dev`、`demo` profile 才写入 admin / demo |

课程项目仍有两个简化：

1. JWT 密钥在本地可用 dev/demo 的默认值，正式环境必须通过 `JWT_SECRET` 环境变量覆盖；
2. 没有实现 refresh token、黑名单、验证码等企业级功能。


---

## 9. 与设计说明书的差异说明

| 项目 | 设计说明书 | 实际实现 | 原因 |
| --- | --- | --- | --- |
| 数据访问层 | Mapper | JPA Repository | 减少手写 SQL，适合课程规模；分层职责不变 |
| 前端 | Vue3 + Vite + Element Plus | 原生 HTML/CSS/JS 静态页 | 已完成的演示页面，避免重写；后端接口保持 REST 风格 |
| 用户角色 | 设计表未列 `role` 字段 | `t_user.role`（USER / ADMIN） | 需求中有系统管理员，需要区分角色 |
| 流水类型 | DEPOSIT / TRANSFER_IN / TRANSFER_OUT | 增加 WITHDRAW | 取款也需要留下流水 |
| 密码算法 | BCrypt / MD5 | BCrypt | 需求允许二选一，BCrypt 更安全 |
| 部署 | 未强制 Docker | 本地 Maven 运行 / jar | 需求明确不强制 Docker |
| 风控 | 设计图给出单笔 5000 | 单笔 5000 + 单日 20000 + 每分钟 5 笔 | 在课程范围内补充两条简单规则 |

前端当前是演示版，使用 `localStorage` 模拟数据；后端真实接口通过 Swagger 和 `test.http` 演示。这一点在 README 和部署文档中已注明，避免答辩时被误认为“前端已经直连后端”。

---

## 10. 可扩展方向

如果后续继续完善，可以按下面的顺序做：

1. 把前端演示页改为调用真实后端接口（登录、账户、交易、流水）；
2. 增加交易流水导出 CSV；
3. 增加管理员查看全部流水、按用户筛选；
4. 增加风控规则配置表，而不是写死常量；
5. 增加 refresh token、登录失败次数限制；
6. 使用 Testcontainers 或 Docker Compose 做集成测试。

---

## 11. 本轮改造记录（yjl 分支，2026-12）

本节记录在原有实现上做的结构性改动，便于答辩时说明“为什么这样改”。

### 11.1 模块边界：Service 作为唯一出口

设计说明书要求“各模块只能通过 Service 接口互相调用，禁止跨包直接操作对方的 Mapper”。
改造前有两处违反：

| 位置 | 改造前 | 改造后 |
| --- | --- | --- |
| 交易模块 → 账户模块 | `TransactionService` 直接注入 `account.AccountRepository` | 只依赖 `AccountService`（`requireById` / `requireByAccountNo` / `lockForUpdate` / `updateBalance`） |
| 风控模块 → 交易模块 | `RiskService` 直接注入 `transaction.TransactionRepository` | `risk` 包内声明 `TransferStatsPort` 端口，`transaction.TransferStatsAdapter` 实现，依赖方向 `transaction → risk` |

这样余额的读、写、加锁只有一个入口，后续要做审计日志或分库时改一处即可。

### 11.2 资金接口幂等

- 新增 `t_idempotency`（`idem_key = 用户ID:requestId`，唯一索引）；
- 请求先 `findReplay`，命中直接回放上次成功的响应；
- 成功后 `remember` 写一条记录，与资金操作在**同一个事务**内，业务回滚时幂等记录一起回滚；
- 并发重复提交撞唯一索引 → 409，避免同一笔转账被扣两次。

### 11.3 金额精度

`TransactionService.normalizeAmount` 统一校验：大于 0、`stripTrailingZeros().scale() <= 2`、
`setScale(2, UNNECESSARY)`。接口层再加 `@Digits(integer = 16, fraction = 2)`。
修复前 `100.005` 会被 MySQL/H2 的 `DECIMAL(18,2)` 静默四舍五入，导致接口返回值与库内余额不一致。

### 11.4 风控口径

单日累计**只统计 `TRANSFER_OUT`**，取款不计入。改造前 SQL 统计了 `TRANSFER_OUT + WITHDRAW`，
但取款接口从不调用 `RiskService`，规则与实际行为不对称。

### 11.5 配置与 profile

| 配置项 | 默认 | dev | demo | 生产 |
| --- | --- | --- | --- | --- |
| `spring.datasource.password` | 空（必须注入） | `123456` | H2 | 环境变量 |
| `app.jwt.secret` | 空（启动随机生成并告警） | 课程默认串 | demo 专用串 | `JWT_SECRET` |
| `app.seed.enabled` | `false` | `true` | `true` | `false` |
| `spring.jpa.show-sql` | `false` | `true` | `false` | `false` |
| `spring.jpa.open-in-view` | `false` | `false` | `false` | `false` |

### 11.6 异常与返回

`GlobalExceptionHandler` 补齐：`NoResourceFoundException` → 404、
`HttpRequestMethodNotSupportedException` → 405、`MissingServletRequestParameterException` → 400、
`ConstraintViolationException` → 400，未知路径不再被 `Exception` 兜底分支吞成 500。

### 11.7 前端兼容层（BFF）

前端 `frontend/` 是更早完成的一套静态页，接口、金额单位（“分”）、错误体与后端都不同。
为了不改前端也能联调（也避免演示时前后端各跑一套 mock），后端新增 `compat/` 包：

```
com.bank.digital_bank.compat
├── LegacyApiController    // 前端契约的 REST 入口
├── LegacyExceptionHandler // 该控制器专属的错误包装 {"error":{"code","message"}}
├── LegacyMapper           // 元 <-> 分、状态、角色、交易类型的双向映射都在这里
└── dto/LegacyDtos         // 前端契约的 DTO（一条 record 一种体）
```

设计取舍：

1. **不侵入核心接口**：`/api/accounts/my`、`/api/transactions/deposit` 等原有接口保持不变，
   答辩演示的原型接口与前端页面用的接口互不影响；
2. **转换只在一处**：金额、状态、类型映射全部集中在 `LegacyMapper`，不散落在 controller；
3. **冲突用条件区分**：`GET /api/transactions` 带 `accountId` 走分页接口，不带则走兼容层的列表接口；
4. **错误体由 `@RestControllerAdvice(assignableTypes = …)` 限定作用范围**，不会影响统一返回结构 `{code,message,data}`；
5. 生产环境把 `app.web.frontend-dir` 留空，静态页交给 Nginx，兼容层仍可保留（或按需关闭）。
