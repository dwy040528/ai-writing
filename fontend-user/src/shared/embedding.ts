/** 聊天检索与大纲保存共用前端配置，随请求发送给后端。 */
export const defaultEmbedding = {
  provider: import.meta.env.VITE_EMBEDDING_PROVIDER || "ollama",
  modelName: import.meta.env.VITE_EMBEDDING_MODEL || "qwen3-embedding:0.6b",
};
