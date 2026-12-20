import { createHash, randomBytes, sign, verify, type KeyObject } from 'node:crypto';

export const opaqueToken = (): string => randomBytes(32).toString('base64url');
export const tokenHash = (token: string): string => createHash('sha256').update(token).digest('hex');
export interface AccessClaims { sub: string; sid: string; iss: string; aud: string; iat: number; exp: number; token_use: 'access' }
export function issueAccessToken(key: KeyObject, kid: string, userId: string, sessionId: string, issuer: string, audience: string, now = Date.now()): string {
  if (key.asymmetricKeyType !== 'ed25519') throw new Error('INVALID_SIGNING_KEY');
  const iat = Math.floor(now / 1000);
  const header = Buffer.from(JSON.stringify({ alg: 'EdDSA', typ: 'JWT', kid })).toString('base64url');
  const payload = Buffer.from(JSON.stringify({ sub: userId, sid: sessionId, iss: issuer, aud: audience, iat, exp: iat + 300, token_use: 'access' })).toString('base64url');
  const body = `${header}.${payload}`;
  return `${body}.${sign(null, Buffer.from(body), key).toString('base64url')}`;
}
export function verifyAccessToken(token: string, keys: ReadonlyMap<string, KeyObject>, issuer: string, audience: string, now = Date.now()): AccessClaims {
  try {
    if (token.length > 8192) throw new Error();
    const parts = token.split('.');
    if (parts.length !== 3) throw new Error();
    const [headerPart, payloadPart, signaturePart] = parts as [string, string, string];
    const header = JSON.parse(Buffer.from(headerPart, 'base64url').toString());
    const key = keys.get(header.kid);
    if (!key || key.asymmetricKeyType !== 'ed25519' || header.alg !== 'EdDSA' || header.typ !== 'JWT') throw new Error();
    if (!verify(null, Buffer.from(`${headerPart}.${payloadPart}`), key, Buffer.from(signaturePart, 'base64url'))) throw new Error();
    const claims = JSON.parse(Buffer.from(payloadPart, 'base64url').toString());
    const seconds = Math.floor(now / 1000);
    if (claims.iss !== issuer || claims.aud !== audience || claims.token_use !== 'access' || !Number.isInteger(claims.iat) || !Number.isInteger(claims.exp) || claims.exp - claims.iat !== 300 || claims.iat > seconds || claims.exp <= seconds || typeof claims.sub !== 'string' || typeof claims.sid !== 'string' || !claims.sub || !claims.sid) throw new Error();
    return claims as AccessClaims;
  } catch { throw new Error('INVALID_ACCESS_TOKEN'); }
}
export function requireRecentAuth(recentAuthAt: Date | null, now = Date.now()): void {
  if (!recentAuthAt || recentAuthAt.getTime() > now || now - recentAuthAt.getTime() >= 300000) throw new Error('RECENT_AUTH_REQUIRED');
}
export function refreshCookie(token: string, secure = true): string {
  if (!/^[A-Za-z0-9_-]{43}$/.test(token)) throw new Error('INVALID_REFRESH_TOKEN');
  return `memento_refresh=${token}; Path=/v1/auth; HttpOnly; SameSite=Strict${secure ? '; Secure' : ''}`;
}
