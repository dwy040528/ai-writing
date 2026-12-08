# AI 写作桌面调试端

前端使用 React + TypeScript + Vite，Electron 仅作为桌面调试外壳。Java 服务和 MySQL 请单独启动。

## 启动

要求 Node.js 22.12+（或 20.19+）、npm；后端要求 Java 17+。

```powershell
cd fontend-user
npm install
npm run dev:desktop
```

窗口默认 1200×800，最小 800×600。F12 打开或关闭开发者工具。关闭窗口会关闭本次 Vite 服务。无需安装应用或生成安装包。

仅浏览器调试：`npm run dev`，打开 http://127.0.0.1:5173。

## 本机服务

将 `.env.example` 复制为 `.env.local`（可选），修改后重新启动前端：

- `BACKEND_URL`：浏览器开发代理目标，默认 `http://localhost:8080`。
- `VITE_DESKTOP_API_URL`：Electron 直接请求的后端，默认 `http://localhost:8080`。这是公开服务地址，请勿填入密钥。

后端默认允许来源 `http://127.0.0.1:5173` 与 `http://localhost:5173`；如调整来源，通过 Spring 配置 `app.cors.allowed-origins` 指定明确的来源列表。后端 AI 模型可用 `ai.chat.provider`、`ai.chat.model` 指定，默认 `deepseek` / `deepseek-flash`。密钥仅配置在后端。

注册成功后手动登录。令牌和用户信息保存在当前窗口的 `sessionStorage` 中，页面刷新后仍保持登录；关闭窗口后会话结束，需要重新登录。聊天记录保存在后端，失败、停止的轮次不带入下次上下文。达到上下文限制后可新建会话。只有后端成功返回 `done` 的非空回复才视为完整轮次。

## 书架与小说

登录后进入书架，左侧提供书架、回收站、个人主页。回收站支持小说、卷和章节的还原，个人主页目前为占位页；AI 对话通过小说工作台页头、“更多设置”左侧的“AI 对话”按钮展开，再次点击或点击面板右上角 × 可收起。桌面端支持拖动左侧分隔线或使用方向键调宽，窄屏使用覆盖面板并支持 Escape 关闭。

AI 面板头部的钟表按钮打开当前小说的历史会话列表，点击记录恢复并继续聊天；列表无记录时显示“无记录”。加号按钮新建空白会话，首次发送才保存。生成期间可查看列表，但需等待完成或先停止生成才能选择其他会话或新建。

每次进入小说工作台默认空白新对话，收起再展开及切换章节保留当前消息和输入，生成继续进行；离开工作台后生成仍绑定原会话。刷新或重新进入后可从历史记录恢复已保存会话。退出登录清除客户端状态，后端记录保留。AI 不自动读取小说正文。旧的 `/#/chat` 地址会返回书架（未登录时返回登录页）。

书架右上角“新增小说”进入创建表单。书名和类型必填，简介和封面选填；点击顶部书封选择或更换图片，选图后在2:3裁剪弹窗中拖动、缩放选区，确认后应用；取消保留原封面。已上传封面的右上角×可移除图片。原图支持 JPEG/PNG，最多5 MiB、宽高各不超过4096像素，裁剪结果以PNG上传。无封面或读取失败时显示默认底色与书名。创建成功进入小说工作台，返回书架或刷新后仍可查询已保存的小说。

封面由后端保存，默认位于后端工作目录的 `uploads/novel-covers`，可通过 `AI_WRITING_COVER_STORAGE_DIR` 指定持久目录。接口契约见 `doc/api.md`。

## 检查

接口请求统一通过 `src/shared/http.ts` 的 `request` 发出，显式指定 `method`；JSON 响应自动返回业务 `data`，图片请求指定 `responseType: "blob"`，需要取消的请求传入 `signal`。接口路径、参数及返回类型放在对应 `features/*/api.ts`，页面与组件只调用业务函数。SSE 对话继续使用专用流式请求。

```powershell
npm run typecheck
npm run lint
npm run build
npm test
npm run test:desktop
```

桌面端测试使用空闲端口启动独立 Electron 窗口，以替身接口验证书架、创建及封面上传、占位页、注册登录、流式对话、停止、错误和退出；不调用真实模型、不写数据库。后端使用 Java 17+ 执行 `mvn test`。真实联调需正常运行 MySQL 和 Java 服务，AI 对话另需有效模型密钥。

开发启动默认使用5173端口，也可设置 `AI_WRITING_DEV_PORT` 后执行 `npm run dev:desktop`；改变端口时需相应配置后端 `app.cors.allowed-origins`。

技术参考：[Vite 启动要求](https://vite.dev/guide/)、[Electron 上下文隔离](https://www.electronjs.org/docs/latest/tutorial/context-isolation)。

小说工作台支持纯文本编辑和自动保存；章节面板中右键可新建直属章节或卷，在卷标题上右键可添加章节或移除卷，移除卷时保留章节。可在章节和大纲之间切换、拖动或收起侧边栏，大纲暂为占位。章节与分卷需要数据库中的 `novel_chapter` 和 `novel_volume` 表，接口见 `doc/api.md`。
