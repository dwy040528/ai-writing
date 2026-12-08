import { readDocument, type ChapterDocument, type Paragraph } from "./chapterDocument";

const block = new Set(["ADDRESS", "BLOCKQUOTE", "DIV", "H1", "H2", "H3", "H4", "H5", "H6", "LI", "P", "PRE", "TR"]);
const ignored = new Set(["SCRIPT", "STYLE", "NOSCRIPT", "TEMPLATE", "IFRAME", "OBJECT", "SVG"]);

/** 从剪贴板提取正文片段。使用 HTML 时只读取文本和换行结构。 */
export function readClipboard(clipboard: DataTransfer, plain: boolean): ChapterDocument {
  const text = clipboard.getData("text/plain");
  const html = clipboard.getData("text/html");
  if (plain && text || !html) return readDocument(text);
  const template = document.createElement("template");
  template.innerHTML = html;
  const result: ChapterDocument = [];
  let textParts: string[] = [];
  let pendingBlock = false;

  function endParagraph() {
    const row: Paragraph = { text: textParts.join(""), after: "\n" };
    result.push(row);
    textParts = [];
    pendingBlock = false;
  }

  function visit(node: Node) {
    if (node.nodeType === Node.TEXT_NODE) {
      const text = node.textContent ?? "";
      if (pendingBlock && !text.trim()) return;
      if (pendingBlock) endParagraph();
      if (text) textParts.push(text);
      return;
    }
    if (!(node instanceof Element) || ignored.has(node.tagName)) return;
    if (node.tagName === "BR") {
      const parent = node.parentElement;
      if (parent && block.has(parent.tagName) && parent.childNodes.length === 1) {
        if (pendingBlock) endParagraph();
        pendingBlock = true;
      } else {
        if (pendingBlock) endParagraph();
        textParts.push("\n");
      }
      return;
    }
    const isBlock = block.has(node.tagName);
    if (isBlock && (pendingBlock || textParts.length)) endParagraph();
    const count = result.length;
    for (const child of node.childNodes) visit(child);
    if (isBlock && (textParts.length || result.length === count)) pendingBlock = true;
  }

  for (const child of template.content.childNodes) visit(child);
  endParagraph();
  result[result.length - 1].after = "";
  if (!result.some((row) => row.text) && text) return readDocument(text);
  if (plain) return readDocument(result.map((row) => row.text + row.after).join(""));
  return result;
}
