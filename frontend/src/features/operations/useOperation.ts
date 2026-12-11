import {useEffect,useRef,useState} from 'react';
import {ApiError} from '../../lib/api/client';
export function useOperation(onExpired:()=>void){
 const ref=useRef<AbortController|null>(null);
 const [busy,setBusy]=useState(false),[error,setError]=useState(''),[notice,setNotice]=useState('');
 useEffect(()=>()=>ref.current?.abort(),[]);
 function fail(e:unknown){if(e instanceof ApiError&&e.status===401)onExpired();else setError(e instanceof ApiError&&e.status===409?'Record changed. Reload before retrying.':e instanceof ApiError&&e.status===422?'Current consent or evidence does not permit this operation.':'Request not confirmed. Refresh records before retrying.')}
 async function run(work:(signal:AbortSignal)=>Promise<void>){
  if(ref.current)return;const c=new AbortController();ref.current=c;setBusy(true);setError('');setNotice('');
  try{await work(AbortSignal.any([c.signal,AbortSignal.timeout(15000)]))}
  catch(e){if(!c.signal.aborted)fail(e)}
  finally{if(!c.signal.aborted)setBusy(false);ref.current=null}
 }
 return {busy,error,notice,run,fail,setNotice,setError};
}
