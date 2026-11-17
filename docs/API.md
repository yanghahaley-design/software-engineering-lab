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
| 400 | 参数错误、余额不足、触发风控、账户已冻结 |
| 401 | 未登录、Token 无效或已过期、用户名或密码错误 |
| 403 | 没有权限（例如普通用户调用管理员接口、操作他人账户） |
| 404 | 用户或账户不存在 |
| 409 | 用户名已存在 |
| 500 | 服务器内部错误 |

除 `/api/auth/**` 外，所有 `/api/**` 接口都需要携带 Token。

---

## 2. 认证接口

### 2.1 注册

`POST /api/auth/register`

请求体：

```json
{
  "username": "zhangsan",
  "password": "123456",
  "realName": "张三"
}
```

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| username | string | 是 | 3~20 位 |
| password | string | 是 | 6~30 位，后端用 BCrypt 加密保存 |
| realName | string | 是 | 真实姓名 |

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
    "ownerUsername": "demo"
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
    "ownerUsername": "tester"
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
  "amount": 100.00
}
```

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| accountId | number | 是 | 账户 ID |
| amount | number | 是 | 大于等于 0.01 |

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
  "toAccountId": 2,
  "amount": 200.00
}
```

| 字段 | 类型 | 必填 | 说明 |
| --- | --- | --- | --- |
| fromAccountId | number | 是 | 转出账户，必须是自己的账户 |
| toAccountId | number | 是 | 转入账户，不能和转出账户相同 |
| amount | number | 是 | 大于 0，单笔不超过 5000 |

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
| accountId | 是 | - | 账户 ID，只能查自己的账户 |
| page | 否 | 1 | 页码，从 1 开始 |
| size | 否 | 10 | 每页条数，最大 50 |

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

可以直接用仓库根目录的 `test.http`（IntelliJ IDEA / VS Code REST Client）按顺序执行，也可以使用 Swagger 页面。演示账号：

| 账号 | 密码 | 角色 |
| --- | --- | --- |
| demo | Bank@2026 | USER |
| admin | Admin@2026 | ADMIN |
