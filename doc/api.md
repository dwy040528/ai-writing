# 应用接口

## 通用约定

| 项目 | 说明 |
| --- | --- |
| JSON 响应 | `{code: 0, msg: "success", data: ...}`；失败时 `code` 非 0，`msg` 为可展示信息。HTTP 状态与业务错误对应。 |
| 身份认证 | 除注册、登录外，以下接口均需请求头 `Authorization: Bearer <JWT>`。 |
| 参数列 | 列出路径参数及查询参数；请求体字段单独列出。`—` 表示无。 |
| 请求体标记 | 字段后的 `?` 表示可选；具体类型与限制见各模块说明。 |
| 返回参数列 | JSON 接口描述统一响应中的 `data`；字段类型、含义及可空情况见各模块的返回参数表。二进制和 SSE 响应单独注明。 |

### 统一 JSON 返回参数

| 字段 | JSON 类型 | 可为 null | 说明 |
| --- | --- | --- | --- |
| `code` | number（整数） | 否 | 业务状态码，成功为 `0`，失败为对应的非 0 业务错误码 |
| `msg` | string | 否 | 成功为 `"success"`，失败为可展示的错误信息 |
| `data` | 由接口决定 | 是 | 业务返回数据；无返回数据的成功请求及失败请求均为 `null` |

以下模块的返回参数表描述 `data` 内部字段。列表接口的 `data` 为数组，每个元素使用对应对象的字段定义；没有数据时返回 `[]`。

## 认证

| 接口名称 | 请求方法 | 请求路径 | 参数 | 请求体 | 返回参数 | 备注 |
| --- | --- | --- | --- | --- | --- | --- |
| 用户注册 | POST | `/api/auth/register` | — | `{account, password, username?}` | `null` | 无需 Token |
| 用户登录 | POST | `/api/auth/login` | — | `{account, password}` | JWT 字符串 | 无需 Token |

| 字段 | 必填 | 限制 |
| --- | --- | --- |
| `account` | 是 | 非空，最多 15 字符 |
| `password` | 是 | 非空，最多 20 字符 |
| `username` | 否 | 最多 20 字符 |

### 返回参数

| 接口 | 字段 | JSON 类型 | 可为 null | 说明 |
| --- | --- | --- | --- | --- |
| 用户注册 | `data` | null | 是 | 注册成功不返回业务数据 |
| 用户登录 | `data` | string | 否 | JWT 字符串，后续请求通过 `Authorization: Bearer <JWT>` 携带 |

## 当前用户

| 接口名称 | 请求方法 | 请求路径 | 参数 | 请求体 | 返回参数 | 备注 |
| --- | --- | --- | --- | --- | --- | --- |
| 获取当前用户 | GET | `/api/user/me` | — | — | `{userId, account, username, role}` | `userId` 为字符串，避免 Java Long 在 JavaScript 中精度丢失；`role` 为枚举名称 |

### 返回参数

| 字段 | JSON 类型 | 可为 null | 说明 |
| --- | --- | --- | --- |
| `userId` | string | 否 | 用户 ID，以字符串返回 |
| `account` | string | 否 | 登录账号 |
| `username` | string | 否 | 用户名；注册时未提供有效用户名则使用账号 |
| `role` | string | 否 | 用户角色枚举名称：`COMMON_USER`（普通用户）、`ADMIN`（管理员） |

## 小说与封面

以下接口均需 Bearer Token，并校验当前用户状态；列表、详情和封面仅允许访问当前用户正常状态（`status=0`）的小说。他人资源和不存在的资源统一返回 HTTP 404。

| 接口名称 | 请求方法 | 请求路径 | 参数 | 请求体 | 返回参数 | 备注 |
| --- | --- | --- | --- | --- | --- | --- |
| 获取小说列表 | GET | `/api/novel/novels` | — | — | 小说数组 | 按 `createTime DESC, id DESC` 排列，暂不分页 |
| 获取小说详情 | GET | `/api/novel/novels/{id}` | 路径：`id`（小说 ID） | — | 单个小说 | 仅可访问当前用户正常状态的小说 |
| 创建小说 | POST | `/api/novel/create` | — | `multipart/form-data`：`metadata` 为 JSON part，内容为 `{name, genre, description?}`；`cover` 为可选文件 part | 创建后的小说 | `metadata` 的 Content-Type 为 `application/json`；创建失败会清理本次封面 |
| 获取小说封面 | GET | `/api/novel/novel-covers/{filename}` | 路径：`filename`（封面文件名） | — | JPEG/PNG 二进制；失败为统一 JSON 错误 | `Cache-Control: no-store`；前端带 Token 请求 Blob 后创建对象 URL，不在链接中传递 Token |

