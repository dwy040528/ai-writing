const { app, BrowserWindow, ipcMain, Menu, session } = require("electron");
const { join } = require("node:path");
const devPort = Number(process.env.AI_WRITING_DEV_PORT || 5173);
const devOrigin = `http://127.0.0.1:${devPort}`;
const webPreferences = {
  nodeIntegration: false, contextIsolation: true, sandbox: true,
  preload: join(__dirname, "preload.cjs"),
};
const closeRequests = new Map();

ipcMain.on("window-close-ready", ({ sender }, allowed) => {
  closeRequests.get(sender.id)?.(allowed === true);
});

function guardClose(window, beforeClose) {
  const id = window.webContents.id;
  let approved = false;
  window.on("close", (event) => {
    if (beforeClose?.() === false) {
      event.preventDefault();
      return;
    }
    if (approved || window.webContents.isLoadingMainFrame()) return;
    event.preventDefault();
    if (closeRequests.has(id)) return;
    closeRequests.set(id, (allowed) => {
      closeRequests.delete(id);
      if (!allowed || window.isDestroyed()) return;
      approved = true;
      window.close();
      approved = false;
    });
    window.webContents.send("prepare-window-close");
  });
  window.on("closed", () => closeRequests.delete(id));
}

function configureWindow(window) {
  window.webContents.on("will-navigate", (event, url) => {
    if (new URL(url).origin !== devOrigin) event.preventDefault();
  });
  window.webContents.on("before-input-event", (event, input) => {
    if (input.type === "keyDown" && input.key === "F12") {
      event.preventDefault();
      window.webContents.toggleDevTools();
    }
  });
}

function toolKey(target) {
  return target.hash.endsWith("/outline") ? "outline" : target.hash;
}

app.whenReady().then(() => {
  Menu.setApplicationMenu(null);
  session.defaultSession.setPermissionRequestHandler(
    (_contents, _permission, callback) => callback(false),
  );
  const window = new BrowserWindow({
    width: 1200,
    height: 800,
    minWidth: 800,
    minHeight: 600,
    title: "AI 写作",
    webPreferences,
  });
  const tools = new Map();
  let closing = false;
  configureWindow(window);
  window.webContents.setWindowOpenHandler(({ url }) => {
    const target = new URL(url);
    const match = /^#\/novels\/[^/]+\/(outline|chat)$/.exec(target.hash);
    if (closing || target.origin !== devOrigin || target.pathname !== "/" || target.search !== "?desktop=1" || !match) {
      return { action: "deny" };
    }
    const key = toolKey(target);
    const existing = tools.get(key);
    if (existing) {
      if (existing.isMinimized()) existing.restore();
      existing.focus();
      if (key === "outline") {
        const navigate = () => existing.webContents.send("open-outline", target.hash.slice(1));
        if (existing.webContents.isLoadingMainFrame()) {
          existing.webContents.once("did-finish-load", navigate);
        } else {
          navigate();
        }
      }
      return { action: "deny" };
    }
    return {
      action: "allow",
      outlivesOpener: true,
      overrideBrowserWindowOptions: {
        width: 960, height: 760, minWidth: 640, minHeight: 480, webPreferences,
        title: match[1] === "outline" ? "大纲" : "AI 对话",
      },
    };
  });
  window.webContents.on("did-create-window", (tool, { url }) => {
    const key = toolKey(new URL(url));
    tools.set(key, tool);
    configureWindow(tool);
    guardClose(tool);
    tool.on("page-title-updated", (event) => event.preventDefault());
    tool.webContents.setWindowOpenHandler(() => ({ action: "deny" }));
    tool.on("closed", () => {
      tools.delete(key);
      if (closing && !tools.size && !window.isDestroyed()) {
        closing = false;
        window.close();
      }
    });
  });
  guardClose(window, () => {
    if (!tools.size) return;
    closing = true;
    for (const tool of [...tools.values()]) tool.close();
    return false;
  });
  window.loadURL(`${devOrigin}/?desktop=1`);
});
app.on("window-all-closed", () => app.quit());
