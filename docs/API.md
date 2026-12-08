# 接口文档

## 1. 通用约定

| 项目 | 说明 |
| --- | --- |
| 基础地址 | `http://localhost:8081` |
| 请求格式 | `Content-Type: application/json` |
| 登录凭证 | 请求头 `Authorization: Bearer <token>` |
| 返回格式 | `{ "code": 200, "message": "提示信息", "data": ... }` |
| 在线调试 | 启动后访问 `http://localhost:8081/swagger-ui.html` |

### 1.1 统一返回结构

```json
{
  "code": 200,
  "message": "登录成功",
  "data": {}
}
```

- `code`：业务状态码，成功固定为 `200`。
- `message`：给用户看的提示，失败时可直接展示。
- `data`：具体数据，失败时为 `null`。

### 1.2 状态码

| code | 含义 |
| --- | --- |
| 200 | 成功 |
| 400 | 参数错误、金额格式不合法、余额不足、触发风控、账户已冻结 |
| 401 | 未登录、Token 无效或已过期、用户名或密码错误 |
| 403 | 没有权限（例如普通用户调用管理员接口、操作他人账户） |
| 404 | 用户或账户不存在、接口路径不存在 |
| 405 | 请求方法不支持（例如用 GET 调用只支持 POST 的接口） |
| 409 | 用户名已存在、同一 requestId 的请求正在处理中 |
| 500 | 服务器内部错误 |

除 `/api/auth/**` 外，所有 `/api/**` 接口都需要携带 Token。

### 1.3 金额与幂等约定

- 金额 `amount`：必须大于 0，**最多两位小数**（`@Digits(integer=16, fraction=2)`）。
  传 `100.005` 会返回 `400 金额最多保留两位小数`，而不是被数据库静默四舍五入，
  从根上避免“接口返回值和库内余额不一致”的账实不符。
- 幂等键 `requestId`：存款、取款、转账都可带（最长 64 位，建议用前端生成的 UUID）。
  同一个用户 + 同一个 `requestId` 重复提交时，后端直接**回放上次成功的响应**，不会重复入账；
  两个请求几乎同时到达时，后到的那个返回 `409 该请求正在处理中，请勿重复提交`。

---

## 2. 认证接口

### 2.1 注册

`POST /api/auth/register`

请求体：

```json
{
  "username": "zhangsan",
  "password": "Student@2026",
  "realName": "张三"
}
```

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| username | string | 是 | 3~20 位，只能是字母、数字、下划线 |
| password | string | 是 | 8~30 位，且必须同时包含字母和数字，后端用 BCrypt 加密保存 |
| realName | string | 是 | 真实姓名 |

失败示例：用户名重复返回 `409`，`message` 为“用户名已存在”；
密码不符合规则返回 `400`，`message` 为“密码需 8-30 位，且同时包含字母和数字”。

成功返回：

```json
{
  "code": 200,
  "message": "注册成功",
  "data": {
    "id": 3,
    "username": "zhangsan",
    "realName": "张三",
    "role": "USER"
  }
}
```

失败示例：用户名重复返回 `409`，`message` 为“用户名已存在”。

### 2.2 登录

`POST /api/auth/login`

```json
{
  "username": "demo",
  "password": "Bank@2026"
}
```

成功返回：

```json
{
  "code": 200,
  "message": "登录成功",
  "data": {
    "token": "eyJhbGciOiJIUzI1NiJ9...",
    "user": {
      "id": 2,
      "username": "demo",
      "realName": "演示用户",
      "role": "USER"
    }
  }
}
```

后续请求把 `token` 放到请求头：

```
Authorization: Bearer eyJhbGciOiJIUzI1NiJ9...
```

### 2.3 当前登录用户

`GET /api/users/me`

需要在请求头携带 Token。

```json
{
  "code": 200,
  "message": "success",
  "data": {
    "id": 2,
    "username": "demo",
    "realName": "演示用户",
    "role": "USER"
  }
}
```

---

## 3. 账户接口

### 3.1 开户

`POST /api/accounts/open`

不需要请求体，后端为当前登录用户创建一个账户，卡号以 `6222` 开头。

