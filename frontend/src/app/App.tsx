import { useEffect,useState } from 'react';
import StatusPanel from '../components/StatusPanel';
import { fetchHealth,type HealthStatus } from '../lib/api/health';
import { getCapabilities,getSession,enterDemo,logout,type Capabilities,type Session } from '../lib/api/auth';

export default function App(){
  const [session,setSession]=useState<Session|null>(null);
  const [caps,setCaps]=useState<Capabilities|null>(null);
  const [loading,setLoading]=useState(true);
  const [busy,setBusy]=useState(false);
  const [error,setError]=useState('');
  const [attempt,setAttempt]=useState(0);
  const [status,setStatus]=useState<HealthStatus|'CHECKING'>('CHECKING');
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
  useEffect(()=>{
    const c=new AbortController();let active=true;
    const timer=window.setTimeout(()=>c.abort(),5000);
    fetchHealth(c.signal).then(v=>{if(active)setStatus(v);}).catch(()=>{if(active)setStatus('UNAVAILABLE');}).finally(()=>window.clearTimeout(timer));
    return ()=>{active=false;c.abort();window.clearTimeout(timer);};
  },[attempt]);
  async function signIn(){setBusy(true);setError('');try{setSession(await enterDemo());}catch{setError('Could not start a demo session. Please retry.');}finally{setBusy(false);}}
  async function signOut(){setBusy(true);setError('');try{await logout();setSession(null);}catch{setError('Logout could not be confirmed. Please retry.');}finally{setBusy(false);}}
  if(!session)return <main className="login-shell">
    <section className="login-intro"><div className="wordmark">RecruitFlow<span>C2C / OPERATIONS</span></div><div><p className="eyebrow">Recruitment workspace</p><h1>Recruitment workflows, with evidence at every step.</h1><p className="muted">Discover, review and prepare authorized outreach in one accountable workspace.</p></div><p className="muted">No recruiter data or external email delivery in this milestone.</p></section>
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
  return <div className="shell"><aside className="sidebar" aria-label="Workspace identity"><div className="wordmark">RecruitFlow<span>C2C / OPERATIONS</span></div><div className="sidebar-note">{session.displayName}<br/><span>{session.role} · {session.workspaceMode}</span></div><button className="secondary-action" onClick={signOut} disabled={busy}>Sign out</button></aside>
    <main className="workspace"><header><p className="eyebrow">Recruitment operations</p><h1>Welcome, {session.displayName}</h1><p className="muted">Your authenticated workspace is ready.</p></header>
    <div className="mode">{session.workspaceMode==='DEMO'?'DEMO WORKSPACE':'AUTHORIZED TEST'}<span>No live recruiter data or email delivery</span></div>
    {error&&<p className="auth-error" role="alert">{error}</p>}
    <StatusPanel status={status} onRefresh={()=>{setStatus('CHECKING');setAttempt(n=>n+1);}}/>
    <section className="panel"><h2>Session security</h2><p className="muted">Server-managed session with CSRF protection. Discovery and outreach will be enabled in later milestones.</p></section></main></div>;
}
