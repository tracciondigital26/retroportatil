// Respaldo y envío de partidas: nunca incluye los juegos.
const aBase64=x=>{const b=new Uint8Array(x.buffer,x.byteOffset,x.byteLength);let s='';for(let i=0;i<b.length;i+=32768)s+=String.fromCharCode.apply(null,b.subarray(i,i+32768));return btoa(s)};
const deBase64=t=>Uint8Array.from(atob(t),c=>c.charCodeAt(0));
// Archivos de partida del emulador (misma base de datos que usa el motor).
function abrirPartidas(){return new Promise((ok,no)=>{
  const r=indexedDB.open('/data/saves',21);
  r.onupgradeneeded=()=>{if(!r.result.objectStoreNames.contains('FILE_DATA'))r.result.createObjectStore('FILE_DATA').createIndex('timestamp','timestamp',{unique:false})};
  r.onsuccess=()=>ok(r.result);r.onerror=()=>no(r.error)})}
async function archivosDePartida(){
  const db=await abrirPartidas();
  return new Promise((ok,no)=>{const salida=[],t=db.transaction('FILE_DATA');
    t.objectStore('FILE_DATA').openCursor().onsuccess=e=>{const c=e.target.result;if(!c)return;if(c.value.contents)salida.push({ruta:c.key,contents:c.value.contents,mode:c.value.mode});c.continue()};
    t.oncomplete=()=>{db.close();ok(salida)};t.onerror=()=>no(t.error)});
}
const sinExt=r=>r.split('/').pop().replace(/\.[^.]+$/,'');
async function crearRespaldo(soloId){
  let juegos=await tx('readonly',s=>s.getAll());
  if(soloId)juegos=juegos.filter(j=>j.id===soloId);
  const nombres=new Set(juegos.map(j=>j.partida));
  const partidas=(await archivosDePartida()).filter(a=>!soloId||nombres.has(sinExt(a.ruta))).map(a=>({ruta:a.ruta,mode:a.mode,datos:aBase64(a.contents)}));
  const ranuras=(await tx('readonly',s=>s.getAll(),'ranuras')).filter(r=>!soloId||r.id===soloId).map(r=>Object.assign({},r,{estado:aBase64(r.estado)}));
  return JSON.stringify({app:'retroportatil',v:1,juegos,partidas,ranuras});
}
async function restaurarRespaldo(texto){
  let r;try{r=JSON.parse(texto)}catch(e){}
  if(!r||r.app!=='retroportatil'||!Array.isArray(r.juegos))throw new Error('Ese archivo no es un respaldo de Retro Portátil.');
  const renombrar={};
  for(const j of r.juegos){
    const local=await tx('readonly',s=>s.get(j.id));if(!local)continue;
    renombrar[j.partida]=local.partida;
    await cambiarJuego(j.id,{nota:j.nota||local.nota,tiempo:Math.max(j.tiempo||0,local.tiempo||0),caratula:j.caratula||local.caratula,foto:j.foto||local.foto});
  }
  const db=await abrirPartidas();
  await new Promise((ok,no)=>{const t=db.transaction('FILE_DATA','readwrite'),s=t.objectStore('FILE_DATA');
    for(const p of r.partidas||[]){
      if(!p.ruta.startsWith('/data/saves/')||p.ruta.includes('..'))continue;
      const partes=p.ruta.split('/'),archivo=partes.pop(),base=sinExt(archivo);
      if(renombrar[base])partes.push(renombrar[base]+archivo.slice(base.length));else partes.push(archivo);
      for(let i=4;i<partes.length;i++){const dir=partes.slice(0,i).join('/'),q=s.get(dir);q.onsuccess=()=>{if(!q.result)s.put({timestamp:new Date(),mode:16895},dir)}}
      s.put({timestamp:new Date(),mode:p.mode||33206,contents:deBase64(p.datos)},partes.join('/'));
    }
    t.oncomplete=ok;t.onerror=()=>no(t.error)});
  db.close();
  for(const x of r.ranuras||[])await tx('readwrite',s=>s.put(Object.assign(x,{estado:deBase64(x.estado),k:x.id+'|'+x.n})),'ranuras');
  return {juegos:r.juegos.length,faltan:r.juegos.filter(j=>!renombrar[j.partida]).map(j=>j.id)};
}
function entregar(nombre,texto,compartir){
  nombre=nombre.replace(/[^\p{L}\p{N} ._-]/gu,'').slice(0,80)+'.retro';
  if(window.Android&&Android.exportar){Android.exportar(nombre,texto,compartir);return}
  const a=document.createElement('a');a.href=URL.createObjectURL(new Blob([texto]));a.download=nombre;document.body.append(a);a.click();a.remove();
}
