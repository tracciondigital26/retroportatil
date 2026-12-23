// Funciones dentro del juego: ranuras con foto, diario, tiempo jugado y control Bluetooth.
(function(){
const id=new URLSearchParams(location.search).get('id');
const emu=()=>window.EJS_emulator;
function crear(t,a,texto){const e=document.createElement(t);Object.assign(e,a||{});if(texto)e.textContent=texto;return e}
function aviso(t){const d=crear('div',{className:'toast'},t);document.body.append(d);setTimeout(()=>d.remove(),4000)}
async function foto(){
  const png=await Promise.race([emu().gameManager.screenshot(),new Promise((_,no)=>setTimeout(()=>no(new Error('sin foto')),1500))]);
  const img=await createImageBitmap(new Blob([png],{type:'image/png'})),c=document.createElement('canvas');
  c.width=Math.min(img.width,256);c.height=Math.round(img.height*c.width/img.width);
  const x=c.getContext('2d');x.imageSmoothingEnabled=false;x.drawImage(img,0,0,c.width,c.height);
  return c.toDataURL('image/png');
}
let panel;
function cerrar(){panel.hidden=true;emu().gameManager.toggleMainLoop(1)}
let captura;
async function abrirRanuras(){
  captura=undefined;try{captura=await foto()}catch(e){console.warn(e)} // antes de pausar
  emu().gameManager.toggleMainLoop(0);ranuras();
}
async function ranuras(){
  panel.hidden=false;panel.textContent='';
  const caja=crear('div',{className:'caja'}),j=await tx('readonly',s=>s.get(id));
  caja.append(crear('b',{},'Guardado rápido'));
  for(let n=1;n<=4;n++){
    const r=await tx('readonly',s=>s.get(id+'|'+n),'ranuras'),fila=crear('div',{className:'ranura'});
    const img=r&&r.foto?crear('img',{src:r.foto,alt:''}):crear('span',{className:'vacia'},String(n));
    const info=crear('small',{},r?new Date(r.fecha).toLocaleString('es-MX',{dateStyle:'short',timeStyle:'short'}):'Vacía');
    const g=crear('button',{className:'g'},'Guardar'),c=crear('button',{className:'c',disabled:!r},'Cargar');
    g.onclick=async()=>{
      if(r&&!confirm('¿Reemplazar la ranura '+n+'?'))return;
      try{
        const estado=new Uint8Array(emu().gameManager.getState());const f=captura;
        await tx('readwrite',s=>s.put({k:id+'|'+n,id,n,estado,foto:f,fecha:Date.now()}),'ranuras');ranuras();
      }catch(e){console.error(e);alert('No se pudo guardar en esta ranura.')}
    };
    c.onclick=()=>{try{emu().gameManager.loadState(new Uint8Array(r.estado));cerrar();aviso('Ranura '+n+' cargada')}catch(e){console.error(e);alert('No se pudo cargar esa ranura.')}};
    fila.append(img,info,g,c);caja.append(fila);
  }
  const nota=crear('textarea',{rows:2,maxLength:200,placeholder:'¿Dónde vas? Ej.: toca ir al tercer gimnasio',value:j.nota||''});
  nota.setAttribute('aria-label','Nota de tu partida');
  const listo=crear('button',{className:'listo'},'Volver al juego');
  listo.onclick=async()=>{await cambiarJuego(id,{nota:nota.value.trim()});cerrar()};
  caja.append(crear('b',{},'Mi nota'),nota,listo);panel.append(caja);
}
window.iniciarPartida=async function(){
  const boton=crear('button',{id:'ranuras'},'💾');boton.setAttribute('aria-label','Guardado rápido y nota');boton.onclick=abrirRanuras;
  panel=crear('div',{id:'panelRanuras',hidden:true});document.body.append(boton,panel);
  const j=await tx('readonly',s=>s.get(id));if(j.nota)aviso('Ibas aquí: '+j.nota);
  let total=j.tiempo||0;
  setInterval(()=>{if(document.hidden||emu().paused||!panel.hidden)return;total+=10;cambiarJuego(id,{tiempo:total})},10000);
  const control=()=>{const hay=[...navigator.getGamepads()].some(g=>g);emu().toggleVirtualGamepad(!hay);if(hay)aviso('Control conectado: oculté los botones táctiles')};
  addEventListener('gamepadconnected',control);addEventListener('gamepaddisconnected',control);
};
})();
