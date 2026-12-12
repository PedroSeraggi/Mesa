// Cartas foil: o brilho segue o mouse na carta que está embaixo dele.
const FOIL_NOMES = {foil: 'FOIL', gravada: 'GRAVADA', galaxia: 'GALÁXIA', noel: 'PAPAI NOEL'};
// versões que trocam a arte inteira da carta (não é um brilho por cima): nome da carta -> imagem
const VERSOES_ARTE = {noel: {'Lathril, Blade of the Elves': {carta: 'campanha/artes/papai-noel-carta' + ((() => { try { const l = localStorage.getItem('mesaLingua'); if (l) return l === 'en'; } catch(e){} return !/^pt/i.test((navigator.languages || [])[0] || navigator.language || ''); })() ? '-en' : '') + '.jpg', arte: 'campanha/artes/papai-noel.jpg'}}};
function arteVersao(tipo, nome, v){ const a = VERSOES_ARTE[tipo] && VERSOES_ARTE[tipo][nome]; return a ? (v === 'art' ? a.arte : a.carta) : ''; }
function foilCapaHtml(tipo, selo){
  if (!FOIL_NOMES[tipo]) return '';
  if (VERSOES_ARTE[tipo]) return selo ? `<span class="foilSelo noel">${FOIL_NOMES[tipo]}</span>` : '';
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
