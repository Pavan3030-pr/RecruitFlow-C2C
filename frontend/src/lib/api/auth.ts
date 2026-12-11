export type Session = { userId:string; workspaceId:string; displayName:string; role:'OWNER'|'OPERATOR'|'REVIEWER'; workspaceMode:'DEMO'|'AUTHORIZED_TEST' };
export type Capabilities = { demoLogin:boolean; linkedinLogin:boolean; linkedinPostSearch:boolean; approvedJobSearch?:boolean; externalEmailDelivery:boolean; mode:string };
const jsonHeaders = { Accept:'application/json' };
async function read<T>(path:string, signal?:AbortSignal):Promise<T> {
  const r=await fetch(path,{credentials:'same-origin',headers:jsonHeaders,cache:'no-store',signal});
  if(!r.ok) throw new Error('Request unavailable');
  return await r.json() as T;
}
export const getCapabilities=(signal?:AbortSignal)=>read<Capabilities>('/api/v1/auth/capabilities',signal);
export async function getSession(signal?:AbortSignal):Promise<Session|null> {
  const r=await fetch('/api/v1/session',{credentials:'same-origin',headers:jsonHeaders,cache:'no-store',signal});
  if(r.status===401||r.status===403) return null;
  if(!r.ok) throw new Error('Session unavailable');
  return await r.json() as Session;
}
async function mutate(path:string):Promise<Response>{
  const csrf=await read<{token:string;headerName:string}>('/api/v1/auth/csrf',AbortSignal.timeout(8000));
  if(csrf.headerName!=='X-CSRF-TOKEN'||!csrf.token) throw new Error('Security token unavailable');
  const r=await fetch(path,{method:'POST',credentials:'same-origin',headers:{...jsonHeaders,[csrf.headerName]:csrf.token},cache:'no-store',signal:AbortSignal.timeout(8000)});
  if(!r.ok) throw new Error('Authentication request failed');
  return r;
}
export async function enterDemo():Promise<Session>{return await (await mutate('/api/v1/auth/demo')).json() as Session;}
export async function logout():Promise<void>{await mutate('/api/v1/auth/logout');}
