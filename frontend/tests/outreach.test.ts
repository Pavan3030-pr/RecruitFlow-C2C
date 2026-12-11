import {test} from 'node:test';
import assert from 'node:assert/strict';
import {canSubmit,confirmation,submitKey,dirty,validMessage,eligibleCandidate,pagePath,type Draft,type Candidate} from '../src/features/outreach/model.ts';
const d={id:'12345678-1234-1234-1234-123456789abc',revision:2,contentHash:'hash',recipient:'recruiting@example.invalid',subject:'Synthetic',body:'Demo only',state:'APPROVED'} as Draft;
test('exact revision and separate confirmation gate submission',()=>{
 assert.equal(canSubmit(d,d.subject,d.body,true,true),true);
 assert.equal(canSubmit(d,d.subject,'edited',true,true),false);
 assert.equal(canSubmit(d,d.subject,d.body,false,true),false);
 assert.equal(canSubmit(d,d.subject,d.body,true,false),false);
 assert.equal(canSubmit({...d,state:'DRAFT'},d.subject,d.body,true,true),false);
 assert.equal(canSubmit({...d,recipient:'real@example.com'},d.subject,d.body,true,true),false);
 assert.equal(dirty(d,d.subject,d.body),false);
 assert.deepEqual(confirmation(d),{revision:2,contentHash:'hash'});
 assert.equal(submitKey(d),submitKey({...d}));
 assert.notEqual(submitKey(d),submitKey({...d,revision:3}));
});
test('message and consent validation',()=>{
 assert.equal(validMessage('Subject','Body'),true);
 assert.equal(validMessage('A\r\nBcc: x','Body'),false);
 assert.equal(validMessage('Subject','{{missing}}'),false);
 assert.equal(eligibleCandidate({synthetic:true,consentState:'GRANTED'} as Candidate),true);
 assert.equal(eligibleCandidate({synthetic:false,consentState:'GRANTED'} as Candidate),false);
 assert.equal(new URL(pagePath('/api/v1/drafts','abc+=='),'https://example.invalid').searchParams.get('cursor'),'abc+==');
});