```json
{
  "code": 200,
  "message": "开户成功",
  "data": {
    "id": 1,
    "accountNo": "6222000000000001",
    "balance": 10000.00,
    "status": 0,
    "statusText": "正常",
    "userId": 2,
    "ownerUsername": "demo",
    "freezeReason": null
  }
}
```

### 3.2 我的账户

`GET /api/accounts/my`

返回当前用户的账户列表（可能多个）。

### 3.3 账户详情

`GET /api/accounts/{id}`

只能查看自己的账户；管理员可以查看任意账户。否则返回 `403`。

### 3.4 管理员查看全部账户

`GET /api/admin/accounts`

仅 `role = ADMIN` 可调用。

### 3.5 冻结 / 解冻账户

`POST /api/admin/accounts/{id}/freeze`

`POST /api/admin/accounts/{id}/unfreeze`

仅管理员可调用。冻结后该账户不能存款、取款、转出或转入。

冻结接口可以带一个可选的请求体，把冻结原因写进 `t_account.freeze_reason`，方便事后追溯：

```json
{
  "reason": "可疑大额转账"
}
```

```json
{
  "code": 200,
  "message": "账户已冻结",
  "data": {
    "id": 2,
    "accountNo": "6222928607332554",
    "balance": 0.00,
    "status": 1,
    "statusText": "冻结",
    "userId": 3,
    "ownerUsername": "tester",
    "freezeReason": "可疑大额转账"
  }
}
```

---

## 4. 交易接口

### 4.1 存款

`POST /api/transactions/deposit`

```json
{
  "accountId": 1,
  "amount": 100.00,
  "requestId": "b1f6c0d2-8f0e-4a1f-9c11-6a7b2d3e4f50"
}
```

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| accountId | number | 是 | 账户 ID，必须是自己的账户 |
| amount | number | 是 | 大于等于 0.01，最多两位小数 |
| requestId | string | 否 | 幂等键，最长 64 位；同用户重复提交同一 requestId 只入账一次 |

成功返回：

```json
{
  "code": 200,
  "message": "存款成功",
  "data": {
    "transactionId": 1,
    "accountId": 1,
    "amount": 100.00,
    "balance": 10100.00
  }
}
```

### 4.2 取款

`POST /api/transactions/withdraw`

请求体同存款。余额不足时返回 `400`，`message` 为“账户余额不足”。

```json
{
  "code": 200,
  "message": "取款成功",
  "data": {
    "transactionId": 2,
    "accountId": 1,
    "amount": 30.00,
    "balance": 10070.00
  }
}
```

### 4.3 转账

`POST /api/transactions/transfer`

```json
{
  "fromAccountId": 1,
  "toAccountNo": "6222928607332554",
  "amount": 200.00,
  "requestId": "9d2c1a44-3e5f-4b6a-8c7d-0e1f2a3b4c5d",
  "remark": "六月房租"
}
```

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| fromAccountId | number | 是 | 转出账户，必须是自己的账户 |
| toAccountNo | string | 二选一 | 收款账号（16~32 位），**优先使用**；真实场景用户只知道对方卡号 |
| toAccountId | number | 二选一 | 收款账户 ID，兼容旧调用；两个都不传返回 400 |
| amount | number | 是 | 大于 0，最多两位小数，单笔不超过 5000 |
| requestId | string | 否 | 幂等键，重复提交只转账一次 |
| remark | string | 否 | 备注，最长 100 位，会拼进流水备注 |

成功返回：

```json
{
  "code": 200,
  "message": "转账成功",
  "data": {
    "outTransactionId": 3,
    "inTransactionId": 4,
    "fromAccountId": 1,
    "toAccountId": 2,
    "amount": 200.00,
    "fromBalance": 9870.00,
    "toBalance": 200.00
  }
}
```

可能的风控提示：

- 触发风控：单笔转账金额不能超过 5000 元
- 触发风控：今日累计转出金额不能超过 20000 元
- 触发风控：1 分钟内转账次数过多，请稍后再试

### 4.4 查询交易流水

`GET /api/transactions?accountId=1&page=1&size=10`

| 参数 | 必填 | 默认值 | 说明 |
| --- | --- | --- | --- |
| accountId | 是 | - | 账户 ID；普通用户只能查自己的账户，管理员可查任意账户 |
| page | 否 | 1 | 页码，从 1 开始（小于 1 按 1 处理） |
| size | 否 | 10 | 每页条数，最大 50（超过按 50 处理） |

