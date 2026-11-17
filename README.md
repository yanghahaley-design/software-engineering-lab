# 数字银行核心业务模拟系统

软件工程课程实验项目：模拟一个数字银行的核心业务，包含用户注册登录、开户、存款、取款、转账、交易流水、风控拦截和管理员冻结账户。

项目采用**前后端分离 + 模块化单体**架构，后端使用 Spring Boot + JPA + MySQL，前端是可直接部署到 GitHub Pages 的静态页面。

> 说明：当前 `frontend` 是使用浏览器 `localStorage` 的演示版，方便在 GitHub Pages 上直接展示交互；后端提供真实的 REST 接口，可通过 Swagger 或 `test.http` 演示，两者共用同一套演示账号。

---

## 1. 功能清单

| 模块 | 功能 | 状态 |
| --- | --- | --- |
| 用户 | 注册、登录、JWT 鉴权、查询当前用户 | 已完成 |
| 账户 | 开户、我的账户、账户详情 | 已完成 |
| 交易 | 存款、取款、转账、分页查询流水 | 已完成 |
| 风控 | 单笔限额、单日累计限额、1 分钟频率限制 | 已完成 |
| 管理员 | 查看全部账户、冻结 / 解冻账户 | 已完成 |
| 公共 | 统一返回 `{code,message,data}`、全局异常处理 | 已完成 |

---

## 2. 技术栈

| 层次 | 技术 |
| --- | --- |
| 后端 | Java 17、Spring Boot 4.1.1、Spring Data JPA、Bean Validation |
| 鉴权 | JWT（jjwt 0.11.5）、自定义拦截器、BCrypt |
| 数据库 | MySQL 8.0；demo 模式使用 H2 文件数据库 |
| 接口文档 | SpringDoc OpenAPI（Swagger UI） |
| 前端 | 原生 HTML / CSS / JavaScript，无构建步骤 |
| 测试 | JUnit 5、Spring Boot Test、H2、Node.js `node:test` |
| 部署 | Maven、可执行 jar、GitHub Pages |

---

## 3. 快速开始

### 3.1 方式一：demo 模式（不需要安装 MySQL）

```powershell
cd backend/digital-bank
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=demo"
```

启动后：

- 后端：<http://localhost:8081>
- Swagger：<http://localhost:8081/swagger-ui.html>
- 数据库：`backend/digital-bank/data/` 下的 H2 文件

### 3.2 方式二：MySQL 模式

```powershell
# 1. 建库建表（PowerShell 不支持 < 重定向，交给 cmd 执行）
cmd /c "mysql -u root -p --default-character-set=utf8mb4 < backend\init.sql"

# 2. 配置密码（二选一）
#    方式 A：环境变量
$env:DB_PASSWORD = "你的MySQL密码"
#    方式 B：新建 backend/digital-bank/application-local.properties
#    spring.datasource.password=你的MySQL密码

# 3. 启动
cd backend/digital-bank
.\mvnw.cmd spring-boot:run
```

数据库默认库名 `digital_bank`，默认端口 `8081`。详细步骤和常见问题见 [`docs/DEPLOY.md`](docs/DEPLOY.md)。

### 3.3 演示账号

首次启动会自动创建：

| 账号 | 密码 | 角色 | 说明 |
| --- | --- | --- | --- |
| demo | Bank@2026 | USER | 自带一个余额 10000 元的账户 |
| admin | Admin@2026 | ADMIN | 可查看、冻结、解冻账户 |

---

## 4. 接口一览

| 方法 | 路径 | 说明 | 需要登录 |
| --- | --- | --- | --- |
| POST | `/api/auth/register` | 注册 | 否 |
| POST | `/api/auth/login` | 登录，返回 token | 否 |
| GET | `/api/users/me` | 当前登录用户 | 是 |
| POST | `/api/accounts/open` | 开户 | 是 |
| GET | `/api/accounts/my` | 我的账户 | 是 |
| GET | `/api/accounts/{id}` | 账户详情 | 是 |
| POST | `/api/transactions/deposit` | 存款 | 是 |
| POST | `/api/transactions/withdraw` | 取款 | 是 |
| POST | `/api/transactions/transfer` | 转账 | 是 |
| GET | `/api/transactions` | 分页查询流水 | 是 |
| GET | `/api/admin/accounts` | 管理员查看全部账户 | 管理员 |
| POST | `/api/admin/accounts/{id}/freeze` | 冻结账户 | 管理员 |
| POST | `/api/admin/accounts/{id}/unfreeze` | 解冻账户 | 管理员 |

