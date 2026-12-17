import {AuthHttpError,getCapabilities,getSession,type Capabilities,type Session} from './auth.ts';

export type BootstrapResult={session:Session|null;capabilities:Capabilities};
type RetryPolicy={maxAttempts:number;attemptTimeoutMs:number;delayMs:number;budgetMs:number};
const policy:RetryPolicy={maxAttempts:20,attemptTimeoutMs:12000,delayMs:4000,budgetMs:150000};

function wait(ms:number,signal:AbortSignal):Promise<void>{
  return new Promise((resolve,reject)=>{
    if(signal.aborted){reject(signal.reason);return;}
    const abort=()=>{clearTimeout(timer);reject(signal.reason);};
    const timer=setTimeout(()=>{signal.removeEventListener('abort',abort);resolve();},ms);
    signal.addEventListener('abort',abort,{once:true});
  });
}
function transient(error:unknown):boolean{
  // Only safe GETs are retried. Authentication/configuration errors are not masked.
  return !(error instanceof AuthHttpError)||error.status>=500||[408,425,429].includes(error.status);
}
export async function retryBootstrap<T>(
  load:(signal:AbortSignal)=>Promise<T>,signal:AbortSignal,
  onAttempt:(attempt:number)=>void=()=>{},options:RetryPolicy=policy
):Promise<T>{
  const budget=AbortSignal.any([signal,AbortSignal.timeout(options.budgetMs)]);
  for(let attempt=1;attempt<=options.maxAttempts;attempt++){
    budget.throwIfAborted();
    onAttempt(attempt);
    const controller=new AbortController();
    const attemptSignal=AbortSignal.any([budget,controller.signal,AbortSignal.timeout(options.attemptTimeoutMs)]);
    try{
      const result=await load(attemptSignal);
      attemptSignal.throwIfAborted();
      return result;
    }catch(error){
      if(budget.aborted)throw budget.reason;
      if(!transient(error)||attempt===options.maxAttempts)throw error;
    }finally{controller.abort();}
    await wait(options.delayMs,budget);
  }
  throw new Error('Workspace bootstrap exhausted');
}
export function connectWorkspace(signal:AbortSignal,onAttempt:(attempt:number)=>void):Promise<BootstrapResult>{
  return retryBootstrap(async attempt=>{
    const [session,capabilities]=await Promise.all([getSession(attempt),getCapabilities(attempt)]);
    return {session,capabilities};
  },signal,onAttempt);
}