### 创建字段与小说数据

| 请求字段 | 必填 | 限制 |
| --- | --- | --- |
| `metadata.name` | 是 | 书名，最多 25 字；允许重复 |
| `metadata.genre` | 是 | 类型，最多 15 字 |
| `metadata.description` | 否 | 简介，最多 500 字 |
| `cover` | 否 | 可解码的 JPEG/PNG；原始文件最多 5 MiB，宽高各最多 4096 像素 |

书名、类型和简介由前后端去除首尾空白。用户 ID、时间、状态和统计字段由服务端设置，不接受客户端提供；创建时所有统计为 0。

小说数据：`{id, name, genre, description, coverUrl, totalWordCount, totalChapterCount, totalVolumeCount, createTime, updateTime}`。`id` 是字符串；无封面时 `coverUrl=null`，有封面时为 `/api/novel/novel-covers/{UUID}.{jpg|png}`。

### 小说返回参数

适用于小说列表的每个元素，以及小说详情、创建小说的 `data` 对象。

| 字段 | JSON 类型 | 可为 null | 说明 |
| --- | --- | --- | --- |
| `id` | string | 否 | 小说 ID |
| `name` | string | 否 | 小说名称 |
| `genre` | string | 否 | 小说类型 |
| `description` | string | 是 | 小说简介，创建时未填写可为 `null` |
| `coverUrl` | string | 是 | 封面相对请求路径，无封面时为 `null`；请求时仍需携带 Token |
| `totalWordCount` | number（整数） | 否 | 小说总字数，创建时为 `0` |
| `totalChapterCount` | number（整数） | 否 | 小说总章节数，创建时为 `0` |
| `totalVolumeCount` | number（整数） | 否 | 小说总卷数，创建时为 `0` |
| `createTime` | string | 否 | 创建时间，对应服务端 `LocalDateTime`，不含时区 |
| `updateTime` | string | 是 | 更新时间，对应服务端 `LocalDateTime`，不含时区；尚未更新时可为 `null` |

封面接口成功时直接返回图片二进制，Content-Type 为 `image/jpeg` 或 `image/png`，没有 JSON 返回字段；失败时返回统一 JSON 响应。

### 封面错误与存储

| 错误场景 | HTTP 状态 | 业务码 |
| --- | --- | --- |
| 封面格式错误 | 400 | 40010 |
| multipart 大小超限 | 413 | 41301 |
| 文件保存失败 | 500 | 50010 |

文件目录由 `app.novel.cover-storage-dir` / `AI_WRITING_COVER_STORAGE_DIR` 指定，默认后端工作目录下的 `uploads/novel-covers`。部署时需持久保留该目录，并与数据库一起备份；数据库不保存磁盘绝对路径。

## 章节与卷

以下接口均需 Bearer Token，校验用户状态及小说所有权；不可访问、已移除或不存在的小说、卷和章节统一返回 HTTP 404。章节可直属小说或属于一个卷；卷之间平级。列表暂不分页。

### 章节接口

