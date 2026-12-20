import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useRef,
  useState,
  type ReactNode,
} from "react";
import { useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import {
  clearCsrfToken,
  refreshCsrfToken,
  setUnauthorizedHandler,
} from "@/api/client";
import { ApiClientError } from "@/lib/errors";
import { fetchCurrentUser, loginUser, logoutUser, registerUser } from "./api";
import type { AuthUser, CredentialsInput } from "./types";

type AuthStatus = "loading" | "authenticated" | "unauthenticated";

interface AuthContextValue {
  user: AuthUser | null;
  status: AuthStatus;
  login: (input: CredentialsInput) => Promise<void>;
  register: (input: CredentialsInput) => Promise<void>;
  logout: () => Promise<void>;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient();
  const [user, setUser] = useState<AuthUser | null>(null);
  const [status, setStatus] = useState<AuthStatus>("loading");
  const lastUserIdRef = useRef<string | null>(null);

  const clearSessionState = useCallback(() => {
    setUser(null);
    setStatus("unauthenticated");
    lastUserIdRef.current = null;
    queryClient.clear();
  }, [queryClient]);

  // Restore server-side session on page load/refresh and ensure CSRF token is ready.
  useEffect(() => {
    let active = true;
    (async () => {
      try {
        const current = await fetchCurrentUser();
        if (!active) return;
        setUser(current);
        lastUserIdRef.current = current.userId;
        setStatus("authenticated");
        await refreshCsrfToken().catch(() => {});
      } catch (err) {
        if (!active) return;
        setUser(null);
        setStatus("unauthenticated");
        if (err instanceof ApiClientError && err.status !== 401 && err.status !== 0) {
          toast.error(err.message);
        }
        await refreshCsrfToken().catch(() => {});
      }
    })();
    return () => {
      active = false;
    };
  }, []);

  // Handle mid-session 401 expiration cleanly (never loop or keep stale cached data).
  useEffect(() => {
    setUnauthorizedHandler(() => {
      if (lastUserIdRef.current !== null) {
        toast.info("Your session has expired. Please sign in again.");
      }
      clearSessionState();
      clearCsrfToken();
      void refreshCsrfToken().catch(() => {});
    });
    return () => setUnauthorizedHandler(null);
  }, [clearSessionState]);

  const login = useCallback(
    async (input: CredentialsInput) => {
      const result = await loginUser(input);
      // Session ID rotated and pre-login CSRF token invalidated — fetch fresh token immediately.
      clearCsrfToken();
      await refreshCsrfToken();

      if (lastUserIdRef.current && lastUserIdRef.current !== result.userId) {
        queryClient.clear();
      }
      const profile = await fetchCurrentUser();
      setUser(profile);
      lastUserIdRef.current = profile.userId;
      setStatus("authenticated");
    },
    [queryClient]
  );

  const register = useCallback(async (input: CredentialsInput) => {
    await registerUser(input);
  }, []);

  const logout = useCallback(async () => {
    try {
      await logoutUser();
    } catch {
      // Even if session already expired server-side, clear local state safely.
    } finally {
      clearSessionState();
      clearCsrfToken();
      await refreshCsrfToken().catch(() => {});
    }
  }, [clearSessionState]);

  return (
    <AuthContext.Provider value={{ user, status, login, register, logout }}>
      {children}
    </AuthContext.Provider>
  );
}

// eslint-disable-next-line react-refresh/only-export-components
export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error("useAuth must be used within AuthProvider");
  return ctx;
}
