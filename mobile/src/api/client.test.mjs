import test from 'node:test';
import assert from 'node:assert/strict';
import { createApiClient, getErrorMessage } from './client.js';

test('createApiClient attaches Bearer authorization header when token exists', async () => {
  const mockStorage = {
    getToken: async () => 'valid-jwt-token-xyz',
    rejectToken: async () => true
  };

  const client = createApiClient('http://test-server/api', mockStorage);

  // Invoke request interceptor manually or via mock adapter
  const requestConfig = { headers: {} };
  const intercepted = await client.interceptors.request.handlers[0].fulfilled(requestConfig);

  assert.equal(intercepted.headers.Authorization, 'Bearer valid-jwt-token-xyz');
});

test('createApiClient omits authorization header when no token is present', async () => {
  const mockStorage = {
    getToken: async () => null,
    rejectToken: async () => false
  };

  const client = createApiClient('http://test-server/api', mockStorage);
  const requestConfig = { headers: {} };
  const intercepted = await client.interceptors.request.handlers[0].fulfilled(requestConfig);

  assert.equal(intercepted.headers.Authorization, undefined);
});

test('createApiClient adjusts headers and timeout for FormData uploads', async () => {
  const mockStorage = {
    getToken: async () => 'upload-token',
    rejectToken: async () => true
  };

  class FakeFormData {}
  globalThis.FormData = FakeFormData;

  const client = createApiClient('http://test-server/api', mockStorage);
  const requestConfig = {
    headers: { 'Content-Type': 'application/json' },
    data: new FakeFormData()
  };

  const intercepted = await client.interceptors.request.handlers[0].fulfilled(requestConfig);

  assert.equal(intercepted.headers['Content-Type'], undefined);
  assert.equal(intercepted.timeout, 180000);
});

test('createApiClient rejects token in storage on 401 error', async () => {
  let rejectedToken = null;
  const mockStorage = {
    getToken: async () => 'expired-token-123',
    rejectToken: async (tok) => { rejectedToken = tok; return true; }
  };

  const client = createApiClient('http://test-server/api', mockStorage);
  const errorHandler = client.interceptors.response.handlers[0].rejected;

  const mock401Error = {
    response: { status: 401 },
    config: {
      url: '/orders',
      headers: { Authorization: 'Bearer expired-token-123' }
    }
  };

  await assert.rejects(async () => {
    await errorHandler(mock401Error);
  });

  assert.equal(rejectedToken, 'expired-token-123');
});

test('createApiClient does NOT reject token on 401 from /auth/login', async () => {
  let rejectCalled = false;
  const mockStorage = {
    getToken: async () => 'some-token',
    rejectToken: async () => { rejectCalled = true; }
  };

  const client = createApiClient('http://test-server/api', mockStorage);
  const errorHandler = client.interceptors.response.handlers[0].rejected;

  const mockLoginError = {
    response: { status: 401 },
    config: {
      url: '/auth/login',
      headers: { Authorization: 'Bearer some-token' }
    }
  };

  await assert.rejects(async () => {
    await errorHandler(mockLoginError);
  });

  assert.equal(rejectCalled, false);
});

test('getErrorMessage returns proper message for various error shapes', () => {
  // Backend API error
  assert.equal(
    getErrorMessage({ response: { data: { message: 'Product SKU already exists' } } }),
    'Product SKU already exists'
  );

  // Network error
  assert.equal(
    getErrorMessage({ message: 'Network Error' }),
    'Cannot reach the CRM server. Check the mobile API URL and backend status.'
  );

  // Generic Error
  assert.equal(
    getErrorMessage(new Error('Timeout exceeded')),
    'Timeout exceeded'
  );

  // Empty / undefined error
  assert.equal(
    getErrorMessage({}),
    'Something went wrong'
  );
});

