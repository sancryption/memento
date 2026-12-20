import test from 'node:test';
import assert from 'node:assert/strict';
import {spawn} from 'node:child_process';
import {once} from 'node:events';
import {setTimeout as pause} from 'node:timers/promises';
const url=process.env.TEST_DATABASE_URL;
test('worker becomes ready and handles SIGTERM without abrupt exit',{skip:!url,timeout:20000},async()=>{
 const workerUrl=new URL(url);workerUrl.searchParams.set('options','-c role=memento_worker');
 const child=spawn(process.execPath,['dist/worker.js'],{env:{...process.env,WORKER_DATABASE_URL:workerUrl.toString()},stdio:'ignore'});
 const exit=once(child,'exit');
 try {
  let ready=false;
  for(let i=0;i<30;i++){try{const r=await fetch('http://127.0.0.1:3002/ready');if(r.ok){ready=true;break;}}catch{}await pause(200);}
  assert.equal(ready,true);child.kill('SIGTERM');const [code]=await exit;assert.equal(code,0);
 }finally{child.kill('SIGKILL');}
});
