import { generateKeyPairSync } from 'node:crypto';
import { mkdirSync, writeFileSync, existsSync } from 'node:fs';
const directory='secrets';
mkdirSync(directory,{recursive:true,mode:0o700});
if(existsSync(`${directory}/auth.key`))throw new Error('Existing signing key preserved; use documented rotation.');
const {privateKey}=generateKeyPairSync('ed25519');
writeFileSync(`${directory}/auth.key`,privateKey.export({type:'pkcs8',format:'pem'}),{mode:0o600,flag:'wx'});
console.log('Created local signing key. Restrict secrets directory access to the operator.');
