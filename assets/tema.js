// Temas de color para la biblioteca y los botones del juego.
const TEMAS={
  'Cobalto':{azul:'#1d31a8',hondo:'#14227a',hueso:'#f4f2ea',sol:'#ffc62e',sombra:'#b88200',tinta:'#161425',suave:'#cbd2ff'},
  'Noche':{azul:'#121218',hondo:'#24242f',hueso:'#f1f0f5',sol:'#8ef0c4',sombra:'#3f9b76',tinta:'#101014',suave:'#a9a8bd'},
  'Cereza':{azul:'#8f1538',hondo:'#640c26',hueso:'#fff2ee',sol:'#ffb3a1',sombra:'#c4705e',tinta:'#2a0a13',suave:'#ffc9d3'},
  'Bosque':{azul:'#1f4d3a',hondo:'#133426',hueso:'#f3f1e4',sol:'#f2a93b',sombra:'#a86d12',tinta:'#12201a',suave:'#bfdccc'},
  'Uva':{azul:'#4a2a82',hondo:'#321a5c',hueso:'#f5f0ff',sol:'#d6f25a',sombra:'#8ca52a',tinta:'#1c1030',suave:'#d3c3f5'}
};
function temaActual(){let n;try{n=localStorage.getItem('tema')}catch(e){}return TEMAS[n]?n:'Cobalto'}
function ponerTema(n){
  if(n){try{localStorage.setItem('tema',n)}catch(e){}}
  for(const [k,v] of Object.entries(TEMAS[n||temaActual()]))document.documentElement.style.setProperty('--'+k,v);
}
ponerTema();
