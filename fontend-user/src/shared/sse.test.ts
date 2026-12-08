import { describe, it, expect } from "vitest";
import { readSse } from "./sse";
describe("SSE reader", () => {
  it("decodes UTF-8 split across chunks and CRLF event boundaries", async () => {
    const bytes = new TextEncoder().encode(
      'event:delta\r\ndata:{"text":"你好"}\r\n\r\nevent:done\ndata:{}\n\n',
    );
    const response = new Response(
      new ReadableStream({
        start(controller) {
          for (const byte of bytes) controller.enqueue(new Uint8Array([byte]));
          controller.close();
        },
      }),
    );
    const events: unknown[] = [];
    await readSse(response, (event, data) => events.push([event, data]));
    expect(events).toEqual([
      ["delta", { text: "你好" }],
      ["done", {}],
    ]);
  });
  it("rejects a truncated response", async () => {
    await expect(
      readSse(new Response('event:delta\ndata:{"text":"x"}\n\n'), () => {}),
    ).rejects.toThrow("回复连接中断");
  });
  it("propagates stream errors", async () => {
    await expect(
      readSse(new Response('event:error\ndata:{"msg":"失败"}\n\n'), () => {
        throw new Error("失败");
      }),
    ).rejects.toThrow("失败");
  });
});