test('createApiClient sends X-Client-Platform mobile header and refreshes 401 once before retrying', async () => {
  let token = 'expired-access-1';
  let refreshToken = 'refresh-token-1';
  let rejected = false;
  let refreshPayload = null;
  let replayedAuth = null;

  const mockStorage = {
    getToken: async () => token,
    setToken: async (next) => { token = next; },
    getRefreshToken: async () => refreshToken,
    setRefreshToken: async (next) => { refreshToken = next; },
    rejectToken: async () => { rejected = true; return true; }
  };

  const mockRefreshClient = {
    post: async (url, body) => {
      assert.equal(url, '/auth/refresh');
      refreshPayload = body;
      return { data: { token: 'fresh-access-2', refreshToken: 'refresh-token-2' } };
    }
  };

  const client = createApiClient('http://test-server/api', mockStorage, mockRefreshClient);
  assert.equal(client.defaults.headers['X-Client-Platform'], 'mobile');

  client.defaults.adapter = async (config) => {
    replayedAuth = config.headers.Authorization;
    return { status: 200, data: { ok: true }, config };
  };

  const errorHandler = client.interceptors.response.handlers[0].rejected;
  const response = await errorHandler({
    response: { status: 401 },
    config: {
      url: '/orders',
      headers: { Authorization: 'Bearer expired-access-1' }
    }
  });

  assert.deepEqual(refreshPayload, { refreshToken: 'refresh-token-1' });
  assert.equal(token, 'fresh-access-2');
  assert.equal(refreshToken, 'refresh-token-2');
  assert.equal(replayedAuth, 'Bearer fresh-access-2');
  assert.equal(response.data.ok, true);
  assert.equal(rejected, false);
});

test('createApiClient rejects token when mobile refresh fails on 401', async () => {
  let rejectedToken = null;
  const mockStorage = {
    getToken: async () => 'expired-access-1',
    getRefreshToken: async () => 'revoked-refresh-token',
    rejectToken: async (tok) => { rejectedToken = tok; return true; }
  };

  const failingRefreshClient = {
    post: async () => {
      throw Object.assign(new Error('Refresh failed'), { response: { status: 401 } });
    }
  };

  const client = createApiClient('http://test-server/api', mockStorage, failingRefreshClient);
  const errorHandler = client.interceptors.response.handlers[0].rejected;

  await assert.rejects(async () => {
    await errorHandler({
      response: { status: 401 },
      config: {
        url: '/customers',
        headers: { Authorization: 'Bearer expired-access-1' }
      }
    });
  });

  assert.equal(rejectedToken, 'expired-access-1');
});

test('createApiClient configures 60s timeout and retries idempotent GET once on transient Network Error or 503', async () => {
  const mockStorage = {
    getToken: async () => 'jwt-token',
    rejectToken: async () => true
  };
  const client = createApiClient('http://test-server/api', mockStorage, null, 0);
  assert.equal(client.defaults.timeout, 60000);

  let getAttempts = 0;
  const errorHandler = client.interceptors.response.handlers[0].rejected;
  client.defaults.adapter = async (config) => {
    getAttempts += 1;
    return { status: 200, data: { recovered: true, url: config.url }, config };
  };

  const retriedNet = await errorHandler({
    message: 'Network Error',
    config: { method: 'get', url: '/brands/12', headers: {} }
  });
  assert.equal(getAttempts, 1);
  assert.equal(retriedNet.data.recovered, true);

  const retried503 = await errorHandler({
    response: { status: 503 },
    config: { method: 'GET', url: '/brands', headers: {} }
  });
  assert.equal(getAttempts, 2);
  assert.equal(retried503.data.recovered, true);
});

test('createApiClient does NOT retry non-idempotent POST or already-retried GET', async () => {
  const mockStorage = {
    getToken: async () => 'jwt-token',
    rejectToken: async () => true
  };
  const client = createApiClient('http://test-server/api', mockStorage, null, 0);
  const errorHandler = client.interceptors.response.handlers[0].rejected;

  let adapterCalls = 0;
  client.defaults.adapter = async () => {
    adapterCalls += 1;
    return { status: 200, data: {} };
  };

  await assert.rejects(() => errorHandler({
    message: 'Network Error',
    config: { method: 'post', url: '/brands', headers: {} }
  }));

  await assert.rejects(() => errorHandler({
    message: 'Network Error',
    config: { method: 'get', url: '/brands', _networkRetry: true, headers: {} }
  }));

  assert.equal(adapterCalls, 0);
});

test('getErrorMessage formats timeouts and Render startup 502/503 statuses clearly', () => {
  assert.equal(
    getErrorMessage({ code: 'ECONNABORTED', message: 'timeout of 60000ms exceeded' }),
    'Server took too long to respond (it may be waking up). Please retry.'
  );
  assert.equal(
    getErrorMessage({ response: { status: 503 } }),
    'CRM server is starting up or temporarily unavailable. Please retry in a few seconds.'
  );
});
