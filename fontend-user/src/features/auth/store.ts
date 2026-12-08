import { create } from "zustand";
import { createJSONStorage, persist } from "zustand/middleware";
import type { User } from "../user";
const authChannel = new BroadcastChannel("ai-writing-session");

interface Auth {
  token: string | null;
  user: User | null;
  reason: string;
  setToken: (token: string) => void;
  setUser: (user: User) => void;
  logout: (reason?: string) => void;
}
export const useAuth = create<Auth>()(
  persist(
    (set) => ({
      token: null,
      user: null,
      reason: "",
      setToken: (token) => set({ token, reason: "" }),
      setUser: (user) => set({ user }),
      logout: (reason = "") => {
        set({ token: null, user: null, reason });
        authChannel.postMessage({ reason });
      },
    }),
    {
      name: "ai-writing-auth",
      storage: createJSONStorage(() => sessionStorage),
      partialize: (state) => ({ token: state.token, user: state.user }),
    },
  ),
);

authChannel.addEventListener("message", ({ data }) => {
  if (typeof data?.reason === "string" && useAuth.getState().token) {
    useAuth.setState({ token: null, user: null, reason: data.reason });
  }
});
