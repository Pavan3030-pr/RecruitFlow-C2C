export const keywords=['Java Developer','C2C','Bench','Sales','W2','Full-Time','Hotlist'] as const;
export const decisions=['','ELIGIBLE','REVIEW','REJECTED','PENDING'] as const;
export type Decision=typeof decisions[number];
export type Job={id:string;source:string;externalId:string;sourceUrl:string|null;title:string;description:string;publishedAt:string|null;country:string|null;region:string|null;contractEvidence:string;decision:string;sourceMode:string;reasons:string[];evaluatedAt:string;contactCaptureState:string};
export type JobPage={items:Job[];nextCursor:string|null;asOf:string};
export type Run={id:string;status:string;source:string;clockAt:string;counts:Record<string,number>;errorCode:string|null};
export type Contact={associationId:string;jobId:string;contactId:string;email:string;name:string;role:string;sourceUrl:string;permitted:boolean;active:boolean;reviewState:string;effectiveState:string;suppressed:boolean;version:number;reviewReason:string|null;jobTitle:string;sourceMode:string;suppressionReason?:string|null};
export const countKeys=['processed','eligible','review','rejected','pending'] as const;
export function jobIdFromPath(path:string):string|null{
 const match=path.match(/^\/jobs\/([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})\/?$/i);return match?.[1]??null;
}
export function jobsPath(keyword:string,decision:Decision,cursor:string|null,limit=25):string{
 const params=new URLSearchParams({limit:String(limit)});
 if(keyword.trim())params.set('keyword',keyword.trim());
 if(decision)params.set('decision',decision);
 if(cursor)params.set('cursor',cursor);
 return '/api/v1/jobs?'+params.toString().replaceAll('.','%2E');
}
export function age(published:string|null,asOf:string):string{
 if(!published)return 'Unknown';
 const elapsed=new Date(asOf).getTime()-new Date(published).getTime();
 if(!Number.isFinite(elapsed))return 'Unknown';
 if(elapsed<0)return 'Future dated';
 const minutes=Math.floor(elapsed/60000);
 return minutes<60?minutes+'m':Math.floor(minutes/60)+'h '+minutes%60+'m';
}
export function safeSource(url:string|null):string|null{
 if(!url)return null;
 try{const u=new URL(url);return u.protocol==='https:'&&!u.username&&!u.password&&u.hostname!=='example.invalid'?u.href:null}catch{return null}
}
export function canApprove(c:Contact,role:string):boolean{return ['OWNER','OPERATOR'].includes(role)&&c.active&&c.permitted&&!c.suppressed&&['PENDING','REJECTED'].includes(c.effectiveState)}
export const reasonLabels:Record<string,string>={WITHIN_24H:'Published within the rolling 24-hour window',STALE:'Publication is older than 24 hours',FUTURE_TIMESTAMP:'Publication date is in the future',INVALID_TIMESTAMP:'Missing or invalid publication timestamp',US_CONFIRMED:'US job location confirmed',NON_US:'Job is outside the United States',LOCATION_UNKNOWN:'Job location not established',LOCATION_CONFLICT:'Conflicting location evidence',JAVA_ROLE:'Java development role identified',ROLE_MISMATCH:'Role does not meet Java development criteria',ROLE_UNKNOWN:'Role evidence is ambiguous',C2C_ACCEPTED:'C2C acceptance evidenced',C2C_UNKNOWN:'C2C acceptance not established',C2C_EXCLUDED:'C2C explicitly excluded',W2_ONLY:'W2-only evidence',FULL_TIME_ONLY:'Full-time-only evidence',BENCH_MARKETING:'Bench marketing rather than hiring',HOTLIST_MARKETING:'Consultant hotlist rather than hiring',SALES_ONLY:'Sales role',CONFLICTING_EVIDENCE:'Conflicting eligibility evidence'};
