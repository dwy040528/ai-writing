const { ipcRenderer } = require("electron");

ipcRenderer.on("open-outline", (_event, path) => {
  window.dispatchEvent(new CustomEvent("ai-writing:open-outline", { detail: path }));
});

window.addEventListener("ai-writing:close-approved", () => ipcRenderer.send("window-close-ready", true));
window.addEventListener("ai-writing:close-declined", () => ipcRenderer.send("window-close-ready", false));
ipcRenderer.on("prepare-window-close", () => {
  const unhandled = window.dispatchEvent(new Event("ai-writing:prepare-window-close", { cancelable: true }));
  if (unhandled) ipcRenderer.send("window-close-ready", true);
});
