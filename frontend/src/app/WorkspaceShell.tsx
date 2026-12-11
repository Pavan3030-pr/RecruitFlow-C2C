import {lazy,Suspense,useCallback,useEffect,useRef,useState} from 'react';
import type {MouseEvent,ReactNode} from 'react';
import type {Session,Capabilities} from '../lib/api/auth';
import {request} from '../lib/api/client';
import {fetchHealth,type HealthStatus} from '../lib/api/health';
import {routes,resolveRoute} from './routes';
import {Panel,State,Pill} from '../components/WorkspaceComponents';
const Dashboard=lazy(()=>import('../features/dashboard/Dashboard'));
const ContactsWorkspace=lazy(()=>import('../features/contacts/ContactsWorkspace'));
const OutreachWorkspace=lazy(()=>import('../features/outreach/OutreachWorkspace'));
const CandidateWorkspace=lazy(()=>import('../features/operations/CandidateWorkspace'));
const TemplateWorkspace=lazy(()=>import('../features/operations/TemplateWorkspace'));
const ActivityWorkspace=lazy(()=>import('../features/operations/ActivityWorkspace'));
const DiscoveryWorkspace=lazy(()=>import('../features/discovery/DiscoveryWorkspace'));
const JobDetail=lazy(()=>import('../features/discovery/JobDetail'));
import {jobIdFromPath} from '../features/discovery/model';
type Props={session:Session;capabilities:Capabilities|null;busy:boolean;error:string;onLogout:()=>void;onSessionExpired:()=>void};
const icons:Record<string,ReactNode>={
 overview:<><rect x="3" y="3" width="7" height="7" rx="1"/><rect x="14" y="3" width="7" height="7" rx="1"/><rect x="3" y="14" width="7" height="7" rx="1"/><rect x="14" y="14" width="7" height="7" rx="1"/></>,
 jobs:<><circle cx="10" cy="10" r="6"/><path d="m15 15 6 6"/></>,
 contacts:<><circle cx="12" cy="8" r="4"/><path d="M4 21v-2a8 8 0 0 1 16 0v2"/></>,
 outreach:<><rect x="3" y="5" width="18" height="14" rx="2"/><path d="m3 7 9 6 9-6"/></>,
 templates:<><rect x="5" y="3" width="14" height="18" rx="2"/><path d="M8 8h8M8 12h8M8 16h5"/></>,
 candidates:<><rect x="3" y="4" width="18" height="16" rx="2"/><circle cx="8" cy="10" r="2"/><path d="M5 16h6M14 9h4M14 13h4"/></>,
 activity:<path d="M3 12h4l3-7 4 14 3-7h4"/>,
 settings:<><circle cx="12" cy="12" r="3"/><path d="M12 3v3m0 12v3M3 12h3m12 0h3M5.6 5.6l2.1 2.1m8.6 8.6 2.1 2.1m0-12.8-2.1 2.1m-8.6 8.6-2.1 2.1"/></>
};
function Icon({name}:{name:string}){return <svg className="nav-icon" viewBox="0 0 24 24" aria-hidden="true">{icons[name]}</svg>}
function Connection(){
 const [status,setStatus]=useState<HealthStatus|'CHECKING'>('CHECKING'),[retry,setRetry]=useState(0);
 useEffect(()=>{let active=true;const c=new AbortController();const timer=window.setTimeout(()=>c.abort(),5000);
 fetchHealth(c.signal).then(s=>{if(active)setStatus(s)}).catch(()=>{if(active)setStatus('UNAVAILABLE')}).finally(()=>window.clearTimeout(timer));
 return()=>{active=false;c.abort();window.clearTimeout(timer)}},[retry]);
 return <Panel title="Backend connectivity" action={<Pill value={status==='UP'?'API REACHABLE':status==='CHECKING'?'PENDING':'FAILED'}/>}>
 <p className="muted" role="status">{status==='UP'?'The backend health endpoint is reachable.':status==='CHECKING'?'Checking connection…':'Backend unavailable. Check deployment configuration.'}</p>
 <p className="small">Liveness does not establish external provider access.</p><button className="secondary-action" disabled={status==='CHECKING'} onClick={()=>{setStatus('CHECKING');setRetry(n=>n+1)}}>Check connection</button>
 </Panel>
}
function GmailConnectivity(){
 const [view,setView]=useState<{recipient:string;state:string;replyObserved:boolean;followupState:string|null;optedOut:boolean;followupDue:boolean}|null>(null),[busy,setBusy]=useState(false),[approved,setApproved]=useState(false),[notice,setNotice]=useState('');
 async function call(action:''|'send'|'sync'|'follow-up'|'opt-out'){
  if(busy)return;setBusy(true);setNotice('');
  try{setView(await request<{recipient:string;state:string;replyObserved:boolean;followupState:string|null;optedOut:boolean;followupDue:boolean}>('/api/v1/integrations/gmail-test'+(action?'/'+action:''),action?{method:'POST',signal:AbortSignal.timeout(30000),body:action==='send'||action==='follow-up'?{recipient:view?.recipient,confirmation:action==='send'?'SEND TEST':'SEND FOLLOWUP TEST'}:undefined}:{}));setApproved(false);}
  catch{setNotice('Gmail test unavailable or request not confirmed. Do not retry sending an uncertain message.');}
  finally{setBusy(false);}
 }
 return <Panel title="Authorized Gmail connectivity test"><p className="small">Only a pre-approved test mailbox. No recruiter delivery, bulk sending or mailbox-wide reading.</p><button type="button" className="secondary-action" disabled={busy} onClick={()=>void call('')}>Check Gmail test configuration</button>{view&&<><p>Test recipient: {view.recipient}</p><Pill value={view.state}/>{view.state==='READY'&&<><label className="check-field"><input type="checkbox" checked={approved} onChange={e=>setApproved(e.target.checked)}/>I approve one real test email to this consenting mailbox.</label><button disabled={!approved||busy} onClick={()=>void call('send')}>Send one test email</button></>}{view.state==='PROVIDER_ACCEPTED'&&<><p>Provider accepted the message; delivery is not guaranteed. Reply observed: {view.replyObserved?'Yes':'Not yet'}</p><button disabled={busy} onClick={()=>void call('sync')}>Check test thread for reply</button><p className="small">Follow-up: {view.followupState??(view.optedOut?'Opted out':view.replyObserved?'Reply received':view.followupDue?'Due for review':'Waiting for seven days')}</p><button className="secondary-action" disabled={busy||view.optedOut} onClick={()=>void call('opt-out')}>Block test follow-up</button>{view.followupDue&&<><label className="check-field"><input type="checkbox" checked={approved} onChange={e=>setApproved(e.target.checked)}/>I approve one test follow-up to the same consenting mailbox.</label><button disabled={!approved||busy} onClick={()=>void call('follow-up')}>Send one threaded test follow-up</button></>}</>}{view.state==='CLAIMED'||view.state==='UNKNOWN'?<p className="small">Outcome uncertain. Automatic resend is blocked.</p>:null}</>}{notice&&<p role="status">{notice}</p>}</Panel>
}
function AiConnectivity(){
 const [result,setResult]=useState<{configured:boolean;state:string;skills:string[]}|null>(null),[busy,setBusy]=useState(false),[error,setError]=useState('');
 async function check(){if(busy)return;setBusy(true);setError('');try{setResult(await request<{configured:boolean;state:string;skills:string[]}>('/api/v1/integrations/ai-test/check',{method:'POST',signal:AbortSignal.timeout(40000)}));}catch{setError('Free model unavailable or response failed evidence validation. No paid fallback.');}finally{setBusy(false);}}
 return <Panel title="Free AI provider test"><p className="small">Send only three synthetic skill names to the configured free model. No candidate or contact data leaves the workspace.</p><button type="button" disabled={busy} onClick={()=>void check()}>{busy?'Checking free model…':'Verify free AI model'}</button>{result&&<p role="status">Provider result: {result.state} · {result.skills.join(', ')}</p>}{error&&<p role="status">{error}</p>}</Panel>
}
function Settings({session,capabilities}:{session:Session;capabilities:Capabilities|null}){
 const values=[['LinkedIn sign-in',capabilities?.linkedinLogin],['LinkedIn post search',capabilities?.linkedinPostSearch],['External email delivery',capabilities?.externalEmailDelivery],['Demo access',capabilities?.demoLogin]] as const;
 return <div className="settings-grid"><Panel title="Integration capabilities">{values.map(([name,value])=><div className="setting-row" key={name}><p>{name}</p><Pill value={value===undefined?'UNKNOWN':value?'ENABLED':'NOT CONFIGURED'}/></div>)}<p className="small">Sign-in permission does not grant post-search permission. Simulated submissions are not real email.</p></Panel><Panel title="Workspace access"><p className="account-name">{session.displayName}</p><div className="setting-row"><p>Role</p><Pill value={session.role}/></div><div className="setting-row"><p>Mode</p><Pill value={session.workspaceMode}/></div><p className="small">Authentication is managed by the server. No credentials are stored in browser storage.</p></Panel><Connection/>{session.workspaceMode==='AUTHORIZED_TEST'&&session.role==='OWNER'&&<><GmailConnectivity/><AiConnectivity/></>}</div>
}
export default function WorkspaceShell({session,capabilities,busy,error,onLogout,onSessionExpired}:Props){
 const [path,setPath]=useState(window.location.pathname),[menu,setMenu]=useState(false);
 const heading=useRef<HTMLHeadingElement>(null),menuButton=useRef<HTMLButtonElement>(null);
 const route=resolveRoute(path);const jobId=jobIdFromPath(path);
 useEffect(()=>{const pop=()=>{setPath(window.location.pathname);setMenu(false)};window.addEventListener('popstate',pop);return()=>window.removeEventListener('popstate',pop)},[]);
 useEffect(()=>{if(path==='/'||path==='/login'){window.history.replaceState(null,'','/overview');setPath('/overview')}},[path]);
 useEffect(()=>{document.title=(route?.label??'Page not found')+' · RecruitFlow C2C';heading.current?.focus({preventScroll:true})},[route,path]);
 useEffect(()=>{if(!menu)return;const escape=(e:KeyboardEvent)=>{if(e.key==='Escape'){setMenu(false);menuButton.current?.focus()}};window.addEventListener('keydown',escape);return()=>window.removeEventListener('keydown',escape)},[menu]);
 const expireRef=useRef(onSessionExpired);useEffect(()=>{expireRef.current=onSessionExpired},[onSessionExpired]);
 const expired=useCallback(()=>expireRef.current(),[]);
 function navigate(e:MouseEvent<HTMLAnchorElement>,target:string){if(e.button!==0||e.ctrlKey||e.metaKey||e.shiftKey||e.altKey)return;e.preventDefault();if(path!==target){window.history.pushState(null,'',target);setPath(target);window.scrollTo(0,0)}setMenu(false)}
 function link(target:string,label:string,primary=false){return <a className={primary?'action-link':'secondary-action'} href={target} onClick={e=>navigate(e,target)}>{label}</a>}
 return <div className="app-shell"><a href="#workspace-main" className="skip-link">Skip to main content</a>
  <header className="mobile-top"><div className="wordmark">RecruitFlow<span>C2C / OPERATIONS</span></div><button ref={menuButton} className="secondary-action" aria-controls="workspace-navigation" aria-expanded={menu} onClick={()=>setMenu(v=>!v)}>{menu?'Close menu':'Menu'}</button></header>
  <aside id="workspace-navigation" className={'app-sidebar'+(menu?' open':'')}><div className="wordmark">RecruitFlow<span>C2C / OPERATIONS</span></div>
  <nav aria-label="Workspace navigation"><p className="nav-label">Workspace</p><div className="nav-list">{routes.map(r=><a key={r.path} className="nav-link" href={r.path} aria-current={route?.path===r.path?'page':undefined} onClick={e=>navigate(e,r.path)}><Icon name={r.icon}/>{r.label}</a>)}</div></nav>
  <div className="app-account"><p className="account-name">{session.displayName}</p><p className="small">{session.role} · {session.workspaceMode==='DEMO'?'Assessment workspace':'Authorized test'}</p><button className="secondary-action" disabled={busy} onClick={onLogout}>{busy?'Signing out…':'Sign out'}</button></div></aside>
  <main id="workspace-main" className="app-content" tabIndex={-1}><header className="page-head"><div><h1 ref={heading} tabIndex={-1}>{jobId?'Opportunity review':route?.label??'Page not found'}</h1><p className="muted">{route?.description??'This workspace route does not exist.'}</p></div><div className="mode"><strong>{session.workspaceMode==='DEMO'?'DEMO WORKSPACE':'AUTHORIZED TEST'}</strong><span>{session.workspaceMode==='DEMO'?'Synthetic records · No real outreach':'External delivery not configured'}</span></div></header>
  {error&&<p className="auth-error" role="alert">{error}</p>}
  <div className="page-body"><Suspense fallback={<p role="status" className="state-box">Loading workspace…</p>}>{!route?<State title="Return to your workspace" action={link('/overview','Go to overview',true)}/>:route.path==='/overview'?<Dashboard session={session} capabilities={capabilities} onExpired={expired} link={link}/>:route.path==='/jobs'?(jobId?<JobDetail key={jobId} id={jobId} session={session} onExpired={expired} link={link}/>:<DiscoveryWorkspace session={session} capabilities={capabilities} onExpired={expired} link={link}/>):route.path==='/contacts'?<ContactsWorkspace session={session} onExpired={expired} link={link}/>:route.path==='/outreach'?<OutreachWorkspace session={session} onExpired={expired} link={link}/>:route.path==='/candidates'?<CandidateWorkspace session={session} onExpired={expired} link={link}/>:route.path==='/templates'?<TemplateWorkspace session={session} onExpired={expired}/>:route.path==='/activity'?<ActivityWorkspace onExpired={expired} link={link}/>:<Settings session={session} capabilities={capabilities}/>}</Suspense></div>
  </main></div>
}