统一返回格式：

```json
{
  "code": 200,
  "message": "转账成功",
  "data": {}
}
```

完整请求/响应示例见 [`docs/API.md`](docs/API.md)。

---

## 5. 测试

### 5.1 后端

```powershell
cd backend/digital-bank
.\mvnw.cmd test
```

最近一次结果：**14 个测试全部通过**（用户 3 个、账户与交易 10 个、启动 1 个）。测试使用 H2 内存数据库，不需要本机 MySQL。

### 5.2 前端演示数据

```powershell
node --test tests/demo-api.test.mjs
```

结果：**3 个测试全部通过**。

测试用例、手工接口测试记录和缺陷记录见 [`docs/TEST.md`](docs/TEST.md)。

---

## 6. 文档

| 文档 | 内容 |
| --- | --- |
| [`docs/API.md`](docs/API.md) | 接口地址、参数、返回示例、错误码 |
| [`docs/DEPLOY.md`](docs/DEPLOY.md) | 环境要求、MySQL / demo 部署、打包、常见问题 |
| [`docs/TEST.md`](docs/TEST.md) | 测试策略、14 个用例、手工测试记录、缺陷记录 |
| [`docs/DESIGN.md`](docs/DESIGN.md) | 总体架构、模块设计、转账流程、数据库设计 |
| [`docs/TRACEABILITY.md`](docs/TRACEABILITY.md) | 需求用例 ↔ 代码 ↔ 测试对照、交付物检查 |

---

## 7. 前端预览

```powershell
cd frontend
python -m http.server 8090
```

访问 <http://127.0.0.1:8090/?demo=1>。

前端是纯静态页面，数据保存在浏览器 `localStorage` 中，不依赖后端。推送到 `master` 分支后，GitHub Actions 会自动发布到 GitHub Pages（Pages Source 需设置为 **GitHub Actions**）。

---

## 8. 目录结构

```
.
├─ backend/
│  ├─ init.sql                     # MySQL 建库建表脚本
│  └─ digital-bank/                # Spring Boot 后端
│     ├─ src/main/java/com/bank/digital_bank/
│     │  ├─ common/                # Result、异常、JWT、拦截器
│     │  ├─ user/                  # 用户模块
│     │  ├─ account/               # 账户模块
│     │  ├─ transaction/           # 交易模块
│     │  ├─ risk/                  # 风控模块
│     │  └─ config/                # 演示数据初始化
│     ├─ src/main/resources/       # application.properties
│     └─ src/test/                 # JUnit 测试
├─ frontend/                       # 静态演示页面
├─ docs/                           # 接口、部署、测试、设计文档
├─ tests/                          # 前端演示数据测试
├─ test.http                       # 接口调试脚本
└─ README.md
```

---

## 9. 已知不足

这些内容不影响核心功能运行，但如果是完整课程提交，建议继续补充：

- 前端演示页还没有直连后端，真实接口目前用 Swagger / `test.http` 演示；
- 没有 4 个 Sprint 的迭代计划和回顾记录；
- 没有答辩用演示截图 / 录屏；
- 没有 JMeter 性能测试报告，只有手工验证；
- UML 图目前只有设计文档中的图片，没有 `.puml` / `.drawio` 源文件。

更完整的检查结果见 [`docs/TRACEABILITY.md`](docs/TRACEABILITY.md)。

推送到 `master` 分支后，`.github/workflows/frontend-ci.yml` 会执行前端语法检查、静态演示数据测试，并在 Actions 中生成可直接下载的 `digital-bank-frontend` 构件。

私有仓库首次启用 GitHub Pages 需要仓库管理员权限。管理员在仓库 **Settings → Pages** 中将发布源设置为 **GitHub Actions** 后，手动运行 `Deploy frontend to GitHub Pages` 工作流即可发布。
