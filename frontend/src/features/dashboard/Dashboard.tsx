import {csv,downloadFile,reportHtml} from '../../lib/exports';
import {useEffect,useState} from 'react';
import type {ReactNode} from 'react';
import type {Session,Capabilities} from '../../lib/api/auth';
import {ApiError,request} from '../../lib/api/client';
import {Panel,State,Pill,DataTable} from '../../components/WorkspaceComponents';
import {latestRunFunnel,formatDate,type DashboardSummary} from './model';
type Props={session:Session;capabilities:Capabilities|null;onExpired:()=>void;link:(target:string,label:string,primary?:boolean)=>ReactNode};
function Metric({label,value,note}:{label:string;value:number;note:string}){
 return <section className="metric-card"><p className="metric-label">{label}</p><div className="metric-value">{value.toLocaleString()}</div><p className="small">{note}</p></section>;
}
export default function Dashboard({session,capabilities,onExpired,link}:Props){
 const [data,setData]=useState<DashboardSummary|null>(null),[busy,setBusy]=useState(true),[error,setError]=useState(''),[refresh,setRefresh]=useState(0);
 useEffect(()=>{
   let active=true;let current:AbortController|undefined;let pending=false;
   async function load(){
     if(!active||pending||document.visibilityState==='hidden')return;
     pending=true;current=new AbortController();const c=current;const timeout=window.setTimeout(()=>c.abort(),12000);
     setBusy(true);setError('');
     try{
       const next=await request<DashboardSummary>('/api/v1/analytics/summary',{signal:c.signal});
       if(next.mode!==session.workspaceMode||!next.jobs||!next.contacts||!next.messages||!Array.isArray(next.recentRuns)||!Array.isArray(next.reviewQueue))throw new Error('Invalid metrics');
       if(active)setData(next);
     }catch(e){
       if(active){if(e instanceof ApiError&&e.status===401)onExpired();else setError(e instanceof ApiError?e.message:'Could not refresh dashboard. Retry when connected.');}
     }finally{window.clearTimeout(timeout);pending=false;if(active)setBusy(false);}
   }
   void load();
   const timer=window.setInterval(()=>void load(),30000);
   const visible=()=>{if(document.visibilityState==='visible')void load();};
   document.addEventListener('visibilitychange',visible);
   return()=>{active=false;current?.abort();window.clearInterval(timer);document.removeEventListener('visibilitychange',visible)};
 },[refresh,session.workspaceMode,onExpired]);
 const retry=()=>setRefresh(n=>n+1);
 function exportReport(format:'csv'|'html'){
  if(!data)return;
  const sections=[
   {heading:'Current jobs',headers:['Metric','Count'],rows:Object.entries(data.jobs)},
   {heading:'Contact associations',headers:['Metric','Count'],rows:Object.entries(data.contacts)},
   {heading:'Local outreach simulations',headers:['Metric','Count'],rows:Object.entries(data.messages)},
   {heading:'Latest 10 discovery runs',headers:['Keyword','Source','Status','Started UTC','Processed','Eligible','Review','Rejected','Pending'],rows:data.recentRuns.map(r=>[r.keyword,r.source,r.status,r.startedAt,r.processed,r.eligible,r.review,r.rejected,r.pending])}
  ];
  if(format==='html')downloadFile(reportHtml('Workspace analytics',data.mode,data.asOf,sections),'text/html;charset=utf-8','recruitflow-analytics.html');
  else downloadFile(csv([['Mode',data.mode],['Snapshot UTC',data.asOf],...sections.flatMap(s=>[[s.heading],s.headers,...s.rows,[]])]),'text/csv;charset=utf-8','recruitflow-analytics.csv');
 }
 return <>
  <div className="dashboard-toolbar"><p className="small" role="status">{busy?'Refreshing workspace metrics…':data?'Last updated '+formatDate(data.asOf):'No metrics loaded'} · Refreshes every 30 seconds while visible</p><button className="secondary-action" disabled={busy} onClick={retry}>Refresh dashboard</button></div>
  {error&&<State title={error} description={data?'Previously loaded figures are shown below; they may be stale.':'No metrics were available.'} error action={<button onClick={retry}>Retry</button>}/>}
  {!data?(!error&&<State title="Loading dashboard…" loading/>):<>
   <div className="card-actions"><button className="secondary-action" disabled={busy||!!error} onClick={()=>exportReport('html')}>Download HTML analytics</button><button className="secondary-action" disabled={busy||!!error} onClick={()=>exportReport('csv')}>Download analytics CSV</button></div>
   <div className="metric-grid">
    <Metric label="Posts processed" value={data.recentRuns[0]?.processed??0} note={data.recentRuns.length?'Latest discovery run':'No discovery runs yet'}/>
    <Metric label="Eligible jobs" value={data.jobs.eligible} note="Current · Java / US / C2C"/>
    <Metric label="Pending contact review" value={data.contacts.pending} note="Current eligible associations"/>
    <Metric label="Simulated messages" value={data.messages.simulated} note="All time · No real email delivery"/>
   </div>
   <div className="dashboard-split">
    <Panel title="Latest discovery run" action={link('/jobs','View jobs')}>
     {data.recentRuns.length===0?<State title="No discovery run yet" description="Start discovery when the operational search workspace is available."/>:<>
      <p className="muted">{data.recentRuns[0].keyword} · {data.recentRuns[0].source} · {formatDate(data.recentRuns[0].startedAt)}</p>
      <div aria-label="Latest run decision distribution">{latestRunFunnel(data).map(row=><div className="funnel-row" key={row.label}><span>{row.label}</span><div className="funnel-track" aria-hidden="true"><span style={{width:row.percent+'%'}}/></div><span className="funnel-value">{row.value}</span></div>)}</div>
      <p className="small">Historical decision counts, not current job availability. Review, rejected and pending are separate outcomes.</p>
     </>}
    </Panel>
    <Panel title="Review queue" action={link('/contacts','View contacts')}>
     {data.reviewQueue.length===0?<State title="No eligible contacts pending review" description="New permitted application contacts will appear after discovery."/>:<ul className="queue-list">{data.reviewQueue.map(row=><li key={row.id}><div><p className="queue-title">{row.name}</p><p className="small">{row.jobTitle}</p></div><Pill value="PENDING"/></li>)}</ul>}
     {data.contacts.pending>data.reviewQueue.length&&<p className="small">Showing {data.reviewQueue.length} of {data.contacts.pending} pending associations.</p>}
     <div className="dashboard-note"><p><strong>Provider access</strong></p><p className="small">LinkedIn search: {capabilities?.linkedinPostSearch?'Enabled':'Not configured'}. External email delivery: {capabilities?.externalEmailDelivery?'Enabled':'Not configured'}.</p>{link('/settings','View settings')}</div>
    </Panel>
   </div>
   <Panel title="Recent discovery runs" action={link('/jobs','Job workspace')}>
    {data.recentRuns.length===0?<State title="No recorded runs" description="This table will show your actual discovery history."/>:<DataTable caption="Latest 10 runs in this workspace" columns={['Keyword','Source','Processed','Eligible','Status','Time']} rows={data.recentRuns.map(r=>({id:r.id,cells:[r.keyword,r.source,r.processed,r.eligible,<Pill value={r.status}/>,formatDate(r.startedAt)]}))}/>}
   </Panel>
   <div className="dashboard-split">
    <Panel title="Current job inventory"><div className="setting-row"><p>Unique jobs</p><strong>{data.jobs.total}</strong></div><div className="setting-row"><p>Needs review</p><strong>{data.jobs.review}</strong></div><div className="setting-row"><p>Rejected / expired</p><strong>{data.jobs.rejected}</strong></div><div className="setting-row"><p>Unclassified</p><strong>{data.jobs.pending}</strong></div></Panel>
    <Panel title="Outreach controls" action={link('/outreach','View outreach')}><div className="setting-row"><p>Approved contact associations</p><strong>{data.contacts.approved}</strong></div><div className="setting-row"><p>Suppressed associations</p><strong>{data.contacts.suppressed}</strong></div><div className="setting-row"><p>Initial simulations</p><strong>{data.messages.initial}</strong></div><div className="setting-row"><p>Follow-up simulations</p><strong>{data.messages.followup}</strong></div></Panel>
   </div>
  </>}
 </>;
}
