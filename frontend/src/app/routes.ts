import {jobIdFromPath} from '../features/discovery/model.ts';
export const routes=[
  {path:'/overview',label:'Overview',description:'Monitor discovery, review and simulated outreach.',icon:'overview'},
  {path:'/jobs',label:'Job discovery',description:'Browse discovered jobs and their eligibility evidence.',icon:'jobs'},
  {path:'/contacts',label:'Contacts',description:'Inspect source-linked application contacts.',icon:'contacts'},
  {path:'/outreach',label:'Outreach',description:'Review simulated submission history.',icon:'outreach'},
  {path:'/templates',label:'Templates',description:'View versioned email templates.',icon:'templates'},
  {path:'/candidates',label:'Candidates',description:'View synthetic candidate profiles and consent.',icon:'candidates'},
  {path:'/activity',label:'Activity',description:'Review recorded simulated outreach attempts.',icon:'activity'},
  {path:'/settings',label:'Settings',description:'Inspect integration capabilities and workspace access.',icon:'settings'},
] as const;
export type Route=typeof routes[number];
export function resolveRoute(path:string):Route|undefined{
  const normalized=path.replace(/\/+$/,'')||'/';
  return routes.find(r=>r.path===(normalized==='/'||normalized==='/login'?'/overview':jobIdFromPath(normalized)?'/jobs':normalized));
}
