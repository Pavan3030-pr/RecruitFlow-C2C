import { lazy,Suspense,useEffect,useRef,useState } from 'react';
import { AuthHttpError,enterDemo,getSession,logout,type Capabilities,type Session } from '../lib/api/auth';
import {connectWorkspace} from '../lib/api/bootstrap';
const WorkspaceShell=lazy(()=>import('./WorkspaceShell'));

export default function App(){
  const [session,setSession]=useState<Session|null>(null);
  const [caps,setCaps]=useState<Capabilities|null>(null);
  const [loading,setLoading]=useState(true);
  const [attempt,setAttempt]=useState(1);
  const [retry,setRetry]=useState(0);
  const [busy,setBusy]=useState(false);
  const [error,setError]=useState('');
  const [connectionError,setConnectionError]=useState('');
  const mutation=useRef(false);
  useEffect(()=>{
    const c=new AbortController();
    setLoading(true);setConnectionError('');setAttempt(1);
    const auth=new URLSearchParams(window.location.search).get('auth');
    if(auth==='denied')setError('LinkedIn sign-in was denied or this account is not authorized. You can retry sign-in or use the demo.');
    if(auth)window.history.replaceState(null,'',window.location.pathname);
    connectWorkspace(c.signal,n=>{if(!c.signal.aborted)setAttempt(n);})
      .then(({session,capabilities})=>{if(!c.signal.aborted){setSession(session);setCaps(capabilities);}})
      .catch(()=>{if(!c.signal.aborted){setCaps(null);setConnectionError('Could not connect to the workspace. Retry the connection; no sign-in method has been assumed unavailable.');}})
      .finally(()=>{if(!c.signal.aborted)setLoading(false);});
    return ()=>c.abort();
  },[retry]);
  async function signIn(){
    if(mutation.current)return;mutation.current=true;setBusy(true);setError('');
    try{
      let s:Session|null;
      try{s=await enterDemo();}
      catch(e){
        // Never repeat an uncertain POST. First check whether the server established a session.
        if(e instanceof AuthHttpError&&e.status<500)throw e;
        s=await getSession(AbortSignal.timeout(12000));if(!s)throw e;
      }
      window.history.replaceState(null,'','/overview');setSession(s);
    }catch(e){setError(e instanceof AuthHttpError&&e.status===429?'Demo capacity is temporarily limited. Please wait a minute and try again.':'Demo sign-in could not be confirmed. Please retry.');}
    finally{mutation.current=false;setBusy(false);}
  }
  async function signOut(){
    if(mutation.current)return;mutation.current=true;setBusy(true);setError('');
    try{
      try{await logout();}
      catch(e){if(await getSession(AbortSignal.timeout(12000)))throw e;}
      setSession(null);window.history.replaceState(null,'','/login');
    }catch{setError('Logout could not be confirmed. Please retry.');}
    finally{mutation.current=false;setBusy(false);}
  }
  if(!session)return <main className="login-shell">
    <section className="login-intro"><div className="wordmark">RecruitFlow<span>C2C / OPERATIONS</span></div><div><p className="eyebrow">Recruitment workspace</p><h1>Recruitment workflows, with evidence at every step.</h1><p className="muted">Discover, review and prepare authorized outreach in one accountable workspace.</p></div><p className="muted">Synthetic assessment workspace. No external email delivery.</p></section>
    <section className="login-content"><div className="panel login-panel"><p className="eyebrow">Workspace access</p><h2>Sign in to your workspace</h2><p className="muted">Use an approved identity or enter an isolated synthetic assessment workspace.</p>
      {error&&<p className="auth-error" role="alert">{error}</p>}
      {connectionError&&<p className="auth-error" role="alert">{connectionError}</p>}
      {loading?<div aria-live="polite" aria-atomic="true" className="workspace-connect" role="status"><strong>{attempt===1?'Checking session…':'Starting the workspace…'}</strong><p className="muted">{attempt===1?'Connecting securely to RecruitFlow.':'The free hosting service can take up to two minutes to wake. We will reconnect automatically.'}</p></div>:<>
        {caps?.demoLogin&&<button onClick={signIn} disabled={busy}>{busy?'Opening workspace…':'Enter demo'}</button>}
        {caps?.linkedinLogin?<a className="secondary-action" href="/oauth2/authorization/linkedin">Sign in with LinkedIn</a>:caps&&<p className="muted">LinkedIn sign-in is not configured.</p>}
        {!caps&&<button onClick={()=>setRetry(n=>n+1)}>Retry connection</button>}
        {caps&&!caps.demoLogin&&!caps.linkedinLogin&&<p role="status">No sign-in method is enabled. Contact the workspace administrator.</p>}
      </>}
      <p className="muted">Sign-in does not provide access to LinkedIn post search. Demo uses synthetic records only.</p></div></section>
  </main>;
  return <Suspense fallback={<main className="state-box" role="status">Loading workspace…</main>}><WorkspaceShell key={session.workspaceId} session={session} capabilities={caps} busy={busy} error={error} onLogout={signOut} onSessionExpired={()=>{setSession(null);setError('Session expired. Please sign in again.');window.history.replaceState(null,'','/login');}}/></Suspense>;
}
