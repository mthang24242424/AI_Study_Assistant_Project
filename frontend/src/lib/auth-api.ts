import {
  apiClient,
  clearCachedCsrfToken,
  ensureCsrfToken,
} from "@/lib/api-client";
import type {
  LoginPayload,
  RegisterPayload,
  UpdateProfilePayload,
  User,
} from "@/types/auth";

export async function fetchCsrf(): Promise<string | null> {
  return ensureCsrfToken(true);
}

export async function registerUser(payload: RegisterPayload): Promise<User> {
  await ensureCsrfToken();
  const response = await apiClient.post<User>("/auth/register", payload);
  return response.data;
}

export async function loginUser(payload: LoginPayload): Promise<User> {
  await ensureCsrfToken();
  const response = await apiClient.post<User>("/auth/login", payload);
  // Re-read the CSRF cookie on the next unsafe request after authentication.
  clearCachedCsrfToken();
  return response.data;
}

export async function logoutUser(): Promise<void> {
  try {
    await apiClient.post("/auth/logout");
  } finally {
    clearCachedCsrfToken();
  }
}

export async function fetchCurrentUser(): Promise<User> {
  const response = await apiClient.get<User>("/auth/me");
  return response.data;
}

export async function updateCurrentUserProfile(
  payload: UpdateProfilePayload,
): Promise<User> {
  const response = await apiClient.patch<User>("/auth/me", payload);
  return response.data;
}
