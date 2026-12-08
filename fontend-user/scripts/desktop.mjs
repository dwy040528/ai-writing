import { createServer } from "vite";
import { spawn } from "node:child_process";
import electron from "electron";
const server = await createServer({ server: { port: Number(process.env.AI_WRITING_DEV_PORT ?? 5173) } });
let child;
let closing = false;
async function close(code = 0) {
  if (closing) return;
  closing = true;
  if (child && child.exitCode === null) child.kill();
  await server.close();
  process.exitCode = code;
}
process.on("SIGINT", () => void close());
process.on("SIGTERM", () => void close());
try {
  await server.listen();
  const args = ["."];
  const debugPort = process.env.ELECTRON_DEBUG_PORT;
  if (debugPort && /^\d+$/.test(debugPort)) {
    args.push(`--remote-debugging-port=${debugPort}`);
  }
  child = spawn(electron, args, {
    stdio: "inherit",
    env: { ...process.env, AI_WRITING_DEV_PORT: String(server.httpServer.address().port), ELECTRON_RUN_AS_NODE: undefined },
  });
  child.on("error", (error) => {
    console.error(error);
    void close(1);
  });
  child.on("exit", (code) => void close(code ?? 0));
} catch (error) {
  console.error(error);
  await close(1);
}
