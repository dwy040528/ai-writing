import axios, { type AxiosRequestConfig } from "axios";

interface ApiResult<T> {
  code: number;
  msg: string;
  data: T;
}

export class ApiError extends Error {
  constructor(message: string, readonly code?: number) {
    super(message);
  }
}

interface RequestOptions {
  method: "GET" | "POST" | "PUT" | "PATCH" | "DELETE";
  data?: unknown;
  params?: AxiosRequestConfig["params"];
  signal?: AbortSignal;
  headers?: AxiosRequestConfig["headers"];
}
let getToken: () => string | null = () => null;
let onUnauthorized: () => void = () => {};
export function configureSession(
  readToken: () => string | null,
  unauthorized: () => void,
) {
  getToken = readToken;
  onUnauthorized = unauthorized;
}
export function expireSession() {
  onUnauthorized();
}
export const apiBase = new URLSearchParams(location.search).has("desktop")
  ? import.meta.env.VITE_DESKTOP_API_URL || "http://localhost:8080"
  : "";
const http = axios.create({ baseURL: apiBase, timeout: 15000 });
http.interceptors.request.use((config) => {
  const token = getToken();
  if (token) config.headers.Authorization = `Bearer ${token}`;
  return config;
});
http.interceptors.response.use(
  (response) => {
    if (response.config.responseType === "blob") return response;
    if (!response.data || response.data.code !== 0)
      return Promise.reject(new ApiError(response.data?.msg || "请求失败", response.data?.code));
    return response;
  },
  async (error) => {
    if (axios.isCancel(error)) return Promise.reject(error);
    if (error.response?.status === 401 && getToken()) onUnauthorized();
    let data = error.response?.data;
    if (data instanceof Blob) {
      try { data = JSON.parse(await data.text()); } catch { data = null; }
    }
    return Promise.reject(
      new ApiError(
        data?.msg ||
          (error.code === "ECONNABORTED"
            ? "请求超时，请稍后重试"
            : error.response
              ? `请求失败（HTTP ${error.response.status}）`
              : "无法连接服务，请确认后端已启动"),
        data?.code,
      ),
    );
  },
);
export function request(path: string, options: RequestOptions & { responseType: "blob" }): Promise<Blob>;
export function request<T>(path: string, options: RequestOptions & { responseType?: "json" }): Promise<T>;
export async function request<T>(
  path: string,
  options: RequestOptions & { responseType?: "json" | "blob" },
): Promise<T | Blob> {
  const response = await http.request<ApiResult<T> | Blob>({ ...options, url: path });
  if (response.data instanceof Blob) return response.data;
  return response.data.data;
}
