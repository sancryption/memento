import argon2 from 'argon2';
export interface PasswordPolicy { memoryCost: number; timeCost: number; parallelism: number }
export const defaultPasswordPolicy: PasswordPolicy = { memoryCost: 65536, timeCost: 3, parallelism: 1 };
let active=0;
export async function hashPassword(password: string, policy: PasswordPolicy = defaultPasswordPolicy): Promise<string> {
 if (password.length < 12 || Buffer.byteLength(password,'utf8') > 1024) throw new Error('INVALID_PASSWORD');
 if (!Number.isInteger(policy.memoryCost) || policy.memoryCost < 65536 || policy.memoryCost > 1048576 || !Number.isInteger(policy.timeCost) || policy.timeCost < 3 || policy.timeCost > 10 || !Number.isInteger(policy.parallelism) || policy.parallelism < 1 || policy.parallelism > 4) throw new Error('INVALID_PASSWORD_POLICY');
 if(active>=4)throw new Error('PASSWORD_SERVICE_BUSY');
 active++;
 try {return await argon2.hash(password,{type:argon2.argon2id,...policy});}finally{active--;}
}
export async function verifyPassword(encoded: string, password: string): Promise<boolean> {
 if (Buffer.byteLength(password,'utf8') > 1024 || !encoded.startsWith('$argon2id$')) return false;
 if(active>=4)throw new Error('PASSWORD_SERVICE_BUSY');
 active++;
 try {return await argon2.verify(encoded,password);}finally{active--;}
}
