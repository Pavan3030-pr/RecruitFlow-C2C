export class ApiError extends Error {
  readonly status:number;
  constructor(status:number){super(status===401?'Session expired':status===403?'Access denied':status===429?'Request limit reached':'Request unavailable');this.name='ApiError';this.status=status;}
}
export type Page<T>={items:T[];nextCursor:string|null};
export function apiPath(path:string):string {
  if(!path.startsWith('/api/v1/')||path.includes('\\')||path.includes('#')||path.includes('..'))throw new Error('Invalid API path');
  return path;
}
type RequestOptions={method?:'GET'|'POST'|'PUT'|'DELETE';body?:unknown;signal?:AbortSignal;idempotencyKey?:string};
async function response(path:string,options:RequestOptions={},accept='application/json'):Promise<Response>{
  const url=apiPath(path),method=options.method??'GET';
  const signal=options.signal??AbortSignal.timeout(12000);
  const headers:Record<string,string>={Accept:accept};
  if(method!=='GET'){
    const token=await fetch('/api/v1/auth/csrf',{credentials:'same-origin',cache:'no-store',headers:{Accept:'application/json'},signal});
    if(!token.ok)throw new ApiError(token.status);
    const csrf=await token.json() as {headerName?:string;token?:string};
    if(csrf.headerName!=='X-CSRF-TOKEN'||!csrf.token)throw new Error('Security token unavailable');
    headers[csrf.headerName]=csrf.token;
  }
  if(options.body!==undefined)headers['Content-Type']='application/json';
  if(options.idempotencyKey)headers['Idempotency-Key']=options.idempotencyKey;
  const response=await fetch(url,{method,headers,credentials:'same-origin',cache:'no-store',signal,body:options.body===undefined?undefined:JSON.stringify(options.body)});
  if(!response.ok)throw new ApiError(response.status);
  return response;
}
export async function request<T>(path:string,options:RequestOptions={}):Promise<T>{
  const r=await response(path,options);
  if(r.status===204)return undefined as T;
  return await r.json() as T;
}
export async function requestBinary(path:string,options:RequestOptions={}):Promise<Blob>{
  const r=await response(path,options,'application/octet-stream');
  return await r.blob();
}
