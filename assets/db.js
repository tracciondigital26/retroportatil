// Base de datos: la información de cada juego va separada del archivo del juego.
const INVALIDOS=/[#<$+%>!`&*'|{}\/\\?"=@:^\r\n]/g;
const nombrePartida=n=>n.replace(/\.[^.]+$/,'').replace(INVALIDOS,'').trim();
function abrir(){return new Promise((ok,no)=>{
  const r=indexedDB.open('biblioteca',2);
  r.onupgradeneeded=ev=>{
    const db=r.result,t=r.transaction;
    if(!db.objectStoreNames.contains('juegos'))db.createObjectStore('juegos',{keyPath:'id'});
    const roms=db.createObjectStore('roms');db.createObjectStore('ranuras',{keyPath:'k'});
    if(ev.oldVersion===1)t.objectStore('juegos').openCursor().onsuccess=e=>{
      const c=e.target.result;if(!c)return;
      const j=c.value;
      if(j.datos){roms.put(j.datos instanceof Blob?j.datos:new Blob([j.datos]),j.id);delete j.datos}
      j.partida=j.partida||nombrePartida(j.id);c.update(j);c.continue();
    };
  };
  r.onsuccess=()=>{r.result.onversionchange=()=>r.result.close();ok(r.result)};r.onerror=()=>no(r.error)})}
let conexion;
async function tx(modo,fn,almacen='juegos'){const db=await (conexion=conexion||abrir());return new Promise((ok,no)=>{
  const t=db.transaction(almacen,modo),q=fn(t.objectStore(almacen));
  t.oncomplete=()=>ok(q&&q.result);t.onabort=t.onerror=()=>no(t.error)})}
async function cambiarJuego(id,cambios){
  const j=await tx('readonly',s=>s.get(id));
  if(j)await tx('readwrite',s=>s.put(Object.assign(j,cambios)));
}
const duracion=s=>!s?'':s<60?'menos de 1 min':s<3600?Math.floor(s/60)+' min':Math.floor(s/3600)+' h '+Math.floor(s%3600/60)+' min';
