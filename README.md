# AI 小说创作软件

面向长篇小说创作的写作工作台，将书架、分卷章节、剧情大纲、人物设定和 AI 对话组织在同一个小说项目下。作者可以在编辑正文的同时，让 AI 参考已保存的大纲核对剧情、讨论设定或起草片段，再决定是否将回复写入章节。

## 核心功能

| 状态 | 功能 | 当前范围 |
| --- | --- | --- |
| 已实现 | 账号与书架 | 注册、登录、小说创建与编辑、封面裁剪与上传，以及回收和还原。 |
| 已实现 | 分卷与章节 | 管理直属章节和卷内章节，支持正文编辑、段落排版和自动保存。 |
| 已实现 | 大纲与人物 | 编辑作品级、分卷级和章节级大纲，支持人物档案、自定义字段与排序。小说、卷、章节、大纲和人物支持回收与还原。 |
| 已实现 | AI 创作对话 | 按小说保存历史会话，支持选择聊天模型、流式生成和中止。确认采纳后可追加到章末、插入光标或替换选区。 |
| 已实现 | 大纲检索 | 对话可显式引用大纲，Agent 也可调用只读工具直接读取或语义检索已保存的大纲。语义检索需要 Ollama 和 Qdrant。 |
| 开发中 | 个人主页 | 前端已预留路由，当前显示占位页。 |
| 计划 | 扩展创作上下文与交付能力 | 按需引用章节及人物档案，并完善作品导出与桌面分发。为后续扩展方向。 |

## 技术栈

| 层级 | 技术 | 用途 |
| --- | --- | --- |
| 界面与桌面调试 | React 19、TypeScript 5.9、Vite 7、React Router 7、Tailwind CSS 4、Electron 42 | 构建创作工作台、管理页面路由与样式，提供桌面开发窗口。 |
| 状态与通信 | TanStack Query 5、Zustand 5、Axios、Fetch Stream | 分别管理服务端缓存、客户端共享状态、普通 HTTP 请求及 SSE 对话流。 |
| 后端 | Java 17、Spring Boot 4.1.2、Spring MVC、MyBatis-Plus 3.5.18、MySQL 8 | 提供 HTTP 与 SSE 接口，持久化作品、会话和索引任务。使用 JWT 校验会话身份，使用 BCrypt 保存密码哈希。 |
| AI 与检索 | AgentScope Java 2.0.4、DeepSeek、Ollama、Qdrant | 执行 ReAct 对话与工具调用，对接聊天模型、本地嵌入模型及向量检索。 |
| 测试 | Vitest、Playwright、Spring Boot 测试支持、H2 | 覆盖前端逻辑、Electron 调试流程、后端接口及部分持久化行为。 |

## 系统架构

前端可在浏览器或 Electron 开发窗口运行，通过 HTTP 操作资源，通过 SSE 接收 AI 对话事件。后端是单个 Spring Boot 应用，按业务划分 Java 包。Controller 处理接口，Service 执行业务规则，Mapper 负责数据库访问。

```mermaid
flowchart LR
    UI[React 工作台] -->|HTTP / SSE| Novel[novel 创作业务]
    UI -->|HTTP| Account[auth / user]
    Account --> DB[(MySQL)]
    Novel --> DB
    Novel --> Files[封面文件存储]
    Novel --> AI[ai 模型与向量基础设施]
    AI --> DeepSeek[DeepSeek 聊天模型]
    AI --> Ollama[Ollama 嵌入模型]
    AI --> Qdrant[(Qdrant)]
```

| 后端包 | 职责与依赖 |
| --- | --- |
| `novel.project`、`novel.chapter` | 管理小说、封面、卷与正文。封面文件写入后端文件目录，数据访问通过各自的 Mapper。 |
| `novel.plot`、`novel.trash` | `plot` 管理大纲、人物及索引任务，借助 `ai` 生成向量和查询索引。`trash` 组织跨资源的回收与还原。 |
| `novel.chat` | 管理小说会话、消息与生成状态，调用 `ai` 获取模型，在业务层组装 Agent 及大纲工具。 |
| `ai` | 统一供应商注册、模型目录及调用，封装 Qdrant 访问。依赖方向为创作业务调用 AI 基础设施。 |
| `auth`、`user`、`security` | `auth` 管理注册、登录和令牌签发，依赖 `user` 的账户能力。`user` 通过 `ai` 提供模型目录，`security` 校验请求身份。 |
| `common`、`config` | 提供通用响应、异常处理、当前用户上下文和应用配置。 |

## AI 架构设计

- **模型接入**：`ai` 通过供应商注册表和能力接口区分聊天与嵌入。DeepSeek 适配器使用 AgentScope 的 OpenAI 兼容模型扩展，Ollama 适配器负责嵌入。后端在建立流式连接前校验所选供应商和模型。
- **单轮编排**：`novel.chat` 从 MySQL 加载会话中的有效历史，为每轮请求创建 `ReActAgent`，通过 `Toolkit` 注册 `read_outline` 和 `search_outline`。工具从服务端 `RuntimeContext` 获取用户、小说及会话范围，由大纲业务服务校验归属。工具调用设有次数、时间和返回长度限制。
- **资料引用**：显式引用大纲时，后端读取最新已保存版本并注入本轮上下文。需要查找线索时，Agent 可用语义检索选取大纲片段。已知目标时可直接读取，索引尚未就绪时也可走这条路径。当前接入的创作资料范围为剧情大纲。
- **回复交付**：Agent 事件转换为业务流，再由 Spring MVC `SseEmitter` 发送处理状态、文本增量和终止事件。允许调用工具的轮次先确认最终正文，禁用工具的生成阶段可实时发送文本。章节写入由用户在编辑器内确认。

