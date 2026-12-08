import { useEffect } from "react";
import { createHashRouter, createRoutesFromElements, Navigate, Outlet, Route, RouterProvider } from "react-router-dom";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { AuthPage } from "../features/auth/AuthPage";
import { useAuth } from "../features/auth";
import { configureSession } from "../shared/http";
import { NovelEditPage } from "../features/editor/NovelEditPage";
import { NovelChatPage } from "../features/ai-writing/NovelChatPage";
import { HomeLayout } from "../layouts/HomeLayout";
import { BookshelfPage, NewNovelPage, PlaceholderPage } from "../pages/NovelPages";
import { TrashPage } from "../features/novel/TrashPage";
import { listenForTrashChanges } from "../features/novel/trashApi";
import { EditNovelPage } from "../features/novel/EditNovelPage";

const client = new QueryClient({
  defaultOptions: { queries: { retry: false }, mutations: { retry: false } },
});
configureSession(
  () => useAuth.getState().token,
  () => useAuth.getState().logout("登录已过期，请重新登录"),
);
useAuth.subscribe((state, previous) => {
  if (previous.token && previous.token !== state.token) client.clear();
});

function ProtectedRoutes() {
  const authenticated = useAuth((state) => !!state.token && !!state.user);
  return authenticated ? <Outlet /> : <Navigate to="/login" replace />;
}

function ProtectedToolRoutes() {
  const authenticated = useAuth((state) => !!state.token && !!state.user);
  useEffect(() => {
    if (!authenticated && window.opener) window.close();
  }, [authenticated]);
  if (authenticated) return <Outlet />;
  return window.opener ? null : <Navigate to="/login" replace />;
}

function DefaultRoute() {
  const authenticated = useAuth((state) => !!state.token && !!state.user);
  return <Navigate to={authenticated ? "/bookshelf" : "/login"} replace />;
}

export function App() {
  useEffect(() => listenForTrashChanges(client, () => useAuth.getState().user?.userId), []);
  return <QueryClientProvider client={client}>
    <RouterProvider router={router} />
  </QueryClientProvider>;
}

const router = createHashRouter(createRoutesFromElements(
      <>
        <Route path="/login" element={<AuthPage />} />
        <Route element={<ProtectedToolRoutes />}>
          <Route path="/novels/:novelId/outline" element={<NovelEditPage mode="outline" />} />
          <Route path="/novels/:novelId/chat" element={<NovelChatPage />} />
        </Route>
        <Route element={<ProtectedRoutes />}>
          <Route path="/novels/:novelId/edit" element={<NovelEditPage />} />
          <Route element={<HomeLayout />}>
            <Route path="/bookshelf" element={<BookshelfPage />} />
            <Route path="/trash" element={<TrashPage />} />
            <Route path="/novels/:novelId/settings" element={<EditNovelPage />} />
            <Route path="/profile" element={<PlaceholderPage title="个人主页" />} />
            <Route path="/novels/new" element={<NewNovelPage />} />
          </Route>
        </Route>
        <Route path="*" element={<DefaultRoute />} />
      </>
));

window.addEventListener("ai-writing:open-outline", (event) => {
  const path = (event as CustomEvent<string>).detail;
  const current = router.state.location.pathname;
  if (current.endsWith("/outline") && /^\/novels\/[^/]+\/outline$/.test(path) && path !== current) {
    void router.navigate(path, { replace: true });
  }
});
