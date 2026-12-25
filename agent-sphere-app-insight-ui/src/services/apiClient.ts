import { request } from '@umijs/max';

/**
 * Unwraps the insight-api {@code {code,message,data}} envelope so pages keep
 * working with the payload type. On failure the backend envelope message is
 * surfaced instead of the generic axios "Request failed with status code ...".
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

interface ApiEnvelope<T> {
  code?: number;
  message?: string;
  data?: T;
}

/** Success code of the insight-api envelope (frozen API value). */
const CODE_OK = 0;

/** Extracts a non-empty message from an error envelope, if present. */
function envelopeMessage(payload: unknown): string | null {
  if (!payload || typeof payload !== 'object') return null;
  const { message } = payload as { message?: unknown };
  return typeof message === 'string' && message.trim() ? message : null;
}

export async function api<T>(url: string, options?: ApiOptions) {
  let envelope: ApiEnvelope<T> | undefined;
  try {
    // getResponse defaults to false: the plugin resolves with the body itself.
    envelope = (await request(url, options as never)) as ApiEnvelope<T>;
  } catch (error) {
    // Non-2xx responses reject with a generic axios error; the readable
    // reason lives in the response envelope body.
    const message = envelopeMessage(
      (error as { response?: { data?: unknown } })?.response?.data,
    );
    if (message) throw new Error(message, { cause: error });
    throw error;
  }
  if (typeof envelope?.code === 'number' && envelope.code !== CODE_OK) {
    throw new Error(envelopeMessage(envelope) ?? `API error ${envelope.code}`);
  }
  return envelope?.data as T;
}
