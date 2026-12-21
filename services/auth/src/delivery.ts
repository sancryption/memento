import { mkdir, open } from 'node:fs/promises';
import { randomUUID } from 'node:crypto';
import { join, resolve } from 'node:path';
export class LocalSecretDelivery {
 constructor(private directory: string) { if (!directory || !resolve(directory)) throw new Error('LOCAL_DELIVERY_REQUIRED'); }
 async deliver(userId: string, purpose: string, token: string): Promise<void> {
  await mkdir(this.directory,{recursive:true,mode:0o700});
  const file=await open(join(this.directory,`${randomUUID()}.json`),'wx',0o600);
  try { await file.writeFile(JSON.stringify({userId,purpose,token})); } finally { await file.close(); }
 }
}
