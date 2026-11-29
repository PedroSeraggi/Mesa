// Cartas foil: o brilho segue o mouse na carta que está embaixo dele.
const FOIL_NOMES = {foil: 'FOIL', gravada: 'GRAVADA', galaxia: 'GALÁXIA'};
function foilCapaHtml(tipo, selo){
  if (!FOIL_NOMES[tipo]) return '';
  return `<span class="foilCapa f-${tipo}"><i></i><i></i></span>` + (selo ? `<span class="foilSelo ${tipo}">${FOIL_NOMES[tipo]}</span>` : '');
}
(function(){
  let atual = null;
  document.addEventListener('pointermove', ev=>{
    const alvo = ev.target && ev.target.closest ? ev.target.closest(':has(> .foilCapa)') : null;
    const capa = alvo && alvo.querySelector(':scope > .foilCapa');
    if (atual && atual !== capa) atual.classList.remove('segue');
    atual = capa;
    if (!capa) return;
    const r = alvo.getBoundingClientRect();
    capa.classList.add('segue');
    capa.style.setProperty('--fx', ((ev.clientX - r.left) / r.width * 100).toFixed(1) + '%');
    capa.style.setProperty('--fy', ((ev.clientY - r.top) / r.height * 100).toFixed(1) + '%');
  }, {passive: true});
})();
