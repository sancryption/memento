import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import { canonicalDeviceRequest, sha256, verifySignedDeviceRequest } from '../dist/protocol.js';

const vector = JSON.parse(readFileSync(new URL('../../../packages/test-fixtures/device-sync/device-signature-v1.json', import.meta.url)));
const request = { ...vector.request, body: Buffer.from(vector.body), signature: vector.signature };
const now = Number(request.timestamp);

test('v1 protocol matches the shared UTF-8 payload, digest and signature vector', () => {
  assert.equal(canonicalDeviceRequest(request).toString(), vector.canonical);
  assert.equal(sha256(request.body), vector.bodySha256);
  assert.doesNotThrow(() => verifySignedDeviceRequest(vector.publicKey, request, now));
  assert.doesNotThrow(() => verifySignedDeviceRequest(vector.publicKey, {
    ...request, target: '/v1/devices/a%2Fb?a=one%20two&z=%C3%A9',
  }, now));
});

test('v1 protocol rejects changed bytes, query values, keys, duplicate query names and clock skew', () => {
  for (const changed of [
    { body: Buffer.from(vector.body.trim()) }, { target: request.target.replace('one', 'two') },
    { keyId: 'other-key' }, { method: 'GET' },
  ]) {
    assert.throws(() => verifySignedDeviceRequest(vector.publicKey, { ...request, ...changed }, now), { code: 'INVALID_SIGNATURE' });
  }
  assert.throws(() => canonicalDeviceRequest({ ...request, target: '/v1/sync/pull?limit=1&%6cimit=2' }), { code: 'AMBIGUOUS_QUERY' });
  for (const clock of [now - 300001, now + 300001]) {
    assert.throws(() => verifySignedDeviceRequest(vector.publicKey, request, clock), { code: 'INVALID_DEVICE_TIMESTAMP' });
  }
});
