# z's 后端

基于 Java 21、Spring Boot 3.5、Spring Security、Spring Data JPA、Flyway 与 MySQL 8.0.16+。后端独立于 Vue 前端，默认 API 地址为 `http://localhost:8080`。

## 本地启动

1. 安装 JDK 21、Maven 3.6.3+ 和 MySQL 8.0.16+。
2. 创建数据库：`CREATE DATABASE expirymate CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;`
3. 设置 `DB_URL`、`DB_USERNAME`、`DB_PASSWORD` 环境变量。
4. 在本目录运行 `mvn spring-boot:run`。Flyway 会按版本迁移数据库。
5. 前端默认访问 `http://127.0.0.1:8080`。如使用其他主机名，在 `frontend/.env.local` 配置 `VITE_API_BASE_URL`，并使其与浏览器使用的主机名一致。

## AI 与照片识别 API

网页不再保存或提交服务商 API Key。后端从环境变量读取配置，前端调用需要登录的 `POST /api/v1/ai/chat` 与 `POST /api/v1/ai/recognize`，由后端转发到 OpenAI Chat Completions 兼容接口。照片识别需选用支持图片输入的模型。

Windows PowerShell 启动示例（仅在当前终端进程中生效，不要把密钥写入 Git）：

```powershell
$env:AI_API_URL = 'https://api.example.com/v1/chat/completions'
$env:AI_API_KEY = '你的服务商密钥'
$env:AI_MODEL = '服务商提供的模型名称'
$env:DB_USERNAME = 'root'
$env:DB_PASSWORD = '你的 MySQL 密码'
mvn spring-boot:run
```

也可在 IntelliJ 的 Spring Boot Run Configuration → Environment variables 中设置 `AI_API_URL`、`AI_API_KEY`、`AI_MODEL`。项目已提供 `.env.example` 作为变量名称参考；Spring Boot 不会自动读取 `.env` 文件，需在终端、IDE 启动配置或部署平台中注入环境变量。服务商地址须包含完整的 `/v1/chat/completions` 路径，模型名必须是该服务商支持的名称。AI 密钥只放后端环境变量，不要提交密钥或配置文件到仓库。

## 账号与共享清单

- `POST /api/v1/auth/register`、`POST /api/v1/auth/login`、`GET /api/v1/auth/me`、`POST /api/v1/auth/logout` 使用服务端会话 Cookie。
- `GET/POST /api/v1/lists` 用于查看和创建清单。
- `POST /api/v1/lists/{listId}/invitations` 生成 3 天有效的一次性邀请口令；角色可选 `EDITOR` 或 `VIEWER`。
- `POST /api/v1/invitations/accept` 使用口令加入清单。
- 物品接口位于 `/api/v1/lists/{listId}/items`；每次请求都会按当前登录账号检查清单成员身份和角色。
- `GET/PUT /api/v1/settings/reminders` 保存当前账号自己的提醒偏好。

清单角色：`OWNER` 管理清单并邀请成员，`EDITOR` 查看和修改物品，`VIEWER` 只读。邀请口令只在创建时返回原文，数据库只保存其 SHA-256 摘要。当前通过复制口令手动邀请，尚未接入邮件发送。

物品列表支持组合使用 `category`、`location` 和 `q`（名称、分类、位置、备注关键词）筛选；响应字段使用 camelCase。有效到期日按包装到期日或生产日期加未开封保质期计算；录入开封日期及开封后期限后，取两种期限中较早的日期。

## Android 临期通知

更新 Maven 依赖并重启后端，Flyway 会执行 V6 并创建 `android_reminder_devices`。无需手工导入整个数据库脚本。手机登录后可在设置中启用本机通知。默认使用 Android 本地提醒，后台同步仅返回每日件数、开关、时间和云推送配置状态。账号会话过期后，查看物品明细需要重新登录。

- 登录后通过 `POST /api/v1/reminder-devices` 绑定手机，设备随机生成 32 字节密钥。请勿记录 `X-Reminder-Key`、Cookie 或 FCM 令牌。
- `POST /api/v1/reminder-devices/sync` 和 `POST /api/v1/reminder-devices/revoke` 使用设备密钥同步或解绑。90 天未同步的绑定自动失效。
- `GET /api/v1/reminder-devices/today?zoneId=Asia%2FShanghai` 需要登录，按当前清单成员关系返回今日物品及所属清单。

### 可选的 Firebase 云推送

1. 在同一 Firebase 项目中启用 Cloud Messaging API，并按 [Android 说明](../frontend/README-android.md) 配置客户端。
2. 在运行 Spring Boot 的环境中填写 `FCM_PROJECT_ID`。优先使用具备 FCM 发送权限的应用默认凭据。本地开发可把服务账号文件放在仓库外，让 `GOOGLE_APPLICATION_CREDENTIALS` 指向它的绝对路径。不要把服务账号文件复制到 Android 工程。
3. 重启后端，在已安装对应客户端的手机上打开设置，点击“同步提醒”。有有效令牌且配置了项目 ID 时，后端约每分钟检查一次，按设备时区发送汇总。请求失败约 5 分钟后重试，已注销的令牌会被移除。项目 ID 留空时跳过推送任务。

云端发送仅包含绑定摘要前缀、日期、时间和件数。客户端和服务器使用相同的 Firebase 项目，服务器需能访问 Google 的认证及 [FCM HTTP v1 接口](https://firebase.google.com/docs/cloud-messaging/send/v1-api)。手机的测试通知仅检查本机显示权限和通知渠道。

## 当前边界

已支持提醒偏好和 Android 每日临期通知。持久化站内通知历史、浏览器 Web Push、成员移除、所有权转让和邀请邮件尚未实现。部署到公网前还应配置 HTTPS、安全的会话 Cookie、邮件验证和登录限流。

项目数据库定义以 `ExpiryMate-doc/ExpiryMate-database.sql` 为评审参考；运行时结构由 `src/main/resources/db/migration` 中 Flyway 迁移管理。V5 为旧用户创建默认清单，并将原有物品关联到对应清单。
