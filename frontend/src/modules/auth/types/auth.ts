export interface LoginRequest { email: string; password: string }
export interface RegisterRequest { username: string; email: string; password: string }

export interface UserProfile {
  id: string;
  username: string;
  email: string;
  avatar?: string;
  avatarUrl?: string | null;
  bio?: string;
  emailVerified?: boolean;
  createdAt?: string;
  updatedAt?: string;
  role?: string;
  status?: string;
  lastLoginAt?: string;
}

export interface LoginCredentials {
  token: string;
  refreshToken?: string;
  username?: string;
  email?: string;
  userId?: string;
  user?: UserProfile;
}

export interface LoginApiResponse {
  success?: boolean;
  code?: string | number;
  msg?: string;
  message?: string;
  data?: {
    token?: string;
    accessToken?: string;
    refreshToken?: string;
    username?: string;
    email?: string;
    id?: string | number;
    displayName?: string;
    user?: UserProfile;
  };
  token?: string;
  accessToken?: string;
  id?: string | number;
  refreshToken?: string;
  username?: string;
  email?: string;
  displayName?: string;
  user?: UserProfile;
}
