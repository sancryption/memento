import type { FastifyInstance, FastifyRequest, FastifyReply } from 'fastify';
import { z } from 'zod';
import type { AuthService } from '@memento/auth';
import { refreshCookie } from '@memento/auth/tokens';
const credentials = z.object({email:z.string().email().max(320),password:z.string().min(1).max(1024)}).strict();
export function registerAuthRoutes(app:FastifyInstance,auth:AuthService,origin:string,secure:boolean):void {
 const once=<T>(req:FastifyRequest,work:()=>Promise<T>)=>auth.idempotent(z.string().uuid().parse(req.headers['idempotency-key']),req.url+':'+(req.headers.authorization??''),req.body,work);
 const attempts=new Map<string,{count:number;until:number}>();
 app.addHook('onRequest',async(request,reply)=>{
  if(!request.url.startsWith('/v1/auth/'))return;
  reply.header('Cache-Control','no-store');
  if(request.headers.origin===origin)reply.header('Access-Control-Allow-Origin',origin).header('Access-Control-Allow-Credentials','true').header('Vary','Origin');
  const now=Date.now();
  for(const [key,value] of attempts)if(value.until<=now)attempts.delete(key);
  const existing=attempts.get(request.ip);
  if((existing?.count??0)>=30 || (!existing&&attempts.size>=10000))return reply.code(429).send({error:{code:'RATE_LIMITED',message:'Try again later.'},requestId:request.id});
  attempts.set(request.ip,{count:(existing?.count??0)+1,until:existing?.until??now+60000});
 });
 app.options('/v1/auth/*',async(request,reply)=>{
  if(request.headers.origin!==origin)return reply.code(403).send();
  return reply.header('Access-Control-Allow-Methods','GET, POST, OPTIONS').header('Access-Control-Allow-Headers','Content-Type, Authorization, Idempotency-Key').code(204).send();
 });
 const session=async(request:FastifyRequest)=>{
  const token=request.headers.authorization?.match(/^Bearer (.+)$/)?.[1];
  if(!token) throw new Error('AUTH_REQUIRED'); return auth.authenticate(token);
 };
 // Explicit local browser origin is mandatory for cookie mutations, including login.
 const route=(path:string,handler:(request:FastifyRequest,reply:FastifyReply)=>Promise<unknown>)=>app.post(`/v1/auth/${path}`,async(request,reply)=>{
  if(request.headers.origin!==origin) return reply.code(403).send({error:{code:'ORIGIN_DENIED',message:'Origin not permitted.'},requestId:request.id});
  reply.header('Cache-Control','no-store');
  try { return await handler(request,reply); }
  catch(error) {
   const code=error instanceof z.ZodError?'INVALID_REQUEST':error instanceof Error?error.message:'AUTH_ERROR';
   const allowed=['INVALID_REQUEST','INVALID_CREDENTIALS','EMAIL_UNVERIFIED','INVALID_ONE_TIME_TOKEN','INVALID_REFRESH_TOKEN','REFRESH_REUSE_DETECTED','AUTH_REQUIRED','SESSION_REVOKED','INVALID_ACCESS_TOKEN','RECENT_AUTH_REQUIRED','INVALID_PASSWORD','IDEMPOTENCY_CONFLICT'];
   return reply.code(code==='INVALID_REQUEST'?400:code==='IDEMPOTENCY_CONFLICT'?409:allowed.includes(code)?401:503).send({error:{code:allowed.includes(code)?code:'AUTH_UNAVAILABLE',message:'Authentication request could not be completed.'},requestId:request.id});
  }
 });
 const respond=(reply:FastifyReply,result:{refreshToken:string;accessToken:string;expiresAt:string;userId:string})=>{reply.header('Set-Cookie',refreshCookie(result.refreshToken,secure));return {accessToken:result.accessToken,expiresAt:result.expiresAt,userId:result.userId};};
 route('register',async(req,reply)=>{const b=credentials.parse(req.body);await once(req,()=>auth.register(b.email,b.password));return reply.code(202).send({accepted:true});});
 route('session',async(req,reply)=>{const b=credentials.parse(req.body);return respond(reply,await once(req,()=>auth.login(b.email,b.password)));});
 route('refresh',async(req,reply)=>{const token=(req.headers.cookie as string|undefined)?.split(';').map(v=>v.trim()).find(v=>v.startsWith('memento_refresh='))?.slice(16);if(!token)throw new Error('INVALID_REFRESH_TOKEN');return respond(reply,await auth.refresh(token));});
 route('logout',async(req,reply)=>{await auth.logout(await session(req));reply.header('Set-Cookie',`memento_refresh=; Path=/v1/auth; HttpOnly; SameSite=Strict; Max-Age=0${secure?'; Secure':''}`);return reply.code(204).send();});
 route('verify-email',async(req,reply)=>{const b=z.object({token:z.string().length(43)}).strict().parse(req.body);await once(req,()=>auth.consume(b.token));return reply.code(204).send();});
 route('password-reset/request',async(req,reply)=>{const b=z.object({email:z.string().email().max(320)}).strict().parse(req.body);await once(req,()=>auth.requestReset(b.email));return reply.code(202).send({accepted:true});});
 route('password-reset/complete',async(req,reply)=>{const b=z.object({token:z.string().length(43),newPassword:z.string().min(12).max(1024)}).strict().parse(req.body);await once(req,()=>auth.consume(b.token,b.newPassword));return reply.code(204).send();});
 route('recent',async(req,reply)=>{const b=z.object({password:z.string().max(1024)}).strict().parse(req.body);const current=await session(req);await once(req,()=>auth.recent(current,b.password));return reply.code(204).send();});
 route('sessions/:id/revoke',async(req,reply)=>{const current=await session(req);auth.requireRecent(current);await once(req,()=>auth.revoke(current.userId,z.object({id:z.string().uuid()}).parse(req.params).id));return reply.code(204).send();});
 app.get('/v1/auth/sessions',async(req,reply)=>{try {const current=await session(req);return {data:await auth.sessions(current.userId)};}catch {return reply.code(401).send({error:{code:'AUTH_REQUIRED',message:'Authentication required.'},requestId:req.id});}});
}