| 接口名称 | 请求方法 | 请求路径 | 参数 | 请求体 | 返回参数 | 备注 |
| --- | --- | --- | --- | --- | --- | --- |
| 获取章节列表 | GET | `/api/novel/novels/{novelId}/chapters` | 路径：`novelId`（小说 ID） | — | 章节数组 | 按 `sortOrder ASC, id ASC` 排列 |
| 创建章节 | POST | `/api/novel/novels/{novelId}/chapters` | 路径：`novelId`（小说 ID） | `{title, volumeId?}` | 创建后的空章节 | `volumeId` 省略或为 `null` 时直属小说；指定时必须属于该小说的正常状态卷 |
| 获取章节详情 | GET | `/api/novel/novels/{novelId}/chapters/{chapterId}` | 路径：`novelId`、`chapterId` | — | 单个章节 | 校验小说与章节访问权限 |
| 保存章节 | PUT | `/api/novel/novels/{novelId}/chapters/{chapterId}` | 路径：`novelId`、`chapterId` | `{title, content, revision, layout?}` | 保存后的章节 | 每次保存递增 `revision`；版本不匹配返回 HTTP 409、业务码 40902 |
| 删除章节 | DELETE | `/api/novel/novels/{novelId}/chapters/{chapterId}` | 路径：`novelId`、`chapterId` | — | `null` | 章节进入该小说的回收站 |

| 请求字段 | 使用场景 | 限制 |
| --- | --- | --- |
| `title` | 创建、保存章节 | 非空，最多 50 个 UTF-16 单元；首尾空白由服务端移除 |
| `volumeId` | 创建章节，可选 | 字符串；省略或为 `null` 时章节直属小说 |
| `content` | 保存章节 | 纯文本，UTF-8 编码最多 1,000,000 字节，保留换行；过长返回 HTTP 400、业务码 40011 |
| `revision` | 保存章节 | 章节当前版本；初始为 0，每次保存递增 |

章节数据：`{id, title, content, wordCount, revision, volumeId, layout}`。ID 为字符串，未分卷时 `volumeId=null`。

`layout` 可为 `null`，也可为 `{softBreaks: number[], paragraphs: {index, indent?, preserve?}[]}`。`softBreaks` 记录哪些换行是段内换行，CRLF 算一次换行，CR、LF、U+2028、U+2029 各算一次。`paragraphs` 记录有样式标记的自然段，空段也参与编号。两种索引均从零开始，每组不得重复或越界。`indent` 可为 `MANUAL_OFF` 或 `AUTO_OFF`，`preserve: true` 标记保留该段排版。正文和这些结构标记共享章节修订号。旧请求未提交 `layout` 时，正文相同则保留标记，正文改变则清空标记。提交两个空数组可显式清空标记。

### 章节返回参数

适用于章节列表的每个元素，以及创建、详情、保存章节的 `data` 对象。

| 字段 | JSON 类型 | 可为 null | 说明 |
| --- | --- | --- | --- |
| `id` | string | 否 | 章节 ID |
| `title` | string | 否 | 章节标题 |
| `content` | string | 否 | 纯文本正文；新建空章节返回空字符串 `""` |
| `wordCount` | number（整数） | 否 | 本章节正文中非空白 Unicode 码点的数量，不包含标题 |
| `revision` | number（整数） | 否 | 当前版本，初始为 `0`；保存章节、删除或还原章节时递增，用于后续保存的版本校验 |
| `volumeId` | string | 是 | 所属卷 ID；章节直属小说时为 `null` |

### 卷接口

| 接口名称 | 请求方法 | 请求路径 | 参数 | 请求体 | 返回参数 | 备注 |
| --- | --- | --- | --- | --- | --- | --- |
| 获取卷列表 | GET | `/api/novel/novels/{novelId}/volumes` | 路径：`novelId`（小说 ID） | — | 卷数组 | 仅返回未移除的卷，按 `createTime ASC, id ASC` 排列 |
| 创建卷 | POST | `/api/novel/novels/{novelId}/volumes` | 路径：`novelId`（小说 ID） | `{name}` | 创建后的卷 | 名称非空，最多 25 个 UTF-16 单元，去除首尾空白 |
| 删除卷 | DELETE | `/api/novel/novels/{novelId}/volumes/{volumeId}` | 路径：`novelId`、`volumeId` | — | `null` | 卷及其正常章节一起进入小说内回收站，空卷也可还原 |

卷数据：`{id, name, chapterCount}`，ID 为字符串。创建、删除及还原卷和章节时，在事务中维护小说及卷的统计信息。

### 卷返回参数

适用于卷列表的每个元素，以及创建卷的 `data` 对象；移除卷成功时 `data=null`。

| 字段 | JSON 类型 | 可为 null | 说明 |
| --- | --- | --- | --- |
| `id` | string | 否 | 卷 ID |
| `name` | string | 否 | 卷名称 |
| `chapterCount` | number（整数） | 否 | 卷内章节数，创建时为 `0` |

