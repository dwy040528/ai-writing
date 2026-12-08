import { request } from "../../shared/http";

interface LoginInput {
  account: string;
  password: string;
}

interface RegisterInput extends LoginInput {
  username?: string;
}

export function login(input: LoginInput) {
  return request<string>("/api/auth/login", { method: "POST", data: input });
}

export function register(input: RegisterInput) {
  return request<null>("/api/auth/register", { method: "POST", data: input });
}
