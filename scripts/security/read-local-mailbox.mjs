import { readdir, readFile } from 'node:fs/promises';
import { join } from 'node:path';
if(!process.stdout.isTTY)throw new Error('Use a private interactive terminal; redirected secret output is refused.');
const directory=process.env.AUTH_LOCAL_MAILBOX_DIR;
if(!directory)throw new Error('AUTH_LOCAL_MAILBOX_DIR is required.');
for(const name of await readdir(directory)) {
 if(!/^[a-f0-9-]+\.json$/.test(name))continue;
 process.stdout.write(await readFile(join(directory,name),'utf8')+'\n');
}
