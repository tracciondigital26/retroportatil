// Carátulas originales de colores y texturas, dibujadas con SVG.
(function(){
const svg=(c)=>'data:image/svg+xml,'+encodeURIComponent('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 120 108" preserveAspectRatio="xMidYMid slice">'+c+'</svg>');
const fondo=f=>'<rect width="120" height="108" fill="'+f+'"/>';
const grad=(a,b)=>svg('<defs><linearGradient id="g" x2="1" y2="1"><stop stop-color="'+a+'"/><stop offset="1" stop-color="'+b+'"/></linearGradient></defs>'+fondo('url(#g)'));
const patron=(w,h,dentro,bg,giro)=>svg('<defs><pattern id="p" width="'+w+'" height="'+h+'" patternUnits="userSpaceOnUse" patternTransform="rotate('+(giro||0)+')">'+dentro+'</pattern></defs>'+fondo(bg)+fondo('url(#p)'));
const ruido=(bg,color,fx,fy,fuerza)=>svg('<filter id="f"><feTurbulence type="fractalNoise" baseFrequency="'+fx+' '+fy+'" numOctaves="4" seed="7"/><feColorMatrix values="0 0 0 0 '+color[0]+' 0 0 0 0 '+color[1]+' 0 0 0 0 '+color[2]+' '+fuerza+' 0 0 0 -'+(fuerza*.42)+'"/></filter>'+fondo(bg)+'<rect width="120" height="108" filter="url(#f)"/>');
window.CARATULAS={
  'Coral':grad('#ff7a59','#e0325f'),
  'Mar':grad('#2bd4c0','#1559b7'),
  'Atardecer':grad('#ffc62e','#c2367a'),
  'Menta':grad('#d7ffe4','#3fbf8a'),
  'Noche':grad('#3a3f8f','#0b0c24'),
  'Rayas':patron(18,18,'<rect width="9" height="18" fill="#ffc62e"/>','#161425',45),
  'Puntos':patron(16,16,'<circle cx="8" cy="8" r="4" fill="#fff"/>','#d8344a'),
  'Cuadros':patron(30,30,'<path d="M0 0h15v15H0zM15 15h15v15H15z" fill="#f4f2ea"/>','#1d31a8'),
  'Madera':ruido('#7a4a26',[.25,.12,.04],'.012','.22',3),
  'Mármol':ruido('#eeeae4',[.3,.3,.36],'.025','.035',3.2),
  'Mezclilla':ruido('#2f5585',[.75,.82,.95],'.8','.12',2),
  'Granito':ruido('#55525c',[.95,.93,.9],'.45','.45',3)
};
})();
