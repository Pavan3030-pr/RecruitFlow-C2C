export type Session = { userId:string; workspaceId:string; displayName:string; role:'OWNER'|'OPERATOR'|'REVIEWER'; workspaceMode:'DEMO'|'AUTHORIZED_TEST' };
export type Capabilities = { demoLogin:boolean; linkedinLogin:boolean; linkedinPostSearch:boolean; approvedJobSearch?:boolean; externalEmailDelivery:boolean; mode:string };
export class AuthHttpError extends Error{
  readonly status:number;
  constructor(status:number){super('Authentication service returned HTTP '+status);this.name='AuthHttpError';this.status=status;}
}
const jsonHeaders = { Accept:'application/json' };
async function read<T>(path:string, signal?:AbortSignal):Promise<T> {
  const r=await fetch(path,{credentials:'same-origin',headers:jsonHeaders,cache:'no-store',signal});
  if(!r.ok) throw new AuthHttpError(r.status);
  return await r.json() as T;
}
export function parseCapabilities(value:unknown):Capabilities{
  if(!value||typeof value!=='object')throw new Error('Invalid capabilities response');
  const v=value as Record<string,unknown>;
  if(typeof v.demoLogin!=='boolean'||typeof v.linkedinLogin!=='boolean'||typeof v.linkedinPostSearch!=='boolean'||
    typeof v.externalEmailDelivery!=='boolean'||typeof v.mode!=='string'||
    (v.approvedJobSearch!==undefined&&typeof v.approvedJobSearch!=='boolean'))throw new Error('Invalid capabilities response');
  return v as Capabilities;
}
export function parseSession(value:unknown):Session{
  if(!value||typeof value!=='object')throw new Error('Invalid session response');
  const v=value as Record<string,unknown>;
  if(typeof v.userId!=='string'||!v.userId||typeof v.workspaceId!=='string'||!v.workspaceId||typeof v.displayName!=='string'||
    !['OWNER','OPERATOR','REVIEWER'].includes(String(v.role))||
    !['DEMO','AUTHORIZED_TEST'].includes(String(v.workspaceMode)))throw new Error('Invalid session response');
  return v as Session;
}
export const getCapabilities=async(signal?:AbortSignal)=>parseCapabilities(await read<unknown>('/api/v1/auth/capabilities',signal));
export async function getSession(signal?:AbortSignal):Promise<Session|null> {
  const r=await fetch('/api/v1/session',{credentials:'same-origin',headers:jsonHeaders,cache:'no-store',signal});
  if(r.status===401||r.status===403) return null;
  if(!r.ok) throw new AuthHttpError(r.status);
  return parseSession(await r.json());
}
async function mutate(path:string):Promise<Response>{
  const csrf=await read<{token:string;headerName:string}>('/api/v1/auth/csrf',AbortSignal.timeout(12000));
  if(csrf.headerName!=='X-CSRF-TOKEN'||!csrf.token) throw new Error('Security token unavailable');
  const r=await fetch(path,{method:'POST',credentials:'same-origin',headers:{...jsonHeaders,[csrf.headerName]:csrf.token},cache:'no-store',signal:AbortSignal.timeout(15000)});
  if(!r.ok) throw new AuthHttpError(r.status);
  return r;
}
export async function enterDemo():Promise<Session>{return parseSession(await (await mutate('/api/v1/auth/demo')).json());}
export async function logout():Promise<void>{await mutate('/api/v1/auth/logout');}