字数按正文中非空白 Unicode 码点计算，标题不计入；创建和更新章节在事务中维护小说的章节数和字数。数据库需包含 `novel_chapter` 表及其外键依赖。

## 回收站

| 方法 | 路径 | 请求体 | `data` |
| --- | --- | --- | --- |
| DELETE | `/api/novel/novels/{novelId}` | — | `null` |
| GET | `/api/novel/trash` | — | 当前用户的已删除小说 |
| POST | `/api/novel/trash/novel/{id}/restore` | — | `null` |
| GET | `/api/novel/novels/{novelId}/trash` | — | 当前小说内的已删除内容 |
| POST | `/api/novel/novels/{novelId}/trash/restore` | `{"items":[{"type":"chapter","id":"42"}]}` | `null` |

列表条目为 `{type, id, name, trashedAt}`，ID 为字符串。首页条目的类型是 `novel`，小说内的类型包括 `volume`、`chapter`、`outline`、`character` 和 `conversation`。整本删除将正常内容送入该小说的回收站，保留先前的删除记录。首页还原只恢复小说本身，随后可在该小说内还原内容。

内容还原要求小说处于正常状态。同一批次只还原提交的条目，任一条目不存在、归属不同或已经还原时返回 HTTP 404，整批回滚。父项已经还原或与子项同批还原时，保留子项原层级。原上级仍在回收站时，章节进入默认卷，子大纲还原为无上级。

## 小说 AI 会话与流式对话

会话接口位于 `/api/novel/novels/{novelId}/conversations`，用户身份由 JWT 提取。所有接口校验小说和会话归属，其他用户、其他小说或已删除资源返回 404。普通接口使用统一 `Result`，ID 均为字符串。

| 方法 | 相对路径 | 请求体 | `data` / 响应 |
| --- | --- | --- | --- |
| GET | — | — | `Conversation[]`，仅有消息的会话，按最近消息时间及 ID 倒序 |
| POST | — | — | `Conversation`，创建空会话，首次发送后才进入历史列表 |
| GET | `/{conversationId}` | — | `{conversation: Conversation, messages: ChatMessage[]}` |
| DELETE | `/{conversationId}` | — | `null`，会话及其消息进入该小说回收站 |
| POST | `/{conversationId}/stream` | `{"content":"你好","provider":"deepseek","modelName":"deepseek-flash"}` | `text/event-stream` |

`Conversation`：`{id, title, lastMessageAt}`，时间为 ISO 本地日期时间，空会话时间可为 null。标题采用首次输入前 100 个 Unicode 码点。

`ChatMessage`：`{id, role, content, parentMessageId, status}`。角色为 `user` / `assistant`；用户消息的 `parentMessageId` 为 null，助手消息指向对应用户消息。状态为 `generating` / `completed` / `failed`；停止、超时、异常都记为未完成，保留已生成内容。详情按消息 ID 正序返回。

### 发送和上下文

客户端发送本次原文、供应商和模型，可以附带字符串类型的 `outlineId`。后端加载已完成的历史轮次。Agent 根据消息和历史按需调用 `search_outline` 或 `read_outline`。有显式引用时，后端先校验大纲归属并读取 MySQL 中的最新已保存版本。引用只用于本轮，读取失败时返回提示。失败或停止的整轮不进入后续上下文。

`embedding` 对象包含 `provider` 和 `modelName`，用于指定本轮语义检索模型。前端随聊天和大纲保存请求自动发送同一组配置。后端在写入本轮消息前校验指定组合。省略时跳过语义检索，仍可直接读取当前大纲。

单条消息必须非空且不超过 8000 个 UTF-16 单元。会话消息含本次输入最多 41 条、合计最多 64000 个 UTF-16 单元。超限返回 HTTP 400 / `40010`，提示新建会话。同会话已有生成请求时返回 HTTP 409 / `40910`。

