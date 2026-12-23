#pragma once
const char PAGINA[] PROGMEM = R"HTML(<!DOCTYPE html><html lang="pt-BR"><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1"><title>308CAN</title>
<style>body{font:17px system-ui;margin:0;padding:16px;background:#0b0f1a;color:#eef}h1{font-size:22px}
table{width:100%;border-collapse:collapse}td{padding:9px 0;border-bottom:1px solid #2a3350}td+td{text-align:right;font-weight:600}
.n{color:#7d88a8;font-weight:400}a{color:#9db2ff}</style><h1>308CAN</h1><p id="s">Lendo...</p><table id="t"></table>
<p><a href="/quadros">Quadros crus</a> &middot; <a href="/falhas">Falhas do motor</a> &middot; <a href="/json">JSON</a></p>
<script>async function f(){try{const j=await(await fetch('/json')).json(),t=document.getElementById('t');t.textContent='';
document.getElementById('s').textContent='Rede A: '+j.a_kbps+' kbit/s, '+j.a_quadros+' quadros. Rede B: '+j.b_kbps+' kbit/s, '+j.b_quadros+' quadros. Linha K: '+j.k_estado+'.';
for(const k in j){if(/^(v|origem|provado|[ab]_)/.test(k))continue;const r=t.insertRow(),a=r.insertCell(),b=r.insertCell();
a.textContent=k;b.textContent=j[k]===null?'sem dado':j[k];if(j[k]===null)b.className='n'}}
catch(e){document.getElementById('s').textContent='Sem resposta da ESP32'}setTimeout(f,1000)}f()</script></html>)HTML";
