# 前端与后端接口对齐建议

> **状态更新（2026-12）**：后端已新增 `compat/` 兼容层，本文档列出的差异**已由后端适配完成**，前端不需要改代码。本文档保留下来作为两份契约的对照说明，附录里的改造方案仅在必须改前端时执行。

> 本文是后端组给前端组的交接说明。小组评审决定：**前端页面由前端组负责改造，后端只提供接口事实与改造清单**。
> 当前 `frontend/demo-api.js` 是一套用 `localStorage` 模拟 HTTP 的演示实现，路径、字段、角色命名与真实后端都不一致，
> 两侧不能直接联调。下面按“差在哪 → 怎么改 → 改完怎么验”给具体步骤。

---

## 1. 现状：两套契约对照

| 能力 | 前端 mock（`frontend/demo-api.js`） | 真实后端（`backend/digital-bank`） |
| --- | --- | --- |
| 登录 | `POST /api/login` → `{ token, user }` | `POST /api/auth/login` → `{ code, message, data: { token, user } }` |
| 当前用户 | `GET /api/session` | `GET /api/users/me` |
| 账户列表 | `GET /api/accounts` → `{ accounts: [...] }` | `GET /api/accounts/my` → `data: [ AccountVO ]` |
| 流水 | `GET /api/ledger`、`GET /api/transactions?limit=` | `GET /api/transactions?accountId=&page=&size=` → 分页对象 |
| 交易提交 | `POST /api/transactions`（`type` 区分存/取/转） | 三个独立接口：`/deposit`、`/withdraw`、`/transfer` |
| 管理员复核 | `GET /api/admin/transactions`、`POST /api/admin/transactions/{id}/review` | **未实现**（后端只有风控拦截，没有人工复核队列） |
| 金额单位 | 整数分 `amountCents` | `BigDecimal` 元，字符串/数字均可，**最多两位小数** |
| 角色 | `CUSTOMER` / `ADMIN` | `USER` / `ADMIN` |
| 账户状态 | `ACTIVE` / `FROZEN` | `0 正常` / `1 冻结`，另附 `statusText` 中文 |
| 幂等 | 前端自己按 `requestId` 去重 | 后端已支持 `requestId`（`t_idempotency`），重复提交回放上次结果 |
| 错误 | 抛 `DemoApiError(status, code, message)` | `{ code, message, data: null }`，HTTP 状态码与 `code` 一致 |

结论：**页面视觉不用动，数据层需要换掉**。改造范围集中在 `demo-api.js` 与 `app.js` 的调用处。

---

## 2. 改造清单（按顺序做）

### 2.1 换掉请求层

把 `demoRequest(path, options)` 替换成真实 `fetch` 封装，其余 UI 代码只改字段名：

```js
// frontend/api.js（新建）：真实后端请求封装
const BASE_URL = 'http://localhost:8081';
const TOKEN_KEY = 'digital_bank_token';

export class ApiError extends Error {
  constructor(status, code, message) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

export function getToken() {
  return localStorage.getItem(TOKEN_KEY) ?? '';
}

export function setToken(token) {
  if (token) localStorage.setItem(TOKEN_KEY, token);
  else localStorage.removeItem(TOKEN_KEY);
}

export async function apiRequest(path, { method = 'GET', body, needAuth = true } = {}) {
  const headers = { 'Content-Type': 'application/json' };
  if (needAuth && getToken()) headers.Authorization = `Bearer ${getToken()}`;

  const response = await fetch(BASE_URL + path, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body)
  });

  let payload = null;
  try {
    payload = await response.json();
  } catch {
    throw new ApiError(response.status, response.status, `服务返回了非 JSON 内容（HTTP ${response.status}）`);
  }

  if (!response.ok || payload.code !== 200) {
    // 后端统一结构：{ code, message, data }
    throw new ApiError(response.status, payload.code, payload.message || '请求失败');
  }
  return payload.data;
}
```

### 2.2 接口路径与参数对照表

| 页面动作 | 改成调用 | 说明 |
| --- | --- | --- |
| 登录 | `apiRequest('/api/auth/login', { method: 'POST', body: { username, password }, needAuth: false })` | 成功后 `setToken(data.token)` |
| 恢复会话 | `apiRequest('/api/users/me')` | 失败（401）即跳登录页 |
| 我的账户 | `apiRequest('/api/accounts/my')` | 返回数组，取 `[0]` 或让用户选 |
| 开户 | `apiRequest('/api/accounts/open', { method: 'POST' })` | 无请求体 |
| 存款 | `apiRequest('/api/transactions/deposit', { method: 'POST', body: { accountId, amount, requestId } })` | 见 2.3 金额换算 |
| 取款 | `apiRequest('/api/transactions/withdraw', { method: 'POST', body: { accountId, amount, requestId } })` | 余额不足返回 400 |
| 转账 | `apiRequest('/api/transactions/transfer', { method: 'POST', body: { fromAccountId, toAccountNo, amount, remark, requestId } })` | **用卡号 `toAccountNo`**，不是账户 ID |
| 流水 | `apiRequest('/api/transactions?accountId=1&page=1&size=10')` | 返回 `{ total, page, size, records }` |
| 管理员账户列表 | `apiRequest('/api/admin/accounts')` | 需要 ADMIN token |
| 冻结 / 解冻 | `apiRequest('/api/admin/accounts/{id}/freeze', { method: 'POST', body: { reason: '可疑交易' } })` | 冻结原因可选 |
| 管理员复核 | **后端暂无此接口** | 见第 4 节的两个选项 |