## 技术特点

- **异步索引与有效性复核**：保存大纲时以版本检查防止旧编辑覆盖新内容，提供嵌入模型时随保存登记索引任务。后台合并短时间内的重复保存，失败后重试，待处理任务可在重启后继续。检索先在 Qdrant 按用户、小说和可用来源过滤，再用 MySQL 中的状态、版本和内容摘要复核候选片段。不同嵌入模型使用各自的向量集合。
- **流式完成语义**：会话在短事务中登记生成状态，同一会话限制并发生成。非空回复保存成功后发送 `done`，失败或中止的轮次保留记录并排除在后续上下文之外。前端据终止事件判断生成是否完成。
- **正文与排版分开保存**：章节编辑器基于 `contentEditable` 维护段落模型，以文本保存正文，以独立布局字段保存段落排版。编辑器在这个模型上处理选区、格式化和 AI 回复采纳。

## 项目结构

```text
.
├── backend/
│   ├── pom.xml
│   └── src/
│       ├── main/java/com/ai/aiwriting/   # 业务模块与 AI 基础设施
│       ├── main/resources/              # Spring 配置、建表 SQL、Mapper XML
│       └── test/                        # 后端测试
├── fontend-user/                        # React 前端与 Electron 调试入口
│   ├── src/features/                    # 认证、小说、编辑器、AI 对话
│   ├── src/shared/                      # HTTP、SSE 与通用 UI
│   ├── electron/
│   └── tests/
└── doc/api.md                           # 跨端接口契约
```

## 快速启动

以下命令使用 PowerShell。基础写作工作台需要 JDK 17 或更高版本、Maven 3.6.3 或更高版本、MySQL 8、Node.js 22.12+ 及 npm。AI 对话还需要 DeepSeek 服务，向量检索另外需要 Ollama 和 Qdrant。

### 1. 初始化数据库并启动后端

在 MySQL 中创建数据库，并为应用账户授予该库的数据读写、建表及结构升级权限。Spring Boot 启动时会执行 `application.yaml` 配置的建表与升级脚本。

```sql
CREATE DATABASE IF NOT EXISTS writing CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
```

在终端中配置连接信息。数据库密码、JWT 签名密钥和模型密钥通过本机环境配置注入。

```powershell
cd backend
$env:SPRING_DATASOURCE_URL = 'jdbc:mysql://localhost:3306/writing?serverTimezone=UTC&characterEncoding=utf8'
$env:SPRING_DATASOURCE_USERNAME = '<数据库账户>'
$env:SPRING_DATASOURCE_PASSWORD = '<数据库密码>'
$env:AI_WRITING_JWT_SECRET = '<自行生成的随机签名密钥>'
$env:token_key = '<DeepSeek API 密钥>'
mvn spring-boot:run
```

后端默认端口为 `8080`。仅体验编辑功能时，可将 `token_key` 设为本地占位值以满足配置绑定。封面默认保存在后端工作目录的 `uploads/novel-covers`，可用 `AI_WRITING_COVER_STORAGE_DIR` 指定目录。

### 2. 启动前端

另开终端，从仓库根目录执行以下命令，访问 [http://127.0.0.1:5173](http://127.0.0.1:5173)。注册并登录后，从书架创建小说即可进入工作台。

```powershell
cd fontend-user
npm ci
npm run dev
```

使用 Electron 调试时，在同一目录运行 `npm run dev:desktop`。浏览器开发代理目标由 `BACKEND_URL` 控制，Electron 后端地址由 `VITE_DESKTOP_API_URL` 控制，两者默认指向 `http://localhost:8080`，可在前端 `.env.local` 配置。调整前端来源时，同步检查后端 `app.cors.allowed-origins`。

### 3. 启用大纲语义检索

启动 Ollama 和 Qdrant。后端默认连接 `http://localhost:11434` 和 `http://localhost:6333`，可分别通过 `OLLAMA_BASE_URL` 和 `QDRANT_BASE_URL` 覆盖。启用了鉴权的 Qdrant 通过后端 `QDRANT_API_KEY` 配置密钥。

```powershell
ollama pull qwen3-embedding:0.6b
```

保存有正文的大纲后，后台会生成索引，首次写入时自动创建向量集合。如更换默认嵌入模型，前端 `VITE_EMBEDDING_PROVIDER` 和 `VITE_EMBEDDING_MODEL` 应与后端模型目录一致，并为待检索的大纲重建索引。

接口、SSE 事件和索引配置详见 [接口文档](doc/api.md)。前端可运行 `npm run typecheck`、`npm run lint`、`npm test` 和 `npm run test:desktop`，后端可在 `backend` 运行 `mvn test`。

## 后续规划

- 完善个人主页和创作偏好设置。
- 在现有大纲工具基础上，增加对章节正文和人物档案的按需引用，沿用作品归属校验与用户确认机制。
- 完善作品导出和桌面分发流程，让创作成果更易迁移和交付。
