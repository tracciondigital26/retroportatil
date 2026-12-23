// Acomodo de los botones táctiles y editor de tamaño/posición (se guarda por orientación).
(function(){
const PIEZAS={cruz:'.ejs_virtualGamepad_left',a:'.b_a',b:'.b_b',x:'.b_x',y:'.b_y',l:'.b_l',r:'.b_r',select:'.b_select',start:'.b_start',rapido:'.b_speed_fast',rebobinar:'.b_speed_rewind',lento:'.b_speed_slow'};
const vertical=()=>innerHeight>=innerWidth;
const clave=()=>'controles-'+(vertical()?'v':'h');
function base(){
  const W=innerWidth,H=innerHeight;
  const px=vertical()?{ // botones azules en una fila, arriba de la cruz y de A/B
    cruz:[75,H-92],a:[W-42,H-112],b:[W-108,H-72],
    rebobinar:[W*.5,H-240],rapido:[W*.14,H-198],select:[W*.38,H-198],start:[W*.62,H-198],lento:[W*.86,H-198],
    l:[40,H-252],r:[W-40,H-252]
  }:{ // todo en las orillas, sin tapar el juego
    l:[40,78],cruz:[68,H*.53],select:[35,H-32],lento:[94,H-32],
    r:[W-40,78],a:[W-35,H*.43],b:[W-92,H*.6],start:[W-94,H-32],rapido:[W-35,H-32],rebobinar:[W*.5,H-24]
  };
  if(document.body.dataset.ds){ // DS: cuatro botones en rombo
    const cx=vertical()?W-78:W-72,cy=vertical()?H-92:H*.5;
    Object.assign(px,{a:[cx+44,cy],b:[cx,cy+44],x:[cx,cy-44],y:[cx-44,cy]});
  }
  const o={};for(const k in px)o[k]={x:px[k][0]/W,y:px[k][1]/H,s:1};return o;
}
function leer(){let g={};try{g=JSON.parse(localStorage.getItem(clave()))||{}}catch(e){}return Object.assign(base(),g)}
function pieza(k){const e=window.EJS_emulator;return e&&e.virtualGamepad&&e.virtualGamepad.querySelector(PIEZAS[k])}
let actual;
function cargar(){actual=leer();aplicar()}
function aplicar(){
  for(const k in PIEZAS){
    const el=pieza(k);if(!el)continue;const p=actual[k];
    const raiz=window.EJS_emulator.virtualGamepad;if((k==='l'||k==='r')&&el.parentNode!==raiz)raiz.appendChild(el);
    const css={position:'fixed',left:p.x*innerWidth+'px',top:p.y*innerHeight+'px',right:'auto',bottom:'auto',margin:'0',transform:'translate(-50%,-50%) scale('+p.s+')'};
    if(k==='cruz')Object.assign(css,{width:'125px',height:'125px'});
    for(const n in css)el.style.setProperty(n,css[n],'important');
  }
}
function guardarPos(){try{localStorage.setItem(clave(),JSON.stringify(actual))}catch(e){}}
let capa,elegido;
function marcar(){for(const k in PIEZAS){const el=pieza(k);if(el)el.style.outline=capa&&!capa.hidden?(k===elegido?'3px solid #ffc62e':'2px dashed #ffffffaa'):''}}
function abrir(){
  const e=window.EJS_emulator;e.menu.close(true);e.gameManager.toggleMainLoop(0);
  capa.hidden=false;elegido=null;capa.querySelector('input').disabled=true;marcar();
}
function cerrar(){capa.hidden=true;marcar();window.EJS_emulator.gameManager.toggleMainLoop(1)}
window.iniciarControles=function(){
  const lapiz=document.createElement('button');lapiz.id='editar';lapiz.textContent='✥';lapiz.setAttribute('aria-label','Editar botones');
  capa=document.createElement('div');capa.id='capa';capa.hidden=true;
  capa.innerHTML='<div id="panel"><b>Arrastra los botones</b><label>Tamaño del elegido<input type="range" min="60" max="180" value="100" disabled></label><div><button data-r>Restablecer</button><button data-l>Listo</button></div></div>';
  document.body.append(lapiz,capa);
  const rango=capa.querySelector('input'),panel=capa.querySelector('#panel');
  lapiz.onclick=abrir;
  capa.querySelector('[data-l]').onclick=cerrar;
  capa.querySelector('[data-r]').onclick=()=>{try{localStorage.removeItem(clave())}catch(e){}cargar();elegido=null;rango.disabled=true;marcar()};
  rango.oninput=()=>{if(!elegido)return;actual[elegido].s=rango.value/100;guardarPos();aplicar();marcar()};
  let arrastre=null;
  capa.addEventListener('pointerdown',ev=>{
    if(panel.contains(ev.target))return;
    const toca=Object.keys(PIEZAS).filter(k=>{const el=pieza(k);if(!el)return false;const r=el.getBoundingClientRect();return r.width&&ev.clientX>=r.left&&ev.clientX<=r.right&&ev.clientY>=r.top&&ev.clientY<=r.bottom});
    if(!toca.length)return;
    elegido=toca[0];rango.disabled=false;rango.value=actual[elegido].s*100;
    arrastre={dx:actual[elegido].x*innerWidth-ev.clientX,dy:actual[elegido].y*innerHeight-ev.clientY};
    capa.setPointerCapture(ev.pointerId);marcar();
  });
  capa.addEventListener('pointermove',ev=>{
    if(!arrastre)return;
    actual[elegido].x=Math.min(.97,Math.max(.03,(ev.clientX+arrastre.dx)/innerWidth));
    actual[elegido].y=Math.min(.97,Math.max(.03,(ev.clientY+arrastre.dy)/innerHeight));
    aplicar();marcar();
  });
  const soltar=()=>{if(arrastre){arrastre=null;guardarPos()}};
  capa.addEventListener('pointerup',soltar);capa.addEventListener('pointercancel',soltar);
  addEventListener('resize',()=>setTimeout(()=>{cargar();marcar()},250));
  cargar();setTimeout(aplicar,500);
};
})();
