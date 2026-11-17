# 需求—设计—代码—测试 对照表

本文件用于检查《需求规格说明书》中的用例是否都有对应的设计、代码和测试，也方便答辩时快速定位。

---

## 1. 核心用例覆盖情况

需求说明书中的用例编号为 1~6、17（中间编号未使用）。下表按原编号对照。

| 需求编号 | 用例 | 设计文档中的位置 | 代码位置 | 接口 | 测试 | 状态 |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | 用户注册 | 2.2.1 用户模块 | `user/UserService.java`、`user/UserController.java` | `POST /api/auth/register` | UT-01、UT-02 | 已完成 |
| 2 | 用户登录 | 2.2.1 用户模块 | `user/UserService.java`、`common/JwtUtil.java`、`common/AuthInterceptor.java` | `POST /api/auth/login` | UT-01、UT-03、IT-01、IT-02 | 已完成 |
| 3 | 开户 | 2.2.1 账户模块 | `account/AccountService.java`、`account/AccountController.java` | `POST /api/accounts/open` | UT-13、IT-03 | 已完成 |
| 4 | 存款 | 2.2.1 存款序列图 | `transaction/TransactionService.deposit` | `POST /api/transactions/deposit` | UT-04、IT-04 | 已完成 |
| 5 | 取款 | 2.2.1 取款序列图 | `transaction/TransactionService.withdraw` | `POST /api/transactions/withdraw` | UT-05、UT-06、IT-05 | 已完成 |
| 6 | 转账 | 2.2.1 转账序列图、2.2.2 转账活动图 | `transaction/TransactionService.transfer` | `POST /api/transactions/transfer` | UT-07、UT-08、UT-09、IT-06、IT-07、IT-11 | 已完成 |
| 17 | 交易流水查询 | 2.2.1 交易模块 | `transaction/TransactionService.history` | `GET /api/transactions` | UT-12、IT-13 | 已完成 |
| 补充 | 管理员冻结 / 解冻账户 | 需求中的“系统管理员”角色 | `account/AccountService.freeze/unfreeze` | `POST /api/admin/accounts/{id}/freeze`、`/unfreeze` | UT-09、UT-10、IT-10、IT-12 | 已完成 |
| 补充 | 风控拦截 | 设计图“金额 > 5000 拦截” | `risk/RiskService.java` | 转账接口内部调用 | UT-08、IT-07 | 已完成 |
| 补充 | 查看当前用户 | 用户模块 | `user/UserController.me` | `GET /api/users/me` | IT-01 后验证 | 已完成 |

---

## 2. 非功能需求覆盖情况

| 非功能需求 | 实现方式 | 验证 |
| --- | --- | --- |
| 核心接口 2 秒内返回 | 单表查询、索引、简单业务逻辑 | 手工测试均在 1 秒内，未做正式压测 |
| 转账三方一致（扣款、入账、流水） | `@Transactional` + 悲观锁 | UT-09 冻结转入账户后转账失败，余额不变 |
| 密码加密 | BCrypt（`BCryptPasswordEncoder`） | UT-01 断言密文以 `$2` 开头 |
| Token 鉴权 | JWT + `AuthInterceptor` | IT-02 无 Token 返回 401 |
| 统一返回 `{code,message,data}` | `common/Result.java` + `GlobalExceptionHandler` | 所有接口统一返回 |
| Controller-Service-Mapper 三层 | Controller → Service → Repository | 包结构与 DESIGN.md 一致 |
| JDK17 + MySQL8 + Node18 | 后端 Java 17，MySQL 8，前端测试 Node 18+ | 本机验证 |
| 不强制 Docker | 提供 Maven 运行和 jar 运行两种方式 | DEPLOY.md |

---

## 3. 交付物检查

| 交付物 | 状态 | 位置 / 说明 |
| --- | --- | --- |
| 项目源代码 | 已完成 | `backend/digital-bank`、`frontend` |
| 数据库建表脚本 | 已完成 | `backend/init.sql` |
| 接口文档 | 已完成 | `docs/API.md` |
| 部署文档 | 已完成 | `docs/DEPLOY.md` |
| 测试文档 / 测试报告 | 已完成 | `docs/TEST.md` |
| 系统设计说明 | 已完成 | `docs/DESIGN.md` |
| README | 已完成 | `README.md` |
| 接口调试文件 | 已完成 | `test.http`、Swagger |
| 需求规格说明书 | 学生本地已有 | 未放入仓库，避免个人信息公开 |
| 设计规格说明书 | 学生本地已有 | 未放入仓库，避免个人信息公开 |
| UML 图源文件 | 待补充 | 设计文档中有图片，但没有 `.puml` / `.drawio` 源文件 |
| 演示截图 / 录屏 | 待补充 | 答辩前建议截取登录、转账、风控、冻结账户 4 张图 |
| 4 个 Sprint 迭代记录 | 待补充 | 需求写了 4 个 Sprint，仓库还没有迭代计划/回顾文档 |
| 前端直连后端 | 待补充 | 当前前端是 `localStorage` 演示版，后端接口需用 Swagger 演示 |
| 性能测试报告 | 待补充 | 目前只有手工验证，没有 JMeter 报告 |

> 上面 5 项“待补充”不影响代码运行和核心用例验收，但如果课程要求提交完整过程材料，建议在答辩前补齐，尤其是 **Sprint 记录** 和 **演示截图**。

---

## 4. 与设计说明书的差异

| 设计说明书写法 | 实际实现 | 是否需要改文档 |
| --- | --- | --- |
| Mapper 层 | JPA Repository | 不需要，属于实现方式差异，职责相同 |
| Vue3 + Vite + Element Plus | 原生 HTML/CSS/JS | 建议在答辩时说明“前端为演示版”，或后续再改 |
| 表名 `t_user` / `t_account` / `t_transaction` | 一致 | 不需要 |
| 单笔 5000 风控 | 单笔 5000 + 单日 20000 + 每分钟 5 笔 | 可在设计文档补一句“扩展了两条规则” |
| 部署图含 Vue 静态资源 | 当前是静态 HTML | 部署方式相同，都是静态文件 |

---

## 5. 答辩演示建议

1. 先打开 GitHub Pages 前端，演示登录、转账、风控提示；
2. 再打开 Swagger，用 `demo` 账号登录，展示真实接口返回；
3. 演示转账 6000 元被风控拦截；
4. 用 `admin` 登录，冻结一个账户，再演示转账失败；
5. 打开 `docs/TEST.md`，说明 14 个自动化测试全部通过；
6. 打开 `backend/init.sql`，说明三张表和外键、索引。

演示顺序与 `docs/TEST.md` 中的 IT-01 ~ IT-14 对应。