检索限定当前用户、小说和大纲来源，在 Qdrant 排序前排除回收站内的大纲。最多取 12 个余弦分数至少 0.5 的候选，复核 MySQL 中的大纲状态、版本和内容摘要后保留最多 5 段。大纲还原后，已有的当前版本向量可继续参与检索。直接读取无需向量索引。单次资料结果最多 6000 个 UTF-16 单元，截断时标记 `truncated`。Agent 每轮最多串行执行两次资料工具调用，显式读取和工具调用合计最多用时 15 秒。

用户消息和生成中的助手消息在短事务中保存。仍允许工具调用的模型轮次在结束后才发送已确认的正文。确认后续阶段禁用工具时可实时发送正文。回复持久化后发送 `done`，停止或失败时保留已发送正文并标记 `failed`。异常退出遗留的生成行超过 200 秒后，在读取详情或再次发送时恢复为未完成。单轮生成总时限为 3 分钟，包含资料读取和检索。

### 会话上下文与资源变更

每轮以当前有效的业务资料和当轮检索结果为创作依据。历史问答可用于理解意图和指代。资源删除、修改或还原后，历史记录原样保留，用户可以继续原会话。当前资料与旧设定冲突时，以当前资料为准。旧设定已失效、影响本轮创作且无法用当前资料厘清时，助手会说明情况并提示可新建会话。

新建会话拥有独立的会话 ID，首次发送时从本轮消息开始构建上下文。历史记录按所属会话加载。

### SSE 事件

| 事件 | data | 客户端处理 |
| --- | --- | --- |
| `status` | `{"phase":"processing"}` | 显示处理状态。`searching_outline` 和 `reading_outline` 表示正在检索或读取，`outline_ready` 表示资料处理完成，`knowledge_unavailable` 表示资料不可用或降级 |
| `delta` | `{"text":"你好"}` | 追加增量文本 |
| `done` | `{}` | 非空回复成功完成且已保存 |
| `error` | `{code,msg}` | 显示错误，随后关闭连接，不发送 `done` |

SSE 数据不包含 `Result` 外层；建流前错误仍返回普通 JSON Result。客户端需先检查 HTTP 状态与 Content-Type，中途断流不能视为成功。

60 秒无模型响应或总调用超过 3 分钟视为失败。取消 Fetch 或断开连接会在传输检测到断开后取消上游订阅；检测前会话仍可能处于生成状态。已保存历史在刷新、退出登录后仍存在；退出登录只清除客户端状态。旧 `/api/ai/chat/stream` 临时接口已移除。


### 可用 AI 模型

由 user 模块提供 HTTP 接口，通过 ai 模块的 `AiModelService` 查询模型目录。

`GET /api/ai/models`，需要 JWT，使用统一 Result 包装返回 `[{"provider":"deepseek","modelName":"deepseek-flash"}]`。
仅包含已注册供应商的聊天模型，按供应商名称排序，同一供应商保持配置顺序，不返回密钥或服务地址。

`GET /api/ai/models/embedding` 返回同样格式的嵌入模型列表，需要 JWT。两类目录都在请求时从供应商适配器汇总。
聊天流式请求的 `content`、`provider`、`modelName` 均必填。缺失字段返回参数错误，非法供应商或模型使用对应 AI 业务错误码，在写入消息及启动 SSE 前拒绝。
前端默认选择首项，当前工作台内切换或新建会话保留选择；刷新、退出登录重置。生成期间不可切换，模型列表不可用时禁止发送。

## 剧情大纲

`GET /api/novel/novels/{novelId}/outlines` 返回该小说的正常大纲，按 `sortOrder`、`id` 升序排列。`POST` 同一路径新增大纲，请求体为 `{type, title, content?, parentId?, embedding?}`。列表元素和新增响应均为 `{id, type, title, content, parentId, version}`，ID 为字符串，新建大纲的版本为 `1`。大纲接口均需 JWT，并校验小说归属。

`type` 取 `NOVEL`（作品）、`VOLUME`（分卷）或 `CHAPTER`（章节）。作品大纲和分卷大纲的 `parentId` 必须为空。章节大纲可通过 `parentId` 关联当前小说中状态正常的分卷大纲。标题去除首尾空白后不能为空，最多 50 个 UTF-16 单元。正文可省略，返回时为空字符串，正文保留换行且 UTF-8 编码最多 1,000,000 字节。新增大纲后可单独调用索引接口。

