import { createHash, createPublicKey, verify } from 'node:crypto';
import contract from '../../../packages/contracts/events/device-signature-v1.json' with { type: 'json' };

export class DeviceProtocolError extends Error {
  constructor(readonly code: string, readonly status: number) {
    super(code);
  }
}

export const deviceProtocol = contract;

export function decodeBase64Url(encoded: string, size: number): Buffer {
  const value = Buffer.from(encoded, 'base64url');
  if (value.length !== size || value.toString('base64url') !== encoded) {
    throw new DeviceProtocolError('INVALID_ENCODING', 400);
  }
  return value;
}

export function sha256(data: Uint8Array | string): string {
  return createHash('sha256').update(data).digest('hex');
}

export function verifyDeviceProof(publicKey: string, message: Uint8Array, signature: string): boolean {
  const rawKey = decodeBase64Url(publicKey, contract.publicKey.bytes);
  const key = createPublicKey({ key: { kty: 'OKP', crv: 'Ed25519', x: rawKey.toString('base64url') }, format: 'jwk' });
  return verify(null, message, key, decodeBase64Url(signature, contract.signature.bytes));
}

export interface SignedDeviceRequest {
  readonly method: string;
  readonly target: string;
  readonly body: Uint8Array;
  readonly deviceId: string;
  readonly keyId: string;
  readonly timestamp: string;
  readonly nonce: string;
  readonly signature: string;
}

export function canonicalDeviceRequest(request: Omit<SignedDeviceRequest, 'signature'>): Buffer {
  const match = /^(\/[^?]*)\??(.*)$/.exec(request.target);
  if (!match || !/^[\x21-\x7e]+$/.test(request.target) || /[#\\]/.test(request.target)
      || /%(?![0-9a-f]{2})/i.test(request.target) || !/^[A-Z]+$/.test(request.method.toUpperCase())) {
    throw new DeviceProtocolError('INVALID_REQUEST_TARGET', 400);
  }
  const [, path, query] = match;
  const names = new Set<string>();
  const pairs = query ? query.split('&').map((pair) => {
    const separator = pair.indexOf('=');
    if (separator < 1) throw new DeviceProtocolError('INVALID_REQUEST_TARGET', 400);
    const name = pair.slice(0, separator);
    let decodedName: string;
    try {
      decodedName = decodeURIComponent(name.replaceAll('+', ' '));
    } catch {
      throw new DeviceProtocolError('INVALID_REQUEST_TARGET', 400);
    }
    if (names.has(decodedName)) throw new DeviceProtocolError('AMBIGUOUS_QUERY', 400);
    names.add(decodedName);
    return [name, pair.slice(separator + 1)] as const;
  }) : [];
  pairs.sort(([leftName, leftValue], [rightName, rightValue]) =>
    leftName === rightName ? (leftValue < rightValue ? -1 : Number(leftValue > rightValue))
      : leftName < rightName ? -1 : 1);
  const fields = [
    contract.id, request.method.toUpperCase(), path, pairs.map(([name, value]) => `${name}=${value}`).join('&'),
    request.deviceId, request.keyId, request.timestamp, request.nonce, sha256(request.body),
  ];
  if (fields.some((field) => field === undefined || /[\r\n]/.test(field))) {
    throw new DeviceProtocolError('INVALID_REQUEST_TARGET', 400);
  }
  return Buffer.from(fields.join(contract.separator), 'utf8');
}

export function verifySignedDeviceRequest(publicKey: string, request: SignedDeviceRequest, now: number): void {
  const timestamp = Number(request.timestamp);
  if (!Number.isSafeInteger(timestamp) || String(timestamp) !== request.timestamp ||
      timestamp < 0 || Math.abs(now - timestamp) > contract.clockSkewMs) {
    throw new DeviceProtocolError('INVALID_DEVICE_TIMESTAMP', 401);
  }
  decodeBase64Url(request.nonce, contract.nonce.bytes);
  if (!verifyDeviceProof(publicKey, canonicalDeviceRequest(request), request.signature)) {
    throw new DeviceProtocolError('INVALID_SIGNATURE', 401);
  }
}

export function registrationProof(challenge: {
  userId: string; deviceId: string; keyId: string; publicKey: string; expiresAt: string; nonce: string;
}): Buffer {
  return Buffer.from([
    contract.registrationFields[0], challenge.userId, challenge.deviceId, challenge.keyId,
    challenge.publicKey, challenge.expiresAt, challenge.nonce,
  ].join(contract.separator), 'utf8');
}
