import { spawn } from 'node:child_process';
import { once } from 'node:events';
import { createServer } from 'node:net';
import { setTimeout as delay } from 'node:timers/promises';
import { chromium, expect } from '@playwright/test';

const listener = createServer();
listener.listen(0,'127.0.0.1');
await once(listener,'listening');
const port=listener.address().port;
await new Promise(resolve=>listener.close(resolve));
listener.listen(0,'127.0.0.1');
await once(listener,'listening');
const devPort=listener.address().port;
await new Promise(resolve=>listener.close(resolve));
const runner=spawn(process.execPath,['scripts/desktop.mjs'],{
  windowsHide:true,stdio:['ignore','pipe','pipe'],env:{...process.env,ELECTRON_DEBUG_PORT:String(port),AI_WRITING_DEV_PORT:String(devPort)},
});
let output='';
runner.stdout.on('data',data=>{output+=data;});
runner.stderr.on('data',data=>{output+=data;});
const exited=once(runner,'exit');
let browser;
try {
  await expect.poll(async()=>{
    try {return (await fetch(`http://127.0.0.1:${port}/json/version`)).ok;} catch {return false;}
  },{timeout:15000,message:'Electron launcher did not start: '+output}).toBe(true);
  browser=await chromium.connectOverCDP(`http://127.0.0.1:${port}`);
  const page=browser.contexts()[0].pages()[0];
  await expect(page.getByRole('heading',{name:'欢迎回来'})).toBeVisible({ timeout: 15000 });
  const devOrigin=new URL(page.url()).origin;
  await page.close();
  await Promise.race([exited,delay(10000,undefined,{ref:false}).then(()=>{throw new Error('Desktop launcher did not exit: '+output);})]);
  await expect.poll(async()=>{
    try {await fetch(devOrigin);return false;} catch {return true;}
  }).toBe(true);
  console.log('PASS: dev:desktop starts a window and releases Vite on window close');
} finally {
  await browser?.close().catch(()=>{});
  if(runner.exitCode===null)runner.kill();
}
