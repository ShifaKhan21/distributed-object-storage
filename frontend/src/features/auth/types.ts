export type UserRole = "USER" | "ADMIN";

export interface AuthUser {
  userId: string;
  email: string;
  accountStatus: string;
  role: UserRole;
  createdAt?: string;
}

export interface CredentialsInput {
  email: string;
  password: string;
}

export interface RegisterResponse {
  userId: string;
  email: string;
  accountStatus: string;
  createdAt: string;
}

export interface LoginResponse {
  userId: string;
  email: string;
  accountStatus: string;
  role: UserRole;
}
