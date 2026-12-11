import { lazy,Suspense,useEffect,useState } from 'react';
const WorkspaceShell=lazy(()=>import('./WorkspaceShell'));
import { getCapabilities,getSession,enterDemo,logout,type Capabilities,type Session } from '../lib/api/auth';

export default function App(){
  const [session,setSession]=useState<Session|null>(null);
  const [caps,setCaps]=useState<Capabilities|null>(null);
  const [loading,setLoading]=useState(true);
  const [busy,setBusy]=useState(false);
  const [error,setError]=useState('');
  useEffect(()=>{
    const c=new AbortController(); let active=true;
    const timer=window.setTimeout(()=>c.abort(),8000);
    Promise.all([getSession(c.signal),getCapabilities(c.signal)]).then(([s,p])=>{if(active){setSession(s);setCaps(p);}})
      .catch(()=>{if(active)setError('Workspace unavailable. Check the backend and retry.');})
      .finally(()=>{if(active)setLoading(false);window.clearTimeout(timer);});
    const auth=new URLSearchParams(window.location.search).get('auth');
    if(auth==='denied')setError('LinkedIn sign-in was denied or this account is not authorized.');
    if(auth)window.history.replaceState(null,'',window.location.pathname);
    return ()=>{active=false;c.abort();window.clearTimeout(timer);};
  },[]);
  async function signIn(){setBusy(true);setError('');try{const s=await enterDemo();window.history.replaceState(null,'','/overview');setSession(s);}catch{setError('Could not start a demo session. Please retry.');}finally{setBusy(false);}}
  async function signOut(){setBusy(true);setError('');try{await logout();setSession(null);window.history.replaceState(null,'','/login');}catch{setError('Logout could not be confirmed. Please retry.');}finally{setBusy(false);}}
  if(!session)return <main className="login-shell">
    <section className="login-intro"><div className="wordmark">RecruitFlow<span>C2C / OPERATIONS</span></div><div><p className="eyebrow">Recruitment workspace</p><h1>Recruitment workflows, with evidence at every step.</h1><p className="muted">Discover, review and prepare authorized outreach in one accountable workspace.</p></div><p className="muted">Synthetic assessment workspace. No external email delivery.</p></section>
    <section className="login-content"><div className="panel login-panel"><p className="eyebrow">Workspace access</p><h2>Sign in to your workspace</h2><p className="muted">Use an approved identity or enter an isolated synthetic assessment workspace.</p>
      {error&&<p className="auth-error" role="alert">{error}</p>}
      {loading?<p role="status">Checking session…</p>:<>
        {caps?.demoLogin&&<button onClick={signIn} disabled={busy}>{busy?'Opening workspace…':'Enter demo'}</button>}
        {caps?.linkedinLogin?<a className="secondary-action" href="/oauth2/authorization/linkedin">Sign in with LinkedIn</a>:<p className="muted">LinkedIn sign-in is not configured.</p>}
        {!caps&&<button onClick={()=>window.location.reload()}>Retry connection</button>}
        {caps&&!caps.demoLogin&&!caps.linkedinLogin&&<p role="status">No sign-in method is enabled. Contact the workspace administrator.</p>}
      </>}
      <p className="muted">Sign-in does not provide access to LinkedIn post search. Demo uses synthetic records only.</p></div></section>
  </main>;
  return <Suspense fallback={<main className="state-box" role="status">Loading workspace…</main>}><WorkspaceShell key={session.workspaceId} session={session} capabilities={caps} busy={busy} error={error} onLogout={signOut} onSessionExpired={()=>{setSession(null);setError('Session expired. Please sign in again.');window.history.replaceState(null,'','/login');}}/></Suspense>;
}
