import { request } from '@umijs/max';

/**
 * Unwraps the insight-api {@code {code,message,data}} envelope so pages keep
 * working with the payload type.
 */
interface ApiOptions {
  method?: string;
  params?: Record<string, unknown>;
  data?: unknown;
  headers?: Record<string, string>;
  responseType?: 'text' | 'blob' | 'json';
  skipErrorHandler?: boolean;
  onUploadProgress?: (event: { loaded: number; total?: number }) => void;
}

export async function api<T>(url: string, options?: ApiOptions) {
  const response = await request<{ data: T }>(url, options as never);
  return response?.data as T;
}
