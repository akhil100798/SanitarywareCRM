const frontendUrl = process.env.CANARY_FRONTEND_URL ?? 'https://sanitaryware-crm.vercel.app/login';
const healthUrl = process.env.CANARY_HEALTH_URL ?? 'https://sanitarywarecrm.onrender.com/api/health';
const attempts = Number.parseInt(process.env.CANARY_ATTEMPTS ?? '15', 10);
const retryDelayMs = Number.parseInt(process.env.CANARY_RETRY_DELAY_MS ?? '20000', 10);

const requiredHeaders = [
  'strict-transport-security',
  'x-content-type-options',
  'x-frame-options',
  'referrer-policy',
  'permissions-policy',
  'content-security-policy',
];

const fetchWithTimeout = (url, options = {}) => fetch(url, {
  ...options,
  redirect: 'follow',
  signal: AbortSignal.timeout(15_000),
});

const assert = (condition, message) => {
  if (!condition) throw new Error(message);
};

const assertRequestId = (response, label) => {
  assert(response.headers.get('x-request-id')?.trim(), `${label} did not return X-Request-Id`);
};

const assertHardenedError = async (response, expectedStatus, label) => {
  const body = await response.text();
  assert(response.status === expectedStatus,
    `${label}: expected HTTP ${expectedStatus}, received HTTP ${response.status}: ${body.slice(0, 240)}`);
  assertRequestId(response, label);
  assert(!/(?:\btrace\b|\bstacktrace\b|org\.springframework|java\.lang\.)/i.test(body),
    `${label} exposed internal exception details`);
  return body;
};

const runChecks = async () => {
  const frontendResponse = await fetchWithTimeout(frontendUrl);
  assert(frontendResponse.status === 200,
    `Frontend ${frontendUrl} returned HTTP ${frontendResponse.status}`);

  const csp = frontendResponse.headers.get('content-security-policy');
  for (const header of requiredHeaders) {
    assert(frontendResponse.headers.get(header)?.trim(), `Frontend is missing ${header}`);
  }
  assert(!/localhost/i.test(csp), 'Content-Security-Policy contains localhost');

  const healthResponse = await fetchWithTimeout(healthUrl, { headers: { Accept: 'application/json' } });
  assert(healthResponse.status === 200, `Backend health returned HTTP ${healthResponse.status}`);
  assertRequestId(healthResponse, 'Backend health');
  const health = await healthResponse.json();
  assert(health.status === 'UP' && health.database === 'UP',
    `Backend health is not fully UP: ${JSON.stringify(health)}`);

  const apiBase = new URL(healthUrl);
  const apiRoot = `${apiBase.origin}${apiBase.pathname.replace(/\/health\/?$/, '')}`;
  const unsupportedMedia = await fetchWithTimeout(`${apiRoot}/auth/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'text/plain', Accept: 'application/json' },
    body: 'unsupported media probe',
  });
  await assertHardenedError(unsupportedMedia, 415, 'Unsupported media type probe');

  const malformedJson = await fetchWithTimeout(`${apiRoot}/auth/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
    body: '{',
  });
  await assertHardenedError(malformedJson, 400, 'Malformed JSON probe');

  const notFound = await fetchWithTimeout(`${apiRoot}/portal/quotations/phase5-live-canary-not-a-real-token`);
  await assertHardenedError(notFound, 404, 'Not-found probe');

  console.log(`Live canary passed: frontend HTTP 200; six security headers and CSP; backend/database UP; request IDs; hardened 415/400/404 responses.`);
};

for (let attempt = 1; attempt <= attempts; attempt += 1) {
  try {
    await runChecks();
    process.exit(0);
  } catch (error) {
    console.error(`Canary attempt ${attempt}/${attempts} failed: ${error.message}`);
    if (attempt === attempts) process.exit(1);
    await new Promise((resolve) => setTimeout(resolve, retryDelayMs));
  }
}
