# 部署与运行说明

## 1. 环境要求

| 软件 | 版本 | 说明 |
| --- | --- | --- |
| JDK | 17 | 后端编译和运行 |
| MySQL | 8.0 | 正式运行数据库（也可用 demo 模式跳过） |
| Maven | 使用仓库自带 `mvnw` | 不需要单独安装 |
| Node.js | 18+ | 仅前端静态演示测试需要 |
| Python | 3.x | 可选，用于本地起静态文件服务器 |

后端默认端口 `8081`，数据库默认库名 `digital_bank`。

---

## 2. 方式一：demo 模式（不装 MySQL，最快）

项目提供了 `demo` profile，使用 H2 文件数据库，适合答辩现场或没有 MySQL 的电脑。

```powershell
cd backend/digital-bank
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=demo"
```

启动成功后：

- 接口地址：`http://localhost:8081`
- Swagger：`http://localhost:8081/swagger-ui.html`
- 数据库文件：`backend/digital-bank/data/digital_bank_demo.mv.db`

停止程序后数据仍会保留；如果想恢复初始数据，删除 `backend/digital-bank/data/` 目录再启动即可。

---

## 3. 方式二：MySQL 模式（正式部署）

### 3.1 建库建表

在仓库根目录执行：

```powershell
cmd /c "mysql -u root -p --default-character-set=utf8mb4 < backend\init.sql"
```

脚本会创建 `digital_bank` 数据库，以及 `t_user`、`t_account`、`t_transaction` 三张业务表和 `t_idempotency` 幂等表。表结构与 JPA 实体一一对应，改字段时请同步维护 `backend/init.sql`。

### 3.2 配置数据库密码

后端读取顺序：环境变量 > `application-local.properties` > `application.properties` 默认值。

推荐在 `backend/digital-bank/` 下新建 `application-local.properties`（该文件已加入 `.gitignore`，不会被提交）：

```properties
spring.datasource.password=你的MySQL密码
```

也可以使用环境变量：

```powershell
$env:DB_USERNAME = "root"
$env:DB_PASSWORD = "你的MySQL密码"
```

`application.properties` 中 `spring.datasource.password` 的默认值**为空**，不提供任何默认口令；
本地开发请使用 `dev` profile（`application-dev.properties` 内含 `123456`，仅限本机课程演示），
或者用上面的环境变量 / `application-local.properties` 注入。生产环境必须显式提供 `DB_PASSWORD`。

### 3.3 启动

```powershell
cd backend/digital-bank
.\mvnw.cmd spring-boot:run
```

启动日志出现 `Tomcat started on port 8081` 即成功。首次启动会自动创建演示账号：

| 账号 | 密码 | 角色 | 说明 |
| --- | --- | --- | --- |
| demo | Bank@2026 | USER | 自带一个余额 10000 元的账户 |
| admin | Admin@2026 | ADMIN | 可查看、冻结、解冻账户 |

---

## 4. 打包成 jar

```powershell
cd backend/digital-bank
.\mvnw.cmd clean package
java -jar target/digital-bank-0.0.1-SNAPSHOT.jar
```

使用 demo 模式运行 jar：

```powershell
java -jar target/digital-bank-0.0.1-SNAPSHOT.jar --spring.profiles.active=demo
```

注意：H2 文件路径是相对启动目录的，建议在 `backend/digital-bank` 目录下启动。

---

## 5. 前端运行

前端是纯静态页面，不需要构建：

```powershell
cd frontend
python -m http.server 8090
```

浏览器访问 `http://127.0.0.1:8090/?demo=1`。

当前前端使用浏览器 `localStorage` 中的演示数据，不依赖后端；后端真实接口请用 Swagger 或 `test.http` 演示。两者使用同一套演示账号。

GitHub Pages：推送到 `master` 分支后，`.github/workflows/deploy-pages.yml` 会自动发布 `frontend` 目录。仓库的 Pages Source 需要设置为 **GitHub Actions**。

---

## 6. 验证部署

```powershell
# 健康检查
curl.exe -s http://localhost:8081/actuator/health

# 登录：Windows PowerShell 下 curl.exe 直接写 JSON 容易丢引号，
# 先把 JSON 写入临时文件，再用 --data-binary 发送
$json = '{"username":"demo","password":"Bank@2026"}'
[IO.File]::WriteAllText("$env:TEMP\login.json", $json)
curl.exe -s -X POST http://localhost:8081/api/auth/login `
  -H "Content-Type: application/json" `
  --data-binary "@$env:TEMP\login.json"
```

返回 `{"code":200,"message":"登录成功",...}` 说明后端和数据库都正常。

---

## 7. 常见问题

### 7.1 `Public Key Retrieval is not allowed`

MySQL 8 默认认证方式需要允许公钥检索。项目的 JDBC URL 已加：

```
allowPublicKeyRetrieval=true&useSSL=false
```

如果自己改过配置，请保留这两个参数。

### 7.2 `Access denied for user 'root'@'localhost'`

说明 `DB_PASSWORD` 或 `application-local.properties` 中的密码不对。先用 MySQL 客户端确认能登录，再启动后端。

### 7.3 端口 8081 被占用

```powershell
netstat -ano | findstr :8081
```

找到 PID 后结束进程，或者修改 `application.properties` 中的 `server.port`。

### 7.4 中文乱码

项目已在 `pom.xml` 中设置源码编码 UTF-8，并在 `application.properties` 中强制 UTF-8 响应。如果仍然乱码，检查 IDE 的文件编码是否为 UTF-8。

### 7.5 H2 数据库文件被锁

demo 模式同一时间只能有一个进程使用数据库文件。关闭之前启动的后端，或删除 `data/` 目录后重启。

### 7.6 前端请求后端跨域

后端 `WebConfig` 已对 `/api/**` 开放 CORS。如果浏览器仍报跨域，确认请求地址是 `http://localhost:8081`，而不是 `127.0.0.1` 与 `localhost` 混用。

---

## 8. 安全说明

演示账号与本地默认密钥只在 `dev`、`demo` 两个 profile 下生效：

- `app.seed.enabled` 默认 `false`，生产环境不会写入 admin / demo；
- `JWT_SECRET` 默认空，缺失时启动会生成临时随机密钥并打印 WARN（重启后旧 token 全部失效）；
- 数据库口令默认空，必须注入。

正式环境应：

1. 不启用 `dev` / `demo` profile，或在 `dev` 中修改 `DataInitializer` 的演示账号。
2. 通过环境变量 `JWT_SECRET` 设置至少 32 字节的随机密钥。
3. 不要把 `application-local.properties`、数据库密码提交到 GitHub。
4. 使用 HTTPS，避免 Token 在明文 HTTP 中传输。
