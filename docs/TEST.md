# 测试说明与测试报告

## 1. 测试目标

验证数字银行核心业务是否满足需求规格说明书中的用例：

1. 用户注册、登录、Token 鉴权
2. 开户、查询自己的账户
3. 存款、取款、转账
4. 转账时余额校验、账户状态校验、风控拦截
5. 管理员冻结 / 解冻账户
6. 交易流水查询
7. 统一返回格式与异常提示

---

## 2. 测试环境

| 项目 | 内容 |
| --- | --- |
| 操作系统 | Windows 11 |
| JDK | 17.0.20 |
| 后端 | Spring Boot 4.1.1 |
| 测试数据库 | H2 内存数据库（MySQL 兼容模式） |
| 测试框架 | JUnit 5 + Spring Boot Test |
| 前端测试 | Node.js 内置 `node:test` |

测试使用独立的 `test` profile，配置在 `backend/digital-bank/src/test/resources/application-test.properties`，不会连接本机 MySQL，也不会污染正式数据。

---

## 3. 自动化测试

### 3.1 运行方法

```powershell
cd backend/digital-bank
.\mvnw.cmd test
```

测试报告生成在：

```
backend/digital-bank/target/surefire-reports/
```

### 3.2 测试结果

最近一次执行结果：

```
Tests run: 14, Failures: 0, Errors: 0, Skipped: 0
BUILD SUCCESS
```

| 测试类 | 用例数 | 说明 |
| --- | --- | --- |
| `DigitalBankApplicationTests` | 1 | Spring 容器能否正常启动 |
| `UserServiceTest` | 3 | 注册、重复用户名、错误密码 |
| `AccountServiceTest` | 10 | 开户、存款、取款、转账、风控、冻结、越权、流水 |
| 合计 | 14 | 全部通过 |

### 3.3 测试用例明细

| 编号 | 测试方法 | 输入 / 场景 | 预期结果 | 结果 |
| --- | --- | --- | --- | --- |
| UT-01 | `UserServiceTest.registerShouldEncryptPasswordAndLoginShouldReturnToken` | 注册 `student01`，再登录 | 密码以 `$2` 开头（BCrypt），登录返回 token | 通过 |
| UT-02 | `UserServiceTest.duplicateUsernameShouldFail` | 重复注册 `student02` | 抛出 409，提示“用户名已存在” | 通过 |
| UT-03 | `UserServiceTest.wrongPasswordShouldFail` | 正确用户名 + 错误密码 | 抛出 401 | 通过 |
| UT-04 | `AccountServiceTest.depositShouldIncreaseBalanceAndSaveTransaction` | 存款 100 | 余额 100，新增 1 条 DEPOSIT 流水 | 通过 |
| UT-05 | `AccountServiceTest.withdrawShouldDecreaseBalance` | 先存 100，再取 40 | 余额 60 | 通过 |
| UT-06 | `AccountServiceTest.withdrawWithInsufficientBalanceShouldFail` | 余额 100，取 200 | 抛“余额不足”，余额仍为 100 | 通过 |
| UT-07 | `AccountServiceTest.transferShouldUpdateBothAccountsAndSaveTwoTransactions` | 存 1000，转 200 | 转出 800、转入 200，共 3 条流水（1 存 + 2 转） | 通过 |
| UT-08 | `AccountServiceTest.transferOverSingleLimitShouldBeBlockedByRisk` | 转账 6000 | 被风控拦截，余额不变 | 通过 |
| UT-09 | `AccountServiceTest.transferToFrozenAccountShouldFail` | 转入账户已冻结 | 抛“转入账户已冻结，无法转账” | 通过 |
| UT-10 | `AccountServiceTest.frozenAccountCannotDeposit` | 冻结账户存款 | 抛“账户已冻结” | 通过 |
| UT-11 | `AccountServiceTest.cannotOperateAnotherUsersAccount` | 用户 B 操作用户 A 的账户 | 抛出 403 | 通过 |
| UT-12 | `AccountServiceTest.historyShouldReturnOwnTransactionsInDescOrder` | 存 100、取 30 后查流水 | 共 2 条，WITHDRAW 在前 | 通过 |
| UT-13 | `AccountServiceTest.openAccountShouldCreateAccountForUser` | 为已有用户开户 | 卡号以 `6222` 开头、共 16 位，余额 0，状态正常 | 通过 |
| UT-14 | `DigitalBankApplicationTests.contextLoads` | 启动 Spring 容器 | 无异常 | 通过 |

### 3.4 前端演示数据测试

```powershell
node --test tests/demo-api.test.mjs
```

结果：

```
tests 3
pass 3
fail 0
```

覆盖：客户登录/存款/查询账户、重复 `requestId` 不重复入账、管理员复核转账。

---

## 4. 手工接口测试

使用 `demo` profile 启动后端后，通过 Swagger 或 `test.http` 按顺序执行。

