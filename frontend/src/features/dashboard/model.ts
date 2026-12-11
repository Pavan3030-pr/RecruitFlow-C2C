export type DashboardSummary={
 mode:'DEMO'|'AUTHORIZED_TEST';asOf:string;
 jobs:{total:number;eligible:number;review:number;rejected:number;pending:number};
 contacts:{pending:number;approved:number;rejected:number;blocked:number;suppressed:number};
 messages:{simulated:number;initial:number;followup:number};
 recentRuns:{id:string;keyword:string;source:string;status:string;startedAt:string;processed:number;eligible:number;review:number;rejected:number;pending:number}[];
 reviewQueue:{id:string;jobId:string;name:string;jobTitle:string}[];
};
export function barPercent(value:number,total:number):number{
 return Number.isFinite(value)&&Number.isFinite(total)&&total>0?Math.min(100,Math.max(0,value/total*100)):0;
}
export function latestRunFunnel(data:DashboardSummary){
 const r=data.recentRuns[0];
 return r?[{label:'Processed',value:r.processed},{label:'Eligible',value:r.eligible},{label:'Review',value:r.review},{label:'Rejected',value:r.rejected},{label:'Pending',value:r.pending}].map(x=>({...x,percent:barPercent(x.value,r.processed)})):[];
}
export function formatDate(value:string):string{
 const date=new Date(value);return Number.isNaN(date.getTime())?'Unavailable':date.toLocaleString(undefined,{dateStyle:'medium',timeStyle:'short'});
}
