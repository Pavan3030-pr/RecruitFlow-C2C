import type {ReactNode} from 'react';
export function Panel({title,action,children}:{title:string;action?:ReactNode;children:ReactNode}){
 return <section className="panel"><div className="section-head"><h2 className="section-title">{title}</h2>{action}</div>{children}</section>;
}
export function State({title,description,action,loading=false,error=false}:{title:string;description?:string;action?:ReactNode;loading?:boolean;error?:boolean}){
 return <div className="state-box" role={error?'alert':loading?'status':undefined}><h3>{title}</h3>{description&&<p className="muted">{description}</p>}{action}</div>;
}
export function Pill({value}:{value:string}){
 const tone=['REJECTED','BLOCKED','SUPPRESSED','REVOKED','FAILED'].includes(value)?'error':['PENDING','REVIEW','UNKNOWN','NOT CONFIGURED'].includes(value)?'review':'';
 return <span className={'state-pill '+tone}>{value.replaceAll('_',' ')}</span>;
}
export function DataTable({caption,columns,rows}:{caption:string;columns:string[];rows:{id:string;cells:ReactNode[]}[]}){
 return <div className="data-table-wrap" role="region" tabIndex={0} aria-label={caption+' table scroll region'}><table className="data-table"><caption>{caption}</caption><thead><tr>{columns.map(c=><th scope="col" key={c}>{c}</th>)}</tr></thead><tbody>{rows.map(r=><tr key={r.id}>{r.cells.map((c,i)=><td key={i}>{c}</td>)}</tr>)}</tbody></table></div>;
}
