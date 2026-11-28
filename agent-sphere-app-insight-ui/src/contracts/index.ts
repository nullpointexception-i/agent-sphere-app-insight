export interface AsShellUser {
  id: number;
  name: string;
  tenantId: number;
}

export interface EntityRef {
  type: string;
  key: string;
  source?: string;
}

/** Props injected by the AgentSphere qiankun host. */
export interface AsShellProps {
  basename: string;
  getToken(): string;
  getUser(): AsShellUser;
  getLocale(): 'zh-CN' | 'en-US';
  navigate(path: string): void;
  hasPermission(code: string): boolean;
  onContextChange(ctx: EntityRef): void;
  theme: Record<string, string>;
}

/** Response shape of POST /api/v1/auth/introspect. */
export interface AsClaims {
  active: boolean;
  userId: number;
  username: string;
  tenantId: number;
  tenantCode?: string;
  tenantStatus: string;
  roles: string[];
  expiresAt?: string;
}

export interface ChatSessionResponse {
  sessionId: number;
}

export interface McpToolManifest {
  name: string;
  description: string;
  inputSchema: Record<string, unknown>;
  risk: 'READ' | 'WRITE' | 'CRITICAL';
}
