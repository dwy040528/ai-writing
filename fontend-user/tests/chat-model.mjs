import { createServer } from 'vite';
import { chromium, expect } from '@playwright/test';
import { mkdir } from 'node:fs/promises';
const models = [{provider:'deepseek',modelName:'deepseek-flash'}, {provider:'deepseek',modelName:'deepseek-v4-pro'}];
const embedding = {provider:'local-fixture',modelName:'test-search-model'};
const initialReply = '## 大纲回复\n\n**第一幕**';
const replyTail = `\n\n- 出发\n\n| 角色 | 地点 |\n| --- | --- |\n| 主角 | 古城 |\n\n\`\`\`text\n${'long-line-'.repeat(40)}\n\`\`\``;
const streamPath = '/api/novel/novels/1/conversations/2/stream';
const delta = (text) => `event:delta\ndata:${JSON.stringify({text})}\n\n`;
let finishReply;
process.env.VITE_EMBEDDING_PROVIDER = embedding.provider;
process.env.VITE_EMBEDDING_MODEL = embedding.modelName;
const vite = await createServer({server:{port:5188,strictPort:false},plugins:[{
  name:'chat-model-regression',
  resolveId(id) { if(id === '/__chat-test.js') return id; },
  load(id) { if(id === '/__chat-test.js') return `
    import React, {useEffect} from 'react';
    import {createRoot} from 'react-dom/client';
    import {QueryClient, QueryClientProvider} from '@tanstack/react-query';
    import {ChatPanel} from '/src/features/ai-writing/ChatPanel.tsx';
    import {useChat} from '/src/features/ai-writing/store.ts';
    import {useAuth} from '/src/features/auth/store.ts';
    import '/src/styles.css';
    useAuth.setState({token:'test', user:{userId:'1'}});
    const client = new QueryClient({defaultOptions:{queries:{retry:false,staleTime:Infinity}}});
    client.setQueryData(['ai-models','1'], ${JSON.stringify(models)});
    window.chatClient=client;
    function Workspace() {
      useEffect(()=>{useChat.getState().enter('test');return ()=>useChat.getState().leave('test');},[]);
      return React.createElement(ChatPanel,{novelId:'1',scope:'test',overlay:false,onClose(){},
        savedOutline:{id:'9007199254740993',title:'当前作品总纲'}});
    }
    createRoot(document.getElementById('root')).render(React.createElement(React.StrictMode,null,
      React.createElement(QueryClientProvider,{client},React.createElement(Workspace))));
  `; },
  configureServer(server) {server.middlewares.use(async (req,res,next)=>{
    if(req.url===streamPath && req.method==='POST') {
      res.setHeader('Content-Type','text/event-stream; charset=utf-8');
      res.write('event:status\ndata:{"phase":"reading_outline"}\n\n' + delta(initialReply));
      finishReply = () => res.end(delta(replyTail) + 'event:done\ndata:{}\n\n');
      return;
    }
    if(req.url!=='/__chat-test') return next();
    res.setHeader('Content-Type','text/html');
    res.end(await server.transformIndexHtml('/__chat-test', '<div id="root" style="width:380px;height:600px;display:block"></div><script type="module" src="/__chat-test.js"></script>'));
  });}
}]});
let browser;
try {
  await vite.listen();
  browser=await chromium.launch({channel:'msedge',headless:true});
  const page=await browser.newPage();
  page.on('pageerror', error=>console.error(error.message));
  await page.goto(`http://127.0.0.1:${vite.httpServer.address().port}/__chat-test`);
  const select=page.getByRole('combobox',{name:'选择 AI 模型'});
  await expect(select).toHaveValue(JSON.stringify(['deepseek','deepseek-flash']));
  await page.evaluate(async () => {
    const { useChat } = await import('/src/features/ai-writing/store.ts');
    useChat.getState().reset();
    useChat.getState().enter('test');
  });
  await expect(select).toHaveValue(JSON.stringify(['deepseek','deepseek-flash']));
  await select.selectOption(JSON.stringify(['deepseek','deepseek-v4-pro']));
  await expect(select).toHaveValue(JSON.stringify(['deepseek','deepseek-v4-pro']));
  await page.getByRole('textbox',{name:'输入消息'}).fill('**草稿**');
  await expect(page.getByRole('button',{name:'发送 ↑'})).toBeEnabled();
  const attach = page.getByRole('button',{name:'引用当前大纲'});
  const detach = page.getByRole('button',{name:'取消引用'});
  await attach.click();
  await expect(page.getByRole('combobox',{name:'检索模型'})).toHaveCount(0);
  await expect(page.getByRole('button',{name:'索引当前大纲'})).toHaveCount(0);
  await expect(page.getByText('引用已保存大纲 · 当前作品总纲')).toBeVisible();
  await detach.click();
  await expect(detach).toHaveCount(0);
  await attach.click();
  for(const width of [540,380,320]) {
    await page.locator('#root').evaluate((node,width)=>{node.style.width=`${width}px`;},width);
    const row=page.locator('.composer-actions');
    const hint=await row.locator('.muted').boundingBox(), model=await select.boundingBox(), button=await row.getByRole('button').boundingBox();
    if(!(hint.y<model.y+model.height && hint.y+hint.height>model.y && Math.abs(model.y-button.y)<2)) throw new Error(`Composer wraps at ${width}px`);
    if(await row.evaluate(node=>node.scrollWidth>node.clientWidth)) throw new Error(`Composer overflows at ${width}px: ${JSON.stringify(await row.evaluate(node => ({width:node.clientWidth,scroll:node.scrollWidth, children:[...node.children].map(x=>({width:x.getBoundingClientRect().width,flex:getComputedStyle(x).flex}))})))}`);
  }
  await mkdir('test-results',{recursive:true});
  await page.screenshot({path:'test-results/chat-model-row.png'});
  await page.route('**/api/novel/novels/1/conversations', route => route.fulfill({
    json:{code:0,data:{id:'2',title:'新对话',lastMessageAt:null}}
  }));
  const sent = page.waitForRequest(`**${streamPath}`);
  await page.getByRole('button',{name:'发送 ↑'}).click();
  expect((await sent).postDataJSON()).toMatchObject({content:'**草稿**',outlineId:'9007199254740993',embedding});
  await expect(page.locator('.message.user')).toContainText('**草稿**');
  const reply = page.locator('.message.assistant');
  await expect(reply.getByRole('heading',{name:'大纲回复',level:2})).toBeVisible();
  await expect(reply.locator('strong')).toHaveText('第一幕');
  await expect(reply.getByText('正在生成…')).toBeVisible();
  finishReply();
  await expect(reply.getByRole('listitem')).toHaveText('出发');
  await expect(reply.getByRole('cell',{name:'古城'})).toBeVisible();
  await expect(reply.getByText('正在生成…')).toHaveCount(0);
  expect(await reply.locator('pre').evaluate(node => node.scrollWidth > node.clientWidth)).toBe(true);
  expect(await page.locator('.messages').evaluate(node => node.scrollWidth === node.clientWidth)).toBe(true);
  await expect(detach).toHaveCount(0);
  const conversation = {id:'2',title:'新对话',lastMessageAt:null};
  await page.route('**/api/novel/novels/1/conversations', route => route.fulfill({json:{code:0,data:[conversation]}}));
  await page.route('**/api/novel/novels/1/conversations/2', route => route.fulfill({json:{code:0,data:{conversation,messages:[
    {id:'3',role:'user',content:'旧草稿',parentMessageId:null,status:'completed'},
    {id:'4',role:'assistant',content:'### 历史回复\n\n> 恢复内容',parentMessageId:'3',status:'completed'},
  ]}}}));
  await page.getByRole('button',{name:'历史对话记录'}).click();
  await page.getByRole('button',{name:/新对话/}).click();
  await expect(reply.getByRole('heading',{name:'历史回复',level:3})).toBeVisible();
  await expect(reply.locator('blockquote')).toHaveText('恢复内容');
  await page.route('**/api/novel/novels/1/outlines**', route => route.fulfill({json:{code:0,data:null}}));
  const created = page.waitForRequest('**/api/novel/novels/1/outlines');
  const saved = page.waitForRequest('**/api/novel/novels/1/outlines/8');
  await page.evaluate(async () => {
    const api = await import('/src/features/novel/plotOutlineApi.ts');
    await api.createPlotOutline('1',{title:'大纲',type:'NOVEL',parentId:null});
    await api.updatePlotOutline('1',{id:'8',title:'大纲',content:'正文',version:1});
  });
  expect((await created).postDataJSON().embedding).toEqual(embedding);
  expect((await saved).postDataJSON().embedding).toEqual(embedding);
  await page.evaluate(()=>window.chatClient.setQueryData(['ai-models','1'],[]));
  await expect(select).toBeDisabled();
  await expect(select).toHaveText('暂无可用模型');
  await expect(page.getByRole('button',{name:'发送 ↑'})).toBeDisabled();
  console.log('PASS: chat Markdown during streaming and history, responsive chat and outline attachment, embedding defaults reach chat and outline APIs');
} finally {await browser?.close();await vite.close();}


