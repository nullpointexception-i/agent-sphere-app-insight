import { useIntl } from '@umijs/max';
import { useCallback } from 'react';
import { API_ERROR_MESSAGE_KEYS } from '@/constants/apiErrors';

/**
 * Localizes caught API errors for display: known backend messages resolve to
 * locale keys (zh-CN / en-US); anything unmapped keeps the raw message so no
 * failure reason is silently dropped.
 */
export function useApiErrorText() {
  const intl = useIntl();
  return useCallback(
    (error: unknown): string => {
      const message = error instanceof Error ? error.message : String(error);
      const key = API_ERROR_MESSAGE_KEYS[message];
      return key ? intl.formatMessage({ id: key }) : message;
    },
    [intl],
  );
}
