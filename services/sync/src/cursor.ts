import { createCipheriv, createDecipheriv, randomBytes } from 'node:crypto';
import { deviceProtocol, DeviceProtocolError } from '@memento/devices';

const version = deviceProtocol.cursor.version;
const purpose = Buffer.from('memento-sync-cursor-v1');
const maxSequence = 9_223_372_036_854_775_807n;

export class SyncCursor {
  constructor(private readonly key: Uint8Array) {
    if (key.length !== 32) throw new Error('INVALID_CURSOR_KEY');
  }

  issue(accountId: string, deviceId: string, sequence: string, now: number): string {
    const nonce = randomBytes(12);
    const cipher = createCipheriv('aes-256-gcm', this.key, nonce);
    cipher.setAAD(purpose);
    const encoded = cipher.update(JSON.stringify([accountId, deviceId, sequence, version, now + deviceProtocol.cursor.lifetimeMs]));
    const final = cipher.final();
    return `v${version}.${Buffer.concat([nonce, encoded, final, cipher.getAuthTag()]).toString('base64url')}`;
  }

  read(cursor: string, accountId: string, deviceId: string, now: number): string {
    try {
      if (!/^v1\.[A-Za-z0-9_-]{40,512}$/.test(cursor)) throw new Error();
      const token = cursor.slice(3);
      const decoded = Buffer.from(token, 'base64url');
      if (decoded.toString('base64url') !== token) throw new Error();
      const decipher = createDecipheriv('aes-256-gcm', this.key, decoded.subarray(0, 12));
      decipher.setAAD(purpose);
      decipher.setAuthTag(decoded.subarray(-16));
      const plaintext = Buffer.concat([decipher.update(decoded.subarray(12, -16)), decipher.final()]);
      const payload = JSON.parse(plaintext.toString('utf8'));
      if (!Array.isArray(payload) || payload.length !== 5) throw new Error();
      const [account, device, sequence, protocolVersion, expiry] = payload;
      if (account !== accountId || device !== deviceId || protocolVersion !== version ||
          !Number.isSafeInteger(expiry) || expiry <= now || typeof sequence !== 'string' ||
          !/^(0|[1-9]\d{0,18})$/.test(sequence) || BigInt(sequence) > maxSequence) throw new Error();
      return sequence;
    } catch {
      throw new DeviceProtocolError(deviceProtocol.cursor.recoveryError, 400);
    }
  }
}