`PUT /api/novel/novels/{novelId}/outlines/{outlineId}` 保存标题和正文，请求体为 `{title, content, version, embedding?}`。标题或正文发生变化时返回版本递增后的大纲，重复保存相同内容时返回当前版本。提交旧版本返回 HTTP 409 / `40905`。当前版本完成索引后即可被对应模型检索。

## 大纲向量索引

创建或修改大纲时，正文有内容且请求提供 `embedding` 才登记索引任务。保存响应在 MySQL 提交后返回，后台合并短时间内的连续保存，按任务记录的供应商和模型执行及重试。待处理任务在进程重启后继续执行。正文清空后旧片段立即失效。

`DELETE /api/novel/novels/{novelId}/outlines/{outlineId}` 将大纲移入该小说的回收站，分卷大纲删除时同时回收其正常子大纲。成功时返回 `data: null`。

`POST /api/novel/novels/{novelId}/outlines/{outlineId}/embedding` 可手动更新索引，需要 JWT 和包含供应商、模型名的请求体，例如 `{"provider":"ollama","modelName":"qwen3-embedding:0.6b"}`。接口从 MySQL 读取已保存的大纲，把分段后的标题和正文交给指定模型，再写入对应的 Qdrant 集合。成功后返回 `{"code":0,"msg":"success","data":null}`。

前端默认嵌入模型在构建时由 `VITE_EMBEDDING_PROVIDER` 和 `VITE_EMBEDDING_MODEL` 配置，缺省为 `ollama` 和 `qwen3-embedding:0.6b`。应用启动时会给已有索引任务表补齐模型字段，升级使用的数据库账户需要有该表的 `ALTER` 权限。升级前未记录模型的任务暂不执行，后续编辑保存会用请求中的模型替换该任务，也可为旧任务显式补录 `embedding_provider` 和 `embedding_model`。

其他用户的小说、其他小说的大纲及回收站资源返回 HTTP 404。生成期间大纲发生变化返回 HTTP 409 / `40904`，可重新发起请求。Ollama 失败返回 HTTP 502 / `50202`，Qdrant 写入失败返回 HTTP 502 / `50203`。

| 环境变量 | 默认值 | 用途 |
| --- | --- | --- |
| `OLLAMA_BASE_URL` | `http://localhost:11434` | Ollama 服务地址 |
| `OLLAMA_EMBEDDING_MODEL` | `qwen3-embedding:0.6b` | 兼容原部署的 Ollama 单模型配置 |
| `OLLAMA_EMBEDDING_MODELS` | `OLLAMA_EMBEDDING_MODEL` 的值 | 逗号分隔的 Ollama 可选嵌入模型 |
| `QDRANT_LEGACY_EMBEDDING_PROVIDER` / `QDRANT_LEGACY_EMBEDDING_MODEL` | `ollama` / `OLLAMA_EMBEDDING_MODEL` 的值 | 原 `QDRANT_COLLECTION` 中的向量所属模型 |
| `QDRANT_BASE_URL` | `http://localhost:6333` | Qdrant REST 地址 |
| `QDRANT_COLLECTION` | `novel_content_chunks` | 逐段索引使用的向量集合名 |
| `QDRANT_API_KEY` | 空 | Qdrant API 密钥，按服务配置设置 |

Ollama 在 `app.ai.providers.ollama.models` 下配置一个嵌入模型。若直接覆盖过旧的 Spring 配置项，请将 `app.ai.vector.ollama.base-url` 迁移到 `app.ai.providers.ollama.base-url`，将 `app.ai.vector.ollama.model` 迁移到 `app.ai.providers.ollama.models[0]`。

首次使用前在 Ollama 中拉取所需模型，例如 `ollama pull qwen3-embedding:0.6b`。原模型继续使用 `QDRANT_COLLECTION`，其他供应商和模型组合自动使用独立集合。首次写入会按模型返回的维度创建余弦距离集合。更换默认模型时，保留 `QDRANT_LEGACY_EMBEDDING_*` 对原集合的映射，并为新模型重建需要检索的大纲索引。升级自旧版多向量索引的部署仍需使用新集合名并重建索引。
