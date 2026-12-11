/** All exports use current authenticated data and explicit user download. */
export function csvCell(value:unknown):string{
 let text=String(value??'');
 // Prevent spreadsheet formula execution including leading whitespace.
 if(/^[\s\u0000-\u001f]*[=+\-@]/.test(text)||/^[\t\r\n]/.test(text))text="'"+text;
 return '"'+text.replaceAll('"','""')+'"';
}
export function csv(rows:unknown[][]):string{return '\uFEFF'+rows.map(row=>row.map(csvCell).join(',')).join('\r\n')+'\r\n'}
export function escapeHtml(value:unknown):string{return String(value??'').replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;').replaceAll('"','&quot;').replaceAll("'","&#39;")}
export function downloadFile(content:BlobPart,type:string,filename:string){
 const url=URL.createObjectURL(new Blob([content],{type}));const a=document.createElement('a');a.href=url;a.download=filename;document.body.append(a);a.click();a.remove();window.setTimeout(()=>URL.revokeObjectURL(url),1000);
}
export function reportHtml(title:string,mode:string,asOf:string,sections:{heading:string;headers:string[];rows:unknown[][]}[]):string{
 const e=escapeHtml;
 return '<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><meta http-equiv="Content-Security-Policy" content="default-src \'none\'; style-src \'unsafe-inline\'; base-uri \'none\'; form-action \'none\'"><title>'+e(title)+'</title><style>body{font:16px system-ui,sans-serif;background:#24211e;color:#f5f0e7;margin:0;padding:32px}main{max-width:1100px;margin:auto}h1{font-size:32px}h2{color:#e2c8a5;font-size:21px}section{background:#302b26;padding:20px;margin:24px 0;border:1px solid #65594b;border-radius:10px;overflow:auto}table{border-collapse:collapse;width:100%}th,td{text-align:left;padding:10px;border-bottom:1px solid #65594b}th{color:#e2c8a5}p{line-height:1.6}@media print{body{background:white;color:#222;padding:0}section{background:white;border-color:#aaa;break-inside:avoid}th,h2{color:#222}}</style></head><body><main><p>RECRUITFLOW C2C / OPERATIONS</p><h1>'+e(title)+'</h1><p>Mode: '+e(mode)+' | Snapshot: '+e(asOf)+'</p><p>Simulated messages are not real email deliveries. Authorized records are source-provided, not independently verified.</p>'+sections.map(s=>'<section><h2>'+e(s.heading)+'</h2><table><thead><tr>'+s.headers.map(h=>'<th scope="col">'+e(h)+'</th>').join('')+'</tr></thead><tbody>'+s.rows.map(r=>'<tr>'+r.map(v=>'<td>'+e(v)+'</td>').join('')+'</tr>').join('')+'</tbody></table></section>').join('')+'</main></body></html>';
}