| 编号 | 操作 | 请求 | 预期状态码 | 实际结果 |
| --- | --- | --- | --- | --- |
| IT-01 | 客户登录 | `POST /api/auth/login`，demo / Bank@2026 | 200 | 返回 token 和用户信息 |
| IT-02 | 未登录访问 | `GET /api/accounts/my`，不带 Token | 401 | 返回 401 |
| IT-03 | 查询我的账户 | `GET /api/accounts/my` | 200 | 账户 `6222000000000001`，余额 10000.00 |
| IT-04 | 存款 100 | `POST /api/transactions/deposit` | 200 | 余额 10100.00 |
| IT-05 | 取款 30 | `POST /api/transactions/withdraw` | 200 | 余额 10070.00 |
| IT-06 | 转账 200 | `POST /api/transactions/transfer` | 200 | 转出余额 9870.00，转入账户到账 200.00 |
| IT-07 | 单笔转账 6000 | 同上 | 400 | 提示“触发风控：单笔转账金额不能超过 5000 元” |
| IT-08 | 管理员登录 | admin / Admin@2026 | 200 | 返回 ADMIN 角色 token |
| IT-09 | 管理员查看全部账户 | `GET /api/admin/accounts` | 200 | 返回账户列表 |
| IT-10 | 冻结账户 | `POST /api/admin/accounts/2/freeze` | 200 | `status = 1`，提示“账户已冻结” |
| IT-11 | 向冻结账户转账 | `POST /api/transactions/transfer` | 400 | 提示“转入账户已冻结，无法转账” |
| IT-12 | 解冻账户 | `POST /api/admin/accounts/2/unfreeze` | 200 | `status = 0`，提示“账户已解冻” |
| IT-13 | 查询流水 | `GET /api/transactions?accountId=1&page=1&size=10` | 200 | 返回分页流水，按时间倒序 |
| IT-14 | 普通用户访问管理员接口 | `GET /api/admin/accounts`，带 demo token | 403 | 提示“只有管理员可以执行该操作” |

> 说明：表中的金额是同一轮连续操作的结果；如果重新启动 demo 并删除 `data/` 目录，余额会恢复为 10000.00。

---

## 5. 关键测试场景说明

### 5.1 转账一致性

转账接口加了 `@Transactional`。测试中先让转入账户冻结，再发起转账，确认：

- 接口返回失败；
- 转出账户余额没有变化；
- 没有新增转出/转入流水。

这说明扣款、入账、写流水在同一个事务里，任意一步失败都会整体回滚。

### 5.2 余额不足

取款和转账都会在扣款前比较余额。测试验证失败后余额保持原值，不会出现负数。

### 5.3 风控规则

| 规则 | 阈值 | 测试值 | 结果 |
| --- | --- | --- | --- |
| 单笔限额 | 5000 元 | 6000 元 | 拦截 |
| 单日累计转出 | 20000 元 | 未单独构造大额累计场景 | 代码已实现 |
| 1 分钟转账次数 | 5 笔 | 未单独构造高频场景 | 代码已实现 |

课程项目重点验证单笔限额；累计和频率规则通过阅读代码和手工连续转账验证。

### 5.4 权限

- 未携带 Token：401。
- 普通用户调用管理员接口：403。
- 操作他人账户：403。
- 查询他人流水：403。

---

## 6. 性能测试

需求要求核心接口在 2 秒内返回。本项目没有引入 JMeter 等压测工具，采用本机手工测试：

- 登录、账户查询、存款、取款、转账在本机均在 1 秒内返回；
- 转账包含两次账户更新和两条流水插入，仍在 2 秒内完成；
- 数据量为课程演示级别（几十条流水），未做高并发压测。

如果后续需要正式性能报告，可以使用 JMeter 对 `/api/transactions/transfer` 做 50 并发测试，并记录平均响应时间、TPS 和错误率。

---

## 7. 缺陷记录

| 编号 | 现象 | 原因 | 处理 |
| --- | --- | --- | --- |
| BUG-01 | 转账测试期望 2 条流水，实际 3 条 | 测试前先存了 1000 元，多出 1 条 DEPOSIT 流水 | 把断言改为 3，并加注释说明 |
| BUG-02 | 接口返回的中文是乱码 | Maven 未指定源码编码，Windows 下按 GBK 编译 UTF-8 文件 | `pom.xml` 增加 UTF-8 编码，响应强制 UTF-8 |
| BUG-03 | 连接 MySQL 报 `Public Key Retrieval is not allowed` | MySQL 8 认证方式需要允许公钥检索 | JDBC URL 增加 `allowPublicKeyRetrieval=true&useSSL=false` |
| BUG-04 | 本机 MySQL root 密码未知，无法启动 | 环境问题，不是代码问题 | 增加 `demo` profile，用 H2 文件库演示；MySQL 密码通过环境变量配置 |

---

## 8. 测试结论

- 14 个后端自动化测试全部通过；
- 3 个前端演示数据测试全部通过；
- 需求中的注册、登录、开户、存款、取款、转账、流水查询、冻结账户均有对应用例；
- 转账事务、余额校验、权限校验、风控拦截均验证通过；
- 系统达到课程实验的验收要求。
