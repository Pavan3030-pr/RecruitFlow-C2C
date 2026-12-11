import {useCallback,useEffect,useRef,useState} from 'react';
import type {MouseEvent,ReactNode} from 'react';
import type {Session,Capabilities} from '../lib/api/auth';
import {fetchHealth,type HealthStatus} from '../lib/api/health';
import {ApiError,request,type Page} from '../lib/api/client';
import {routes,resolveRoute,type Route} from './routes';
import {Panel,State,Pill,DataTable} from '../components/WorkspaceComponents';
import Dashboard from '../features/dashboard/Dashboard';
import ContactsWorkspace from '../features/contacts/ContactsWorkspace';
import OutreachWorkspace from '../features/outreach/OutreachWorkspace';
import DiscoveryWorkspace from '../features/discovery/DiscoveryWorkspace';
import JobDetail from '../features/discovery/JobDetail';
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
type Item={id:string;[key:string]:unknown};
function str(value:unknown){return typeof value==='string'?value:typeof value==='number'?String(value):'—'}
const previews:Record<string,{path:string;title:string;columns:string[];fields:string[];statuses:string[];empty:string;note:string;array?:boolean}>={
 '/jobs':{path:'/api/v1/jobs?limit=25',title:'Discovered jobs',columns:['Role','Location','Contract','Decision'],fields:['title','region','contractEvidence','decision'],statuses:['decision'],empty:'No discovered jobs yet.',note:'Search and detailed evidence review arrive in M15.'},
 '/contacts':{path:'/api/v1/contacts?limit=25',title:'Application contacts',columns:['Name','Email','Job','Effective state'],fields:['name','email','jobTitle','effectiveState'],statuses:['effectiveState'],empty:'No source-linked contacts yet.',note:'Contact approval and suppression controls arrive in M16.'},
 '/outreach':{path:'/api/v1/outreach/attempts?limit=25',title:'Submission history',columns:['Attempt','Kind','Mode','State'],fields:['id','kind','mode','state'],statuses:['state'],empty:'No simulated submissions yet.',note:'Draft editing, exact approval and simulated submission controls arrive in M17.'},
 '/templates':{path:'/api/v1/templates',title:'Email templates',columns:['Template','Revision','Subject'],fields:['name','revision','subject'],statuses:[],empty:'No templates in this workspace.',note:'Template management controls arrive in a later workspace milestone.',array:true},
 '/candidates':{path:'/api/v1/candidates?limit=25',title:'Candidate profiles',columns:['Name','Summary','Consent'],fields:['name','summary','consentState'],statuses:['consentState'],empty:'No active candidate profiles.',note:'Candidate and resume editing controls arrive in M18.'},
 '/activity':{path:'/api/v1/outreach/attempts?limit=25',title:'Recorded outreach activity',columns:['Attempt','Kind','State','Recorded at'],fields:['id','kind','state','createdAt'],statuses:['state'],empty:'No outreach activity recorded.',note:'Full audit and analytics views arrive in M18.'}
};
function Preview({route,onExpired}:{route:Route;onExpired:()=>void}){
 const config=previews[route.path];
 const [items,setItems]=useState<Item[]>([]),[loading,setLoading]=useState(true),[error,setError]=useState(''),[retry,setRetry]=useState(0),[next,setNext]=useState<string|null>(null);
 useEffect(()=>{
  const controller=new AbortController();let active=true;const timer=window.setTimeout(()=>controller.abort(),12000);
  setLoading(true);setError('');setItems([]);setNext(null);
  request<Page<Item>|Item[]>(config.path,{signal:controller.signal}).then(data=>{
   if(!active)return;
   if(config.array){if(!Array.isArray(data))throw new Error('Invalid response');setItems(data);}
   else{if(Array.isArray(data)||!Array.isArray(data.items))throw new Error('Invalid response');setItems(data.items);setNext(data.nextCursor);}
  }).catch(e=>{if(!active)return;if(e instanceof ApiError&&e.status===401)onExpired();else setError(e instanceof ApiError?e.message:'Unable to load data. Retry the request.');})
  .finally(()=>{window.clearTimeout(timer);if(active)setLoading(false);});
  return()=>{active=false;controller.abort();window.clearTimeout(timer);};
 },[config,retry,onExpired]);
 return <Panel title={config.title} action={<button className="secondary-action" disabled={loading} onClick={()=>setRetry(n=>n+1)}>Refresh</button>}>
  {loading?<State title="Loading workspace records…" loading/>:error?<State title={error} error action={<button onClick={()=>setRetry(n=>n+1)}>Retry</button>}/>:items.length===0?<State title={config.empty} description="Only actual records from this workspace are shown."/>:<><DataTable caption="Current workspace records" columns={config.columns} rows={items.map(item=>({id:item.id,cells:config.fields.map(field=>config.statuses.includes(field)?<Pill value={str(item[field])}/>:str(item[field]))}))}/><p className="small">{next?'Showing first 25 records; full pagination will be available in the dedicated workspace.':config.array?'Showing returned templates.':'All records returned by this page.'}</p></>}
  <p className="not-ready">{config.note} This is a read-only preview.</p>
 </Panel>
}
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
function Settings({session,capabilities}:{session:Session;capabilities:Capabilities|null}){
 const values=[['LinkedIn sign-in',capabilities?.linkedinLogin],['LinkedIn post search',capabilities?.linkedinPostSearch],['External email delivery',capabilities?.externalEmailDelivery],['Demo access',capabilities?.demoLogin]] as const;
 return <div className="settings-grid"><Panel title="Integration capabilities">{values.map(([name,value])=><div className="setting-row" key={name}><p>{name}</p><Pill value={value===undefined?'UNKNOWN':value?'ENABLED':'NOT CONFIGURED'}/></div>)}<p className="small">Sign-in permission does not grant post-search permission. Simulated submissions are not real email.</p></Panel><Panel title="Workspace access"><p className="account-name">{session.displayName}</p><div className="setting-row"><p>Role</p><Pill value={session.role}/></div><div className="setting-row"><p>Mode</p><Pill value={session.workspaceMode}/></div><p className="small">Authentication is managed by the server. No credentials are stored in browser storage.</p></Panel><Connection/></div>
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
  <main id="workspace-main" className="app-content"><header className="page-head"><div><h1 ref={heading} tabIndex={-1}>{jobId?'Opportunity review':route?.label??'Page not found'}</h1><p className="muted">{route?.description??'This workspace route does not exist.'}</p></div><div className="mode"><strong>{session.workspaceMode==='DEMO'?'DEMO WORKSPACE':'AUTHORIZED TEST'}</strong><span>{session.workspaceMode==='DEMO'?'Synthetic records · No real outreach':'External delivery not configured'}</span></div></header>
  {error&&<p className="auth-error" role="alert">{error}</p>}
  <div className="page-body">{!route?<State title="Return to your workspace" action={link('/overview','Go to overview',true)}/>:route.path==='/overview'?<Dashboard session={session} capabilities={capabilities} onExpired={expired} link={link}/>:route.path==='/jobs'?(jobId?<JobDetail key={jobId} id={jobId} session={session} onExpired={expired} link={link}/>:<DiscoveryWorkspace session={session} capabilities={capabilities} onExpired={expired} link={link}/>):route.path==='/contacts'?<ContactsWorkspace session={session} onExpired={expired} link={link}/>:route.path==='/outreach'?<OutreachWorkspace session={session} onExpired={expired} link={link}/>:route.path==='/settings'?<Settings session={session} capabilities={capabilities}/>:<Preview key={route.path} route={route} onExpired={expired}/>}</div>
  </main></div>
}
