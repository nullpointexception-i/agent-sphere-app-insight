jest.mock('@umijs/max', () => ({
  request: jest.fn(),
}));

import { request } from '@umijs/max';
import { api } from '@/services/apiClient';

const mockRequest = request as jest.Mock;

beforeEach(() => {
  mockRequest.mockReset();
});

describe('api envelope handling', () => {
  it('unwraps the data payload on success', async () => {
    mockRequest.mockResolvedValue({ code: 0, message: 'ok', data: { id: 7 } });
    await expect(api<{ id: number }>('/reports/generate')).resolves.toEqual({
      id: 7,
    });
  });

  it('surfaces the backend envelope message on HTTP errors', async () => {
    const axiosError = Object.assign(
      new Error('Request failed with status code 400'),
      {
        response: {
          status: 400,
          data: {
            code: 400,
            message: 'business month has no published data version',
            data: null,
          },
        },
      },
    );
    mockRequest.mockRejectedValue(axiosError);
    await expect(api('/reports/generate')).rejects.toThrow(
      'business month has no published data version',
    );
  });

  it('rethrows the original error when no envelope message exists', async () => {
    const networkError = new Error('Network Error');
    mockRequest.mockRejectedValue(networkError);
    await expect(api('/reports/generate')).rejects.toBe(networkError);
  });

  it('ignores blank envelope messages on HTTP errors', async () => {
    const axiosError = Object.assign(
      new Error('Request failed with status code 500'),
      { response: { status: 500, data: { code: 500, message: '  ' } } },
    );
    mockRequest.mockRejectedValue(axiosError);
    await expect(api('/reports/generate')).rejects.toBe(axiosError);
  });

  it('throws the envelope message when a 200 body carries an error code', async () => {
    mockRequest.mockResolvedValue({
      code: 400,
      message: 'period is required',
      data: null,
    });
    await expect(api('/reports/generate')).rejects.toThrow(
      'period is required',
    );
  });

  it('does not throw for non-envelope payloads', async () => {
    mockRequest.mockResolvedValue('raw-text-body');
    await expect(api('/files/export')).resolves.toBeUndefined();
  });
});
