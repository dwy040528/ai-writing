import { createServer as createHttpServer } from "node:http";
import { once } from "node:events";
import assert from "node:assert/strict";
import { mkdir } from "node:fs/promises";
import { createServer } from "vite";
import { _electron as electron, expect } from "@playwright/test";

const requests = [];
const requestedOutlineIds = [];
let chapterSaveRequests = 0;
const chapterText = (locator, text) => expect.poll(() => locator.evaluate((element) =>
  Array.from(element.children, (row) => row.textContent).join("\n"))).toBe(text);
const conversationData = new Map();
let nextConversation = 0;
let nextMessage = 0;
let failConversationList = false;
let failConversationDetail = false;
let cancelled = false;
let duplicate = false;
let expired = false;
const novels = [];
const chapterData = new Map();
const volumeData = new Map();
const outlineData = new Map();
const characterData = new Map();
const characterUpdates = [];
let nextCharacterId = 9007199254740993n;
let holdCharacterSave;
let failCharacterSave = false;
const workOutline = { id: "9007199254740993", type: "NOVEL", title: "远航总纲", content: "从海港出发", parentId: null, version: 1 };
let failOutlineSave = false;
const trash = [];
let nextChapterId = 1;
let nextVolumeId = 1;
let nextOutlineId = 1;
let failRestore = false;
const recycle = (type, row, novelId) => {
  const item = { type, id: row.id, name: row.name ?? row.title, trashedAt: "2026-10-29T12:00:00" };
  trash.unshift({ item, row, novelId });
};
const getOutlines = (novelId) => {
  if (!outlineData.has(novelId)) outlineData.set(novelId, [{ ...workOutline }]);
  return outlineData.get(novelId);
};let failChapterSave = false;
let conflictChapterSave = false;
let failVolumeCreate = false;
let slowVolumeCreate = false;
let failVolumeRemove = false;
let failCreate = true;
let coverPng;
const backend = createHttpServer(async (req, res) => {
  res.setHeader("Access-Control-Allow-Origin", req.headers.origin || "http://127.0.0.1:5173");
  res.setHeader("Access-Control-Allow-Headers", "Authorization,Content-Type");
  res.setHeader("Access-Control-Allow-Methods", "GET,POST,PUT,DELETE,OPTIONS");
  if (req.method === "OPTIONS") {
    res.writeHead(204);
    res.end();
    return;
  }
  let raw = "";
  for await (const part of req) raw += part;
  const multipart = req.headers["content-type"]?.startsWith("multipart/form-data");
  const data = raw && !multipart ? JSON.parse(raw) : {};
  const json = (status, value) => {
    res.writeHead(status, { "Content-Type": "application/json" });
    res.end(JSON.stringify(value));
  };
  if (req.url === "/api/auth/register") {
    if (duplicate) {
      json(409, { code: 40901, msg: "账号已存在" });
      return;
    }
    duplicate = true;
    json(200, { code: 0, data: null });
    return;
  }
  if (req.url === "/api/auth/login") {
    json(
      data.password === "wrong" ? 401 : 200,
      data.password === "wrong"
        ? { code: 40102, msg: "账号或密码错误" }
        : { code: 0, data: "fixture-token" },
    );
    return;
  }
  assert.equal(req.headers.authorization, "Bearer fixture-token");
  if (expired && req.url.startsWith("/api/novel/")) {
    json(401, { code: 40101, msg: "用户未登录" });
    return;
  }
  if (req.url === "/api/novel/novels" && req.method === "GET") {
    json(200, { code: 0, data: novels });
    return;
  }
  if (req.url === "/api/novel/create" && req.method === "POST") {
    if (failCreate) {
      failCreate = false;
      json(500, { code: 50000, msg: "创建失败，请重试" });
      return;
    }
    assert.ok(multipart);
    const metadata = JSON.parse(raw.match(/\{"name":.*?\}/)[0]);
    const novel = { ...metadata, id: String(novels.length + 1), coverUrl: raw.includes('name="cover"') ? "/api/novel/novel-covers/fixture.png" : null };
    novels.unshift(novel);
    json(200, { code: 0, data: novel });
    return;
  }
  if (req.url === "/api/novel/novel-covers/fixture.png") {
    res.writeHead(200, { "Content-Type": "image/png" }); res.end(coverPng); return;
  }
  const volumeMatch = req.url.match(/^\/api\/novel\/novels\/(\d+)\/volumes(?:\/(\d+))?$/);
  if (volumeMatch) {
    const [, novelId, volumeId] = volumeMatch;
    const list = volumeData.get(novelId) || [];
    if (req.method === "GET") { json(200, { code: 0, data: list }); return; }
    if (req.method === "POST") {
      if (failVolumeCreate) { failVolumeCreate = false; json(500, { code: 50000, msg: "创建卷失败" }); return; }
      if (slowVolumeCreate) { slowVolumeCreate = false; await new Promise((resolve) => setTimeout(resolve, 400)); }
      const volume = { id: String(nextVolumeId++), name: data.name.trim(), chapterCount: 0 };
      list.push(volume); volumeData.set(novelId, list); json(200, { code: 0, data: volume }); return;
    }
    if (req.method === "DELETE") {
      if (failVolumeRemove) { failVolumeRemove = false; json(500, { code: 50000, msg: "移除卷失败" }); return; }
      const volume = list.find((item) => item.id === volumeId);
      if (!volume) { json(404, { code: 40401, msg: "资源不存在" }); return; }
      const children = (chapterData.get(novelId) || []).filter((chapter) => chapter.volumeId === volumeId);
      recycle("volume", volume, novelId);
      for (const chapter of children) recycle("chapter", chapter, novelId);
      chapterData.set(novelId, (chapterData.get(novelId) || []).filter((chapter) => chapter.volumeId !== volumeId));
      list.splice(list.indexOf(volume), 1);
      json(200, { code: 0, data: null }); return;
    }
  }
  const chapterMatch = req.url.match(/^\/api\/novel\/novels\/(\d+)\/chapters(?:\/(\d+))?$/);
  if (chapterMatch) {
    const [, novelId, chapterId] = chapterMatch;
    const list = chapterData.get(novelId) || [];
    if (req.method === "GET") { json(200, { code: 0, data: chapterId ? list.find((item) => item.id === chapterId) : list }); return; }
    if (req.method === "POST") {
      const chapter = { id: String(nextChapterId++), title: data.title.trim(), content: "", wordCount: 0, revision: 0, volumeId: data.volumeId || null };
      if (chapter.volumeId) {
        const volume = (volumeData.get(novelId) || []).find((item) => item.id === chapter.volumeId);
        if (!volume) { json(404, { code: 40401, msg: "资源不存在" }); return; }
        volume.chapterCount++;
      }
      list.push(chapter); chapterData.set(novelId, list); json(200, { code: 0, data: chapter }); return;
    }
    if (req.method === "DELETE") {
      const chapter = list.find((item) => item.id === chapterId);
      if (!chapter) { json(404, { code: 40401, msg: "资源不存在" }); return; }
      recycle("chapter", chapter, novelId);
      list.splice(list.indexOf(chapter), 1);
      if (chapter.volumeId) volumeData.get(novelId).find((item) => item.id === chapter.volumeId).chapterCount--;
      json(200, { code: 0, data: null }); return;
    }
    if (req.method === "PUT") {
      if (failChapterSave) { failChapterSave = false; json(500, { code: 50000, msg: "保存失败，请重试" }); return; }
      const chapter = list.find((item) => item.id === chapterId);
      if (conflictChapterSave || data.revision !== chapter.revision) { conflictChapterSave = false; json(409, { code: 40902, msg: "章节已在其他位置修改，请复制当前内容后重新加载" }); return; }
      chapterSaveRequests++;
      Object.assign(chapter, data, { revision: data.revision + 1, wordCount: [...data.content.replace(/\s/gu, "")].length });
      json(200, { code: 0, data: chapter }); return;
    }
  }
  const outlineMatch = req.url.match(/^\/api\/novel\/novels\/(\d+)\/outlines(?:\/(\d+))?$/);
  if (outlineMatch) {
    const [, novelId, outlineId] = outlineMatch;
    const list = getOutlines(novelId);
    if (req.method === "GET") { json(200, { code: 0, data: list }); return; }
    if (req.method === "POST") {
      const outline = { ...data, id: String(nextOutlineId++), content: data.content ?? "", version: 1 };
      list.push(outline);
      outlineData.set(novelId, list);
      json(200, { code: 0, data: outline }); return;
    }
    if (req.method === "DELETE") {
      const removed = list.filter((row) => row.id === outlineId || row.parentId === outlineId);
      if (!removed.some((row) => row.id === outlineId)) { json(404, { code: 40401, msg: "资源不存在" }); return; }
      for (const row of removed) recycle("outline", row, novelId);
      outlineData.set(novelId, list.filter((row) => !removed.includes(row)));
      json(200, { code: 0, data: null }); return;
    }
    if (req.method === "PUT") {
      if (failOutlineSave) { failOutlineSave = false; json(500, { code: 50000, msg: "大纲保存失败，请重试" }); return; }
      const outline = list.find((item) => item.id === outlineId);
      if (!outline) { json(404, { code: 40401, msg: "资源不存在" }); return; }
      if (data.version !== outline.version) { json(409, { code: 40905, msg: "大纲已在其他位置修改" }); return; }
      Object.assign(outline, { title: data.title, content: data.content, version: data.version + 1 });
      json(200, { code: 0, data: outline }); return;
    }
  }
  const characterMatch = req.url.match(/^\/api\/novel\/novels\/(\d+)\/characters(?:\/(sort|\d+))?$/);
  if (characterMatch) {
    const [, novelId, id] = characterMatch;
    const list = characterData.get(novelId) ?? [];
    const character = list.find((item) => item.id === id);
    if (req.method === "GET") {
      if (!id) {
        json(200, { code: 0, data: list.map(({ id, name, gender, age, identity, roleType }) => ({ id, name, gender, age, identity, roleType })) });
      } else if (character) json(200, { code: 0, data: character });
      else json(404, { code: 40401, msg: "资源不存在" });
      return;
    }
    if (req.method === "POST") {
      assert.deepEqual(Object.keys(data), ["name"]);
      const created = { id: String(nextCharacterId++), name: data.name, gender: null, age: null, roleType: 0,
        identity: null, appearance: null, personality: null, background: null, extra: [], revision: 0 };
      list.push(created);
      characterData.set(novelId, list);
      json(200, { code: 0, data: created });
      return;
    }
    if (req.method === "PUT" && id === "sort") {
      assert.deepEqual([...data.characterIds].sort(), list.map((item) => item.id).sort());
      characterData.set(novelId, data.characterIds.map((id) => list.find((item) => item.id === id)));
      json(200, { code: 0, data: null });
      return;
    }
    if (!character) { json(404, { code: 40401, msg: "资源不存在" }); return; }
    if (req.method === "PUT") {
      characterUpdates.push({ id, ...data });
      const waiting = holdCharacterSave;
      holdCharacterSave = null;
      if (waiting) await waiting;
      if (failCharacterSave) {
        failCharacterSave = false;
        json(500, { code: 50000, msg: "人物保存失败，请重试" });
      } else if (character.revision !== data.revision) {
        json(409, { code: 40906, msg: "人物卡已在其他位置修改" });
      } else {
        Object.assign(character, data, { revision: data.revision + 1 });
        json(200, { code: 0, data: character });
      }
      return;
    }
    if (req.method === "DELETE") {
      recycle("character", character, novelId);
      list.splice(list.indexOf(character), 1);
      json(200, { code: 0, data: null });
      return;
    }
  }
  if (req.url === "/api/novel/trash") {
    json(200, { code: 0, data: trash.filter(({ item }) => item.type === "novel").map(({ item }) => item) }); return;
  }
  const restoreNovelMatch = req.url.match(/^\/api\/novel\/trash\/novel\/(\d+)\/restore$/);
  if (restoreNovelMatch) {
    const entry = trash.find(({ item }) => item.type === "novel" && item.id === restoreNovelMatch[1]);
    if (!entry) { json(404, { code: 40401, msg: "资源不存在" }); return; }
    novels.unshift(entry.row);
    trash.splice(trash.indexOf(entry), 1);
    json(200, { code: 0, data: null }); return;
  }
  const contentTrashMatch = req.url.match(/^\/api\/novel\/novels\/(\d+)\/trash(?:\/restore)?$/);
  if (contentTrashMatch) {
    const [, novelId] = contentTrashMatch;
    if (!novels.some((book) => book.id === novelId)) { json(404, { code: 40401, msg: "资源不存在" }); return; }
    const contents = trash.filter((entry) => entry.novelId === novelId && entry.item.type !== "novel");
    if (req.method === "GET") { json(200, { code: 0, data: contents.map(({ item }) => item) }); return; }
    if (failRestore) { failRestore = false; json(500, { code: 50000, msg: "还原失败，请重试" }); return; }
    const selected = data.items.map(({ type, id }) => contents.find(({ item }) => item.type === type && item.id === id));
    if (selected.some((entry) => !entry)) { json(404, { code: 40401, msg: "资源不存在" }); return; }
    const volumes = volumeData.get(novelId) || [];
    const chapters = chapterData.get(novelId) || [];
    const outlines = getOutlines(novelId);
    for (const { item, row } of selected) {
      if (item.type === "volume") volumes.push({ ...row, chapterCount: 0 });
      if (item.type === "outline" && !row.parentId) outlines.push(row);
    }
    for (const entry of selected) {
      const { item, row } = entry;
      if (item.type === "chapter") {
        const volume = volumes.find((item) => item.id === row.volumeId);
        if (volume) volume.chapterCount++;
        chapters.push({ ...row, volumeId: volume?.id ?? null, revision: row.revision + 2 });
      }
      if (item.type === "outline" && row.parentId) {
        if (!outlines.some((item) => item.id === row.parentId)) row.parentId = null;
        outlines.push(row);
      }
      if (item.type === "conversation") conversationData.set(row.id, row);
      if (item.type === "character") characterData.get(novelId).push({ ...row, revision: row.revision + 2 });
      trash.splice(trash.indexOf(entry), 1);
    }
    volumeData.set(novelId, volumes);
    chapterData.set(novelId, chapters);
    json(200, { code: 0, data: null }); return;
  }  if (req.url === "/api/ai/models") {
    json(200, { code: 0, data: [{ provider: "deepseek", modelName: "deepseek-flash" }, { provider: "deepseek", modelName: "deepseek-v4-pro" }] }); return;
  }
  const conversationMatch = req.url.match(/^\/api\/novel\/novels\/(\d+)\/conversations(?:\/(\d+))?(\/stream)?$/);
  if (conversationMatch) {
    const [, novelId, id, streaming] = conversationMatch;
    if (!id && req.method === "POST") {
      const row = { id: String(++nextConversation), novelId, title: "新对话", lastMessageAt: null, messages: [] };
      conversationData.set(row.id, row); json(200, { code: 0, data: row }); return;
    }
    if (!id) {
      if (failConversationList) { failConversationList = false; json(500, { code: 50000, msg: "历史列表加载失败" }); return; }
      json(200, { code: 0, data: [...conversationData.values()].filter((row) => row.novelId === novelId && row.messages.length).sort((a, b) => b.lastMessageAt.localeCompare(a.lastMessageAt)) }); return;
    }
    const row = conversationData.get(id);
    if (!row || row.novelId !== novelId) { json(404, { code: 40401, msg: "资源不存在" }); return; }
    if (!streaming && req.method === "DELETE") {
      recycle("conversation", row, novelId);
      conversationData.delete(id);
      json(200, { code: 0, data: null }); return;
    }
    if (!streaming) {
      if (failConversationDetail) { failConversationDetail = false; json(500, { code: 50000, msg: "会话加载失败" }); return; }
      json(200, { code: 0, data: { conversation: row, messages: row.messages } }); return;
    }
    assert.equal(data.provider, "deepseek");
    assert.ok(["deepseek-flash", "deepseek-v4-pro"].includes(data.modelName));
    requestedOutlineIds.push(data.outlineId);
    const input = data.content;
    const context = row.messages.filter((message) => message.role === "assistant" && message.status === "completed").flatMap((message) => [row.messages.find((user) => user.id === message.parentMessageId), message]).map(({ role, content }) => ({ role, content }));
    context.push({ role: "user", content: input }); requests.push(context);
    if (!row.messages.length) row.title = input.slice(0, 100);
    const user = { id: String(++nextMessage), role: "user", content: input, status: "completed", parentMessageId: null };
    const assistant = { id: String(++nextMessage), role: "assistant", content: "", status: "generating", parentMessageId: user.id };
    row.messages.push(user, assistant); row.lastMessageAt = new Date().toISOString();
    res.writeHead(200, { "Content-Type": "text/event-stream" });
    const send = (event, value) => res.write(`event:${event}\ndata:${JSON.stringify(value)}\n\n`);
    if (input === "失败") { assistant.status = "failed"; send("error", { code: 50201, msg: "AI 模型调用失败" }); res.end(); return; }
    assistant.content = "你好，"; send("delta", { text: assistant.content });
    const timer = setTimeout(() => {
      assistant.content += "这是测试回复。"; assistant.status = "completed"; row.lastMessageAt = new Date().toISOString();
      send("delta", { text: "这是测试回复。" }); send("done", {}); res.end();
    }, input === "停止" ? 30000 : input === "后台生成" ? 1200 : 100);
    res.on("close", () => { if (assistant.status === "generating") { assistant.status = "failed"; cancelled = true; } clearTimeout(timer); });
    return;
  }
  if (req.url.startsWith("/api/novel/novels/")) {
    const novel = novels.find((item) => item.id === req.url.split("/").at(-1));
    if (novel && req.method === "PUT") {
      const metadata = JSON.parse(raw.match(/\{"name":.*?\}/)[0]);
      Object.assign(novel, metadata);
      if (metadata.removeCover) novel.coverUrl = null;
      if (raw.includes('name="cover"')) novel.coverUrl = "/api/novel/novel-covers/fixture.png";
    }
    if (novel && req.method === "DELETE") {
      const id = novel.id;
      recycle("novel", novel, id);
      for (const volume of volumeData.get(id) || []) recycle("volume", volume, id);
      for (const chapter of chapterData.get(id) || []) recycle("chapter", chapter, id);
      for (const outline of getOutlines(id)) recycle("outline", outline, id);
      for (const row of conversationData.values()) {
        if (row.novelId !== id) continue;
        recycle("conversation", row, id);
        conversationData.delete(row.id);
      }
      novels.splice(novels.indexOf(novel), 1);
      chapterData.set(id, []); volumeData.set(id, []); outlineData.set(id, []);    }
    json(novel ? 200 : 404, novel ? { code: 0, data: req.method === "DELETE" ? null : novel } : { code: 40401, msg: "资源不存在" });
    return;
  }
  if (req.url === "/api/user/me") {
    json(200, {
      code: 0,
      data: {
        userId: "1",
        account: "writer",
        username: "测试作者",
        role: "COMMON_USER",
      },
    });
    return;
  }
  json(404, { code: 40401, msg: "不存在" });
});
backend.listen(0, "127.0.0.1");
await once(backend, "listening");
process.env.VITE_DESKTOP_API_URL = `http://127.0.0.1:${backend.address().port}`;
const portProbe = createHttpServer();
portProbe.listen(0, "127.0.0.1");
await once(portProbe, "listening");
const devPort = portProbe.address().port;
await new Promise((resolve) => portProbe.close(resolve));
const vite = await createServer({ server: { port: devPort } });
let app;
try {
  await vite.listen();
  const env = { ...process.env };
  env.AI_WRITING_DEV_PORT = String(vite.httpServer.address().port);
  delete env.ELECTRON_RUN_AS_NODE;
  app = await electron.launch({ args: ["."], env });
  const page = await app.firstWindow();
  coverPng = Buffer.from(await page.evaluate(() => {
    const canvas = document.createElement("canvas");
    canvas.width = 600;
    canvas.height = 300;
    const context = canvas.getContext("2d");
    for (const [index, color] of ["red", "green", "blue"].entries()) {
      context.fillStyle = color;
      context.fillRect(index * 200, 0, 200, 300);
    }
    return canvas.toDataURL("image/png").split(",")[1];
  }), "base64");
  const errors = [];
  page.on("pageerror", (error) => errors.push(error.message));
  await expect(page.getByRole("heading", { name: "欢迎回来" })).toBeVisible();
  await mkdir("test-results", { recursive: true });
  await page.screenshot({ path: "test-results/login.png" });
  await page.getByRole("button", { name: "创建账号", exact: true }).click();
  await page.getByLabel("账号", { exact: true }).fill("writer");
  await page.getByLabel("密码", { exact: true }).fill("testpass");
  await page.getByRole("button", { name: "注册账号", exact: true }).click();
  await expect(page.getByText("注册成功，请登录")).toBeVisible();
  await expect(page.getByLabel("账号", { exact: true })).toHaveValue("writer");
  await page.getByRole("button", { name: "创建账号", exact: true }).click();
  await page.getByLabel("密码", { exact: true }).fill("testpass");
  await page.getByRole("button", { name: "注册账号", exact: true }).click();
  await expect(page.getByRole("alert")).toHaveText("账号已存在");
  await page.getByRole("button", { name: "返回登录", exact: true }).click();
  await page.getByLabel("密码", { exact: true }).fill("wrong");
  await page.getByRole("button", { name: "登录", exact: true }).click();
  await expect(page.getByRole("alert")).toHaveText("账号或密码错误");
  await page.getByLabel("密码", { exact: true }).fill("testpass");
  await page.getByRole("button", { name: "登录", exact: true }).click();
  await expect(page.getByText("测试作者")).toBeVisible();
  await expect(page.getByRole("heading", { name: "书架", exact: true })).toBeVisible();
  await expect(page.getByRole("navigation", { name: "主导航" }).getByRole("link")).toHaveText(["书架", "回收站", "个人主页"]);
  await expect(page.getByText("书架还是空的")).toBeVisible();
  await page.getByRole("link", { name: "新增小说" }).click();
  await page.screenshot({ path: "test-results/new-novel-empty.png" });
  await app.evaluate(({ BrowserWindow }) => BrowserWindow.getAllWindows()[0].setSize(800, 600));
  await expect.poll(() => page.evaluate(() => window.innerWidth)).toBeLessThan(900);
  await page.getByRole("button", { name: "创建作品", exact: true }).scrollIntoViewIfNeeded();
  await expect(page.getByRole("button", { name: "创建作品", exact: true })).toBeInViewport();
  await page.screenshot({ path: "test-results/new-novel-small.png" });
  await app.evaluate(({ BrowserWindow }) => BrowserWindow.getAllWindows()[0].setSize(1200, 800));
  await expect.poll(() => page.evaluate(() => window.innerWidth)).toBeGreaterThan(900);
  await page.getByLabel("作品名称").fill("星海来信");
  await page.getByLabel("类型").fill("科幻");
  await page.getByRole("button", { name: "创建作品", exact: true }).click();
  await expect(page.getByRole("alert")).toHaveText("创建失败，请重试");
  await expect(page.getByLabel("作品名称")).toHaveValue("星海来信");
  await page.getByRole("button", { name: "创建作品", exact: true }).click();
  await expect(page.getByText("在左侧右键新建章节，开始写作")).toBeVisible();
  await expect(page.locator(".workspace")).toBeVisible();
  const navigator = page.locator(".chapter-navigator");
  await expect(page.getByText("在此处右键，新建章节或卷。")).toBeVisible();
  await navigator.click({ button: "right" });
  await page.getByRole("menuitem", { name: "新建章节" }).click();
  let createDialog = page.getByRole("dialog", { name: "新建章节" });
  await expect(createDialog.getByLabel("章节名称")).toBeFocused();
  await createDialog.getByRole("button", { name: "确认新建" }).click();
  await expect(createDialog.getByRole("alert")).toHaveText("请输入章节名称");
  await createDialog.getByLabel("章节名称").fill("取消的章节");
  await page.mouse.click(800, 150);
  await expect(createDialog).not.toBeVisible();
  assert.equal((chapterData.get("1") || []).length, 0);
  await navigator.click({ button: "right" });
  await page.getByRole("menuitem", { name: "新建章节" }).click();
  createDialog = page.getByRole("dialog", { name: "新建章节" });
  await createDialog.getByLabel("章节名称").fill("  第一章  ");
  await createDialog.getByRole("button", { name: "确认新建" }).click();
  await expect(page.getByLabel("章节标题")).toHaveValue("第一章");
  await page.getByLabel("章节正文").fill("开篇\n你好");
  await expect(page.getByText("已保存", { exact: true })).toBeVisible();
  await navigator.focus(); await navigator.press("Shift+F10");
  await expect(page.getByRole("menuitem", { name: "新建章节" })).toBeFocused();
  await page.keyboard.press("Escape");
  await expect(page.getByRole("menu")).toHaveCount(0);
  await expect(navigator).toBeFocused();
  await navigator.press("Shift+F10");
  await page.keyboard.press("ArrowDown");
  await expect(page.getByRole("menuitem", { name: "新建卷" })).toBeFocused();
  await page.keyboard.press("Enter");
  let volumeDialog = page.getByRole("dialog", { name: "新建卷" });
  await volumeDialog.getByLabel("卷名称").fill("第一卷");
  failVolumeCreate = true;
  await volumeDialog.getByRole("button", { name: "确认新建" }).click();
  await expect(volumeDialog.getByRole("alert")).toHaveText("创建卷失败");
  await expect(volumeDialog.getByLabel("卷名称")).toHaveValue("第一卷");
  slowVolumeCreate = true;
  await volumeDialog.getByRole("button", { name: "确认新建" }).click();
  await expect(volumeDialog.getByRole("button", { name: "正在创建…" })).toBeDisabled();
  await expect(page.getByRole("button", { name: "第一卷 0" })).toBeVisible();
  assert.equal(volumeData.get("1").length, 1);
  await page.getByRole("button", { name: "第一章" }).click({ button: "right" });
  await page.getByRole("menuitem", { name: "新建卷" }).click();
  volumeDialog = page.getByRole("dialog", { name: "新建卷" });
  await volumeDialog.getByLabel("卷名称").fill("第二卷");
  await volumeDialog.getByLabel("卷名称").press("Enter");
  await expect(page.locator(".volume-group")).toHaveCount(2);
  await expect(page.locator(".chapter-list > .volume-group")).toHaveCount(2);
  await page.getByRole("button", { name: "第一卷 0" }).click({ button: "right" });
  await expect(page.getByRole("menuitem", { name: "新建卷" })).toHaveCount(0);
  await page.getByRole("menuitem", { name: "添加章节" }).click();
  createDialog = page.getByRole("dialog", { name: "新建章节" });
  await createDialog.getByLabel("章节名称").fill("卷内章节");
  await createDialog.getByLabel("章节名称").press("Enter");
  await expect(page.getByLabel("章节标题")).toHaveValue("卷内章节");
  await page.getByLabel("章节正文").fill("卷内正文");
  await expect(page.getByText("已保存", { exact: true })).toBeVisible();
  await expect(page.getByRole("button", { name: "第一卷 1" })).toHaveAttribute("aria-expanded", "true");
  await page.getByRole("button", { name: "第一卷 1" }).click();
  await expect(page.getByRole("button", { name: "卷内章节" })).toHaveCount(0);
  await page.getByRole("button", { name: "第一卷 1" }).click();
  await expect(page.getByRole("button", { name: "卷内章节" })).toBeVisible();
  failChapterSave = true;
  await page.getByLabel("章节正文").fill("移卷前未保存的正文");
  await page.getByRole("button", { name: "第一卷 1" }).click({ button: "right" });
  await page.getByRole("menuitem", { name: "删除卷" }).click();
  let deleteDialog = page.getByRole("dialog", { name: "删除卷", exact: true });
  await deleteDialog.getByRole("button", { name: "确认删除" }).click();
  await expect(deleteDialog.getByRole("alert")).toContainText("请先解决当前章节的保存问题");
  await expect(page.getByRole("button", { name: "第一卷 1" })).toBeVisible();
  await chapterText(page.getByLabel("章节正文"), "移卷前未保存的正文");
  await deleteDialog.getByRole("button", { name: "取消" }).click();
  await page.getByRole("button", { name: "重试保存" }).click();
  await expect(page.getByText("已保存", { exact: true })).toBeVisible();
  failVolumeRemove = true;
  await page.getByRole("button", { name: "第一卷 1" }).click({ button: "right" });
  await page.getByRole("menuitem", { name: "删除卷" }).click();
  deleteDialog = page.getByRole("dialog", { name: "删除卷", exact: true });
  await deleteDialog.getByRole("button", { name: "确认删除" }).click();
  await expect(deleteDialog.getByRole("alert")).toContainText("移除卷失败");
  await deleteDialog.getByRole("button", { name: "确认删除" }).click();
  await expect(deleteDialog).toHaveCount(0);
  await expect(page.getByRole("button", { name: "第一卷 1" })).toHaveCount(0);
  await expect(page.getByRole("button", { name: "卷内章节" })).toHaveCount(0);
  await expect(page.getByLabel("章节标题")).toHaveValue("第一章");
  const openTrash = page.getByRole("button", { name: "回收站", exact: true });
  const contentTrash = page.getByRole("dialog", { name: "小说回收站" });
  const restoreChapter = contentTrash.getByRole("button", { name: "还原卷内章节", exact: true });
  await openTrash.click();
  await expect(contentTrash.getByRole("button", { name: "还原第一卷", exact: true })).toBeVisible();
  failRestore = true;
  await restoreChapter.click();
  await expect(contentTrash.getByRole("alert")).toContainText("还原失败");
  await restoreChapter.click();
  await expect(contentTrash.getByRole("status")).toHaveText("已还原“卷内章节”");
  await expect(restoreChapter).toHaveCount(0);
  await contentTrash.getByRole("button", { name: "关闭" }).click();  await page.getByRole("button", { name: "卷内章节", exact: true }).click();
  await chapterText(page.getByLabel("章节正文"), "移卷前未保存的正文");
  await page.getByLabel("章节正文").fill("移卷后继续编辑");
  await expect(page.getByText("已保存", { exact: true })).toBeVisible();
  const secondVolume = page.getByRole("button", { name: "第二卷 0" });
  await secondVolume.focus(); await secondVolume.press("Shift+F10");
  await page.getByRole("menuitem", { name: "添加章节" }).click();
  createDialog = page.getByRole("dialog", { name: "新建章节" });
  await createDialog.getByLabel("章节名称").fill("暂不创建");
  await page.keyboard.press("Escape");
  await expect(createDialog).toHaveCount(0);
  await secondVolume.click({ button: "right" });
  await page.getByRole("menuitem", { name: "添加章节" }).click();
  createDialog = page.getByRole("dialog", { name: "新建章节" });
  await createDialog.getByLabel("章节名称").fill("第二卷章节");
  await createDialog.getByLabel("章节名称").press("Enter");
  await expect(page.getByLabel("章节标题")).toHaveValue("第二卷章节");
  await page.getByLabel("章节正文").fill("第二卷正文");
  await expect(page.getByText("已保存", { exact: true })).toBeVisible();
  await page.getByRole("button", { name: "第一章" }).click();
  const chapterEditor = page.getByLabel("章节正文");
  await chapterText(chapterEditor, "开篇\n你好");
  const settingsToggle = page.getByRole("button", { name: "更多设置" });
  await settingsToggle.click();
  const editorSettings = page.getByRole("complementary", { name: "编辑器设置" });
  await expect(editorSettings).toBeVisible();
  const requestsBeforeDisplay = chapterSaveRequests;
  await editorSettings.getByLabel("段首缩进").selectOption("3");
  await editorSettings.getByLabel("行间距", { exact: true }).selectOption("1.5");
  await expect(chapterEditor.locator("div").first()).toHaveCSS("text-indent", "48px");
  await expect(chapterEditor).toHaveCSS("line-height", "24px");
  await page.screenshot({ path: "test-results/chapter-editor-settings.png" });
  await page.emulateMedia({ colorScheme: "dark" });
  await expect(editorSettings).toHaveCSS("background-color", "rgb(35, 46, 39)");
  await page.emulateMedia({ colorScheme: "light" });
  await editorSettings.getByRole("switch", { name: "不计标点符号" }).check();
  await page.waitForTimeout(1050);
  assert.equal(chapterSaveRequests, requestsBeforeDisplay);
  await chapterEditor.fill("　　第一段");
  await chapterEditor.press("End");
  await chapterEditor.press("Shift+Enter");
  await page.keyboard.insertText("段内");
  await chapterEditor.press("Enter");
  await page.keyboard.insertText("　　第二段");
  await expect(chapterEditor.locator("div")).toHaveCount(2);
  await expect.poll(() => chapterData.get("1")[0].layout?.softBreaks).toEqual([0]);
  await editorSettings.getByLabel("段间空行").selectOption("1");
  await page.getByRole("button", { name: "一键排版" }).click();
  await chapterText(chapterEditor, "第一段\n段内\n\n第二段");
  await chapterEditor.press("Control+z");
  await chapterText(chapterEditor, "　　第一段\n段内\n　　第二段");
  await chapterEditor.press("Control+y");
  await chapterText(chapterEditor, "第一段\n段内\n\n第二段");
  await editorSettings.getByLabel("段间空行").focus();
  await page.keyboard.press("Escape");
  await expect(settingsToggle).toHaveAttribute("aria-expanded", "false");
  await chapterEditor.fill("候选");
  await chapterEditor.press("End");
  const composition = await page.context().newCDPSession(page);
  await composition.send("Input.imeSetComposition", { text: "ni", selectionStart: 2, selectionEnd: 2 });
  await chapterEditor.dispatchEvent("beforeinput", { inputType: "insertParagraph", isComposing: true, cancelable: true });
  await composition.send("Input.insertText", { text: "你" });
  await composition.detach();
  await chapterText(chapterEditor, "候选你");
  await expect(chapterEditor.locator("div")).toHaveCount(1);

  const pasteChapter = () => chapterEditor.evaluate((element) => {
    const clipboardData = new DataTransfer();
    clipboardData.setData("text/plain", "甲\n乙\n丙");
    clipboardData.setData("text/html", "<p><strong>甲</strong><br>乙</p><p>丙</p>");
    element.dispatchEvent(new ClipboardEvent("paste", { clipboardData, bubbles: true, cancelable: true }));
  });
  await chapterEditor.press("Control+a");
  await pasteChapter();
  await expect(chapterEditor.locator("div")).toHaveCount(3);
  await settingsToggle.click();
  await editorSettings.getByRole("switch", { name: "纯文本粘贴" }).uncheck();
  await chapterEditor.focus();
  await chapterEditor.press("Control+a");
  await pasteChapter();
  await expect(chapterEditor.locator("div")).toHaveCount(2);
  await expect(chapterEditor.locator("strong")).toHaveCount(0);
  await expect.poll(() => chapterData.get("1")[0].layout?.softBreaks).toEqual([0]);
  await editorSettings.getByRole("switch", { name: "纯文本粘贴" }).check();
  await editorSettings.getByRole("button", { name: "关闭编辑器设置" }).click();

  const longBody = Array.from({ length: 1500 }, (_, index) => "这是第 " + index + " 段正文。").join("\n");
  await chapterEditor.fill(longBody);
  await chapterEditor.press("Control+End");
  await page.keyboard.insertText("长文末尾");
  await expect.poll(() => chapterData.get("1")[0].content).toBe(longBody + "长文末尾");
  await settingsToggle.click();
  await editorSettings.getByRole("switch", { name: "打开章节时定位至文末" }).check();
  await page.reload();
  await expect(chapterEditor).toBeVisible();
  await expect.poll(() => chapterEditor.evaluate((element) => element.scrollTop)).toBeGreaterThan(100);
  await settingsToggle.click();
  await editorSettings.getByRole("switch", { name: "打开章节时定位至文末" }).uncheck();
  await editorSettings.getByRole("button", { name: "关闭编辑器设置" }).click();
  await chapterEditor.fill("开篇\n你好");
  await expect.poll(() => chapterData.get("1")[0].content).toBe("开篇\n你好");
  const navigatorBounds = await navigator.boundingBox();
  await navigator.click({ button: "right", position: { x: navigatorBounds.width - 5, y: navigatorBounds.height - 5 } });
  const menuBounds = await page.getByRole("menu").boundingBox();
  const viewport = await page.evaluate(() => ({ width: innerWidth, height: innerHeight }));
  assert.ok(menuBounds.x >= 0 && menuBounds.y >= 0 && menuBounds.x + menuBounds.width <= viewport.width && menuBounds.y + menuBounds.height <= viewport.height);
  const openOutline = page.getByRole("button", { name: "大纲", exact: true });
  const openChat = page.getByRole("button", { name: "AI 对话", exact: true });
  assert.ok((await openOutline.boundingBox()).x < (await openChat.boundingBox()).x);
  assert.ok((await openChat.boundingBox()).x < (await openTrash.boundingBox()).x);
  assert.ok((await openTrash.boundingBox()).x < (await page.getByRole("button", { name: "更多设置" }).boundingBox()).x);
  await expect(page.locator(".workspace-header .workspace-settings").last()).toHaveAccessibleName("更多设置");
  await expect(page.locator(".workspace-header .workspace-settings").nth(2)).toHaveAccessibleName("回收站");
  await expect(openTrash.getByText("回收站", { exact: true })).toBeVisible();
  await expect(page.getByRole("tablist", { name: "小说目录" })).toHaveCount(0);
  const chapterDraft = page.getByLabel("章节正文");
  await chapterDraft.fill("打开工具后保留章节草稿");
  const outlineOpened = app.waitForEvent("window");
  await openOutline.click();
  const outlinePage = await outlineOpened;
  await expect(outlinePage.getByRole("button", { name: "剧情大纲", exact: true })).toBeVisible();
  await chapterText(chapterDraft, "打开工具后保留章节草稿");
  await openOutline.click();
  assert.equal(app.windows().length, 2);
  const simultaneousChat = app.waitForEvent("window");
  await openChat.click();
  const firstChat = await simultaneousChat;
  await expect(firstChat.getByRole("textbox", { name: "输入消息" })).toBeVisible();
  assert.equal(app.windows().length, 3);
  await firstChat.getByRole("button", { name: "关闭 AI 对话" }).click();
  await expect.poll(() => firstChat.isClosed()).toBe(true);
  const plotCategory = outlinePage.getByRole("button", { name: "剧情大纲", exact: true });
  const chapterOutlines = outlinePage.getByRole("region", { name: "章节大纲" });
  await expect(chapterOutlines.getByText("无", { exact: true })).toBeVisible();
  await expect(outlinePage.getByLabel("大纲标题")).toHaveCount(0);
  await expect(outlinePage.locator('#outline-panel [aria-current="true"]')).toHaveCount(0);
  await expect(outlinePage.getByRole("button", { name: "世界观设定", exact: true })).toHaveCount(0);
  await plotCategory.click({ button: "right" });
  await expect(outlinePage.getByRole("menuitem", { name: "新建人物" })).toBeEnabled();
  await expect(outlinePage.getByRole("menuitem", { name: "新增世界观设定" })).toHaveCount(0);
  await outlinePage.getByRole("menuitem", { name: "新增剧情大纲" }).hover();
  await outlinePage.getByRole("menuitem", { name: "作品大纲" }).click();
  const outlineDialog = outlinePage.getByRole("dialog", { name: "新增剧情大纲" });
  await expect(outlineDialog.getByLabel("上级大纲")).toHaveCount(0);
  await outlineDialog.getByLabel("大纲层级").selectOption("VOLUME");
  await expect(outlineDialog.getByLabel("上级大纲")).toHaveCount(0);
  await outlineDialog.getByLabel("大纲标题").fill("分卷远航");
  await outlineDialog.getByRole("button", { name: "确认新增" }).click();
  const volumeOutlines = outlinePage.getByRole("region", { name: "分卷大纲" });
  const outlineTitle = outlinePage.getByLabel("大纲标题");
  const outlineBody = outlinePage.getByLabel("大纲正文");
  await expect(volumeOutlines.getByRole("button", { name: "分卷远航" })).toHaveAttribute("aria-current", "true");
  await expect(outlineBody).toBeFocused();
  const savedOutline = [...outlineData.values()][0].at(-1);
  assert.equal(savedOutline.parentId, null);
  await outlineTitle.fill("远航计划");
  await outlineBody.fill("穿过暴风雨\n找到新港口");
  await expect(outlinePage.getByText("已保存", { exact: true })).toBeVisible();
  assert.equal(savedOutline.title, "远航计划");
  assert.equal(savedOutline.content, "穿过暴风雨\n找到新港口");
  await outlinePage.getByRole("button", { name: workOutline.title, exact: true }).click();
  await expect(outlineBody).toHaveValue(workOutline.content);
  await volumeOutlines.getByRole("button", { name: "远航计划" }).click();
  await expect(outlineBody).toHaveValue(savedOutline.content);
  await plotCategory.click();
  await expect(volumeOutlines).toHaveCount(0);
  await plotCategory.click();
  await expect(chapterOutlines.getByText("无", { exact: true })).toBeVisible();
  const closeOutline = () => app.evaluate(({ BrowserWindow }) => {
    BrowserWindow.getAllWindows().find((window) => window.webContents.getURL().endsWith("/outline")).close();
  });
  failOutlineSave = true;
  await outlineBody.fill("保留尚未保存的大纲草稿");
  await closeOutline();
  await expect(outlinePage.getByRole("alert")).toContainText("大纲保存失败");
  await expect(outlineBody).toHaveValue("保留尚未保存的大纲草稿");
  await outlinePage.getByRole("button", { name: "重试保存" }).click();
  await expect(outlinePage.getByText("已保存", { exact: true })).toBeVisible();
  assert.equal(savedOutline.content, "保留尚未保存的大纲草稿");
  await outlineBody.fill("关闭前自动保存");
  await closeOutline();
  await expect.poll(() => outlinePage.isClosed()).toBe(true);
  assert.equal(savedOutline.content, "关闭前自动保存");
  const outlineReopened = app.waitForEvent("window");
  await openOutline.click();
  const reopenedOutline = await outlineReopened;
  await expect(reopenedOutline.getByRole("button", { name: "远航计划" })).toBeVisible();
  await expect(reopenedOutline.locator('#outline-panel [aria-current="true"]')).toHaveCount(0);
  await reopenedOutline.getByRole("button", { name: "远航计划" }).click({ button: "right" });
  await reopenedOutline.getByRole("menuitem", { name: "删除大纲" }).click();
  await reopenedOutline.getByRole("dialog", { name: "删除大纲" }).getByRole("button", { name: "确认删除" }).click();
  await expect(reopenedOutline.getByRole("button", { name: "远航计划" })).toHaveCount(0);
  await openTrash.click();
  await contentTrash.getByRole("button", { name: "还原远航计划" }).click();
  await expect(contentTrash.getByRole("status")).toHaveText("已还原“远航计划”");
  await expect(reopenedOutline.getByRole("button", { name: "远航计划" })).toBeVisible();
  await contentTrash.getByRole("button", { name: "关闭" }).click();
  const charactersCategory = reopenedOutline.getByRole("button", { name: "人物设定", exact: true });
  const characterMain = reopenedOutline.locator(".workspace-main");
  const characterTree = reopenedOutline.locator("#character-tree-items");
  const characterSaveState = characterMain.locator(".save-status");
  const characterDialog = reopenedOutline.getByRole("dialog", { name: "新建人物" });
  await charactersCategory.click();
  await expect(characterMain.getByText("暂无人物设定")).toBeVisible();
  await characterMain.getByRole("button", { name: "新建人物" }).click();
  await characterDialog.getByLabel("人物姓名").fill(" 乔岚 ");
  await characterDialog.getByRole("button", { name: "确认新建" }).click();
  const firstCharacter = () => characterTree.getByRole("button", { name: "乔岚", exact: true });
  await expect(firstCharacter()).toHaveAttribute("aria-current", "true");
  await expect(characterMain.getByRole("heading", { name: "乔岚" })).toBeVisible();
  const qiao = characterData.get("1")[0];
  assert.equal(qiao.id, "9007199254740993");
  await characterMain.getByLabel("角色分类").selectOption("1");
  await characterMain.getByLabel("性别").fill("女");
  await characterMain.getByLabel("年龄").fill("27");
  await characterMain.getByLabel("身份").fill("领航员");
  let releaseCharacterSave;
  holdCharacterSave = new Promise((resolve) => { releaseCharacterSave = resolve; });
  const saveCount = characterUpdates.length;
  await characterMain.getByLabel("外貌").fill("深色短发");
  await expect.poll(() => characterUpdates.length).toBe(saveCount + 1);
  await characterMain.getByLabel("性格").fill("沉着");
  releaseCharacterSave();
  await expect(characterSaveState).toHaveText("已保存");
  assert.equal(qiao.appearance, "深色短发");
  assert.equal(qiao.personality, "沉着");
  assert.deepEqual(characterUpdates.at(-1), { id: qiao.id, revision: characterUpdates[saveCount].revision + 1, personality: "沉着" });

  const addExtra = characterMain.getByRole("button", { name: "新增属性" });
  const extraLabels = characterMain.getByLabel("属性名称");
  const extraValues = characterMain.getByLabel("属性内容");
  await addExtra.click();
  await extraLabels.nth(0).fill("擅长");
  await extraValues.nth(0).fill("海图");
  await addExtra.click();
  await extraLabels.nth(1).fill("口头禅");
  await extraValues.nth(1).fill("向前看");
  await characterMain.getByRole("button", { name: "上移第 2 项" }).click();
  await expect(extraLabels.nth(0)).toHaveValue("口头禅");
  await expect(characterSaveState).toHaveText("已保存");
  assert.deepEqual(qiao.extra, [{ label: "口头禅", value: "向前看" }, { label: "擅长", value: "海图" }]);
  await extraValues.nth(0).fill("看远方");
  await characterMain.getByRole("button", { name: "删除第 2 项" }).click();
  await expect(characterSaveState).toHaveText("已保存");
  assert.deepEqual(qiao.extra, [{ label: "口头禅", value: "看远方" }]);

  await charactersCategory.hover();
  await reopenedOutline.locator(".character-tree-add").click();
  await characterDialog.getByLabel("人物姓名").fill("林野");
  await characterDialog.getByRole("button", { name: "确认新建" }).click();
  const lin = characterTree.getByRole("button", { name: "林野", exact: true });
  await expect(lin).toHaveAttribute("aria-current", "true");
  await reopenedOutline.getByRole("button", { name: "折叠人物列表" }).click();
  await expect(lin).not.toBeVisible();
  await reopenedOutline.getByRole("button", { name: "展开人物列表" }).click();
  await expect(lin).toHaveAttribute("aria-current", "true");
  await lin.dragTo(firstCharacter(), { targetPosition: { x: 36, y: 3 } });
  await expect.poll(() => characterData.get("1").map(({ name }) => name)).toEqual(["林野", "乔岚"]);
  await expect(characterTree.getByRole("button")).toHaveText(["林野", "乔岚"]);
  await lin.click({ button: "right" });
  await reopenedOutline.getByRole("menuitem", { name: "重命名人物" }).click();
  const rename = reopenedOutline.getByRole("dialog", { name: "重命名人物" });
  await rename.getByLabel("人物姓名").fill("林海");
  await rename.getByRole("button", { name: "确认重命名" }).click();
  const renamed = characterTree.getByRole("button", { name: "林海", exact: true });
  await expect(renamed).toHaveAttribute("aria-current", "true");
  await characterMain.getByLabel("背景").fill("来自北港");
  await charactersCategory.click();
  const characterCards = characterMain.getByRole("list", { name: "人物卡" });
  await expect(characterCards.getByRole("button")).toHaveCount(2);
  assert.equal(characterData.get("1")[0].background, "来自北港");
  await characterMain.getByLabel("姓名搜索").fill("不存在");
  await expect(characterMain.getByText("暂无符合条件的人物")).toBeVisible();
  await characterMain.getByLabel("姓名搜索").fill("乔");
  await characterMain.getByLabel("角色分类").selectOption("2");
  await expect(characterCards).toHaveCount(0);
  await characterMain.getByLabel("角色分类").selectOption("1");
  const qiaoCard = characterCards.getByRole("button", { name: "打开人物卡：乔岚" });
  await expect(qiaoCard).toContainText("主角");
  await expect(qiaoCard).toContainText("领航员");
  await expect(qiaoCard).toContainText("27");
  await qiaoCard.click();
  await expect(firstCharacter()).toHaveAttribute("aria-current", "true");

  qiao.revision++;
  qiao.identity = "舰队领航员";
  await characterMain.getByLabel("背景").fill("本地背景");
  await expect(characterSaveState).toHaveText("版本冲突");
  await expect(characterMain.getByLabel("背景")).toHaveValue("本地背景");
  await renamed.click();
  await expect(firstCharacter()).toHaveAttribute("aria-current", "true");
  await characterMain.getByRole("button", { name: "保留本地修改并保存" }).click();
  await reopenedOutline.getByRole("dialog", { name: "保留本地修改" }).getByRole("button", { name: "确认保存" }).click();
  await expect(characterSaveState).toHaveText("已保存");
  assert.equal(qiao.background, "本地背景");
  await expect(characterMain.getByLabel("身份")).toHaveValue("舰队领航员");

  qiao.revision++;
  qiao.background = "服务器的背景";
  await characterMain.getByLabel("背景").fill("准备放弃的背景");
  await expect(characterSaveState).toHaveText("版本冲突");
  await characterMain.getByRole("button", { name: "加载最新版本" }).click();
  await reopenedOutline.getByRole("dialog", { name: "加载最新版本" }).getByRole("button", { name: "确认加载" }).click();
  await expect(characterMain.getByLabel("背景")).toHaveValue("服务器的背景");

  await app.evaluate(({ BrowserWindow }) => {
    BrowserWindow.getAllWindows().find((window) => window.webContents.getURL().endsWith("/outline")).setSize(640, 650);
  });
  const basics = characterMain.locator(".character-basics");
  const columnCount = () => basics.evaluate((node) => getComputedStyle(node).gridTemplateColumns.split(" ").length);
  await expect.poll(columnCount).toBe(1);
  await reopenedOutline.getByRole("button", { name: "收起侧边栏" }).click();
  await expect.poll(columnCount).toBe(2);
  await expect.poll(() => characterMain.locator(".character-view").evaluate((node) => node.scrollWidth === node.clientWidth)).toBe(true);
  const zoomOutline = (factor) => app.evaluate(({ BrowserWindow }, zoom) => {
    BrowserWindow.getAllWindows().find((window) => window.webContents.getURL().endsWith("/outline")).webContents.setZoomFactor(zoom);
  }, factor);
  await zoomOutline(1.65);
  await expect.poll(columnCount).toBe(1);
  await expect.poll(() => characterMain.locator(".character-view").evaluate((node) => node.scrollWidth === node.clientWidth)).toBe(true);
  await zoomOutline(1);
  await reopenedOutline.getByRole("button", { name: "展开侧边栏" }).click();
  await renamed.click({ button: "right" });
  await reopenedOutline.getByRole("menuitem", { name: "删除人物" }).click();
  await reopenedOutline.getByRole("dialog", { name: "删除人物" }).getByRole("button", { name: "确认删除" }).click();
  await expect(renamed).toHaveCount(0);
  await openTrash.click();
  await contentTrash.getByRole("button", { name: "还原林海" }).click();
  await expect(renamed).toBeVisible();
  await contentTrash.getByRole("button", { name: "关闭" }).click();

  failCharacterSave = true;
  await characterMain.getByLabel("背景").fill("关窗前保存的背景");
  await closeOutline();
  await expect(characterMain.getByRole("alert")).toContainText("人物保存失败");
  await expect(characterMain.getByLabel("背景")).toHaveValue("关窗前保存的背景");
  await characterMain.getByRole("button", { name: "重试保存" }).click();
  await expect(characterSaveState).toHaveText("已保存");
  await characterMain.getByLabel("背景").fill("成功关窗时保存的背景");
  await closeOutline();
  await expect.poll(() => reopenedOutline.isClosed()).toBe(true);
  assert.equal(qiao.background, "成功关窗时保存的背景");
  await page.bringToFront();
  const resizer = page.getByRole("separator", { name: "调整侧边栏宽度" });
  await resizer.focus(); await resizer.press("ArrowRight");
  await expect(resizer).toHaveAttribute("aria-valuenow", "270");
  const drag = await resizer.boundingBox();
  const startX = drag.x + drag.width / 2;
  const startY = drag.y + drag.height / 2;
  await resizer.hover();
  await page.mouse.down();
  await page.mouse.move(startX + 250, startY, { steps: 5 });
  await page.mouse.up();
  await expect(resizer).toHaveAttribute("aria-valuenow", "480");
  await page.getByRole("button", { name: "收起侧边栏" }).click();
  await expect(page.getByRole("button", { name: "展开侧边栏" })).toBeVisible();
  await expect(page.locator(".workspace-collapsed-sidebar").getByRole("button", { name: "展开侧边栏" })).toBeVisible();
  await page.getByRole("button", { name: "展开侧边栏" }).click();
  await expect(resizer).toHaveAttribute("aria-valuenow", "480");
  failChapterSave = true;
  await page.getByLabel("章节正文").fill("修改后正文");
  await page.getByRole("link", { name: "返回书架" }).click();
  await expect(page.getByRole("alert")).toContainText("保存失败");
  await chapterText(page.getByLabel("章节正文"), "修改后正文");
  await page.getByRole("button", { name: "重试保存" }).click();
  await expect(page.getByText("已保存", { exact: true })).toBeVisible();
  conflictChapterSave = true;
  await page.getByLabel("章节正文").fill("冲突内容");
  await expect(page.getByRole("alert")).toContainText("章节已在其他位置修改");
  await chapterText(page.getByLabel("章节正文"), "冲突内容");
  await page.getByRole("button", { name: "重试保存" }).click();
  await expect(page.getByText("已保存", { exact: true })).toBeVisible();
  await page.getByRole("button", { name: "第一章" }).click({ button: "right" });
  await page.getByRole("menuitem", { name: "新建章节" }).click();
  createDialog = page.getByRole("dialog", { name: "新建章节" });
  await createDialog.getByLabel("章节名称").fill("第二章");
  await createDialog.getByRole("button", { name: "确认新建" }).click();
  await expect(page.getByLabel("章节标题")).toHaveValue("第二章");
  await page.getByLabel("章节正文").fill("第二章内容");
  await page.getByRole("button", { name: "第一章" }).click();
  await chapterText(page.getByLabel("章节正文"), "冲突内容");
  await page.getByRole("button", { name: "第二章" }).click();
  await chapterText(page.getByLabel("章节正文"), "第二章内容");
  await page.getByRole("button", { name: "第一章" }).click();
  await page.reload();
  await chapterText(page.getByLabel("章节正文"), "冲突内容");
  await expect(page.getByRole("button", { name: "第二卷 1" })).toBeVisible();
  await expect(page.locator(".chapter-list > .chapter-item", { hasText: "卷内章节" })).toBeVisible();
  await expect(page.locator(".volume-chapters .chapter-item", { hasText: "第二卷章节" })).toBeVisible();
  await page.getByRole("button", { name: "第二卷章节" }).click();
  await chapterText(page.getByLabel("章节正文"), "第二卷正文");
  await page.getByRole("button", { name: "第一章" }).click();
  await page.getByLabel("章节正文").fill("离开前保存的正文");
  await page.getByRole("link", { name: "返回书架" }).click();
  await expect(page.locator(".novel-card")).toHaveCount(1);
  await page.locator(".novel-card").first().click();
  await chapterText(page.getByLabel("章节正文"), "离开前保存的正文");
  // Deleting the active chapter selects the first remaining chapter; cancel is inert.
  await page.getByRole("button", { name: "第二章", exact: true }).click();
  await page.getByRole("button", { name: "第二章", exact: true }).click({ button: "right" });
  await page.getByRole("menuitem", { name: "删除章节" }).click();
  deleteDialog = page.getByRole("dialog", { name: "删除章节", exact: true });
  await deleteDialog.getByRole("button", { name: "取消" }).click();
  await expect(page.getByLabel("章节标题")).toHaveValue("第二章");
  await page.getByRole("button", { name: "第二章", exact: true }).click({ button: "right" });
  await page.getByRole("menuitem", { name: "删除章节" }).click();
  await deleteDialog.getByRole("button", { name: "确认删除" }).click();
  await expect(deleteDialog).toHaveCount(0);
  await expect(page.getByLabel("章节标题")).toHaveValue("第一章");
  await page.getByRole("link", { name: "返回书架" }).click();
  await expect(page.locator(".novel-card")).toHaveCount(1);
  await page.getByRole("link", { name: "新增小说" }).click();
  await page.getByLabel("作品名称").fill("林间旧事");
  await page.getByLabel("类型").fill("悬疑");
  const coverChooser = page.waitForEvent("filechooser");
  await page.getByRole("button", { name: "选择封面", exact: true }).click();
  await (await coverChooser).setFiles({ name: "cover.png", mimeType: "image/png", buffer: coverPng });
  const cropDialog = page.getByRole("dialog", { name: "裁剪封面" });
  await expect(cropDialog).toBeVisible();
  await app.evaluate(({ BrowserWindow }) => BrowserWindow.getAllWindows()[0].setSize(800, 600));
  await expect(cropDialog.getByRole("button", { name: "使用此封面" })).toBeInViewport();
  await page.screenshot({ path: "test-results/cover-crop-small.png" });
  await app.evaluate(({ BrowserWindow }) => BrowserWindow.getAllWindows()[0].setSize(1200, 800));
  const cropStage = page.getByRole("group", { name: "封面裁剪区域" });
  const zoom = cropDialog.getByRole("slider", { name: "缩放" });
  await zoom.focus();
  await zoom.press("End");
  await expect(zoom).toHaveValue("3");
  await zoom.press("Home");
  const bounds = await cropStage.boundingBox();
  await page.mouse.move(bounds.x + bounds.width / 2, bounds.y + bounds.height / 2);
  await page.mouse.down();
  await page.mouse.move(bounds.x + bounds.width * 2, bounds.y + bounds.height / 2, { steps: 8 });
  await page.mouse.up();
  await page.screenshot({ path: "test-results/cover-crop.png" });
  await cropDialog.getByRole("button", { name: "使用此封面" }).click();
  await expect(cropDialog).not.toBeVisible();
  await expect(page.getByAltText("封面预览")).toBeVisible();
  await expect(page.getByAltText("封面预览")).toHaveJSProperty("naturalHeight", 300);
  const crop = await page.getByAltText("封面预览").evaluate((image) => {
    const canvas = document.createElement("canvas");
    canvas.width = image.naturalWidth; canvas.height = image.naturalHeight;
    const context = canvas.getContext("2d"); context.drawImage(image, 0, 0);
    return { width: canvas.width, height: canvas.height, pixel: [...context.getImageData(canvas.width / 2, canvas.height / 2, 1, 1).data] };
  });
  assert.equal(crop.width / crop.height, 2 / 3);
  assert.deepEqual(crop.pixel, [255, 0, 0, 255]);
  const savedPreview = await page.getByAltText("封面预览").getAttribute("src");
  const replacementChooser = page.waitForEvent("filechooser");
  await page.getByRole("button", { name: "更换封面", exact: true }).click();
  await (await replacementChooser).setFiles({ name: "cover.png", mimeType: "image/png", buffer: coverPng });
  await expect(cropDialog).toBeVisible();
  await page.keyboard.press("Escape");
  await expect(cropDialog).not.toBeVisible();
  await expect(page.getByAltText("封面预览")).toHaveAttribute("src", savedPreview);
  await page.getByRole("button", { name: "移除封面", exact: true }).click();
  await expect(page.getByAltText("封面预览")).not.toBeVisible();
  await expect(page.getByRole("button", { name: "移除封面", exact: true })).toHaveCount(0);
  const finalChooser = page.waitForEvent("filechooser");
  await page.getByRole("button", { name: "选择封面", exact: true }).click();
  await (await finalChooser).setFiles({ name: "cover.png", mimeType: "image/png", buffer: coverPng });
  await expect(cropDialog).toBeVisible();
  await cropDialog.getByRole("button", { name: "使用此封面" }).click();
  await expect(cropDialog).not.toBeVisible();
  await expect(page.getByRole("button", { name: "创建作品", exact: true })).toBeEnabled();
  await page.screenshot({ path: "test-results/new-novel.png" });
  await page.getByRole("button", { name: "创建作品", exact: true }).click();
  await expect(page.getByText("在左侧右键新建章节，开始写作")).toBeVisible();
  await expect(page.locator(".workspace")).toBeVisible();
  await page.getByRole("link", { name: "返回书架" }).click();
  await expect(page.getByAltText("林间旧事封面")).toBeVisible();
  await expect(page.getByAltText("林间旧事封面")).toHaveJSProperty("naturalWidth", 600);
  await app.evaluate(({ BrowserWindow }) => BrowserWindow.getAllWindows()[0].setSize(800, 600));
  await expect(page.getByRole("link", { name: "新增小说" })).toBeInViewport();
  await page.screenshot({ path: "test-results/bookshelf-small.png" });
  await app.evaluate(({ BrowserWindow }) => BrowserWindow.getAllWindows()[0].setSize(1200, 800));
  await page.screenshot({ path: "test-results/bookshelf.png" });
  let card = page.locator(".novel-card").filter({ hasText: "林间旧事" });
  await card.focus(); await card.press("Shift+F10");
  await expect(page.getByRole("menuitem", { name: "删除", exact: true })).toBeFocused();
  await page.keyboard.press("Escape"); await expect(card).toBeFocused();
  await card.click({ button: "right" });
  await page.getByRole("heading", { name: "书架", exact: true }).click();
  await expect(page.getByRole("menu")).toHaveCount(0);
  await card.click({ button: "right" });
  await page.getByRole("menuitem", { name: "修改", exact: true }).click();
  await expect(page.getByLabel("作品名称")).toHaveValue("林间旧事");
  await expect(page.getByAltText("林间旧事封面")).toBeVisible();
  await page.getByLabel("作品名称").fill("林间新事");
  await page.getByLabel("作品类型").fill("奇幻");
  await page.getByLabel("作品简介").fill("修改后的简介");
  await page.getByRole("button", { name: "保存修改" }).click();
  card = page.locator(".novel-card").filter({ hasText: "林间新事" });
  await expect(card.getByAltText("林间新事封面")).toBeVisible();
  await card.click({ button: "right" }); await page.getByRole("menuitem", { name: "修改", exact: true }).click();
  await page.getByRole("button", { name: "移除封面", exact: true }).click();
  await page.getByRole("button", { name: "保存修改" }).click();
  await expect(card).toBeVisible();
  await expect(card.locator("img")).toHaveCount(0);
  assert.equal(novels.find((book) => book.id === "2").description, "修改后的简介");
  await card.click({ button: "right" }); await page.getByRole("menuitem", { name: "删除", exact: true }).click();
  deleteDialog = page.getByRole("dialog", { name: "删除小说", exact: true });
  await deleteDialog.getByRole("button", { name: "取消" }).click();
  await expect(page.locator(".novel-card")).toHaveCount(2);
  await card.click({ button: "right" }); await page.getByRole("menuitem", { name: "删除", exact: true }).click();
  await deleteDialog.getByRole("button", { name: "确认删除" }).click();
  await expect(page.locator(".novel-card")).toHaveCount(1);
  await page.locator(".novel-card").first().click({ button: "right" });
  await page.getByRole("menuitem", { name: "删除", exact: true }).click();
  await deleteDialog.getByRole("button", { name: "确认删除" }).click();
  await expect(page.locator(".novel-card")).toHaveCount(0);
  await page.getByRole("link", { name: "回收站", exact: true }).click();
  const homeTrash = page.getByRole("list", { name: "已删除的小说" });
  await expect(homeTrash.getByRole("listitem")).toHaveCount(2);
  await expect(homeTrash.getByRole("button", { name: "还原第二章", exact: true })).toHaveCount(0);
  await expect(homeTrash.getByRole("button", { name: "还原第一卷", exact: true })).toHaveCount(0);
  const restoreNovelDialog = page.getByRole("dialog", { name: "还原小说", exact: true });
  await homeTrash.getByRole("button", { name: "还原林间新事", exact: true }).click();
  await restoreNovelDialog.getByRole("button", { name: "确认还原" }).click();
  await expect(restoreNovelDialog).toHaveCount(0);
  await homeTrash.getByRole("button", { name: "还原星海来信", exact: true }).click();
  await restoreNovelDialog.getByRole("button", { name: "确认还原" }).click();
  await expect(page.getByText("回收站为空", { exact: true })).toBeVisible();
  await page.getByRole("link", { name: "书架", exact: true }).click();
  await page.locator(".novel-card").filter({ hasText: "星海来信" }).click();
  await expect(page.getByLabel("章节正文")).toHaveCount(0);
  await expect(page.getByRole("button", { name: "第一章", exact: true })).toHaveCount(0);
  await openTrash.click();
  await expect(contentTrash.getByRole("button", { name: "还原第一章", exact: true })).toBeVisible();
  await expect(contentTrash.getByRole("button", { name: "还原远航计划", exact: true })).toBeVisible();
  await contentTrash.getByRole("button", { name: "还原第二章", exact: true }).click();
  await expect(contentTrash.getByRole("status")).toHaveText("已还原“第二章”");
  await expect(contentTrash.getByRole("button", { name: "还原第二章", exact: true })).toHaveCount(0);
  await contentTrash.getByRole("checkbox", { name: "选择第一卷", exact: true }).check();
  await contentTrash.getByRole("checkbox", { name: "选择第一章", exact: true }).check();
  await contentTrash.getByRole("button", { name: "批量还原（2）", exact: true }).click();
  await expect(contentTrash.getByRole("status")).toHaveText("已还原 2 项内容");
  await expect(contentTrash.getByRole("button", { name: "还原远航计划", exact: true })).toBeVisible();
  await contentTrash.getByRole("checkbox", { name: "全选" }).check();
  await contentTrash.getByRole("button", { name: /^批量还原/ }).click();
  await expect(contentTrash.getByText("回收站为空", { exact: true })).toBeVisible();
  await contentTrash.getByRole("button", { name: "关闭" }).click();
  await expect(page.getByRole("button", { name: "第一章", exact: true })).toBeVisible();
  await expect(page.getByRole("button", { name: "第二章", exact: true })).toBeVisible();
  assert.equal(chapterData.get("2").some((chapter) => chapter.title === "第二章"), false);
  await page.getByRole("link", { name: "返回书架" }).click();  await page.getByRole("link", { name: "个人主页", exact: true }).click();
  await expect(page.getByText("个人主页功能开发中")).toBeVisible();
  expired = true;
  await page.getByRole("link", { name: "书架", exact: true }).click();
  await expect(page.getByRole("alert")).toHaveText("登录已过期，请重新登录");
  expired = false;
  await page.getByLabel("账号", { exact: true }).fill("writer");
  await page.getByLabel("密码", { exact: true }).fill("testpass");
  await page.getByRole("button", { name: "登录", exact: true }).click();
  await expect(page.locator(".novel-card")).toHaveCount(2);
  await page.evaluate(() => { location.hash = "/chat"; });
  await expect(page.getByRole("heading", { name: "书架", exact: true })).toBeVisible();
  await page.locator(".novel-card").filter({ hasText: "星海来信" }).click();
  await settingsToggle.click();
  await expect(editorSettings.getByLabel("段首缩进")).toHaveValue("3");
  await expect(editorSettings.getByLabel("行间距", { exact: true })).toHaveValue("1.5");
  await editorSettings.getByRole("button", { name: "关闭编辑器设置" }).click();
  const openChatWindow = async () => {
    const opened = app.waitForEvent("window");
    await openChat.click();
    return opened;
  };
  const chatPage = await openChatWindow();
  const chatPanel = chatPage.locator("#ai-chat-panel");
  await expect(page.locator("#ai-chat-panel")).toHaveCount(0);
  await expect(chatPanel).toBeVisible();
  await openChat.click();
  assert.equal(app.windows().length, 2);
  await chatPage.getByRole("button", { name: "引用大纲", exact: true }).click();
  await chatPage.getByLabel("已保存大纲").selectOption({ label: "远航计划" });
  await chatPage.getByRole("button", { name: "确认引用" }).click();
  await expect(chatPage.getByText("引用已保存大纲 · 远航计划")).toBeVisible();
  await chatPage.getByRole("button", { name: "取消引用" }).click();
  await expect(chatPage.getByText("引用已保存大纲 · 远航计划")).toHaveCount(0);
  const input = chatPage.getByRole("textbox", { name: "输入消息" });
  const send = async (text) => {
    await input.fill(text);
    await chatPage.getByRole("button", { name: "发送 ↑" }).click();
  };
  const modelSelect = chatPage.getByRole("combobox", { name: "选择 AI 模型" });
  await expect(modelSelect).toHaveValue(JSON.stringify(["deepseek", "deepseek-flash"]));
  await modelSelect.selectOption(JSON.stringify(["deepseek", "deepseek-v4-pro"]));
  const historyButton = chatPage.getByRole("button", { name: "历史对话记录" });
  const newChat = chatPage.getByRole("button", { name: "新建会话" });
  failConversationList = true;
  await historyButton.click();
  await expect(chatPage.getByRole("alert")).toHaveText("历史列表加载失败");
  await chatPage.getByRole("button", { name: "重试", exact: true }).click();
  await expect(chatPage.getByText("无记录", { exact: true })).toBeVisible();
  await expect(input).toHaveCount(0);
  await chatPage.getByRole("button", { name: "返回对话" }).click();
  await newChat.click(); await newChat.click();
  assert.equal(conversationData.size, 0);
  await expect(modelSelect).toHaveValue(JSON.stringify(["deepseek", "deepseek-v4-pro"]));
  await input.fill("保留的输入草稿");
  await openChat.click();
  await expect(input).toHaveValue("保留的输入草稿");
  await input.dispatchEvent("keydown", { key: "Enter", isComposing: true });
  assert.equal(requests.length, 0);
  await input.fill("你好");
  await input.press("Shift+Enter");
  await expect(input).toHaveValue("你好\n");
  await chatPage.getByRole("button", { name: "引用大纲", exact: true }).click();
  await chatPage.getByLabel("已保存大纲").selectOption({ label: "远航计划" });
  await chatPage.getByRole("button", { name: "确认引用" }).click();
  await input.fill("你好");
  await input.press("Enter");
  await expect(
    chatPage.getByText("你好，这是测试回复。", { exact: true }),
  ).toHaveCount(1);
  assert.equal(requestedOutlineIds.at(-1), savedOutline.id);
  const adoption = chatPage.getByRole("button", { name: "采纳到正文" });
  await expect(adoption).toHaveCount(1);
  await adoption.click();
  const adoptionDialog = chatPage.getByRole("dialog", { name: "采纳到正文" });
  await expect(adoptionDialog).toBeVisible();
  await adoptionDialog.getByRole("button", { name: "确认采纳" }).click();
  await expect(chatPage.getByText("已写入正文")).toBeVisible();
  await expect.poll(() => chapterData.get("1").some((chapter) => chapter.content.includes("你好，这是测试回复。"))).toBe(true);
  await send("继续");
  await expect(
    chatPage.getByText("你好，这是测试回复。", { exact: true }),
  ).toHaveCount(2);
  assert.equal(requestedOutlineIds.at(-1), undefined);
  assert.equal(requests[1].length, 3);
  await adoption.first().click();
  await expect(adoptionDialog).toBeVisible();
  await page.getByLabel("章节正文").press("Control+Home");
  await adoptionDialog.getByRole("button", { name: "确认采纳" }).click();
  await expect(chatPage.getByRole("alert")).toContainText("章节或选区已变化");
  await send("停止");
  await chatPage.getByRole("button", { name: "停止生成" }).click();
  await expect(chatPage.getByText("已停止生成", { exact: true })).toBeVisible();
  await expect.poll(() => cancelled).toBe(true);
  await send("失败");
  await expect(
    chatPage.getByText("AI 模型调用失败", { exact: true }),
  ).toBeVisible();
  await send("再继续");
  await expect(
    chatPage.getByText("你好，这是测试回复。", { exact: true }),
  ).toHaveCount(3);
  assert.equal(requests.at(-1).length, 5);
  assert.equal(
    requests
      .at(-1)
      .some(
        (message) => message.content === "停止" || message.content === "失败",
      ),
    false,
  );
  await historyButton.click();
  await expect(chatPage.locator(".chat-history-item")).toHaveCount(1);
  await expect(chatPage.getByText("当前会话", { exact: true })).toBeVisible();
  failConversationDetail = true;
  await chatPage.locator(".chat-history-item").click();
  await expect(chatPage.getByRole("alert")).toContainText("会话加载失败");
  await chatPage.locator(".chat-history-item").click();
  await expect(chatPage.getByText("你好，这是测试回复。", { exact: true })).toHaveCount(3);
  await expect(chatPage.getByText("此回复未完成", { exact: true })).toHaveCount(2);
  await newChat.click();
  await expect(chatPage.locator(".chat-panel .turn")).toHaveCount(0);
  await send("第二个会话");
  await expect(chatPage.getByText("你好，这是测试回复。", { exact: true })).toHaveCount(1);
  await historyButton.click();
  await expect(chatPage.locator(".chat-history-item")).toHaveCount(2);
  await chatPage.screenshot({ path: "test-results/chat-history.png" });
  await chatPage.getByRole("button", { name: "删除对话第二个会话", exact: true }).click();
  await chatPage.getByRole("dialog", { name: "删除对话" }).getByRole("button", { name: "确认删除" }).click();
  await expect(chatPage.locator(".chat-history-item")).toHaveCount(1);
  await openTrash.click();
  await contentTrash.getByRole("button", { name: "还原第二个会话", exact: true }).click();
  await expect(contentTrash.getByText("回收站为空", { exact: true })).toBeVisible();
  await contentTrash.getByRole("button", { name: "关闭" }).click();
  await expect(chatPage.locator(".chat-history-item")).toHaveCount(2);
  await chatPage.locator(".chat-history-item").filter({ hasText: "第二个会话" }).click();
  await expect(chatPage.getByText("你好，这是测试回复。", { exact: true })).toHaveCount(1);
  await historyButton.click();
  await chatPage.locator(".chat-history-item").filter({ hasText: "你好" }).click();
  await expect(chatPage.getByText("你好，这是测试回复。", { exact: true })).toHaveCount(3);
  await input.fill("跨工作台草稿");
  await page.getByRole("button", { name: "卷内章节", exact: true }).click();
  await expect(input).toHaveValue("跨工作台草稿");
  const reusedOutlineOpened = app.waitForEvent("window");
  await openOutline.click();
  const reusedOutline = await reusedOutlineOpened;
  await expect(reusedOutline.locator(".workspace-novel-heading")).toHaveText("星海来信");
  await expect(reusedOutline.locator(".outline-window-title")).toHaveText("剧情大纲");
  await reusedOutline.getByRole("button", { name: "远航计划" }).click();
  await reusedOutline.getByRole("button", { name: "人物设定", exact: true }).click();
  await expect(reusedOutline.locator(".outline-window-title")).toHaveText("人物设定");
  await expect(reusedOutline.getByRole("button", { name: "打开人物卡：乔岚" })).toBeVisible();
  await expect(reusedOutline.getByLabel("大纲正文")).toHaveCount(0);
  await reusedOutline.getByRole("button", { name: "剧情大纲", exact: true }).click();
  await expect(reusedOutline.getByLabel("大纲标题")).toHaveValue("远航计划");
  await expect(reusedOutline.locator(".outline-window-title")).toHaveText("剧情大纲");
  await page.getByRole("link", { name: "返回书架" }).click();
  await page.locator(".novel-card").filter({ hasText: "林间新事" }).click();
  const reusedOutlineBody = reusedOutline.getByLabel("大纲正文");
  failOutlineSave = true;
  await reusedOutlineBody.fill("切换小说前保存");
  await openOutline.click();
  await expect(reusedOutline.getByRole("alert")).toContainText("大纲保存失败");
  await expect(reusedOutline.locator(".workspace-novel-heading")).toHaveText("星海来信");
  await expect(reusedOutlineBody).toHaveValue("切换小说前保存");
  await openOutline.click();
  await expect(reusedOutline.locator(".workspace-novel-heading")).toHaveText("林间新事");
  await expect(reusedOutline.locator(".outline-window-title")).toHaveText("剧情大纲");
  await expect(reusedOutline.getByRole("button", { name: "远航计划" })).toHaveCount(0);
  assert.equal(savedOutline.content, "切换小说前保存");
  assert.equal(app.windows().length, 3);
  await closeOutline();
  await expect.poll(() => reusedOutline.isClosed()).toBe(true);
  const otherChat = await openChatWindow();
  await expect(otherChat.getByRole("textbox", { name: "输入消息" })).toHaveValue("");
  await otherChat.getByRole("button", { name: "历史对话记录" }).click();
  await expect(otherChat.getByText("无记录", { exact: true })).toBeVisible();
  await expect(input).toHaveValue("跨工作台草稿");
  await otherChat.getByRole("button", { name: "关闭 AI 对话" }).click();
  await expect.poll(() => otherChat.isClosed()).toBe(true);
  await send("长消息" + "abcdefgh".repeat(400));
  await expect(chatPage.getByRole("button", { name: "停止生成" })).toHaveCount(0);
  assert.equal(await chatPanel.locator(".messages").evaluate((node) => node.scrollWidth > node.clientWidth), false);
  expired = true;
  await send("过期");
  await expect(page.getByRole("alert")).toHaveText("登录已过期，请重新登录");
  await expect.poll(() => chatPage.isClosed()).toBe(true);
  expired = false;
  await page.getByLabel("账号", { exact: true }).fill("writer");
  await page.getByLabel("密码", { exact: true }).fill("testpass");
  await page.getByRole("button", { name: "登录", exact: true }).click();
  await expect(page.getByRole("heading", { name: "书架", exact: true })).toBeVisible();
  await page.locator(".novel-card").filter({ hasText: "星海来信" }).click();
  const reauthenticatedChat = await openChatWindow();
  await reauthenticatedChat.getByRole("button", { name: "历史对话记录" }).click();
  await reauthenticatedChat.locator(".chat-history-item").filter({ hasText: "你好" }).click();
  await expect(reauthenticatedChat.getByText("你好，这是测试回复。", { exact: true })).toHaveCount(4);
  await page.getByRole("link", { name: "返回书架" }).click();
  await page.getByRole("button", { name: "退出登录" }).click();
  await expect(page.getByRole("heading", { name: "欢迎回来" })).toBeVisible();
  await expect.poll(() => reauthenticatedChat.isClosed()).toBe(true);
  await page.getByLabel("账号", { exact: true }).fill("writer");
  await page.getByLabel("密码", { exact: true }).fill("testpass");
  await page.getByRole("button", { name: "登录", exact: true }).click();
  await page.locator(".novel-card").filter({ hasText: "星海来信" }).click();
  const finalChat = await openChatWindow();
  await expect(finalChat.getByRole("textbox", { name: "输入消息" })).toBeVisible();
  await app.evaluate(({ BrowserWindow }, url) => {
    BrowserWindow.getAllWindows().find((window) => window.webContents.getURL() === url).close();
  }, page.url());
  await expect.poll(() => finalChat.isClosed() && page.isClosed()).toBe(true);
  assert.deepEqual(errors, []);
  console.log(
    "PASS: Electron bookshelf menus/edit/delete, scoped recycle bins and individual/bulk restore, editor save-before-delete, uploads, auth, chat and lifecycle",
  );
} finally {
  if (app && app.process().exitCode === null) await app.close();
  await vite.close();
  backend.closeAllConnections();
  await new Promise((resolve) => backend.close(resolve));
}