### 2.3 金额：整数分 → 元（两位小数）

mock 里所有金额都是整数分（`amountCents`），后端是 `BigDecimal` 元。建议在 UI 层继续用“分”做整数运算，**只在请求边界换算**：

```js
// 分 → 元字符串，避免浮点误差
export function centsToYuan(cents) {
  return (cents / 100).toFixed(2);
}

// 元 → 分，用于回显
export function yuanToCents(yuan) {
  return Math.round(Number(yuan) * 100);
}

// 请求体里的金额
const body = { accountId, amount: centsToYuan(amountCents), requestId: crypto.randomUUID() };
```

注意：后端会拒绝超过两位小数的金额（`400 金额最多保留两位小数`），所以**不要**直接传 `100.005` 这类值。

### 2.4 角色与状态字段

- 角色：把前端 `CUSTOMER` 全部换成 `USER`；判断管理员仍用 `role === 'ADMIN'`。
- 账户状态：`status` 是数字（`0` 正常 / `1` 冻结），**展示一律用后端给的 `statusText`**（“正常”“冻结”），
  不要在前端自己拼中文，避免以后加状态要改两处。
- 流水类型：后端是 `DEPOSIT` / `WITHDRAW` / `TRANSFER_IN` / `TRANSFER_OUT`，前端的“转账”要按方向读成两种类型。

### 2.5 幂等键

后端已实现幂等，前端提交资金类请求时统一带上 `requestId: crypto.randomUUID()`。
好处：用户网络抖动连点两次、或刷新后重试，后端只会入账一次并回放上次结果。
若两个请求几乎同时到达，第二个会收到 `409 该请求正在处理中，请勿重复提交`，前端提示“请勿重复提交”即可。

### 2.6 跨域

后端 `WebConfig` 已允许任意来源（`allowedOriginPatterns("*")`），本地 `http://127.0.0.1:5173` 之类的静态页可以直接调 `http://localhost:8081`；
若前端用 `file://` 打开页面，浏览器会因 Origin 为 `null` 拒绝，建议用 `python -m http.server` 之类的本地静态服务。

---

## 3. 演示账号

| 账号 | 密码 | 角色 | 前置条件 |
| --- | --- | --- | --- |
| demo | Bank@2026 | USER | 后端以 `demo` 或 `dev` profile 启动（H2 演示库自带余额 10000.00） |
| admin | Admin@2026 | ADMIN | 同上 |

代码里 `admin` 是管理员，可以看所有账户、冻结账户、查询任意账户流水。

---

## 4. 管理员“人工复核”怎么办

mock 里有一整套 `UNDER_REVIEW` / 复核通过或拒绝的流程，后端没有实现（需求只要求“转账触发风控拦截”，不要求人工复核队列）。两个选项：

**选项 A（推荐，前端先对齐，不改后端）**
页面保留复核面板，但数据来源标注为“演示数据”，并在页面上写明“真实后端为直接拦截”，避免答辩时被问“这个按钮调的是哪个接口”。

**选项 B（后端补接口，约半天工作量）**
后端新增：

1. `t_transaction` 增加 `status`（`SUCCESS` / `UNDER_REVIEW` / `FAILED`）与 `risk_level` 字段；
2. 转账命中 `REVIEW` 级别时只冻结资金（记 `UNDER_REVIEW`，不入账）；
3. `GET /api/admin/transactions?status=UNDER_REVIEW`、`POST /api/admin/transactions/{id}/review`（`approve` / `reject`）。

如果课程答辩需要展示“风控 + 人工复核”的完整闭环，建议选 B；否则选 A 更省时间。

---

## 5. 改完怎么验收

1. 后端启动：`cd backend/digital-bank && ./mvnw spring-boot:run -Dspring-boot.run.profiles=demo`
2. 打开 Swagger `http://localhost:8081/swagger-ui.html`，确认接口可用；
3. 前端用本地静态服务打开页面，按“登录 → 查账户 → 存款 → 转账 → 查流水”走一遍；
4. 用浏览器 Network 面板核对：请求头带 `Authorization: Bearer`、请求体金额是两位小数的元、响应是 `{code,message,data}`；
5. 故意重复点“转账”两次（同一 `requestId`），确认流水只多 2 条（转出 + 转入）；
6. 用 admin 登录，确认能看到全部账户、能冻结 demo 的账户，冻结后 demo 再转账提示“账户已冻结”。

---

## 6. 需要前端组回填的信息

改完后请在 `README.md` 的“前端预览”一节补上：

- 前端调用的是 `http://localhost:8081` 还是打包后的同源地址；
- 是否采用第 4 节的选项 A 或 B；
- 演示截图/录屏的存放路径（P0 交付物，见 `docs/TRACEABILITY.md`）。