```json
{
  "code": 200,
  "message": "success",
  "data": {
    "total": 3,
    "page": 1,
    "size": 10,
    "records": [
      {
        "id": 4,
        "accountId": 1,
        "type": "TRANSFER_OUT",
        "amount": 200.00,
        "remark": "转账给 6222928607332554",
        "createTime": "2026-11-17T09:20:00"
      }
    ]
  }
}
```

流水类型：`DEPOSIT`（存款）、`WITHDRAW`（取款）、`TRANSFER_IN`（转入）、`TRANSFER_OUT`（转出）。

---

## 5. 快速验证

可以直接用仓库根目录的 `test.http`（IntelliJ IDEA / VS Code REST Client）按顺序执行，也可以使用 Swagger 页面。演示账号（只在 `dev`、`demo` profile 下由 `DataInitializer` 写入）：

| 账号 | 密码 | 角色 |
| --- | --- | --- |
| demo | Bank@2026 | USER |
| admin | Admin@2026 | ADMIN |

启动方式：

```bash
# 演示环境（H2 文件数据库，无需装 MySQL）
cd backend/digital-bank && ./mvnw spring-boot:run -Dspring-boot.run.profiles=demo

# 本地开发（MySQL，口令等默认值见 application-dev.properties）
cd backend/digital-bank && ./mvnw spring-boot:run -Dspring-boot.run.profiles=dev

# 生产/答辩：不启用 dev/demo，必须显式提供环境变量
DB_USERNAME=root DB_PASSWORD=*** JWT_SECRET=至少32字符的随机串 java -jar digital-bank.jar
```

生产环境**不再有写死的数据库口令和 JWT 密钥**：`application.properties` 里 `DB_PASSWORD` 默认空、
`JWT_SECRET` 默认空（为空时启动生成临时随机密钥并打 WARN），`app.seed.enabled` 默认 `false`，
不会把演示账号带进正式环境。

---

## 6. 前端兼容层接口

`frontend/` 里的页面是另一套契约（小写路径、金额用“分”、成功体不包 `{code,message,data}`）。
为了让前端不改一行代码就能连后端，`compat/` 包提供下面这组接口，**返回结构与前端 `demo-api.js` 完全一致**：

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/api/login` | 登录，返回 `{token, user:{id,username,displayName,role,customerNo,riskTier}}`，无需 Token |
| GET | `/api/session` | 当前登录用户（结构同上，无 token 字段） |
| GET | `/api/accounts` | `{accounts:[{id,accountNo,accountName,accountType,currency,balanceCents,availableBalanceCents,status,...}]}` |
| GET | `/api/transactions?limit=100` | 不含 `accountId` 时按 limit 汇总本人（管理员为全部）交易 |
| POST | `/api/transactions` | 统一入口：`{requestId,type,accountId,amountCents,note,targetAccountNo?,externalBankCode?}` |
| GET | `/api/ledger?limit=100` | 明细 `{entries:[{id,accountId,accountNo,direction,amountCents,balanceAfterCents,description,createdAt}]}` |
| GET | `/api/admin/transactions?limit=100` | 管理员全量交易（普通用户 403） |
| POST | `/api/admin/transactions/{id}/review` | 人工复核，演示环境未开启复核 → 409 |

约定：

1. 金额一律用“分”的整数（`amountCents`），后端内部仍是 `BigDecimal` 元，换算在 `compat/LegacyMapper` 一处完成；
2. 错误体是 `{"error":{"code":"409","message":"..."}}`，`code` 为字符串，与前端 `payload.error?.code` 对齐；
3. `type` 支持 `DEPOSIT`、`WITHDRAW`、`TRANSFER_INTERNAL`；`TRANSFER_EXTERNAL` 暂返回 400；
4. 幂等沿用 `requestId`：同一用户重复提交只入账一次；
5. `GET /api/transactions` 带 `accountId` 时仍走原来的分页接口（两套接口用 `params` 条件区分，不冲突）。

静态页托管：`dev`/`demo` profile 下 `app.web.frontend-dir=file:../../frontend/`，
访问 `http://localhost:8081/` 即可打开前端页面，同源请求不会再触发跨域。
