import { randomUUID } from 'node:crypto';
import { opaqueToken, tokenHash } from './tokens.js';
import type { QueryResultRow } from 'pg';
export interface SqlResult<T> { rows: T[]; rowCount: number | null }
export interface SqlConnection { query<T extends QueryResultRow = Record<string, unknown>>(sql: string, values?: unknown[]): Promise<SqlResult<T>> }
interface Session extends QueryResultRow { id: string; userId: string; tokenFamilyId: string; rotatedAt: Date | null; revokedAt: Date | null; expiresAt: Date; recentAuthAt: Date | null; deviceId: string | null }
// Caller owns a dedicated connection. Revocation is committed before rejection.
export async function rotateRefresh(connection: SqlConnection, presented: string): Promise<{ token: string; sessionId: string; userId: string }> {
 if (!/^[A-Za-z0-9_-]{43}$/.test(presented)) throw new Error('INVALID_REFRESH_TOKEN');
 await connection.query('BEGIN');
 let committed = false;
 try {
  // Serialize the entire family, including concurrent use of different generations.
  const lookup = await connection.query<Session>('SELECT * FROM "AuthSession" WHERE "refreshTokenHash" = $1', [tokenHash(presented)]);
  const found = lookup.rows[0];
  if (!found) throw new Error('INVALID_REFRESH_TOKEN');
  await connection.query('SELECT id FROM "User" WHERE id=$1 FOR UPDATE', [found.userId]);
  await connection.query('SELECT pg_advisory_xact_lock(hashtextextended($1, 0))', [found.tokenFamilyId]);
  const locked = await connection.query<Session>('SELECT * FROM "AuthSession" WHERE id = $1 FOR UPDATE', [found.id]);
  const current = locked.rows[0];
  if (!current) throw new Error('INVALID_REFRESH_TOKEN');
  if (current.rotatedAt) {
   await connection.query('UPDATE "AuthSession" SET "revokedAt" = now() WHERE "userId" = $1 AND "tokenFamilyId" = $2', [current.userId, current.tokenFamilyId]);
   await connection.query('COMMIT'); committed = true;
   throw new Error('REFRESH_REUSE_DETECTED');
  }
  const valid = await connection.query('SELECT id FROM "AuthSession" WHERE id = $1 AND "revokedAt" IS NULL AND "expiresAt" > now()', [current.id]);
  if (!valid.rows.length) throw new Error('INVALID_REFRESH_TOKEN');
  const token = opaqueToken(); const id = randomUUID();
  await connection.query('UPDATE "AuthSession" SET "rotatedAt" = now() WHERE id = $1', [current.id]);
  await connection.query('INSERT INTO "AuthSession" (id,"userId","refreshTokenHash","tokenFamilyId","expiresAt","recentAuthAt","deviceId") VALUES ($1,$2,$3,$4,$5,$6,$7)', [id,current.userId,tokenHash(token),current.tokenFamilyId,current.expiresAt,current.recentAuthAt,current.deviceId ?? null]);
  await connection.query('COMMIT'); committed = true;
  return {token,sessionId:id,userId:current.userId};
 } catch (error) { if (!committed) await connection.query('ROLLBACK'); throw error; }
}
