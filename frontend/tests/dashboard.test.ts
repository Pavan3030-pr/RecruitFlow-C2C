import {test} from 'node:test';
import assert from 'node:assert/strict';
import {barPercent,latestRunFunnel,formatDate,type DashboardSummary} from '../src/features/dashboard/model.ts';
test('safe bars and empty dashboard',()=>{
 assert.equal(barPercent(0,0),0);assert.equal(barPercent(3,12),25);assert.equal(barPercent(5,2),100);assert.equal(barPercent(-1,4),0);
 assert.equal(barPercent(NaN,4),0);
 const data:DashboardSummary={mode:'DEMO',asOf:'2026-12-11T04:00:00Z',jobs:{total:0,eligible:0,review:0,rejected:0,pending:0},contacts:{pending:0,approved:0,rejected:0,blocked:0,suppressed:0},messages:{simulated:0,initial:0,followup:0},recentRuns:[],reviewQueue:[]};
 assert.deepEqual(latestRunFunnel(data),[]);
 data.recentRuns.push({id:'1',keyword:'Java',source:'DEMO',status:'COMPLETED',startedAt:data.asOf,processed:10,eligible:2,review:1,rejected:7,pending:0});
 assert.deepEqual(latestRunFunnel(data).map(x=>x.percent),[100,20,10,70,0]);
 assert.equal(formatDate('invalid'),'Unavailable');
});
