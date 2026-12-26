// Tinta: motor dos efeitos em pincelada para a Mesa (WebGL 2). Porte do kit "efeitos de tinta" (Godot) para o navegador.
// Uma Cena é uma lista de peças com hora de nascer; desenhar é função pura do tempo (dá para pausar, voltar e repetir igual).
// Medidas em pixels; W = largura de uma carta, a unidade de tamanho de tudo.
const Tinta = (()=>{
  const lin = h => [1,3,5].map(i=>Math.pow(parseInt(h.slice(i,i+2),16)/255, 2.2));
  const cor = (t, m) => ({T:lin(t), M:lin(m), hex:t, claro:m});
  const CORES = {
    W:cor('#ffd35e','#fffdf2'), U:cor('#1f8dff','#d4f5ff'), B:Object.assign(cor('#7430e0','#e2b2ff'),{tom:.66}), R:cor('#ff4511','#ffd883'),
    G:cor('#34c23a','#f1ff9c'), C:cor('#8d88c9','#f6f4ff'), M:cor('#eb981c','#fff0b8'), VERM:cor('#ff1f24','#ffd2a8'), PO:cor('#8a7358','#e9d8b8'), NEVOA:cor('#7fb9e6','#ffffff'), SOMBRA:cor('#4b22a0','#c79bff'), FULIGEM:cor('#4d3b44','#a78f92') };
  const limita = (x,a=0,b=1)=>Math.max(a, Math.min(b, x)), mistura = (a,b,k)=>a+(b-a)*k, sai3 = u=>1-Math.pow(1-limita(u),3), sai4 = u=>1-Math.pow(1-limita(u),4), entra2 = u=>limita(u)**2, entra3 = u=>limita(u)**3;
  const suave = (a,b,x)=>{ const k = limita((x-a)/(b-a)); return k*k*(3-2*k); };
  const mola = (u, f=1.9) => u<=0 ? 0 : u>=1 ? 1 : 1 + (f+1)*Math.pow(u-1,3) + f*Math.pow(u-1,2);
  const sorteio = s=>()=>{ s |= 0; s = s + 0x6D2B79F5 | 0; let t = Math.imul(s ^ s>>>15, 1|s); t = t + Math.imul(t ^ t>>>7, 61|t) ^ t; return ((t ^ t>>>14)>>>0)/4294967296; };

  // ------------------------------------------------------------------ shaders
  const COMUM = `#version 300 es
precision highp float;
layout(location=0) out vec4 o; layout(location=1) out vec4 br;
#define TAU 6.2831853
float h1(float p){ return fract(sin(p*127.1)*43758.5453); }
float h(vec2 p){ p=fract(p*vec2(123.34,456.21)); p+=dot(p,p+45.32); return fract(p.x*p.y); }
float n(vec2 p){ vec2 i=floor(p),f=fract(p); f=f*f*(3.-2.*f); return mix(mix(h(i),h(i+vec2(1,0)),f.x),mix(h(i+vec2(0,1)),h(i+vec2(1,1)),f.x),f.y); }
float deg(float lim,float x){ float w=max(fwidth(x),1e-4); return clamp((x-lim)/w+.5,0.,1.); }
void sai(vec3 c,float a){ a=clamp(a,0.,1.); o=vec4(pow(min(c,vec3(1.)),vec3(.4545))*a,a); br=vec4(max(c-vec3(1.),vec3(0.))*a,a); }
`;
  const VQ = `#version 300 es
layout(location=0) in vec2 q; layout(location=1) in vec4 i0; layout(location=2) in vec4 i1; layout(location=3) in vec4 i2; layout(location=4) in vec3 i3; layout(location=5) in vec3 i4;
uniform vec2 tela; uniform vec3 desl; out vec2 p; flat out vec4 d; flat out vec3 T; flat out vec3 M; flat out vec4 e;
void main(){ p=q; d=i2; T=i3; M=i4; e=i1; float c=cos(i1.x),s=sin(i1.x); vec2 v=q*i0.zw; v=vec2(c*v.x-s*v.y,s*v.x+c*v.y)+i0.xy; v=v*desl.z+desl.xy; gl_Position=vec4(v.x/tela.x*2.-1.,1.-v.y/tela.y*2.,0,1); }`;
  const FQ = `in vec2 p; flat in vec4 d; flat in vec3 T; flat in vec3 M; flat in vec4 e;
`;
  const FRAG = {
    // estrela de impacto: d = (idade, semente, pontas, -)
    estrela:`void main(){ float r=length(p),a=atan(p.y,p.x)/TAU+.5,t=d.x,s=d.y,N=d.z; float k=floor(a*N),f=abs(fract(a*N)-.5)*2.;
 float L=mix(.22,1.,pow(h1(k+s*9.),2.)); float dentro=max(L*(1.-pow(f,.7)*(.75+.25*r)),.32*(1.-t*1.2))-r; float vazio=t*t*1.15*L;
 float forma=smoothstep(0.,.02,dentro)*smoothstep(0.,.03,r-vazio+.12*(1.-t)); float q=dentro/max(L,.05)+(1.-r)*.25-t*.35;
 vec3 c=mix(T*.10,T*1.25,deg(.10,q)); c=mix(c,mix(T,M,.74)*1.7,deg(.30,q)); sai(c,forma*e.y); }`,
    // onda de choque: d = (idade, semente, grossura, -)
    anel:`void main(){ float r=length(p),t=d.x,a=atan(p.y,p.x)/TAU+.5; vec2 c=vec2(cos(a*TAU),sin(a*TAU)); float g1=n(c*1.3+d.y*3.),R=(.97-.07*n(c*2.6+d.y)-.025*n(c*11.+d.y))*(1.-pow(1.-t,3.)),w=d.z*(1.-t*.55)*(.45+1.1*g1),v=(r-(R-w))/w;
 float pelo=n(c*5.+d.y)*.45+n(vec2(a*150.,r*5.+d.y))*.55; float al=smoothstep(0.,.05,1.-v)*smoothstep(-.02,.05,v-.55*pelo*(.4+t)); al*=smoothstep(t*1.25-.10,t*1.25+.02,pelo*.55+v*.35+g1*.30);
 float q=v+(pelo-.5)*.5-t*.25; vec3 x=mix(T*.12,T*1.15,deg(.34,q)); x=mix(x,mix(T,M,.7)*1.4,deg(.74,q)); sai(x,al*e.y); }`,
    // crista contínua que corre a mesa: d = (tempo, semente, largura da faixa, some)
    onda:`void main(){ float r=length(p),v=(r-(1.-d.z))/d.z; if(v<0.||r>1.) discard; vec2 c=p/max(r,.001); float pelo=n(c*26.+d.y)*.6+n(c*9.+vec2(0.,v*2.-d.x*3.))*.4;
 float al=smoothstep(0.,.05,v-pelo*(.62+.4*d.w))*smoothstep(0.,.02,1.-v)*smoothstep(d.w*1.2-.1,d.w*1.2+.02,pelo*.8+v*.3); float k=v+(pelo-.5)*.35;
 vec3 x=mix(T*.13,T*1.15,deg(.42,k)); x=mix(x,mix(T,M,.74)*1.55,deg(.84,k)); sai(x,al*e.y); }`,
    // bola de fumaça: d = (idade, semente, brasa, -)
    fumaca:`void main(){ float s=d.y*31.,t=d.x,k=9.; for(int i=0;i<5;i++){ float a=float(i)*1.257+s; vec2 c=vec2(cos(a),sin(a))*.40; float R=.38+.16*h(vec2(float(i),s)); k=min(k,length(p-c)-R); }
 k=min(k,length(p)-.42); k+=(n(p*4.+s)-.5)*.16; float buraco=n(p*2.6+s+vec2(0.,t*1.6))*.7+n(p*7.+s)*.3; float al=smoothstep(.02,-.02,k)*smoothstep(t*1.35-.38,t*1.35-.30,buraco);
 float luz=-k*1.3+dot(p,vec2(-.35,-.55))*.55+(buraco-.5)*.35; vec3 c=mix(T*.13,T*.55,deg(.03,luz)); c=mix(c,T*1.05,deg(.34,luz)); c=mix(c,mix(T,M,.62)*1.6,deg(.30,luz)*step(t,.30*d.z)); sai(c,al*e.y); }`,
    // lasca: d = (faixa 0 nanquim 1 cor 2 miolo, -, -, -)
    lasca:`void main(){ float k=.95-(abs(p.x)+p.y*p.y); vec3 c=d.x<.5?T*.10:(d.x<1.5?T*1.3:mix(T,M,.72)*1.6); sai(c,deg(0.,k)*e.y); }`,
    // peças com desenho: d = (idade, semente, tipo, bate asa / tombo)
    peca:`void main(){ float a=0.; vec3 c=T; vec2 q=p; int k=int(d.z+.5); float s=d.y;
 if(k==1){ float tb=max(.14,abs(d.w)); q.x/=tb; float w=.36*pow(max(0.,1.-q.y*q.y),.6)*(1.+.25*q.y); float farpa=n(vec2(q.y*9.-abs(q.x)*7.,s))*.10; float f=w-abs(q.x)-farpa*step(.05,abs(q.x)); a=max(deg(0.,f),deg(0.,.028-abs(q.x))*step(q.y,.98)*step(-.98,q.y));
   c=mix(T*.62,mix(T,M,.88)*1.10,deg(.05,f)); c=mix(c,mix(T,M,.3)*.62,deg(0.,.030-abs(q.x))); if(d.w<0.) c*=.55; }                                                          // pena
 else if(k==0){ float tb=max(.14,abs(d.w)); q.x/=tb; float w=.46*(1.-q.y*q.y)*(1.-.35*q.y); float f=w-abs(q.x); a=deg(0.,f); c=mix(T*.13,q.x>0.?T*.62:T*1.15,deg(.07,f)); c=mix(c,mix(T,M,.7)*1.25,deg(0.,.035-abs(q.x))*step(-.8,q.y)); if(d.w<0.) c*=.6; }  // folha
 else if(k==2){ float fl=.30+.70*abs(cos(d.w)),x=abs(q.x)/fl; float top=.10+1.15*x-1.50*x*x+.22*(1.-fl)*x, bot=-.24+1.35*x-1.42*x*x-.16*abs(fract(x*4.2)-.5)*smoothstep(.2,.5,x); q.y=-q.y;
   float asa=min(min(top-q.y,q.y-bot),.98-x); float corpo=max(1.-length(vec2(abs(p.x)*7.,(q.y-.02)*2.3)),min(.07+(-.22-q.y)*.42-abs(p.x),min(q.y+.58,-.2-q.y))); float f=max(asa,corpo*.4); a=deg(0.,f);
   c=mix(T*.05,T*.30,deg(.10,f)*step(.2,x)); c=mix(c,mix(T,M,.35)*1.25,deg(0.,.055-(top-q.y))*step(.08,x)); }                                                      // corvo
 else if(k==3){ float w=.52*sqrt(max(0.,1.-q.y*q.y))*(.5-.5*q.y+.12); float f=w-abs(q.x); a=deg(0.,f); c=mix(T*.14,T*1.1,deg(.06,f)); c=mix(c,mix(T,M,.85)*1.45,deg(.05,.24-length((q-vec2(-.10,-.36))*vec2(1.6,1.)))); }          // gota
 else if(k==4){ float f=1.-(abs(q.x)*2.3+abs(q.y)); f=min(f,.40-abs(q.x)); a=deg(0.,f); c=q.x<-.10+.12*q.y?mix(T,M,.85)*1.35:(q.x<.12?T*1.15:T*.40); c=mix(T*.10,c,deg(.05,f)); }                                      // cristal
 else if(k==5){ float f=.93-max(abs(q.x),abs(q.y)); a=deg(0.,f); c=mix(mix(T,M,.7)*1.35,h1(s*7.)>.5?T*.85:T*.16,deg(.26,f)); }                                                                                                  // bloco
 else if(k==6){ float tb=max(.14,abs(d.w)); q.x/=tb; float f=.62*(1.-q.y*q.y)*(1.+.5*q.y)-abs(q.x+.12*sin(q.y*3.)); a=deg(0.,f); c=mix(T*.9,mix(T,M,.8)*1.25,deg(.12,f+q.x*.35)); if(d.w<0.) c*=.6; }                                  // pétala / folha de ouro
 else { float r=length(q); a=deg(0.,.8-r); c=mix(T*1.2,mix(T,M,.8)*1.8,deg(.25,.8-r)); }                                                                                                                                          // brasa
 a*=smoothstep(d.x*1.25-.95,d.x*1.25-.85,n(p*3.4+s*9.)); sai(c,a*e.y); }`,
    // cabeça e cauda do que voa: d = (tempo, semente, contorno, comprimento em larguras)
    cometa:`void main(){ float x=p.x,u=p.y*.5+.5,y=u*d.w; float pelo=n(vec2(x*5.+d.y,y*.9-d.x*9.+d.y))*.6+n(vec2(x*13.+d.y,y*1.7-d.x*15.))*.4; float bola=length(vec2(x,y-1.)),lado=abs(x)/max(.02,pow(max(0.,1.-u),.85)*.92);
 float dentro=y<1.?1.-bola:1.-lado; dentro-=smoothstep(-.10,.8,u)*(pelo-.10)*1.45; vec3 c=mix(T*.08,T*1.25,deg(d.z,dentro)); c=mix(c,mix(T,M,.74)*1.75,deg(d.z+.34+u*.35,dentro)); sai(c,smoothstep(0.,.05,dentro)*e.y); }`,
    // redemoinho / buraco: d = (tempo, semente, vazio 0..1, some)
    portal:`void main(){ float r=length(p),a=atan(p.y,p.x); float g=a+3.2*(1.-r)-d.x*5.; vec2 c=vec2(cos(g),sin(g)); float pelo=n(c*4.5+d.y)*.5+n(vec2(c.x*11.,c.y*11.)+r*2.+d.y)*.5; float R=.93-pelo*.22;
 float al=smoothstep(0.,.03,R-r)*smoothstep(d.w*1.25-.12,d.w*1.25,pelo*.6+r*.5); float q=r-(d.z*.62)+(pelo-.5)*.42; vec3 x=mix(T*.015,T*.16,deg(0.,q)); x=mix(x,T*1.1,deg(.10,q)*deg(.34,pelo)); x=mix(x,mix(T,M,.72)*1.5,deg(.22,q)*deg(.56,pelo)*step(r,.86)); sai(x,al*e.y); }`,
    // círculo de magia: d = (giro, semente, traçado 0..1, some)
    sigilo:`float aro(float r,float R,float w){ return deg(0.,w-abs(r-R)); }
void main(){ float r=length(p),a=atan(p.y,p.x)/TAU+.5,px=fwidth(r); float seco=n(vec2(a*60.,r*22.)+d.y); float ang=fract(a+d.x); float f=max(aro(r,.94,.020),aro(r,.76,.011)); float tk=abs(fract(ang*40.)-.5); f=max(f,deg(0.,.10-tk)*deg(.80,r)*deg(0.,.89-r)*step(.32,h1(floor(ang*40.)+d.y)));
 float cinco=9.; for(int i=0;i<5;i++){ float t=TAU*(float(i)/5.-d.x*.6); vec2 c=vec2(cos(t),sin(t))*.76; cinco=min(cinco,length(p-c)); float t2=TAU*(float(i+2)/5.-d.x*.6); vec2 e2=vec2(cos(t2),sin(t2))*.76,ab=e2-c; float k=clamp(dot(p-c,ab)/dot(ab,ab),0.,1.); f=max(f,deg(0.,.008-length(p-c-ab*k))*.9); }
 f=max(f,deg(0.,.075-cinco)); f*=step(a,d.z)*deg(d.w*1.2-.05,seco+.12); vec3 c=mix(T*1.2,mix(T,M,.75)*1.5,max(deg(0.,.045-cinco),aro(r,.94,.012))); sai(c,f*e.y); }`,
    // o que fica na mesa: d = (segundos, semente, tipo 0 queimado 1 rachadura, dura)
    marca:`void main(){ float r=length(p),s=d.y*17.,a=atan(p.y,p.x)/TAU+.5,g=n(p*2.6+s)*.6+n(p*8.+s)*.4; float al=smoothstep(.95,.35,r+g*.45)*.72; vec3 em=T*smoothstep(.60,.74,n(p*9.+s))*smoothstep(.8,.2,r)*exp(-d.x*2.)*2.2;
 if(d.z>.5){ float N=9.,k=floor(a*N),z=r*6.5,zi=floor(z),z1=h(vec2(zi,k+s)),z2=h(vec2(zi+1.,k+s)),tz=(mix(z1,z2,fract(z))-.5)*.62,ln=abs(fract(a*N+tz)-.5)*r*4.4,L=.42+.58*h(vec2(k,s)),gr=.17*max(0.,1.-r/L)+.012; float f=smoothstep(gr,gr*.75,ln)*step(r,L)*smoothstep(0.,.04,d.x*5.-r*.2); em=mix(T,M,step(ln,gr*.45))*f*2.2*exp(-d.x*2.4); al=max(f,smoothstep(.5,0.,r)*.45)*.92; }
 sai(vec3(.012,.008,.014)+em,al*smoothstep(d.w,d.w*.55,d.x)*e.y); }`,
    // recorte das cartas que estão na mesa: só marca o lugar. d = (meia largura, meia altura, -, -)
    chapa:`void main(){ vec2 m=d.xy,q=abs(p)*m-(m-m.x*.09); float l=length(max(q,0.))-m.x*.09; vec3 c=mix(T,M,.85); o=vec4(pow(min(c*1.05,vec3(1.)),vec3(.4545)),1.)*clamp(.5-l,0.,1.)*e.y; br=vec4(0.,0.,0.,o.a); }`,
    mascara:`void main(){ vec2 m=d.xy,q=abs(p)*m-(m-m.x*.09); if(length(max(q,0.))>m.x*.09) discard; o=vec4(0.); br=vec4(0.); }`,
    // luz de um piscar: soma na mesa, sem tampar nada. d = (idade, -, -, -)
    luz:`void main(){ float k=pow(max(0.,1.-length(p)),2.)*e.y; o=vec4(pow(mix(T,M,.25),vec3(.4545))*k,0.); br=vec4(0.); }`,
    // apanhei: pinceladas fechando a borda. d = (força, semente, de x, de y)
    dor:`void main(){ float k=d.x,r=length(p*vec2(.86,.92)),a=atan(p.y,p.x)/TAU+.5; float pelo=n(vec2(a*46.+d.y,r*2.))*.6+n(vec2(a*130.,r*5.+d.y))*.4; float lado=.5+.5*dot(normalize(p+.0001),d.zw)*step(.1,length(d.zw));
 float q=r-(1.32-k*(.42+.34*lado))+(pelo-.5)*.42; vec3 c=mix(T*1.0,T*.10,smoothstep(.05,.42,q)); c=mix(c,mix(T,M,.55)*1.1,deg(0.,.03-abs(q-.02))); sai(c,smoothstep(0.,.05,q)*min(1.,k*1.8)*.92*e.y); }`,
  };
  const VF = `#version 300 es
layout(location=0) in vec2 pos; layout(location=1) in vec2 uv0; layout(location=2) in vec4 s0; layout(location=3) in vec3 s1; layout(location=4) in vec3 c0; layout(location=5) in vec3 c1;
uniform vec2 tela; uniform vec3 desl; out vec2 uv; flat out vec4 s; flat out vec3 z; flat out vec3 T; flat out vec3 M;
void main(){ uv=uv0; s=s0; z=s1; T=c0; M=c1; vec2 v=pos*desl.z+desl.xy; gl_Position=vec4(v.x/tela.x*2.-1.,1.-v.y/tela.y*2.,0,1); }`;
  // pincelada: s = (cabeça, some, semente, comprimento) z = (pelos, alfa, 1 = tinta cheia no meio)
  const FF = COMUM + `in vec2 uv; flat in vec4 s; flat in vec3 z; flat in vec3 T; flat in vec3 M;
float corte(float lim,float x){ float w=max(fwidth(x),.004)*.8; return smoothstep(lim-w,lim+w,x); }
void main(){ float u=uv.x,v=mix(uv.y,.95*(1.-abs(uv.y*2.-1.)),z.z),m=u*s.w,cab=s.x,some=s.y,se=s.z,vr=uv.y;
 float c1=n(vec2(vr*6.+se,m*.22+se)),c2=n(vec2(vr*z.x+se*3.1,m*.45)),c3=n(vec2(vr*z.x*2.7+se*7.7,m*.9)),fio=c1*.42+c2*.36+c3*.22,idade=clamp(cab-u,0.,1.);
 float a=corte(0.,cab+(c2-.5)*.06-u); a*=corte(0.,u-.02-max(0.,fio-.42)*.55); a*=corte(0.,v-.04-.34*c1*c1-.16*(1.-c2)*smoothstep(.7,.2,v)); a*=corte(0.,(1.-v)-.03*c3);
 float resto=fio*.75+v*.42-idade*.12; a*=corte(some*1.18-.02,resto); float q=v*.92+(fio-.5)*1.05-some*.42-idade*.16; float faixa=smoothstep(.07,0.,abs(q-.44))*step(.52,c2);
 vec3 c=mix(T*.085,T*.40,corte(.20,q)); c=mix(c,T*1.08,corte(.33,q)); c=mix(c,mix(T,M,.8)*1.32,max(corte(.67,q),faixa*(1.-some))); c=mix(c,mix(T,M,.85)*1.85,smoothstep(.16,0.,idade)*(1.-some)*step(.30,q)*.6); sai(c,a*z.y); }`;
  const VC = `#version 300 es
layout(location=0) in vec2 pos; layout(location=1) in vec2 uv0; layout(location=2) in vec4 x0;
uniform vec2 tela; uniform vec3 desl; out vec2 uv; out vec4 x; void main(){ uv=uv0; x=x0; vec2 v=pos*desl.z+desl.xy; gl_Position=vec4(v.x/tela.x*2.-1.,1.-v.y/tela.y*2.,0,1); }`;
  // a carta: x = (distância da borda do pedaço em px, sumiço, clarão, escuro)
  const FC = COMUM + `in vec2 uv; in vec4 x; uniform sampler2D tex; uniform vec3 T,M; uniform vec4 pint,dis; uniform vec4 geo; uniform float se,alfa,fio;
float campo(vec2 q,vec4 m,float modo){ float an=geo.y/geo.x; if(modo<.5) return clamp(length((q-m.zw)*vec2(1.,an))/an*.80+(n(q*vec2(9.,12.)+se)*.6+n(q*vec2(26.,36.)+se)*.4-.5)*.42,0.,1.2);
 if(modo<1.5){ vec2 w=normalize(m.zw+1e-5); float s=dot(q-.5,w)*.95+.5,t=dot(q-.5,vec2(-w.y,w.x)); return s*.66+n(vec2(t*26.+se,s*2.4))*.26+n(vec2(t*70.,s*5.+se))*.14; }
 if(modo<2.5){ vec2 g=floor(q*vec2(9.,12.6)); return h(g+se)*.42+(dot(q-.5,normalize(m.zw+1e-5))+.5)*.58; }
 return n(q*vec2(3.6,5.)+se)*.6+n(q*vec2(10.,14.)+se)*.4; }
void main(){ vec3 tx=texture(tex,uv).rgb,c=pow(tx,vec3(2.2)); vec2 tm=geo.xy; float r=tm.x*.047; vec2 q=abs(uv-.5)*tm-(tm*.5-r); float sd=length(max(q,0.))+min(max(q.x,q.y),0.)-r,px=max(fwidth(uv.x)*tm.x,.001); float a=clamp(.5-sd/px,0.,1.)*clamp(x.x/px+.5,0.,1.);
 float l=dot(tx,vec3(.32,.5,.18))+(n(uv*vec2(60.,20.)+se)-.5)*.10; l*=geo.z; vec3 ti=mix(T*.055,T*.85,deg(.27,l)); ti=mix(ti,mix(T,M,.75)*1.12,deg(.58,l));
 if(pint.x>0.){ float f=campo(uv,vec4(0.,0.,pint.zw),pint.y)-(pint.x*1.32-.10); c=mix(ti,c,deg(0.,f)); c=mix(c,mix(T,M,.7)*1.5,deg(0.,f)*deg(-.045,-f)); }
 c=mix(c,vec3(.006,.004,.010),x.w); c=mix(c,mix(T,M,.86)*1.55,x.z);
 if(x.y>0.){ float f=campo(uv,vec4(0.,0.,dis.zw),dis.y)-(x.y*1.36-.12); a*=deg(0.,f); c=mix(c,T*.07,deg(-.15,-f)); c=mix(c,T*1.2,deg(-.085,-f)); c=mix(c,mix(T,M,.8)*1.7,deg(-.035,-f)); }
 if(fio>0.) c=mix(c,mix(T,M,.7)*1.45,deg(-fio,-x.x/px)*step(x.x,500.)); sai(c,a*alfa); }`;
  const FT = COMUM + `in vec2 p; flat in vec4 d; flat in vec3 T; flat in vec3 M; flat in vec4 e; uniform sampler2D tex; void main(){ vec4 c=texture(tex,p*.5+.5); o=c*e.y; br=vec4(0.,0.,0.,c.a*e.y); }`;
  const VP = `#version 300 es
layout(location=0) in vec2 q; out vec2 uv; void main(){ uv=q*.5+.5; gl_Position=vec4(q,0,1); }`;
  const BORRA = `#version 300 es
precision highp float; in vec2 uv; uniform sampler2D tex; uniform vec2 passo; out vec4 o; void main(){ vec4 s=texture(tex,uv)*.227; s+=(texture(tex,uv+passo*1.385)+texture(tex,uv-passo*1.385))*.316; s+=(texture(tex,uv+passo*3.23)+texture(tex,uv-passo*3.23))*.0703; o=s; }`;
  const JUNTA = `#version 300 es
precision highp float; in vec2 uv; uniform sampler2D a,b,c; uniform float k; out vec4 o; void main(){ vec4 s=texture(a,uv); vec3 g=texture(b,uv).rgb*.75+texture(c,uv).rgb*.95; g=g/(1.+g*.35); o=vec4(min(s.rgb+g*k,vec3(1.)),s.a); }`;

  const CAM = {marca:0, portal:0, anel:1, onda:1, sigilo:1, carta:2, fumaca:3, traco:4, cometa:5, peca:6, lasca:6, estrela:7, luz:8, dor:9, texto:10};
  const PASSO_Q = 18, PASSO_F = 15, PASSO_C = 8;

  // ------------------------------------------------------------------ quem desenha
  class Pintor {
    constructor(canvas, escala=1){
      this.cv = canvas; const gl = this.gl = canvas.getContext('webgl2', {alpha:true, premultipliedAlpha:true, antialias:false, depth:false, stencil:false, powerPreference:'high-performance'});
      if (!gl) throw new Error('sem WebGL 2');
      this.escala = escala; this.prog = {}; this.texs = new WeakMap(); this.textos = new Map(); this.brilho = 1; this.desenhos = 0;
      gl.disable(gl.DEPTH_TEST); gl.disable(gl.CULL_FACE); gl.enable(gl.BLEND); gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA); gl.pixelStorei(gl.UNPACK_ALIGNMENT, 1);
      this.quad = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, this.quad); gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1,-1,1,-1,-1,1,1,1]), gl.STATIC_DRAW);
      this.bufQ = gl.createBuffer(); this.bufF = gl.createBuffer(); this.bufC = gl.createBuffer(); this.bufI = gl.createBuffer();
      this.vaoQ = this._vao(()=>{ gl.bindBuffer(gl.ARRAY_BUFFER, this.quad); gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0,2,gl.FLOAT,false,0,0);
        gl.bindBuffer(gl.ARRAY_BUFFER, this.bufQ); [[1,4,0],[2,4,4],[3,4,8],[4,3,12],[5,3,15]].forEach(([l,n,o])=>{ gl.enableVertexAttribArray(l); gl.vertexAttribPointer(l,n,gl.FLOAT,false,PASSO_Q*4,o*4); gl.vertexAttribDivisor(l,1); }); });
      this.vaoF = this._vao(()=>{ gl.bindBuffer(gl.ARRAY_BUFFER, this.bufF); [[0,2,0],[1,2,2],[2,4,4],[3,3,8],[4,3,11]].forEach(([l,n,o])=>{ gl.enableVertexAttribArray(l); gl.vertexAttribPointer(l,n,gl.FLOAT,false,17*4,o*4); }); gl.enableVertexAttribArray(5); gl.vertexAttribPointer(5,3,gl.FLOAT,false,17*4,14*4); });
      this.vaoC = this._vao(()=>{ gl.bindBuffer(gl.ARRAY_BUFFER, this.bufC); [[0,2,0],[1,2,2],[2,4,4]].forEach(([l,n,o])=>{ gl.enableVertexAttribArray(l); gl.vertexAttribPointer(l,n,gl.FLOAT,false,PASSO_C*4,o*4); }); });
      this.vaoP = this._vao(()=>{ gl.bindBuffer(gl.ARRAY_BUFFER, this.quad); gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0,2,gl.FLOAT,false,0,0); });
      this.dadosQ = new Float32Array(PASSO_Q*4096); this.dadosF = new Float32Array(17*65536); this.dadosC = new Float32Array(PASSO_C*24000);
    }
    _vao(f){ const gl = this.gl, v = gl.createVertexArray(); gl.bindVertexArray(v); f(); gl.bindVertexArray(null); return v; }
    _prog(nome){
      if (this.prog[nome]) return this.prog[nome];
      const gl = this.gl, par = nome==='traco' ? [VF,FF] : nome==='carta' ? [VC,FC] : nome==='texto' ? [VQ,FT] : nome==='borra' ? [VP,BORRA] : nome==='junta' ? [VP,JUNTA] : [VQ, COMUM+FQ+FRAG[nome]];
      const pr = gl.createProgram(); [gl.VERTEX_SHADER, gl.FRAGMENT_SHADER].forEach((tp,i)=>{ const s = gl.createShader(tp); gl.shaderSource(s, par[i]); gl.compileShader(s); if (!gl.getShaderParameter(s, gl.COMPILE_STATUS)) throw new Error(nome+': '+gl.getShaderInfoLog(s)); gl.attachShader(pr, s); });
      gl.linkProgram(pr); if (!gl.getProgramParameter(pr, gl.LINK_STATUS)) throw new Error(nome+': '+gl.getProgramInfoLog(pr));
      const u = {}; const n = gl.getProgramParameter(pr, gl.ACTIVE_UNIFORMS); for (let i=0;i<n;i++){ const nm = gl.getActiveUniform(pr,i).name; u[nm] = gl.getUniformLocation(pr, nm); }
      return this.prog[nome] = {pr, u};
    }
    // compila tudo antes do primeiro golpe: sem isso a primeira magia da partida engasga
    nomes(){ return [...Object.keys(FRAG),'traco','carta','texto','borra','junta']; }
    aquece(){ [...Object.keys(FRAG),'traco','carta','texto','borra','junta'].forEach(n=>this._prog(n)); }
    tamanho(w, h){
      const gl = this.gl, W = Math.max(2, Math.round(w*this.escala)), H = Math.max(2, Math.round(h*this.escala)); this.w = w; this.h = h;
      if (this.cv.width === W && this.cv.height === H && this.fbo) return;
      this.cv.width = W; this.cv.height = H;
      const alvo = (w2,h2)=>{ const t = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, t); gl.texImage2D(gl.TEXTURE_2D,0,gl.RGBA8,w2,h2,0,gl.RGBA,gl.UNSIGNED_BYTE,null); [[gl.TEXTURE_MIN_FILTER,gl.LINEAR],[gl.TEXTURE_MAG_FILTER,gl.LINEAR],[gl.TEXTURE_WRAP_S,gl.CLAMP_TO_EDGE],[gl.TEXTURE_WRAP_T,gl.CLAMP_TO_EDGE]].forEach(([a,b])=>gl.texParameteri(gl.TEXTURE_2D,a,b)); return t; };
      (this._lixo||[]).forEach(t=>gl.deleteTexture(t)); (this._lixoF||[]).forEach(f=>gl.deleteFramebuffer(f)); this._lixo = []; this._lixoF = [];
      const quadro = (...ts)=>{ const f = gl.createFramebuffer(); gl.bindFramebuffer(gl.FRAMEBUFFER, f); ts.forEach((t,i)=>gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0+i, gl.TEXTURE_2D, t, 0)); gl.drawBuffers(ts.map((_,i)=>gl.COLOR_ATTACHMENT0+i)); this._lixo.push(...ts); this._lixoF.push(f); return f; };
      this.tA = alvo(W,H); this.tB = alvo(W,H); this.fbo = quadro(this.tA, this.tB); if (this.rb) gl.deleteRenderbuffer(this.rb); this.rb = gl.createRenderbuffer(); gl.bindRenderbuffer(gl.RENDERBUFFER, this.rb); gl.renderbufferStorage(gl.RENDERBUFFER, gl.DEPTH24_STENCIL8, W, H); gl.framebufferRenderbuffer(gl.FRAMEBUFFER, gl.DEPTH_STENCIL_ATTACHMENT, gl.RENDERBUFFER, this.rb);
      this.menores = [4,12].map(k=>{ const a = Math.max(2,W/k|0), b = Math.max(2,H/k|0), t1 = alvo(a,b), t2 = alvo(a,b); return {w:a,h:b,t1,t2,f1:quadro(t1),f2:quadro(t2)}; });
    }
    textura(img){
      let t = this.texs.get(img); if (t) return t; const gl = this.gl; t = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, t); gl.texImage2D(gl.TEXTURE_2D,0,gl.RGBA,gl.RGBA,gl.UNSIGNED_BYTE,img); gl.generateMipmap(gl.TEXTURE_2D);
      [[gl.TEXTURE_MIN_FILTER,gl.LINEAR_MIPMAP_LINEAR],[gl.TEXTURE_MAG_FILTER,gl.LINEAR],[gl.TEXTURE_WRAP_S,gl.CLAMP_TO_EDGE],[gl.TEXTURE_WRAP_T,gl.CLAMP_TO_EDGE]].forEach(([a,b])=>gl.texParameteri(gl.TEXTURE_2D,a,b)); this.texs.set(img, t); return t;
    }
    solta(img){ const t = this.texs.get(img); if (t){ this.gl.deleteTexture(t); this.texs.delete(img); } }
    _texto(txt, c){
      const k = txt+c.hex; if (this.textos.has(k)) return this.textos.get(k);
      const cv = document.createElement('canvas'), x = cv.getContext('2d'), F = '900 120px Cinzel, "Arial Black", Georgia, serif'; x.font = F; const w = Math.ceil(x.measureText(txt).width)+60; cv.width = w; cv.height = 170; x.font = F; x.textAlign = 'center'; x.textBaseline = 'middle'; x.lineJoin = 'round';
      x.strokeStyle = '#150a06'; x.lineWidth = 26; x.strokeText(txt, w/2, 90); x.strokeStyle = c.hex; x.lineWidth = 9; x.strokeText(txt, w/2, 90); x.fillStyle = c.claro; x.fillText(txt, w/2, 90);
      const gl = this.gl, t = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, t); gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, true); gl.texImage2D(gl.TEXTURE_2D,0,gl.RGBA,gl.RGBA,gl.UNSIGNED_BYTE,cv); gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, false); gl.generateMipmap(gl.TEXTURE_2D); gl.texParameteri(gl.TEXTURE_2D,gl.TEXTURE_MIN_FILTER,gl.LINEAR_MIPMAP_LINEAR); gl.texParameteri(gl.TEXTURE_2D,gl.TEXTURE_WRAP_S,gl.CLAMP_TO_EDGE); gl.texParameteri(gl.TEXTURE_2D,gl.TEXTURE_WRAP_T,gl.CLAMP_TO_EDGE);
      const r = {t, prop:w/170}; this.textos.set(k, r); return r;
    }
    // ---- o que as peças chamam
    q(nome, x, y, hw, hh, rot, alfa, a, b, c, d, cr){ const l = this.lote(nome), i = l.n*PASSO_Q, D = l.d; if (l.n >= 2000) return; D[i]=x; D[i+1]=y; D[i+2]=hw; D[i+3]=hh; D[i+4]=rot; D[i+5]=alfa; D[i+6]=0; D[i+7]=0; D[i+8]=a; D[i+9]=b; D[i+10]=c; D[i+11]=d; D[i+12]=cr.T[0]; D[i+13]=cr.T[1]; D[i+14]=cr.T[2]; D[i+15]=cr.M[0]; D[i+16]=cr.M[1]; D[i+17]=cr.M[2]; l.n++; }
    lote(nome){ if (this.at && this.at.nome === nome && this.at.n < 2000) return this.at; this.despeja(); return this.at = {nome, n:0, d:this.dadosQ}; }
    faixa(g, o){ if (!this.at || this.at.nome !== 'traco' || (this.at.n + g.nv) * 17 > this.dadosF.length){ this.despeja(); this.at = {nome:'traco', n:0}; }
      const D = this.dadosF; let i = this.at.n*17; const V = g.v, c = o.cor, dx = o.dx||0, dy = o.dy||0;
      for (let k=0;k<g.nv;k++){ const j = k*4; D[i]=V[j]+dx; D[i+1]=V[j+1]+dy; D[i+2]=V[j+2]; D[i+3]=V[j+3]; D[i+4]=o.cabeca; D[i+5]=o.some; D[i+6]=o.sem; D[i+7]=g.comp; D[i+8]=o.pelos; D[i+9]=o.alfa; D[i+10]=o.cheia; D[i+11]=c.T[0]; D[i+12]=c.T[1]; D[i+13]=c.T[2]; D[i+14]=c.M[0]; D[i+15]=c.M[1]; D[i+16]=c.M[2]; i += 17; } this.at.n += g.nv; }
    texto(txt, x, y, alt, rot, alfa, c){ const t = this._texto(txt, c); this.despeja(); this.at = {nome:'texto', n:0, d:this.dadosQ, tex:t.t}; const s = this.at; this.q2(s, x, y, alt*t.prop*.5, alt*.5, rot, alfa, c); this.despeja(); }
    q2(l, x, y, hw, hh, rot, alfa, c){ const D = l.d; D.set([x,y,hw,hh,rot,alfa,0,0,0,0,0,0,...c.T,...c.M], 0); l.n = 1; }
    // vértices já calculados: [x,y,u,v,borda,some,claro,escuro]*n
    carta(img, D, n, o){
      if (!img || (img instanceof HTMLImageElement && !img.naturalWidth)) return; this.despeja(); const gl = this.gl, P = this._prog('carta'); gl.useProgram(P.pr); gl.bindVertexArray(this.vaoC); gl.bindBuffer(gl.ARRAY_BUFFER, this.bufC); gl.bufferData(gl.ARRAY_BUFFER, D.subarray(0, n*PASSO_C), gl.DYNAMIC_DRAW); this._unif(P);
      gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, this.textura(img)); gl.uniform1i(P.u.tex, 0); gl.uniform3fv(P.u.T, o.cor.T); gl.uniform3fv(P.u.M, o.cor.M); gl.uniform4fv(P.u.pint, o.pint||[0,0,0,0]); gl.uniform4fv(P.u.dis, o.dis||[0,0,0,0]); gl.uniform4f(P.u.geo, o.w, o.h, o.cor.tom||1, 0); gl.uniform1f(P.u.se, o.sem||0); gl.uniform1f(P.u.alfa, o.alfa??1); gl.uniform1f(P.u.fio, o.fio||0);
      gl.drawArrays(gl.TRIANGLES, 0, n); this.desenhos++;
    }
    _unif(P){ const gl = this.gl; gl.uniform2f(P.u.tela, this.w, this.h); gl.uniform3f(P.u.desl, this.dx, this.dy, this.zz); }
    despeja(){
      const l = this.at; this.at = null; if (!l || !l.n) return; const gl = this.gl, P = this._prog(l.nome); gl.useProgram(P.pr); this._unif(P); this.desenhos++;
      if (l.nome === 'traco'){ gl.bindVertexArray(this.vaoF); gl.bindBuffer(gl.ARRAY_BUFFER, this.bufF); gl.bufferData(gl.ARRAY_BUFFER, this.dadosF.subarray(0, l.n*17), gl.DYNAMIC_DRAW); gl.drawArrays(gl.TRIANGLES, 0, l.n); return; }
      if (l.tex){ gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, l.tex); gl.uniform1i(P.u.tex, 0); }
      gl.bindVertexArray(this.vaoQ); gl.bindBuffer(gl.ARRAY_BUFFER, this.bufQ); gl.bufferData(gl.ARRAY_BUFFER, l.d.subarray(0, l.n*PASSO_Q), gl.DYNAMIC_DRAW); gl.drawArraysInstanced(gl.TRIANGLE_STRIP, 0, 4, l.n);
    }
    // lista = [{cena, t, x, y, esc, corta:[x,y,w,h]}] em pixels da tela
    pinta(lista){
      const gl = this.gl, W = this.cv.width, H = this.cv.height, e = this.escala; this.desenhos = 0; this._masc = null;
      gl.bindFramebuffer(gl.FRAMEBUFFER, this.fbo); gl.viewport(0,0,W,H); gl.disable(gl.SCISSOR_TEST); gl.clearColor(0,0,0,0); gl.clearStencil(0); gl.stencilMask(255); gl.clear(gl.COLOR_BUFFER_BIT|gl.STENCIL_BUFFER_BIT); gl.enable(gl.BLEND);
      for (const a of lista){
        if (a.corta){ const [x,y,w,h] = a.corta; gl.enable(gl.SCISSOR_TEST); gl.scissor(Math.round(x*e), Math.round(H-(y+h)*e), Math.max(0,Math.round(w*e)), Math.max(0,Math.round(h*e))); } else gl.disable(gl.SCISSOR_TEST);
        const tr = a.cena.tremor(a.t, a.tranco ?? 1), X = a.x + tr[0]*(a.esc||1), Y = a.y + tr[1]*(a.esc||1); this.dx = a.mx ?? X; this.dy = a.my ?? Y; this.zz = a.esc||1; this.recorta(a.mascara); if (a.antes) a.antes(this); this.despeja(); this.dx = X; this.dy = Y; a.cena.desenha(this, a.cena.tempo(a.t)); this.despeja(); this.chao(false);
      }
      gl.disable(gl.SCISSOR_TEST); gl.disable(gl.BLEND); gl.bindVertexArray(this.vaoP); const B = this._prog('borra'); gl.useProgram(B.pr); gl.uniform1i(B.u.tex, 0); gl.activeTexture(gl.TEXTURE0);
      let fonte = this.tB; for (const m of this.menores){ gl.viewport(0,0,m.w,m.h); [[m.f1,fonte,1/m.w,0],[m.f2,m.t1,0,1/m.h],[m.f1,m.t2,1/m.w,0],[m.f2,m.t1,0,1/m.h]].forEach(([f,t,a,b])=>{ gl.bindFramebuffer(gl.FRAMEBUFFER, f); gl.bindTexture(gl.TEXTURE_2D, t); gl.uniform2f(B.u.passo, a, b); gl.drawArrays(gl.TRIANGLE_STRIP,0,4); }); fonte = m.t2; }
      gl.bindFramebuffer(gl.FRAMEBUFFER, null); gl.viewport(0,0,W,H); const J = this._prog('junta'); gl.useProgram(J.pr); [[this.tA,'a'],[this.menores[0].t2,'b'],[this.menores[1].t2,'c']].forEach(([t,k],i)=>{ gl.activeTexture(gl.TEXTURE0+i); gl.bindTexture(gl.TEXTURE_2D, t); gl.uniform1i(J.u[k], i); }); gl.uniform1f(J.u.k, this.brilho); gl.drawArrays(gl.TRIANGLE_STRIP,0,4); gl.activeTexture(gl.TEXTURE0); gl.bindVertexArray(null);
    }
    recorta(l){ this.temMasc = !!(l && l.length); this.noChao = false; if (!this.temMasc || l === this._masc) return; this._masc = l; const gl = this.gl, c = CORES.W; gl.enable(gl.STENCIL_TEST); gl.stencilFunc(gl.ALWAYS,1,255); gl.stencilOp(gl.KEEP,gl.KEEP,gl.REPLACE); gl.colorMask(false,false,false,false); for (const m of l) this.q('mascara', m.x, m.y, m.w/2*(m.esc??1), m.h/2*(m.esc??1), m.rot||0, 1, m.w/2, m.h/2, 0, 0, c); this.despeja(); gl.colorMask(true,true,true,true); gl.disable(gl.STENCIL_TEST); }
    chao(liga){ liga = liga && this.temMasc; if (liga === this.noChao) return; this.despeja(); const gl = this.gl; this.noChao = liga; if (liga){ gl.enable(gl.STENCIL_TEST); gl.stencilFunc(gl.EQUAL,0,255); gl.stencilOp(gl.KEEP,gl.KEEP,gl.KEEP); } else gl.disable(gl.STENCIL_TEST); }
    limpa(){ const gl = this.gl; gl.bindFramebuffer(gl.FRAMEBUFFER, null); gl.disable(gl.SCISSOR_TEST); gl.clearColor(0,0,0,0); gl.clear(gl.COLOR_BUFFER_BIT); }
  }

  // ------------------------------------------------------------------ geometria
  const PERFIL = { lamina:u=>Math.pow(limita(u),.75)*Math.pow(limita((1-u)*5.5+.10),.5)*(.55+.45*Math.sin(Math.PI*Math.pow(u,1.6))), reta:u=>Math.pow(Math.sin(Math.PI*Math.pow(limita(u,1e-4,.9999),.62)),.8), cheia:u=>Math.sqrt(limita(u*7)*limita((1-u)*7)), fina:u=>Math.pow(limita(1-u),.6)*limita(u*9+.2), cresce:u=>Math.pow(limita(u),.55)*limita((1-u)*8+.05) };
  // fita ao longo de pontos [[x,y],...]; lado 0 = no meio, 1 = para a esquerda, -1 = para a direita
  function fita(pts, larg, perfil, lado, unid){
    const N = pts.length, F = 4, L = [], R = []; let comp = 0;
    for (let i=0;i<N;i++){ const a = pts[Math.max(0,i-1)], b = pts[Math.min(N-1,i+1)], dx = b[0]-a[0], dy = b[1]-a[1], l = Math.hypot(dx,dy)||1, nx = -dy/l, ny = dx/l, w = larg*PERFIL[perfil](i/(N-1)); if (i) comp += Math.hypot(pts[i][0]-pts[i-1][0], pts[i][1]-pts[i-1][1]);
      const e = lado===0 ? [w/2,-w/2] : lado>0 ? [w,0] : [0,-w]; L.push([pts[i][0]+nx*e[0], pts[i][1]+ny*e[0]]); R.push([pts[i][0]+nx*e[1], pts[i][1]+ny*e[1]]); }
    const v = new Float32Array((N-1)*F*6*4); let k = 0; const de = lado<0 ? L : R, pa = lado<0 ? R : L;     // V = 1 é sempre o fio de fora
    const P = (i,j)=>{ const a = lado>0 ? L[i] : de[i], b = lado>0 ? R[i] : pa[i], f = j/F; v[k++] = a[0]+(b[0]-a[0])*f; v[k++] = a[1]+(b[1]-a[1])*f; v[k++] = i/(N-1); v[k++] = f; };
    for (let i=0;i<N-1;i++) for (let j=0;j<F;j++){ P(i,j); P(i+1,j); P(i+1,j+1); P(i,j); P(i+1,j+1); P(i,j+1); }
    return {v, nv:k/4, comp:comp/unid};
  }
  const reta = (a, b, n=24)=>Array.from({length:n+1},(_,i)=>[mistura(a[0],b[0],i/n), mistura(a[1],b[1],i/n)]);
  const curva = (a, c, b, n=30)=>Array.from({length:n+1},(_,i)=>{ const u=i/n, k=1-u; return [k*k*a[0]+2*k*u*c[0]+u*u*b[0], k*k*a[1]+2*k*u*c[1]+u*u*b[1]]; });
  const arcoP = (x,y,rx,ry,a0,a1,giro=0,n)=>{ n = n || Math.max(18, Math.abs(a1-a0)*9|0); const c = Math.cos(giro), s = Math.sin(giro); return Array.from({length:n+1},(_,i)=>{ const a = mistura(a0,a1,i/n), px = Math.cos(a)*rx, py = Math.sin(a)*ry; return [x+px*c-py*s, y+px*s+py*c]; }); };
  // corta um polígono pela reta que passa em (x,y) com normal (nx,ny): fica com o lado positivo
  function apara(pol, x, y, nx, ny){ const s = []; for (let i=0;i<pol.length;i++){ const a = pol[i], b = pol[(i+1)%pol.length], da = (a[0]-x)*nx+(a[1]-y)*ny, db = (b[0]-x)*nx+(b[1]-y)*ny; if (da>=0) s.push(a); if (da*db<0){ const k = da/(da-db); s.push([a[0]+(b[0]-a[0])*k, a[1]+(b[1]-a[1])*k]); } } return s; }
  const RET = (w,h)=>[[-w/2,-h/2],[w/2,-h/2],[w/2,h/2],[-w/2,h/2]];
  const Corta = {   // pedaços de uma carta, em pixels a partir do centro dela
    cacos(w,h,n,rn,ix=0,iy=0){ const p = []; for (let i=0;i<n;i++){ const a = rn(0,6.283), r = Math.pow(rn(0,1),.75); p.push([ix+Math.cos(a)*r*w*.72, iy+Math.sin(a)*r*h*.72]); } return p.map((q,i)=>{ let pol = RET(w,h); for (let j=0;j<n && pol.length;j++) if (j!==i){ const o = p[j]; pol = apara(pol,(q[0]+o[0])/2,(q[1]+o[1])/2,q[0]-o[0],q[1]-o[1]); } return pol; }).filter(q=>q.length>2); },
    faixas(w,h,ang,cortes){ const nx = Math.cos(ang), ny = Math.sin(ang), l = [-9e3,...cortes,9e3]; return l.slice(1).map((b,i)=>apara(apara(RET(w,h), nx*l[i], ny*l[i], nx, ny), nx*b, ny*b, -nx, -ny)).filter(q=>q.length>2); },
    blocos(w,h,nx,ny){ const s = []; for (let j=0;j<ny;j++) for (let i=0;i<nx;i++){ const x = -w/2+i*w/nx, y = -h/2+j*h/ny; s.push([[x,y],[x+w/nx,y],[x+w/nx,y+h/ny],[x,y+h/ny]]); } return s; } };

  // ------------------------------------------------------------------ a cena
  let BUF = new Float32Array(PASSO_C*30000);
  class Cena {
    constructor({W=92, sem=7, w=0, h=0}={}){ this.W = W; this.w = w; this.h = h; this.r = sorteio(sem*7919+13); this.itens = []; this.pausas = []; this.tremes = []; this.quadros = []; this.sons = []; this.escondidas = []; this.corpos = []; this.trocas = []; this.fim = 0; this.contatoT = 0; }
    rn(a=0,b=1){ return a+this.r()*(b-a); }
    um(l){ return l[Math.floor(this.r()*l.length)]; }
    add(tipo, t0, dur, f, cam){ this.itens.push({tipo, t0, dur, f, cam:cam ?? CAM[tipo] ?? 4, i:this.itens.length}); this.fim = Math.max(this.fim, t0+dur); this._ord = null; }
    pausa(t, s){ this.pausas.push([t,s]); this.pausas.sort((a,b)=>a[0]-b[0]); }
    treme(t, f){ this.tremes.push([t,f]); }
    quadro(t, s, modo=0){ this.quadros.push([t,s,modo]); }
    som(t, nome, arg){ this.sons.push([t,nome,arg]); }
    esconde(ref, t, ate=1e9){ this.escondidas.push([ref,t,ate]); }
    corpo(ref, t0, dur, f){ this.corpos.push({ref,t0,dur,f}); this.fim = Math.max(this.fim, t0+dur); }
    dura(){ return this.fim + this.pausas.reduce((s,p)=>s+p[1],0); }
    tempo(real){ let t = real; for (const [q,s] of this.pausas){ if (t <= q) break; t = t < q+s ? q : t-s; } return t; }      // o mundo para no impacto
    noReal(t){ let r = t; for (const [q,s] of this.pausas) if (q < t) r += s; return r; }
    tremor(real, k=1){ let x = 0, y = 0; for (const [t,f] of this.tremes){ const d = real - this.noReal(t); if (d < 0) continue; const tr = Math.max(0, f - d*2.2); if (tr <= 0) continue; const m = 13*tr*tr*(this.W/92)*k; x += Math.sin(d*77+t*9)*m; y += Math.cos(d*69+t*5)*m; } return [x,y]; }
    desenha(R, t){ const l = this._ord = this._ord || this.itens.slice().sort((a,b)=>a.cam-b.cam || a.i-b.i); for (const p of l){ const d = t-p.t0; if (d < 0 || d >= p.dur) continue; R.chao(p.cam <= 1); p.f(R, d/p.dur, d); } }

    // ---- peças do kit
    estrela(t, x, y, r, c, {dur=.2, pontas=13, giro=null, sx=1}={}){ const s = this.rn(0,9), g = giro ?? this.rn(0,6.28); this.add('estrela', t, dur, (R,u)=>{ const k = r*(.45+.65*sai4(u)); R.q('estrela', x, y, k*sx, k, g, 1, u, s, pontas, 0, c); }); }
    anel(t, x, y, r, c, {dur=.42, gros=.32, sy=1, cam, giro=0}={}){ const s = this.rn(0,9); this.add('anel', t, dur, (R,u)=>R.q('anel', x, y, r, r*sy, giro, 1, u, s, gros, 0, c), cam); }
    fumaca(t, x, y, n, c, {raio=.3, vel=2.4, tam=.42, dur=.6, sobe=.5, brasa=1, ang=null, abre=6.28, espalha=0, cam}={}){ const W = this.W;
      for (let i=0;i<n;i++){ const a = ang===null ? i/n*6.283+this.rn(-.4,.4) : ang+this.rn(-abre/2,abre/2), v = W*vel*this.rn(.45,1.1), x0 = x+Math.cos(a)*W*raio*this.rn(.2,1)+this.rn(-1,1)*W*espalha, y0 = y+Math.sin(a)*W*raio*this.rn(.2,1)+this.rn(-1,1)*W*espalha*.6, s = this.rn(0,1), tm = W*tam*this.rn(.7,1.25), g = this.rn(0,6.28);
        this.add('fumaca', t+this.rn(0,.05), dur*this.rn(.8,1.2), (R,u,d)=>{ const k = (1-Math.exp(-4*d))/4, z = tm*(.35+.65*(1-Math.pow(1-u,3.5))); R.q('fumaca', x0+Math.cos(a)*v*k, y0+Math.sin(a)*v*k-sobe*W*d, z, z, g, 1, u, s, brasa, 0, c); }, cam); } }
    lascas(t, x, y, ang, abre, n, c, {vel=7, dur=.5, tam=.10, peso=2.2, espalha=.1}={}){ const W = this.W;
      for (let i=0;i<n;i++){ const a = ang+this.rn(-abre/2,abre/2), v = W*vel*Math.pow(this.rn(.12,1),.8), vx = Math.cos(a)*v, vy = Math.sin(a)*v, x0 = x+this.rn(-1,1)*W*espalha, y0 = y+this.rn(-1,1)*W*espalha, fx = this.um([0,1,1,2]), z = W*tam*this.rn(.55,1.35), g = W*peso*this.rn(.5,1.3);
        this.add('lasca', t, dur*this.rn(.55,1.2), (R,u,d)=>{ const k = (1-Math.exp(-3.2*d))/3.2, e = Math.exp(-3.2*d), qx = vx*e, qy = vy*e+2*g*d, l = Math.hypot(qx,qy)*.035/W, z2 = z*(1-u*u); R.q('lasca', x0+vx*k, y0+vy*k+g*d*d, z2*.42, z2*(.8+Math.min(l*7,4.2)), Math.atan2(qy,qx)-Math.PI/2, 1, fx, 0, 0, 0, c); }); } }
    // peças que voam com desenho próprio: 0 folha 1 pena 2 corvo 3 gota 4 cristal 5 bloco 6 pétala 7 brasa
    pecas(t, tipo, x, y, n, c, {ang=0, abre=6.28, vel=4, freio=2.6, dur=1.1, tam=.16, peso=.5, giro=5, tombo=7, balanco=.25, espalha=.15, espY=null, atraso=.05, some=1, cam}={}){ const W = this.W;
      for (let i=0;i<n;i++){ const a = ang+this.rn(-abre/2,abre/2), v = W*vel*Math.pow(this.rn(.1,1),.7), vx = Math.cos(a)*v, vy = Math.sin(a)*v, x0 = x+this.rn(-1,1)*W*espalha, y0 = y+this.rn(-1,1)*W*(espY ?? espalha), s = this.rn(0,9), z = W*tam*this.rn(.65,1.3), r0 = this.rn(0,6.28), vr = giro*this.rn(-1,1), tb = this.rn(0,6.28), vt = tombo*this.rn(.6,1.3), fb = this.rn(0,6.28), g = W*peso*this.rn(.6,1.3);
        this.add('peca', t+this.rn(0,atraso), dur*this.rn(.65,1.2), (R,u,d)=>{ const k = (1-Math.exp(-freio*d))/freio, px = x0+vx*k+Math.sin(fb+d*5)*W*balanco*d, py = y0+vy*k+g*d*d, e = Math.exp(-freio*d), nasce = Math.min(1,.5+d*9), z2 = z*nasce*(some ? 1-Math.pow(u,5)*.6 : 1);
          let rot = r0+vr*d, w = Math.cos(tb+vt*d); if (tipo===2){ rot = Math.atan2(vy*e+2*g*d, vx*e)+Math.PI/2; w = tb+d*vt*3; } else if (tipo===3) rot = Math.atan2(vy*e+2*g*d, vx*e)+Math.PI/2+Math.PI; else if (tipo===4||tipo===5||tipo===7) w = 1; R.q('peca', px, py, tipo===3?z2*.8:z2, z2, rot, 1, some?u:0, s, tipo, w, c); }, cam); } }
    luz(t, x, y, r, c, dur=.18, f=.5){ this.add('luz', t, dur, (R,u)=>R.q('luz', x, y, r, r, 0, f*(1-u)*(1-u), 0,0,0,0, c)); }
    marca(t, x, y, r, c, {tipo=1, dur=2.2, sy=1}={}){ const s = this.rn(0,9); this.add('marca', t, dur, (R,u,d)=>R.q('marca', x, y, r, r*sy, 0, 1, d, s, tipo, dur, c)); }
    racha(t, x, y, r, c, {n=7, larg=.13, sy=1, espera=.45, some=.7}={}){ const W = this.W, a0 = this.rn(0,6.28); for (let i=0;i<n;i++){ let a = a0+i/n*6.283+this.rn(-.25,.25), L = r*this.rn(.55,1.05), px = x+Math.cos(a)*W*.08, py = y+Math.sin(a)*W*.08; const P = []; const seg = 4; for (let k=0;k<seg;k++){ const b = a+this.rn(-.62,.62), qx = px+Math.cos(b)*L/seg, qy = py+Math.sin(b)*L/seg*sy; for (let j=0;j<4;j++) P.push([mistura(px,qx,j/4), mistura(py,qy,j/4)]); px = qx; py = qy; if (k===1 && this.r()<.6){ const e = b+this.um([-1,1])*this.rn(.6,1.0), l = L*this.rn(.22,.38); this.traco(t+.05, [[qx,qy],[qx+Math.cos(e)*l*.5,qy+Math.sin(e)*l*.5*sy],[qx+Math.cos(e+.3)*l,qy+Math.sin(e+.3)*l*sy]], W*larg*.6, c, {risca:.06, espera, some, perfil:'fina', pelos:6, cam:0}); } } P.push([px,py]); this.traco(t, P, W*larg*this.rn(.8,1.3), c, {risca:.08, espera, some, perfil:'fina', pelos:7, cam:0}); } }
    portal(t, x, y, r, c, {abre=.18, fica=.4, fecha=.2, vazio=1, sy=1, cam, giro=1}={}){ const s = this.rn(0,9), T = abre+fica+fecha; this.add('portal', t, T, (R,u,d)=>{ const k = d < abre ? mola(d/abre,1.4) : d > abre+fica ? 1-entra2((d-abre-fica)/fecha) : 1; R.q('portal', x, y, r*k, r*k*sy, 0, 1, d*giro, s, vazio, 0, c); }, cam); }
    sigilo(t, x, y, r0, r1, c, {risca=.16, dur=.6, giro=.4, sy=1, cam}={}){ const s = this.rn(0,9); this.add('sigilo', t, dur, (R,u,d)=>{ const r = mistura(r0,r1,sai3(d/(dur*.55))); R.q('sigilo', x, y, r, r*sy, 0, 1, giro*d, s, limita(d/risca), limita((u-.7)/.3), c); }, cam); }
    // pincelada por um caminho
    traco(t, pts, larg, c, {risca=.09, some=.25, espera=0, perfil='lamina', lado=0, pelos=22, cheia=null, cam, alfa=1, solta=null, curvaRisca=2.2}={}){ const g = fita(pts, larg, perfil, lado, this.W*.62), s = this.rn(0,9), ch = cheia ?? (lado===0?1:0), T = risca+espera+some;
      this.add('traco', t, T, (R,u,d)=>{ const cab = d < risca ? 1-Math.pow(1-d/risca, curvaRisca) : 1, sm = Math.pow(limita((d-risca*.9-espera)/some), .75), q = solta ? solta(d) : null; R.faixa(g, {cabeca:cab*1.03, some:sm, sem:s, pelos, alfa, cheia:ch, cor:c, dx:q?q[0]:0, dy:q?q[1]:0}); }, cam); }
    arco(t, x, y, r, a0, a1, larg, c, o={}){ this.traco(t, arcoP(x,y,r*(o.rx||1),r*(o.ry||1),a0,a1,o.giro||0), larg, c, Object.assign({lado:a1>a0?1:-1}, o)); }
    // corte reto e curvo que atravessa um ponto na direção ang
    risca(t, x, y, ang, comp, larg, c, o={}){ const b = o.barriga ?? .16, dx = Math.cos(ang), dy = Math.sin(ang), a = [x-dx*comp*.55, y-dy*comp*.55], z = [x+dx*comp*.5, y+dy*comp*.5]; this.traco(t, curva(a, [x-dy*comp*b*2, y+dx*comp*b*2], z), larg, c, Object.assign({lado:b>0?-1:1}, o)); }
    // cabeça com cauda por um caminho f(u) -> [x,y]
    cometa(t, dur, f, larg, c, {cauda=.09, contorno=.14, acel=u=>u, encolhe=0, cam}={}){ const s = this.rn(0,9); this.add('cometa', t, dur, (R,u,d)=>{ const e = acel(u), [x,y] = f(e), [x2,y2] = f(Math.max(0, acel(Math.max(0,(d-cauda)/dur)))), dx = x-x2, dy = y-y2, l = Math.max(Math.hypot(dx,dy), larg*.6), w = larg*(1-encolhe*u)*Math.min(1,.5+u*5), nx = dx/(Math.hypot(dx,dy)||1), ny = dy/(Math.hypot(dx,dy)||1), T = l+w; R.q('cometa', x+nx*w-nx*T/2, y+ny*w-ny*T/2, w, T/2, Math.atan2(-ny,-nx)-Math.PI/2, 1, d, s, contorno, T/w, c); }, cam); }
    // relâmpago: galhos quebrados que mudam de forma a cada piscada
    raio(t, a, b, larg, c, {piscadas=4, cada=.045, galhos=3, some=.12, torto=.16}={}){ const L = Math.hypot(b[0]-a[0], b[1]-a[1]), nx = -(b[1]-a[1])/L, ny = (b[0]-a[0])/L;
      const quebra = (p,q,n,k)=>{ const l = [p]; let v = 0; for (let i=1;i<n;i++){ const u = i/n; v = this.rn(-1,1)*k; l.push([mistura(p[0],q[0],u)+nx*v, mistura(p[1],q[1],u)+ny*v]); } l.push(q); const s = []; for (let i=0;i<l.length-1;i++) for (let j=0;j<4;j++) s.push([mistura(l[i][0],l[i+1][0],j/4), mistura(l[i][1],l[i+1][1],j/4)]); s.push(q); return s; };
      for (let i=0;i<piscadas;i++){ const fim = i===piscadas-1, t1 = t+i*cada, p = quebra(a,b,8,L*torto*(1-.35*i/piscadas)); this.traco(t1, p, larg*(i?1:.7)*(fim?1.15:1), c, {risca:.012, some:fim?some:.02, espera:fim?.03:cada-.03, perfil:'cheia', pelos:9, cam:5});
        for (let g=0;g<galhos;g++){ const k = 6+Math.floor(this.rn(0,.75)*p.length), o = p[Math.min(p.length-3,k)], an = Math.atan2(b[1]-a[1],b[0]-a[0])+this.rn(.4,.9)*this.um([-1,1]), l = L*this.rn(.12,.26); this.traco(t1, quebra(o,[o[0]+Math.cos(an)*l,o[1]+Math.sin(an)*l],3,l*.2), larg*.45, c, {risca:.012, some:.03, espera:cada-.03, perfil:'fina', pelos:7, cam:5}); } } }
    onda(t, x, y, f, c, {dur=.9, larg=.3, sy=1, some=.75}={}){ const s = this.rn(0,9); this.add('onda', t, dur, (R,u,d)=>{ const r = f(d); if (r > 1) R.q('onda', x, y, r, r*sy, 0, 1, d, s, Math.min(.95, larg*this.W*3/Math.max(r,this.W)), limita((u-some)/(1-some)), c); }); }
    numero(t, x, y, txt, c, {alt=.6, dur=.9, sobe=.5}={}){ const W = this.W, g = this.rn(-.08,.08); this.add('texto', t, dur, (R,u,d)=>{ const p = d < .07 ? mistura(.5,1.45,d/.07) : mistura(1.45,1,sai3((d-.07)/.16)); R.texto(txt, x, y-sobe*W*sai3(u), alt*W*p, g, 1-entra3((u-.7)/.3), c); }); }
    dor(t, f=1, de=[0,0], c=CORES.VERM){ const w = this.w, h = this.h, s = this.rn(0,9), T = f/1.5; this.add('dor', t, T, (R,u,d)=>R.q('dor', w/2, h/2, w/2*1.04, h/2*1.04, 0, 1, suave(0,.8,f-d*1.5), s, de[0], de[1], c)); }

    // ---- a carta que sai: um pano com a imagem dela, que torce, é sugado, vira tinta e some rasgando
    // f(u, d) devolve {x,y (deslocamento), rot, esc, sx, sy, suga, px, py, torce, claro, escuro, pinta, pintaModo, pix, piy, some, modo, mx, my, alfa}
    carta(ref, t, dur, c, f){ const sem = this.rn(0,9), NX = 8, NY = 11; this.add('carta', t, dur, (R,u,d)=>{ const s = f(u,d), D = BUF; let k = 0; const co = Math.cos((ref.rot||0)+(s.rot||0)), se = Math.sin((ref.rot||0)+(s.rot||0)), ex = (s.esc??1)*(s.sx??1), ey = (s.esc??1)*(s.sy??1), cx = ref.x+(s.x||0), cy = ref.y+(s.y||0), P = [];
      const dm = Math.hypot(ref.w,ref.h)*.75;
      for (let j=0;j<=NY;j++) for (let i=0;i<=NX;i++){ let a = (i/NX-.5)*ref.w*ex, b = (j/NY-.5)*ref.h*ey; if (s.dobra) b += Math.sin(i/NX*Math.PI)*s.dobra*ref.h; let x = cx+a*co-b*se, y = cy+a*se+b*co;
        if (s.suga || s.torce){ const qx = s.px-x, qy = s.py-y, l = Math.hypot(qx,qy), g = limita((s.suga||0)*1.9-(l/dm)*.9*Math.min(1,(s.suga||0)*6)), e = g*g*(3-2*g), an = (s.torce||0)*(.25+.75*e)*limita(1.4-l/(dm*1.6)); const vx = -qx*(1-e), vy = -qy*(1-e), ca = Math.cos(an), sa = Math.sin(an); x = s.px+vx*ca-vy*sa; y = s.py+vx*sa+vy*ca; } P.push(x,y); }
      const V = (i,j)=>{ const q = (j*(NX+1)+i)*2; D[k++]=P[q]; D[k++]=P[q+1]; D[k++]=i/NX; D[k++]=j/NY; D[k++]=999; D[k++]=s.some||0; D[k++]=s.claro||0; D[k++]=s.escuro||0; };
      for (let j=0;j<NY;j++) for (let i=0;i<NX;i++){ V(i,j); V(i+1,j); V(i+1,j+1); V(i,j); V(i+1,j+1); V(i,j+1); }
      R.carta(ref.img, D, k/8, {w:ref.w, h:ref.h, cor:s.cor||c, sem, alfa:s.alfa??1, pint:[s.pinta||0, s.pintaModo||0, s.pix??.5, s.piy??.5], dis:[0, s.modo||0, s.mx??0, s.my??-1]}); }); }
    // a carta em pedaços: g(p, i, u, d) devolve {x,y,rot,esc,tb (tombo: cosseno),some,claro,escuro}; p = {cx,cy,a (sorte 0..1),ang,dist}
    pedacos(ref, t, dur, pols, c, o, g){ const sem = this.rn(0,9), ro = ref.rot||0, C = Math.cos(ro), S = Math.sin(ro);
      const ps = pols.map(pol=>{ let ar = 0, cx = 0, cy = 0; pol.forEach((a,i)=>{ const b = pol[(i+1)%pol.length], z = a[0]*b[1]-b[0]*a[1]; ar += z; cx += (a[0]+b[0])*z; cy += (a[1]+b[1])*z; }); cx /= 3*ar; cy /= 3*ar;
        const inteira = pol.map((a,i)=>{ const b = pol[(i+1)%pol.length], l = Math.hypot(b[0]-a[0],b[1]-a[1])||1, dist = Math.abs((b[0]-a[0])*(a[1]-cy)-(a[0]-cx)*(b[1]-a[1]))/l; return dist; }); return {pol, cx, cy, d:inteira, a:this.rn(), b:this.rn(), c:this.rn(-1,1), ang:Math.atan2(cy-(o.iy||0), cx-(o.ix||0)), dist:Math.hypot(cx-(o.ix||0), cy-(o.iy||0))/ref.h}; });
      this.add('carta', t, dur, (R,u,d)=>{ const D = BUF; let k = 0; ps.forEach((p,i)=>{ const s = g(p,i,u,d); if (!s || s.esc === 0 || k > D.length-400) return; const co = Math.cos(s.rot||0), si = Math.sin(s.rot||0), e = s.esc??1, tb = s.tb===undefined?1:s.tb, sgn = Math.max(.08,Math.abs(tb)), esc2 = (s.escuro||0)+(tb<0?.82:0);
          const V = (px,py,bd)=>{ const a = (px-p.cx)*e*sgn, b = (py-p.cy)*e, qx = p.cx+(s.x||0)+a*co-b*si, qy = p.cy+(s.y||0)+a*si+b*co; D[k++]=ref.x+qx*C-qy*S; D[k++]=ref.y+qx*S+qy*C; D[k++]=px/ref.w+.5; D[k++]=py/ref.h+.5; D[k++]=bd; D[k++]=s.some||0; D[k++]=s.claro||0; D[k++]=Math.min(1,esc2); };
          for (let j=0;j<p.pol.length;j++){ const a = p.pol[j], b = p.pol[(j+1)%p.pol.length]; V(p.cx,p.cy,p.d[j]*e); V(a[0],a[1],0); V(b[0],b[1],0); } });
        if (k) R.carta(ref.img, D, k/8, {w:ref.w, h:ref.h, cor:c, sem, fio:o.fio??1.6, pint:o.pinta?o.pinta(u,d):[0,0,.5,.5], dis:[0, o.modo??3, o.mx??0, o.my??-1], alfa:1}); }); }
  }
  return {CORES, Cena, Pintor, Corta, limita, mistura, sai3, sai4, entra2, entra3, suave, mola, reta, curva, arcoP, sorteio, cor};
})();
if (typeof module !== 'undefined') module.exports = Tinta;
