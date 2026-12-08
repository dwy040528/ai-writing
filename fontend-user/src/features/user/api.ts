import { request } from "../../shared/http";
import type { User } from "./types";

export function getCurrentUser() {
  return request<User>("/api/user/me", { method: "GET" });
}
