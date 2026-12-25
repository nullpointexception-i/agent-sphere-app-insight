/** @jest-environment jsdom */

jest.mock('@umijs/max', () => ({
  useIntl: () => ({
    formatMessage: ({ id }: { id: string }) => {
      const messages = require('@/locales/zh-CN').default;
      return String(messages[id] ?? id);
    },
  }),
}));

import { renderHook } from '@testing-library/react';
import { API_ERROR_MESSAGE_KEYS } from '@/constants/apiErrors';
import { useApiErrorText } from '@/hooks/useApiErrorText';
import enUS from '@/locales/en-US';
import zhCN from '@/locales/zh-CN';

describe('useApiErrorText', () => {
  it('localizes the generate 400 envelope message', () => {
    const { result } = renderHook(() => useApiErrorText());
    const error = new Error('business month has no published data version');
    expect(result.current(error)).toBe(
      zhCN['apiErrors.noPublishedVersion'],
    );
    expect(result.current(error)).toContain('发布数据');
  });

  it('keeps the raw text for unmapped backend messages', () => {
    const { result } = renderHook(() => useApiErrorText());
    expect(result.current(new Error('some future backend reason'))).toBe(
      'some future backend reason',
    );
  });

  it('stringifies non-error values', () => {
    const { result } = renderHook(() => useApiErrorText());
    expect(result.current('boom')).toBe('boom');
  });
});

describe('API error locale parity', () => {
  it('defines every mapped key in both zh-CN and en-US', () => {
    for (const key of Object.values(API_ERROR_MESSAGE_KEYS)) {
      expect(typeof zhCN[key]).toBe('string');
      expect(typeof enUS[key]).toBe('string');
      expect((zhCN[key] as string).trim().length).toBeGreaterThan(0);
      expect((enUS[key] as string).trim().length).toBeGreaterThan(0);
    }
  });
});
