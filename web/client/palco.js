// O palco do client: a tela inteira é um desenho a tinta, e o pincel colore a arte do comandante.
// Palco   = fundo vivo (arte + tinta), troca de arte pintando por cima
// Cortina = pinceladas que varrem a tela na troca de aba, e a entrada na partida (os comandantes frente a frente)
const Palco = (()=>{
  const COMUM = `#version 300 es
precision highp float; out vec4 o;
float h1(float p){ return fract(sin(p*127.1)*43758.5453); }
float h(vec2 p){ p=fract(p*vec2(123.34,456.21)); p+=dot(p,p+45.32); return fract(p.x*p.y); }
float n(vec2 p){ vec2 i=floor(p),f=fract(p); f=f*f*(3.-2.*f); return mix(mix(h(i),h(i+vec2(1,0)),f.x),mix(h(i+vec2(0,1)),h(i+vec2(1,1)),f.x),f.y); }
float corta(float x){ float w=max(fwidth(x),1e-5); return clamp(x/w+.5,0.,1.); }
vec3 lin(vec3 c){ return c*c; }
vec3 tela_(vec3 c){ return sqrt(clamp(c,0.,1.)); }
const vec3 NANQ=vec3(.0040,.0028,.0022), OURO=vec3(.560,.325,.062), CREME=vec3(.98,.84,.55);
`;
  const V = `#version 300 es
in vec2 q; void main(){ gl_Position=vec4(q,0.,1.); }`;

  // ---------- preparo da arte, uma vez por imagem: vira pintura (as manchas se juntam) e ganha o traço de nanquim no canal alfa
  const PREPARA = COMUM + `uniform sampler2D arte; uniform vec2 alvo, origem; uniform float cruza, passo;
float lu(vec2 p){ return dot(texture(arte,p).rgb,vec3(.3,.56,.14)); }
void main(){ vec2 uv=gl_FragCoord.xy/alvo, px=1./origem; vec3 soma=vec3(0.); float peso=0.;
 for(int k=0;k<8;k++){ float a=float(k)*.7854; vec3 m=vec3(0.),m2=vec3(0.); float w=0.;
  for(int r=1;r<=3;r++) for(int j=-1;j<=1;j++){ float b=a+float(j)*.26; vec3 c=texture(arte,uv+vec2(cos(b),sin(b))*px*float(r)*.62).rgb; m+=c; m2+=c*c; w+=1.; }
  m/=w; vec3 s=abs(m2/w-m*m); float q=1./(1.+pow((s.r+s.g+s.b)*2200.,3.)); soma+=m*q; peso+=q; }
 vec3 c=soma/max(peso,1e-4), cru=texture(arte,uv).rgb; c=mix(c,cru,cruza);
 vec3 bo=vec3(0.); for(int i=0;i<8;i++){ float a=float(i)*.7854; bo+=texture(arte,uv+vec2(cos(a),sin(a))*px*2.2).rgb; } bo/=8.; c=clamp(c+(cru-bo)*mix(.42,.20,step(.5,cruza)),0.,1.);
 float g1=0.,g2=0.,w1=0.,w2=0.; for(int y=-3;y<=3;y++) for(int x=-3;x<=3;x++){ float d=float(x*x+y*y),l=lu(uv+vec2(x,y)*px*passo),a=exp(-d/2.2),b=exp(-d/7.); g1+=l*a; w1+=a; g2+=l*b; w2+=b; }
 g1/=w1; g2/=w2; float t=g1-g2*.985; float linha=t>0.?1.:1.+tanh(t*62.); o=vec4(c,clamp(linha,0.,1.)); }`;

  // ---------- o fundo vivo
  const FUNDO = COMUM + `
uniform vec2 tela, foco, rato; uniform float t, larg, prog, sem0, sem1, vivo, enfeite, abafa, escuro, lateral, texto, baixo, soA, soB; uniform vec3 fA, fB; uniform vec2 pA, pB; uniform sampler2D A, B;
// fA/fB = foco dentro da arte (x,y) e aproximação; pA/pB = tamanho da arte
vec2 naArte(vec2 P, vec3 f, vec2 p){ vec2 d=P-foco; float perto=exp(-dot(d,d)/(tela.y*tela.y*.16)); float folga=(1.-perto)*vivo;
 vec2 z=vec2(n(P*.0032+vec2(t*.10,4.)),n(P*.0032+vec2(9.,t*.085)))-.5; d+=z*folga*tela.y*.013; d+=rato*(.35+.65*perto)*tela.y*.016*vivo; float zoom=larg*f.z*(1.+.010*sin(t*.42)*vivo); return f.xy+vec2(d.x,d.y)/vec2(zoom,zoom*p.y/p.x); }
vec4 pega(sampler2D s, vec2 uv){ return texture(s,1.-abs(fract(uv*.5)*2.-1.)); }   // fora da arte ela se espelha
// a mesma arte em três tintas, com o papel escuro
vec3 tinta(vec4 c, vec2 P, vec2 uv){ float l=dot(c.rgb,vec3(.3,.56,.14)), g=n(P*.045)*.5+n(vec2(P.x*.012+P.y*.05,P.y*.012-P.x*.03)*3.)*.5; l+=(g-.5)*.20; float tr=c.a+(g-.5)*.35;
 vec2 f=abs(uv-.5)-.5; float fora=smoothstep(-.11,.0,max(f.x,f.y)+(g-.5)*.16); vec3 x=mix(NANQ,OURO*.040,corta(l-.30)); x=mix(x,OURO*.115,corta(l-.52)); x=mix(x,OURO*.27+CREME*.02,corta(l-.76)); x=mix(NANQ*.8,x,corta(tr-.55)); return mix(x,NANQ,fora); }
// a arte só no nanquim, com aguada de sépia: fase que ainda não abriu
vec3 nanq(vec4 c, vec2 P){ float g=n(P*.045)*.5+n(vec2(P.x*.012+P.y*.05,P.y*.012-P.x*.03)*3.)*.5, l=dot(c.rgb,vec3(.3,.56,.14))+(g-.5)*.12; vec3 x=mix(NANQ*1.4,OURO*.10+CREME*.012,corta(l-.22)); x=mix(x,OURO*.22+CREME*.045,corta(l-.42)); x=mix(x,OURO*.30+CREME*.15,corta(l-.64)); return mix(NANQ,x,corta(c.a+(g-.5)*.3-.5)); }
// pinceladas largas e inclinadas. devolve (cobertura, distância até a beira molhada, secura)
float dentro;   // distância até a beira do conjunto das pinceladas (não de cada uma)
vec3 pinceladas(vec2 P, float se, float p, float sobra){ const float an=-.235; vec2 d=(P-foco)/tela.y; float a=d.x*cos(an)+d.y*sin(an), b=-d.x*sin(an)+d.y*cos(an); const float PASSO=.158; float cob=0.,bei=9.,sec=0.; dentro=-1.; float i0=floor(b/PASSO);
 for(int k=0;k<3;k++){ float i=i0+float(k)-0.; i-=.5; i=floor(i)+0.; float s=h1(i*3.7+se), s2=h1(i*9.1+se*1.7), bc=(i+.5)*PASSO+(s-.5)*.03, hw=PASSO*(.75+.12*s2), forma=sqrt(max(0.,1.-pow(abs(i+.5)/4.6,2.))); if(forma<=0.) continue;
  float ini=-(.40+.22*s)*forma-.05, fim=(.50+.34*s2)*forma+.05; ini-=sobra; fim+=sobra; float pel=n(vec2(b*74.+s*31.,a*1.5+s*9.)), pel2=n(vec2(b*210.+s*77.,a*3.1)), pelo=pel*.66+pel2*.34, v=1.-abs(b-bc-(n(vec2(a*2.4+s*20.,s*7.))-.5)*.035)/hw;
  float vai=clamp((p*1.75-(.10+.17*float(int(mod(i*3.+20.,5.)))))/.62,0.,1.); if(vai<=0.) continue; vai=1.-pow(1.-vai,2.6); float cab=mix(ini-.04,fim,vai); float cauda=a-ini-pelo*.17, ponta=cab-a-pelo*.20*(1.-.55*step(vai,.999)*(1.-vai)), lado=(v-.03-.16*pelo)*hw;
  float e=min(min(cauda,ponta),lado); float seca=smoothstep(.42,.0,cab-a)*.72+smoothstep(.30,0.,a-ini)*.42; float cheio=corta(pelo-seca*.62); float m=corta(e)*cheio; if(m>cob){ cob=m; } dentro=max(dentro,e); if(e>0.) bei=min(bei,e); sec=max(sec,m*(1.-corta(pelo-seca*.62-.10))); }
 return vec3(cob,bei,sec); }
float pingos(vec2 P,float se,float p){ vec2 d=(P-foco)/tela.y; float r=length(d*vec2(.8,1.15)); vec2 g=d*13.+se*3.; vec2 i=floor(g),f=fract(g)-.5; float s=h(i+se); vec2 c=vec2(h(i+7.1),h(i+3.3))-.5; float R=(s>.86?.045+.17*pow(h(i+1.7),4.):0.)*smoothstep(.80,.52,r)*step(s*.6,p); return corta(R-length((f-c*.5)*vec2(1.,1.+h(i)*.5))); }
void main(){ vec2 P=vec2(gl_FragCoord.x,tela.y-gl_FragCoord.y); vec2 uB=naArte(P,fB,pB); vec4 cB=pega(B,uB); vec3 fundo=tinta(cB,P,uB), cor; vec3 mB=pinceladas(P,sem1,prog,0.); float beira=dentro; float pB_=pingos(P,sem1,prog); vec3 cheB=mix(lin(cB.rgb)*1.06,nanq(cB,P),soB);
 if(prog<1.){ vec2 uA=naArte(P,fA,pA); vec4 cA=pega(A,uA); vec3 fA_=tinta(cA,P,uA); float an=-.235; vec2 d=(P-foco)/tela.y; float a=d.x*cos(an)+d.y*sin(an),b=-d.x*sin(an)+d.y*cos(an),pe=n(vec2(b*40.,a*1.4))*.7+n(vec2(b*140.,a*3.))*.3; float fr=mix(-1.5,1.7,smoothstep(0.,.85,prog))-pe*.5-a; fundo=mix(fA_,fundo,corta(fr)); fundo=mix(fundo,OURO*.9,corta(fr)*corta(.012-fr));
  vec3 mA=pinceladas(P,sem0,1.,0.); float some=corta(pe+.12*a-(prog*1.9-.35)); cor=mix(fundo,mix(lin(cA.rgb)*1.06,nanq(cA,P),soA),max(mA.x,pingos(P,sem0,1.))*some); } else cor=fundo;
 float m=max(mB.x,pB_); cor=mix(cor,cheB,m);
 // a beira molhada: um fio de ouro e um de nanquim enquanto a tinta corre
 float corre=smoothstep(1.,.55,prog), fio=mB.x*max(corta(.0034-beira),corta(.0034-mB.y)*corre); cor=mix(cor,mix(OURO*.62,CREME,corre),fio*(.30+.70*corre)*enfeite); cor=mix(cor,cor*.55,mB.z*.35);
 // ciscos de ouro subindo, em dois planos
 if(enfeite>.5){ for(int k=0;k<2;k++){ float e=k==0?9.:16.; vec2 g=P/tela.y*e+vec2(t*.10*(k==0?1.:.7)+sin(t*.3+P.y*.004)*.2,t*(k==0?.34:.24))+float(k)*7.3; vec2 i=floor(g),f=fract(g)-.5; float s=h(i+31.); if(s>.86){ float gi=t*(.6+s)+s*40.; f-=(vec2(h(i+2.),h(i+5.))-.5)*.6; float c=cos(gi),q=sin(gi); f=vec2(c*f.x-q*f.y,q*f.x+c*f.y); float w=.055*(.4+.6*h(i+9.)); float l=w-(abs(f.x)*2.4+abs(f.y)); cor=mix(cor,mix(OURO*1.1,CREME,step(0.,f.x)),corta(l)*(.35+.5*sin(t*1.7+s*60.)*.5+.25)); } } }
 // papel e escuro onde mora o texto
 vec2 U=P/tela; float esq=smoothstep(texto,texto-.48,U.x+(n(vec2(P.y*.010,3.))-.5)*.05), bx=smoothstep(.62,1.05,U.y), dir=smoothstep(.70,.86,U.x+(n(vec2(P.y*.012,8.))-.5)*.04)*lateral; cor*=1.-esq*.90; cor*=1.-bx*baixo; cor*=1.-dir*.80; cor*=1.-smoothstep(.10,0.,U.y)*.72; cor=mix(cor,NANQ+cor*.13,abafa); cor*=1.-escuro; cor*=.93+.14*n(P*.9)*n(P*.31);
 o=vec4(tela_(cor),1.); }`;

  // ---------- cortina: pinceladas que atravessam a tela
  const CORTINA = COMUM + `uniform vec2 tela; uniform float cobre, solta, dir, se;
void main(){ vec2 P=vec2(gl_FragCoord.x,tela.y-gl_FragCoord.y); if(dir<0.) P.x=tela.x-P.x; float an=-.13; vec2 d=vec2(P.x/tela.x,(P.y-tela.y*.5)/tela.y); d.y+=an*(d.x-.5)*tela.x/tela.y; float a=d.x,b=d.y+.5; const float N=7.; float al=0.; vec3 cor=NANQ*2.; float i0=floor(b*N);
 for(int k=-1;k<=1;k++){ float i=i0+float(k),s=h1(i*5.3+se),bc=(i+.5)/N+(s-.5)*.03,hw=.78/N; float v=1.-abs(b-bc-(n(vec2(a*3.+s*9.,s*3.))-.5)*.02)/hw; float p1=n(vec2(b*95.+s*40.,a*2.2+s*8.)),p2=n(vec2(b*320.+s*11.,a*5.)),pelo=p1*.62+p2*.38; float atr=s*.34;
  float c=clamp((cobre*1.36-atr)/1.,0.,1.),q=clamp((solta*1.36-atr)/1.,0.,1.); float cab=mix(-.10,1.42,1.-pow(1.-c,1.7)),cau=mix(-.42,1.10,q*q*(1.6-.6*q)); float e1=cab-a-pelo*.24,e2=a-cau-pelo*.36,e3=v-.02-.12*pelo; float m=corta(e1)*corta(e2)*corta(e3); if(m>.0){ float f=min(e1,e2*.8); vec3 x=mix(NANQ*1.5,OURO*.045,corta(pelo-.60)); x=mix(x,OURO*.16,corta(p2-.80)*corta(p1-.45)); x=mix(x,OURO*.95,corta(.060*(.3+pelo)-e1)); x=mix(x,CREME,corta(.016*(.2+pelo)-e1)); x=mix(x,OURO*.55,corta(.040*pelo-e2)*step(.001,solta)); cor=mix(cor,x,m); al=max(al,m); } }
 o=vec4(tela_(cor)*al,al); }`;

  // ---------- entrada na partida: cada comandante no seu pedaço, com golpes de tinta entre eles
  const DUELO = COMUM + `uniform vec2 tela; uniform float t, sai, abre, nn; uniform float bordas[7]; uniform float chega[6]; uniform vec4 foc[6]; uniform sampler2D atlas; uniform vec2 grade; const float INC=.20;
vec4 cena(vec2 P){ float x=(P.x+(P.y-tela.y*.5)*INC)/tela.x, y=P.y/tela.y; float on=(n(vec2(P.y*.006,2.))-.5)*.012+(n(vec2(P.y*.05,7.))-.5)*.004; x+=on; int k=0; int N=int(nn+.5); for(int i=1;i<N;i++) if(x>bordas[i]) k=i; float tk=t-chega[k]; vec4 r=vec4(0.);
 if(tk>0.){ float e0=k==0?-.25:bordas[k],e1=k==N-1?1.25:bordas[k+1],me=(max(e0,-.02)+min(e1,1.02))*.5,la=(min(e1,1.06)-max(e0,-.06)); float sen=mod(float(k),2.)<.5?1.:-1.; float u=1.-pow(1.-clamp(tk/.20,0.,1.),3.); float yy=sen>0.?y:1.-y; float pe=n(vec2(x*120.+float(k)*9.,y*3.))*.65+n(vec2(x*400.,y*7.))*.35; float f=mix(-.1,1.45,u)-yy-pe*.32; float dentro=corta(f);
  vec2 cen=vec2((me)*tela.x-(P.y-tela.y*.5)*0.,tela.y*.46); float alt=max(tela.y*1.06,la*tela.x*.80)*foc[k].z; vec2 d=(P-cen)/alt; d/=1.+.055*(1.-exp(-tk*.9))+.10*exp(-tk*11.); d.y-=sen*.06*exp(-tk*9.); float my=tela.y/alt,mx=(la*tela.x+tela.y*INC)*.5/(alt*1.37); vec2 rosto=vec2(mx<.5?clamp(foc[k].x,mx,1.-mx):.5,clamp(foc[k].y,.46*my,1.-.54*my)); vec2 uv=rosto+vec2(d.x/1.37,d.y); uv=1.-abs(fract(uv*.5)*2.-1.); vec2 cel=vec2(mod(float(k),grade.x),floor(float(k)/grade.x)); vec2 at=(cel+clamp(uv,.004,.996))/grade; vec3 c=lin(texture(atlas,vec2(at.x,at.y)).rgb);
  float l=dot(c,vec3(.3,.56,.14)); vec3 tri=mix(NANQ,OURO*1.1,corta(l-.045)); tri=mix(tri,CREME,corta(l-.16)); float fl=step(tk,.12); c=mix(c*1.05,tri,fl); float vi=smoothstep(.52,1.08,y); c*=1.-vi*.80; c*=1.-smoothstep(.26,0.,y)*.45; c=mix(c,CREME,corta(f)*corta(.035-f)*step(u,.999)); r=vec4(c,dentro); }
 for(int i=1;i<N;i++){ float tq=t-max(chega[i],chega[i-1])-.02; if(tq<0.) continue; float cab=mix(-.1,1.35,1.-pow(1.-clamp(tq/.13,0.,1.),2.)); float yy=mod(float(i),2.)<.5?y:1.-y; float pe=n(vec2(x*260.+float(i)*5.,y*4.)); float dx=abs(x-bordas[i])*tela.x/tela.y, gro=(.017+.012*n(vec2(y*3.,float(i))))*(.55+.45*sin(3.14*clamp(yy,.0,1.)))+.018*exp(-tq*9.); float e=gro-dx-pe*.014; float on2=corta(e)*corta(cab-yy-pe*.2); r.a=max(r.a,on2); r.rgb=mix(r.rgb,NANQ,on2); r.rgb=mix(r.rgb,OURO*1.05,on2*corta(e-gro*.30)); r.rgb=mix(r.rgb,CREME,on2*corta(e-gro*.62)); }
 return r; }
void main(){ vec2 P=vec2(gl_FragCoord.x,tela.y-gl_FragCoord.y); if(abre<=0.){ o=cena(P); o=vec4(tela_(o.rgb)*o.a,o.a); return; }
 // o talho: a cena parte em duas e cada metade corre para o seu lado
 vec2 dirc=normalize(vec2(1.,-.42)),nor=vec2(-dirc.y,dirc.x); vec2 C=tela*.5; float ao=dot(P-C,dirc)/tela.y; float k=1.-pow(1.-clamp(abre/.16,0.,1.),2.),mv=smoothstep(.13,1.,abre); mv=mv*mv*(1.8-.8*mv); float off=mv*tela.y*1.05; float s=dot(P-C,nor); float lado=s>0.?1.:-1.; float pe=n(vec2(ao*26.,lado*3.))*.6+n(vec2(ao*90.,5.))*.4; float dist=abs(s)-off-(pe-.4)*tela.y*.03*step(.001,mv); vec2 Q=P-nor*lado*off+dirc*lado*mv*tela.y*.12;
 float risco=corta(mix(-1.6,1.6,k)-ao-pe*.2); if(mv<=0.){ vec4 c=cena(P); float g=(.022*sin(3.14*clamp(ao*.42+.5,0.,1.))+.002)-abs(s)/tela.y-pe*.006; c.rgb=mix(c.rgb,NANQ,corta(g+.008)*risco); c.rgb=mix(c.rgb,OURO*1.2,corta(g)*risco); c.rgb=mix(c.rgb,CREME,corta(g-.006)*risco); o=vec4(tela_(c.rgb),1.); return; }
 float al=corta(dist); vec4 c=cena(Q); c.rgb=mix(c.rgb,NANQ,corta(tela.y*.030*(.4+pe)-dist)); c.rgb=mix(c.rgb,OURO,corta(tela.y*.018*(.3+pe)-dist)); c.rgb=mix(c.rgb,CREME,corta(tela.y*.006*(.3+pe)-dist)); o=vec4(tela_(c.rgb)*al,al); }`;

  class GL {
    // a placa pode derrubar o desenho (muitos ao mesmo tempo, driver de vídeo reiniciado): o canvas morto fica branco para sempre, então sai na hora e entra um novo no lugar
    constructor(cv, alfa, aoCair){ this.cv = cv; cv.addEventListener('webglcontextlost', ()=>{ const novo = cv.cloneNode(false); cv.replaceWith(novo); aoCair(novo); }, {once:true}); const gl = this.gl = cv.getContext('webgl2', {alpha:alfa, premultipliedAlpha:true, antialias:false, depth:false, stencil:false, powerPreference:'high-performance'}); if (!gl) throw new Error('sem WebGL 2');
      const b = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, b); gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1,-1,1,-1,-1,1,1,1]), gl.STATIC_DRAW); this.p = {}; }
    prog(nome, fonte){ if (this.p[nome]) return this.p[nome]; const gl = this.gl, pr = gl.createProgram(); [[gl.VERTEX_SHADER,V],[gl.FRAGMENT_SHADER,fonte]].forEach(([tp,f])=>{ const s = gl.createShader(tp); gl.shaderSource(s, f); gl.compileShader(s); if (!gl.getShaderParameter(s, gl.COMPILE_STATUS)) throw new Error(nome+': '+gl.getShaderInfoLog(s)); gl.attachShader(pr, s); });
      gl.bindAttribLocation(pr, 0, 'q'); gl.linkProgram(pr); if (!gl.getProgramParameter(pr, gl.LINK_STATUS)) throw new Error(nome+': '+gl.getProgramInfoLog(pr)); const u = {}; for (let i=0,n=gl.getProgramParameter(pr, gl.ACTIVE_UNIFORMS);i<n;i++){ const a = gl.getActiveUniform(pr,i).name; u[a.replace('[0]','')] = gl.getUniformLocation(pr,a); } return this.p[nome] = {pr,u}; }
    usa(P, vals){ const gl = this.gl; gl.useProgram(P.pr); gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0,2,gl.FLOAT,false,0,0); let un = 0;
      for (const [k,v] of Object.entries(vals)){ const l = P.u[k]; if (l === undefined) continue; if (v instanceof WebGLTexture){ gl.activeTexture(gl.TEXTURE0+un); gl.bindTexture(gl.TEXTURE_2D, v); gl.uniform1i(l, un++); } else if (typeof v === 'number') gl.uniform1f(l, v); else if (v.f1) gl.uniform1fv(l, v.f1); else if (v.f4) gl.uniform4fv(l, v.f4); else gl['uniform'+v.length+'fv'](l, v); } }
    desenha(){ this.gl.drawArrays(this.gl.TRIANGLE_STRIP, 0, 4); }
    textura(fonte, w, h){ const gl = this.gl, t = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D, t); if (fonte) gl.texImage2D(gl.TEXTURE_2D,0,gl.RGBA,gl.RGBA,gl.UNSIGNED_BYTE,fonte); else gl.texImage2D(gl.TEXTURE_2D,0,gl.RGBA8,w,h,0,gl.RGBA,gl.UNSIGNED_BYTE,null);
      [[gl.TEXTURE_MIN_FILTER,gl.LINEAR],[gl.TEXTURE_MAG_FILTER,gl.LINEAR],[gl.TEXTURE_WRAP_S,gl.CLAMP_TO_EDGE],[gl.TEXTURE_WRAP_T,gl.CLAMP_TO_EDGE]].forEach(([a,b])=>gl.texParameteri(gl.TEXTURE_2D,a,b)); return t; }
    tamanho(e){ const w = Math.max(2,Math.round(innerWidth*e)), h = Math.max(2,Math.round(innerHeight*e)); if (this.cv.width !== w || this.cv.height !== h){ this.cv.width = w; this.cv.height = h; } this.gl.viewport(0,0,w,h); return [w,h]; }
  }
  // abre a imagem fora da linha principal (uma arte de 1880 px aberta na hora prenderia a tela por uns 40 ms)
  const baixa = async u=>{ try { const r = await fetch(u); if (!r.ok) throw 0; return await createImageBitmap(await r.blob(), {premultiplyAlpha:'none', colorSpaceConversion:'none'}); } catch(e){ return new Promise((a,b)=>{ const i = new Image(); i.crossOrigin = 'anonymous'; i.onload = ()=>a(i); i.onerror = ()=>b(new Error('arte: '+u)); i.src = u; }); } };
  const larg_ = im=>im.naturalWidth || im.width, alt_ = im=>im.naturalHeight || im.height;

  // quem perdeu o desenho tenta de novo quando for aparecer, no máximo uma vez a cada 2 s
  class Refaz {
    volta(){ if (!this.caiu) return true; const a = performance.now(); if (a < (this.tenta||0)) return false; this.tenta = a+2000; const cv = this.caiu; try { this.liga(cv); } catch(e){ console.warn('palco de tinta:', e.message); return false; } if (this.caiu === cv) this.caiu = null; return !this.caiu; }
  }
  // ================================================================== o fundo
  class Fundo extends Refaz {
    liga(cv){ this.g = new GL(cv, false, novo=>{ this.caiu = novo; this.artes.clear(); this.A = this.B = null; }); this.g.prog('fundo', FUNDO); }
    volta(){ const caiu = !!this.caiu; if (!super.volta()) return false; if (caiu && this.cena) this.mostra(this.cena, 0).catch(()=>{}); return true; }
    constructor(cv){ super(); this.artes = new Map(); this.liga(cv); this.escala = 1; this.vivo = 1; this.enfeite = 1; this.abafa = 0; this.abafaAlvo = 0; this.escuro = 0; this.rato = [0,0]; this.ratoAlvo = [0,0]; this.prog = 1; this.t0 = performance.now(); this.t = 0; this.sem = 3; this.custos = []; this.parado = false; this.foco = [.60,.47]; this.larg = 1.0;
      addEventListener('pointermove', e=>{ this.ratoAlvo = [e.clientX/innerWidth-.5, e.clientY/innerHeight-.5]; }, {passive:true}); }
    // a arte entra na placa já pintada; guarda só as últimas 6
    async arte(url){ if (this.artes.has(url)){ const a = this.artes.get(url); this.artes.delete(url); this.artes.set(url, a); return a; }
      const im = await baixa(url); if (!this.volta()) throw new Error('a placa de vídeo soltou o fundo'); const g = this.g, gl = g.gl, iw = larg_(im), ih = alt_(im), grande = iw >= 1400, w = Math.min(2048, Math.max(1252, iw)), h = Math.round(w*ih/iw), org = g.textura(im), t = g.textura(null, w, h), f = gl.createFramebuffer(); gl.bindFramebuffer(gl.FRAMEBUFFER, f); gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_2D, t, 0); gl.viewport(0,0,w,h);
      // a imagem entra de cabeça para cima: a linha 0 da textura é o topo da arte
      g.usa(g.prog('prepara', PREPARA), {arte:org, alvo:[w,h], origem:grande ? [w*.72,h*.72] : [Math.min(iw,760), Math.min(ih,760*ih/iw)], cruza:grande ? .62 : .38, passo:grande ? 1.6 : .9}); g.desenha(); gl.bindFramebuffer(gl.FRAMEBUFFER, null); gl.deleteFramebuffer(f); gl.deleteTexture(org); if (im.close) im.close(); const a = {t, tam:[w,h]}; this.artes.set(url, a);
      if (this.artes.size > 6) for (const [k,v] of this.artes) if (v !== this.A?.arte && v !== this.B?.arte && v !== a){ gl.deleteTexture(v.t); this.artes.delete(k); break; } return a; }
    // cena = {url, x, y, zoom}; dur 0 = troca seca (atrás da cortina)
    async mostra(cena, dur=1.5){ this.cena = cena; const pede = this.pede = (this.pede||0)+1; const arte = await this.arte(cena.url); if (pede !== this.pede) return false; const nova = {arte, f:[cena.x ?? .5, cena.y ?? .4, cena.zoom ?? 1], so:cena.so ? 1 : 0, sem:(this.sem = (this.sem*1.7+1.3)%19)}; this.A = this.B || nova; this.B = nova; this.prog = this.A === nova && !dur ? 1 : 0; this.dur = dur; this.ini = performance.now(); if (!dur) this.prog = 1; this.novo = 1; return true; }
    quadro(agora){ if (!this.B || this.parado) return; this.novo = 0; const dt = Math.min(.1, (agora-(this.ant||agora))/1000); this.ant = agora; this.t += dt; const k = 1-Math.exp(-dt*3.2); this.rato = this.rato.map((v,i)=>v+(this.ratoAlvo[i]-v)*k); this.abafa += (this.abafaAlvo-this.abafa)*(1-Math.exp(-dt*7)); if (this.prog < 1) this.prog = this.dur ? Math.min(1, (agora-this.ini)/1000/this.dur) : 1;
      const [w,h] = this.g.tamanho(this.escala), A = this.A, B = this.B, larg = Math.max(w*.72, h*1.37*.98)*this.larg; const cabe = c=>{ const p = c.arte.tam[1]/c.arte.tam[0]/h*larg, m = .03, z = Math.max(c.f[2], (1+2*m)/p), Ah = p*z; return [c.f[0], Math.min(Math.max(c.f[1], (this.foco[1]+m)/Ah), 1-(1-this.foco[1]+m)/Ah), z]; };   // a arte sempre cobre o alto e o pé da tela
      this.g.usa(this.g.prog('fundo'), {tela:[w,h], foco:[this.foco[0]*w, this.foco[1]*h], rato:this.rato, t:this.t, larg, prog:this.prog, sem0:A.sem, sem1:B.sem, vivo:this.vivo, enfeite:this.enfeite, abafa:this.abafa, escuro:this.escuro, lateral:this.lateral ?? 1, texto:this.texto ?? .5, baixo:this.baixo ?? .5, soA:A.so, soB:B.so, fA:cabe(A), fB:cabe(B), pA:A.arte.tam, pB:B.arte.tam, A:A.arte.t, B:B.arte.t}); this.g.desenha(); }
  }

  // ================================================================== o que passa por cima de tudo
  class Cortina extends Refaz {
    constructor(cv){ super(); this.escala = 1; this.liga(cv); cv.style.display = 'none'; }
    liga(cv){ this.cv = cv; this.at = null; this.g = new GL(cv, true, novo=>{ this.caiu = this.cv = novo; }); this.g.gl.disable(this.g.gl.BLEND); this.g.prog('cortina', CORTINA); this.g.prog('duelo', DUELO); }
    aquece(){ this.volta(); this.g.tamanho(.05); this._cortina(.5,0,1,1); const at = this.at || (this.at = this.g.textura(null,4,4)); this._duelo({n:2, bordas:[0,.5,1,1,1,1,1], chega:[0,0,0,0,0,0], foc:new Array(24).fill(.5), t:1, abre:.3, at}); }
    _cortina(cobre, solta, dir, se){ const w = this.cv.width, h = this.cv.height; this.g.usa(this.g.prog('cortina'), {tela:[w,h], cobre, solta, dir, se}); this.g.desenha(); }
    _duelo(d){ const w = this.cv.width, h = this.cv.height; this.g.usa(this.g.prog('duelo'), {tela:[w,h], t:d.t, sai:0, abre:d.abre, nn:d.n, bordas:{f1:d.bordas}, chega:{f1:d.chega}, foc:{f4:d.foc}, grade:d.grade || [3,2], atlas:d.at}); this.g.desenha(); }
    // cobre, chama meio() com a tela tapada, e descobre
    async passa(dir, meio, {cobre=.30, solta=.46}={}){ this.volta(); const se = Math.random()*50; this.cv.style.display = ''; await this._anda(cobre, u=>{ this.g.tamanho(this.escala); this._cortina(u, 0, dir, se); }); const r = meio && meio(); if (r && r.then) await Promise.race([r, new Promise(k=>setTimeout(k, 900))]); await this._anda(solta, u=>{ this.g.tamanho(this.escala); this._cortina(1, u, dir, se); }); this.cv.style.display = 'none'; }
    _anda(seg, f){ return new Promise(fim=>{ let t0 = 0; const q = a=>{ t0 = t0 || a-8; const u = Math.min(1, Math.max(0, (a-t0)/1000/seg)); f(u); u < 1 ? requestAnimationFrame(q) : fim(); }; requestAnimationFrame(q); }); }
    async duelo(lista, {aoBater, aoFim, pulou, pode, aoEsperar, espera=2.6}={}){ const N = lista.length, ims = await Promise.all(lista.map(l=>baixa(l.url))), col = Math.min(3,N), lin = N > 3 ? 2 : 1, cw = N < 3 ? 1500 : N === 3 ? 1200 : 960, ch = Math.round(cw*457/626), cv = document.createElement('canvas'); cv.width = cw*col; cv.height = ch*lin; const x = cv.getContext('2d'); x.imageSmoothingQuality = 'high'; ims.forEach((im,i)=>{ const p = 626/457, iw = larg_(im), ih = alt_(im), a = iw/ih, sw = a > p ? ih*p : iw, sh = a > p ? ih : iw/p; x.drawImage(im, (iw-sw)/2, (ih-sh)/2, sw, sh, i%col*cw, (i/col|0)*ch, cw, ch); if (im.close) im.close(); });
      this.volta(); if (this.at) this.g.gl.deleteTexture(this.at); this.at = this.g.textura(cv); const p0 = N === 2 ? .5 : N === 3 ? .40 : N === 4 ? .34 : .28, bordas = [0]; for (let i=1;i<=6;i++) bordas.push(i >= N ? 1 : p0+(1-p0)*(i-1)/(N-1)); const passo = N > 4 ? .15 : .21, chega = Array.from({length:6}, (_,i)=>.12+i*passo + (i ? .10 : 0)); const foc = []; for (let i=0;i<6;i++) foc.push(lista[i]?.rosto?.[0] ?? .5, lista[i]?.rosto?.[1] ?? .4, lista[i]?.zoom ?? 1, 0);
      this.cv.style.display = ''; const d = {n:N, bordas, chega, foc, at:this.at, grade:[col,lin], t:0, abre:0}; let t0 = 0, bateu = 0;
      await new Promise(fim=>{ const q = a=>{ t0 = t0 || a; d.t = (a-t0)/1000; this.g.tamanho(this.escala); this._duelo(d); while (bateu < N && d.t >= chega[bateu]+.09) aoBater && aoBater(bateu, ((bordas[bateu]+bordas[bateu+1])/2)*innerWidth, bordas[bateu+1]-bordas[bateu++]); const ja = d.t > chega[N-1]+espera || (pulou && pulou() && d.t > chega[N-1]+.5); if (ja && (!pode || pode())) fim(); else { if (ja && aoEsperar){ aoEsperar(); aoEsperar = null; } requestAnimationFrame(q); } }; requestAnimationFrame(q); });
      aoFim && aoFim(); await this._anda(.95, u=>{ d.t += 1/60; d.abre = Math.max(.001,u); this.g.tamanho(this.escala); this._duelo(d); }); this.cv.style.display = 'none'; }
  }
  return {Fundo, Cortina};
})();
