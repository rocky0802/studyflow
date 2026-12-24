import type { LoginApiResponse, LoginCredentials, LoginRequest, RegisterRequest } from '../types/auth';

const apiBaseUrl = (import.meta.env.VITE_API_BASE_URL || '/api').replace(/\/$/, '');

export async function loginWithPassword(request: LoginRequest): Promise<LoginCredentials> {
  let response: Response;

  try {
    response = await fetch(`${apiBaseUrl}/auth/login`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(request)
    });
  } catch {
    throw new Error('无法连接登录服务，请检查 Spring Boot 服务是否已启动。');
  }

  const result = (await response.json().catch(() => ({}))) as LoginApiResponse & { error?: string; detail?: string };
  const code = result.code == null ? undefined : String(result.code);
  const isKnownFailure = code != null && !['0000', '0', '200'].includes(code);

  if (!response.ok || result.success === false || isKnownFailure) {
    throw new Error(result.msg || result.message || result.detail || result.error || '登录失败，请检查用户名和密码。');
  }

  const credentials = result.data ?? result;
  const token = credentials.token || credentials.accessToken;

  if (!token) {
    throw new Error('登录接口未返回 token，请检查 Spring Boot 响应格式。');
  }

  if (credentials.user) return { token, user: { ...credentials.user, id: String(credentials.user.id) } };
  return { token, refreshToken: credentials.refreshToken, username: credentials.username, email: credentials.email || request.email, userId: credentials.id ? String(credentials.id) : undefined };
}

export async function registerWithEmail(request: RegisterRequest): Promise<void> {
  let response: Response;

  try {
    response = await fetch(`${apiBaseUrl}/auth/register`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(request)
    });
  } catch {
    throw new Error('无法连接注册服务，请检查 Spring Boot 服务是否已启动。');
  }

  const result = (await response.json().catch(() => ({}))) as LoginApiResponse & { error?: string; detail?: string };
  const code = result.code == null ? undefined : String(result.code);
  const isKnownFailure = code != null && !['0000', '0', '200'].includes(code);

  if (!response.ok || result.success === false || isKnownFailure) {
    throw new Error(result.msg || result.message || result.detail || result.error || '注册失败，请检查邮箱和密码。');
  }
}
