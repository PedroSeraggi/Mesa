// Cutscene a tinta: cada quadro e jogado na tela em nanquim, bate, e do ponto da batida as pinceladas se espalham e dao cor a ele,
// enquanto a camera se aproxima devagar. Mesma familia de tinta do menu (web/previa-client/palco.js).
// cena = {url, foco:[x,y] na imagem, cor:[r,g,b] linear, de:[x,y] de onde vem, giro, dur}
const TintaCena = (()=>{
  const BATE = .33;       // instante da pancada (o som "dano-grande" tambem bate em .33)
  const COMUM = `#version 300 es
precision highp float; out vec4 o;
float h1(float p){ return fract(sin(p*127.1)*43758.5453); }
float h(vec2 p){ p=fract(p*vec2(123.34,456.21)); p+=dot(p,p+45.32); return fract(p.x*p.y); }
float n(vec2 p){ vec2 i=floor(p),f=fract(p); f=f*f*(3.-2.*f); return mix(mix(h(i),h(i+vec2(1,0)),f.x),mix(h(i+vec2(0,1)),h(i+vec2(1,1)),f.x),f.y); }
float corta(float x){ float w=max(fwidth(x),1e-5); return clamp(x/w+.5,0.,1.); }
const vec3 NANQ=vec3(.0040,.0028,.0022), CREME=vec3(.98,.84,.55);
`;
  const V = `#version 300 es
in vec2 q; void main(){ gl_Position=vec4(q,0.,1.); }`;
  // so a linha de nanquim da pintura (guardada no canal vermelho) e a luz dela (verde), uma vez por imagem
  const LINHA = COMUM + `uniform sampler2D arte; uniform vec2 alvo;
float lu(vec2 p){ return dot(texture(arte,p).rgb,vec3(.3,.56,.14)); }
void main(){ vec2 uv=gl_FragCoord.xy/alvo, px=1./alvo; float g1=0.,g2=0.,w1=0.,w2=0.,m=0.,wm=0.; for(int y=-4;y<=4;y++) for(int x=-4;x<=4;x++){ float d=float(x*x+y*y),l=lu(uv+vec2(x,y)*px*1.5),a=exp(-d/3.),b=exp(-d/12.); g1+=l*a; w1+=a; g2+=l*b; w2+=b; m+=lu(uv+vec2(x,y)*px*2.6); wm+=1.; }
 g1/=w1; g2/=w2; float t=g1-g2*.985; o=vec4(clamp(t>0.?1.:1.+tanh(t*50.),0.,1.),m/wm,0.,1.); }`;
  const CENA = COMUM + `
uniform vec2 tela, foco, tam, de; uniform float t, bate, dur, se, giro, zoom, fecha, temAnt, quadro; uniform vec3 cor; uniform sampler2D arte, linha, ant;
float dentro_;
// posicao na imagem: cobre a tela e se aproxima do foco
vec2 F(){ float H=max(tela.y,tela.x*tam.y/tam.x); vec2 T=vec2(H*tam.x/tam.y,H),m=tela*.5/T; vec2 c=clamp(foco,m,1.-m); return tela*.5+(foco-c)*T; }
vec2 uvDe(vec2 P){ float H=max(tela.y,tela.x*tam.y/tam.x); vec2 T=vec2(H*tam.x/tam.y,H); float k=max(t-bate,0.)/max(dur,1.); float z=1.02+zoom*k*(1.15-.15*k)+.030*(1.-exp(-max(t-bate,0.)*2.2)); return foco+(P-F())/(T*z); }
// a pintura so em nanquim, com aguada na cor da cena
vec3 nanquim(vec2 uv, vec2 P){ vec4 c=texture(linha,uv); float g=n(P*.045*900./tela.y)*.5+n(vec2(P.x*.012+P.y*.05,P.y*.012-P.x*.03)*3.*900./tela.y)*.5, l=c.g+(g-.5)*.13; vec3 x=mix(NANQ*1.4,cor*.055,corta(l-.17)); x=mix(x,cor*.20,corta(l-.30)); x=mix(x,cor*.50+CREME*.02,corta(l-.46)); x=mix(x,cor*.45+CREME*.34,corta(l-.66)); return mix(NANQ,x,corta(c.r+(g-.5)*.34-.46)); }
// pinceladas que saem do foco para os dois lados. devolve (cobertura, secura); dentro_ = distancia ate a beira molhada
vec2 pincel(vec2 P, float R){ const float an=-.235, PASSO=.128; vec2 d=(P-F())/tela.y; float a=d.x*cos(an)+d.y*sin(an), b=-d.x*sin(an)+d.y*cos(an), cob=0., sec=0.; dentro_=-1.; float i0=floor(b/PASSO);
 for(int k=-1;k<=1;k++){ float i=i0+float(k), s=h1(i*3.7+se), s2=h1(i*9.1+se*1.7), lado_=a<0.?h1(i*5.3+se+2.):h1(i*7.9+se+4.), longe=abs(i+.5)*PASSO, bc=(i+.5)*PASSO+(s-.5)*.022, hw=PASSO*(.80+.12*s2);
  float L=R*(.72+.56*lado_)-longe*(1.05+.35*s)-.02; if(L<=0.) continue; float pel=n(vec2(b*84.+s*31.,a*1.6+s*9.)), pel2=n(vec2(b*230.+s*77.,a*3.3)), pelo=pel*.66+pel2*.34;
  float v=1.-abs(b-bc-(n(vec2(a*2.6+s*20.,s*7.))-.5)*.030)/hw; float ponta=L-abs(a)-pelo*min(.20,L*.6), bei=(v-.03-.16*pelo)*hw, e=min(ponta,bei); float seca=smoothstep(.34,0.,L-abs(a)); float cheio=corta(pelo-seca*.60); float m=corta(e)*cheio; cob=max(cob,m); dentro_=max(dentro_,e); sec=max(sec,m*(1.-corta(pelo-seca*.60-.09))); }
 return vec2(cob,sec); }
// a mancha da pancada: miolo, raios e pingos que saem voando. devolve distancia para dentro (positiva = tinta)
float mancha(vec2 P, float k){ vec2 d=(P-F())/tela.y; float r=length(d), th=atan(d.y,d.x), E=1.-exp(-k*17.); float e=.115*E+(n(vec2(cos(th),sin(th))*2.6+se)-.5)*.075*E-r;
 for(int c=0;c<2;c++){ float N=c==0?17.:29.; float g=(th/6.28318+.5)*N+float(c)*.37; float i=mod(floor(g),N), f=fract(g)-.5, s=h1(i*3.1+se+float(c)*17.), q=h1(i*7.7+se+float(c)*5.); float len=(c==0?.18:.12)+(c==0?.62:.40)*s*s*s; len*=E; float w=(c==0?.030:.013)*(.45+.55*q)*(1.-smoothstep(0.,1.,r/max(len,1e-3))*.62)*(.55+.9*n(vec2(r*22.,i*5.))); f+=(n(vec2(r*9.,i*3.+se))-.5)*.35; float x=abs(f)*6.28318/N*r; float raio=min(w-x-(n(vec2(r*60.,i))-.5)*.004,len-r); e=max(e,raio);
  float rp=len*(1.10+.34*q), ang=(i+.5+(q-.5)*.4-float(c)*.37)/N*6.28318-3.14159; vec2 pc=vec2(cos(ang),sin(ang))*rp; vec2 dd=d-pc; float u=dot(dd,normalize(pc+1e-5)); dd-=normalize(pc+1e-5)*u*.55; e=max(e,(c==0?.021:.010)*(.25+s)*E-length(dd)); }
 return e; }
// a cena toda num ponto da folha
vec3 folha(vec2 P, float mono){ vec2 uv=uvDe(P); vec3 nq=nanquim(uv,P); float k=t-bate; if(k<=0.||mono>.5) return nq;
 float R=k<.13?0.:.86*(1.-exp(-(k-.13)*2.7))+3.3*smoothstep(0.,1.,(k-.13)/max(dur*.74,1.)); vec3 tinta=texture(arte,uv).rgb; tinta*=tinta;
 // o nanquim respira: a aguada escorre devagar enquanto a cor nao chega
 nq*=.80+.32*n(vec2(P.x/tela.y*2.4,P.y/tela.y*2.4-t*.16)+se);
 vec3 c=nq; float s=mancha(P,k); float sm=corta(s); c=mix(c,NANQ,sm); if(sm>0.){ float br=mancha(P+vec2(-.0030,-.0042)*tela.y,k); c=mix(c,mix(cor*1.2,CREME,.25),sm*(1.-corta(br))); br=mancha(P+vec2(.012,.016)*tela.y,k); c=mix(c,cor*.10,sm*(1.-corta(br))); }
 if(R>0.){ vec2 m=pincel(P,R); float b=dentro_; float corre=exp(-max(k-.6,0.)*.34); float fora=(1.-m.x)*smoothstep(-.035,.0,b); c=mix(c,NANQ,fora*.75*smoothstep(0.,.3,k)); vec3 x=mix(tinta,tinta*.62,m.y*.5); float fio=corta(.0052*(.35+.65*corre)-b); x=mix(x,mix(cor*1.25,mix(cor,CREME,.72),corre*.8),fio*(.35+.65*corre)); c=mix(c,x,m.x); }
 return c; }
void main(){ vec2 P=vec2(gl_FragCoord.x,tela.y-gl_FragCoord.y); vec3 c; vec2 C=tela*.5; float k=t-bate;
 vec3 antes=temAnt>.5?texture(ant,vec2(P.x/tela.x,1.-P.y/tela.y)).rgb:vec3(0.); antes*=antes;
 if(k<.60){ // o quadro voa, bate torto e se acomoda
  float VOO=.27, gr=h(P*.37+t); vec4 soma=vec4(0.); float som=0.; int N=k<0.?9:1; for(int j=0;j<N;j++){ float tt=t-(k<0.?(float(j)+gr)/float(N)*.013:0.), u=clamp((tt-(bate-VOO))/VOO,0.,1.); float kk=tt-bate, sc, ro; vec2 of; if(kk<0.){ float e=pow(u,1.15); sc=1./mix(1./2.5,1./.90,u); of=de*tela*(1.-e)*1.15; ro=mix(giro*4.2,giro,u); if(u<=0.) continue; } else { float q=1.-exp(-kk*10.5); sc=mix(.90,1.075,q)-.030*exp(-kk*13.)*sin(kk*46.); ro=giro*exp(-kk*8.)*cos(kk*21.); of=vec2(0.); }
   vec2 Q=P-C-of; float co=cos(-ro),si=sin(-ro); Q=vec2(co*Q.x-si*Q.y,si*Q.x+co*Q.y)/sc+C; vec2 D=min(Q,tela-Q)/tela.y; float bd=min(D.x,D.y), rag=(n(Q/tela.y*46.)*.6+n(Q/tela.y*150.)*.4)*.016; float al=corta(bd-rag); som=max(som,.85*exp(min(bd,0.)*7.)*smoothstep(0.,1.,u)); if(al>0.||k>=0.){ vec3 x=folha(clamp(Q,vec2(1.),tela-1.),k<0.?1.:0.); x=mix(x,mix(cor,CREME,.35)*.8,corta(.0065-(bd-rag))); soma+=vec4(x*al,al); } }
  soma/=float(N); c=antes*(1.-som)*(k<0.?1.:exp(-k*9.)); if(k>=0.) c=mix(c,NANQ,.6); c=c*(1.-soma.a)+soma.rgb;
  // respingo que passa da beira do quadro
  if(k>=0.){ float s=mancha(P,k); float sm=corta(s)*(1.-soma.a); c=mix(c,cor*.55,sm); }
  // o clarao da pancada: um instante, so nas partes claras
  float fl=k>=0.?exp(-k*26.):0.; c+=(cor*.55+CREME*.18)*fl*(.25+c*2.2);
 } else c=folha(P,0.);
 // beirada pintada em nanquim, que fica viva
 vec2 U=P/tela; float bx=min(min(U.x,1.-U.x)*tela.x/tela.y,min(U.y,1.-U.y)*1.25); float ra=n(vec2(P.x,P.y)/tela.y*vec2(5.,9.)+vec2(t*.05,se))*.6+n(P/tela.y*vec2(26.,40.)+se)*.25; float bo=smoothstep(.34,.0,bx-ra*.10+.02); c*=1.-bo*.72; c*=1.-smoothstep(.70,1.02,U.y)*.42;
 // ciscos subindo, na cor da cena
 for(int j=0;j<2;j++){ float e=j==0?8.:15.; vec2 g=P/tela.y*e+vec2(t*.12*(j==0?1.:.7)+sin(t*.3+P.y/tela.y*4.)*.2,t*(j==0?.42:.28))+float(j)*7.3+se; vec2 i=floor(g),f=fract(g)-.5; float s=h(i+31.); if(s>.85){ float gi=t*(.6+s)+s*40.; f-=(vec2(h(i+2.),h(i+5.))-.5)*.6; float co=cos(gi),q=sin(gi); f=vec2(co*f.x-q*f.y,q*f.x+co*f.y); float w=.058*(.4+.6*h(i+9.)), l=w-(abs(f.x)*2.4+abs(f.y)); c=mix(c,mix(cor*1.15,mix(cor,CREME,.7),step(0.,f.x)),corta(l)*(.34+.25*sin(t*1.7+s*60.))*smoothstep(.2,1.2,k)); } }
 // o fim: pinceladas de nanquim fecham a tela
 if(fecha>0.){ vec2 d=vec2(U.x,U.y-.5); d.y-=.13*(d.x-.5)*tela.x/tela.y; float b=d.y+.5; const float N=8.; float i0=floor(b*N), al=0.; vec3 x=NANQ; for(int j=-1;j<=1;j++){ float i=i0+float(j),s=h1(i*5.3+se); float v=1.-abs(b-(i+.5)/N)/(.80/N); float pe=n(vec2(b*95.+s*40.,d.x*2.2+s*8.))*.62+n(vec2(b*320.,d.x*5.))*.38; float cab=mix(-.12,1.5,1.-pow(1.-clamp(fecha*1.34-s*.34,0.,1.),1.7)); float e1=cab-d.x-pe*.24; float px=tela.x*.8; float m=clamp(e1*px+.5,0.,1.)*clamp((v-.02-.12*pe)*tela.y/N*.8+.5,0.,1.); if(m>al){ al=m; x=mix(NANQ,cor*.9,clamp((.050*(.3+pe)-e1)*px+.5,0.,1.)); } } c=mix(c,x*(1.-smoothstep(.75,1.,fecha)),al); c*=1.-smoothstep(.86,1.,fecha); }
 c*=.94+.12*n(P*.9)*n(P*.31); o=vec4(sqrt(clamp(c,0.,1.)),1.); }`;

  class Tela {
    constructor(cv){ this.cv = cv; const gl = this.gl = cv.getContext('webgl2', {alpha:false, antialias:false, depth:false, stencil:false, preserveDrawingBuffer:false, powerPreference:'high-performance'}); if (!gl) throw new Error('sem WebGL 2');
      const b = gl.createBuffer(); gl.bindBuffer(gl.ARRAY_BUFFER, b); gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1,-1,1,-1,-1,1,1,1]), gl.STATIC_DRAW);
      this.pc = this.prog(CENA); this.pl = this.prog(LINHA); this.escala = 1; this.ant = null; }
    prog(fonte){ const gl = this.gl, pr = gl.createProgram(); [[gl.VERTEX_SHADER,V],[gl.FRAGMENT_SHADER,fonte]].forEach(([tp,f])=>{ const s = gl.createShader(tp); gl.shaderSource(s,f); gl.compileShader(s); if (!gl.getShaderParameter(s,gl.COMPILE_STATUS)) throw new Error(gl.getShaderInfoLog(s)); gl.attachShader(pr,s); }); gl.bindAttribLocation(pr,0,'q'); gl.linkProgram(pr); if (!gl.getProgramParameter(pr,gl.LINK_STATUS)) throw new Error(gl.getProgramInfoLog(pr));
      const u = {}; for (let i=0,k=gl.getProgramParameter(pr,gl.ACTIVE_UNIFORMS);i<k;i++){ const a = gl.getActiveUniform(pr,i).name; u[a] = gl.getUniformLocation(pr,a); } return {pr,u}; }
    tex(w,h,fonte){ const gl = this.gl, t = gl.createTexture(); gl.bindTexture(gl.TEXTURE_2D,t); if (fonte) gl.texImage2D(gl.TEXTURE_2D,0,gl.RGBA,gl.RGBA,gl.UNSIGNED_BYTE,fonte); else gl.texImage2D(gl.TEXTURE_2D,0,gl.RGBA8,w,h,0,gl.RGBA,gl.UNSIGNED_BYTE,null); [[gl.TEXTURE_MIN_FILTER,gl.LINEAR],[gl.TEXTURE_MAG_FILTER,gl.LINEAR],[gl.TEXTURE_WRAP_S,gl.CLAMP_TO_EDGE],[gl.TEXTURE_WRAP_T,gl.CLAMP_TO_EDGE]].forEach(([a,b])=>gl.texParameteri(gl.TEXTURE_2D,a,b)); return t; }
    usa(P,vals){ const gl = this.gl; gl.useProgram(P.pr); gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0,2,gl.FLOAT,false,0,0); let un = 0; for (const [k,v] of Object.entries(vals)){ const l = P.u[k]; if (l === undefined) continue; if (v instanceof WebGLTexture){ gl.activeTexture(gl.TEXTURE0+un); gl.bindTexture(gl.TEXTURE_2D,v); gl.uniform1i(l,un++); } else if (typeof v === 'number') gl.uniform1f(l,v); else gl['uniform'+v.length+'fv'](l,v); } }
    async carrega(c){ if (c.tx) return c; const im = new Image(); im.src = c.url; await im.decode(); const gl = this.gl, w = im.naturalWidth, h = im.naturalHeight; c.tam = [w,h]; const arte = this.tex(0,0,im), lw = Math.min(w,1600), lh = Math.round(lw*h/w), linha = this.tex(lw,lh), f = gl.createFramebuffer(); gl.bindFramebuffer(gl.FRAMEBUFFER,f); gl.framebufferTexture2D(gl.FRAMEBUFFER,gl.COLOR_ATTACHMENT0,gl.TEXTURE_2D,linha,0); gl.viewport(0,0,lw,lh); this.usa(this.pl,{arte, alvo:[lw,lh]}); gl.drawArrays(gl.TRIANGLE_STRIP,0,4); gl.bindFramebuffer(gl.FRAMEBUFFER,null); gl.deleteFramebuffer(f); c.tx = {arte,linha}; return c; }
    medida(){ const r = this.cv.getBoundingClientRect(), w = Math.max(2,Math.round(Math.min(1920,r.width)*this.escala)), h = Math.max(2,Math.round(w*r.height/r.width)); if (this.cv.width !== w || this.cv.height !== h){ this.cv.width = w; this.cv.height = h; } return [w,h]; }
    desenha(c, t, fecha=0){ const gl = this.gl, tela = this.medida(); gl.viewport(0,0,tela[0],tela[1]); this.vazio = this.vazio || this.tex(2,2);
      this.usa(this.pc,{tela, foco:c.foco, tam:c.tam, de:c.de, t, bate:BATE, dur:c.dur, se:c.se, giro:c.giro, zoom:c.zoom ?? .15, fecha, temAnt:this.ant?1:0, cor:c.cor, arte:c.tx.arte, linha:c.tx.linha, ant:this.ant||this.vazio}); gl.drawArrays(gl.TRIANGLE_STRIP,0,4); }
    // guarda o ultimo desenho: o proximo quadro cai em cima dele
    guarda(){ const gl = this.gl, [w,h] = [this.cv.width,this.cv.height]; if (this.ant) gl.deleteTexture(this.ant); this.ant = this.tex(2,2); gl.bindTexture(gl.TEXTURE_2D,this.ant); gl.copyTexImage2D(gl.TEXTURE_2D,0,gl.RGB,0,0,w,h,0); }
    limpa(){ if (this.ant){ this.gl.deleteTexture(this.ant); this.ant = null; } this.gl.clearColor(0,0,0,1); this.gl.clear(this.gl.COLOR_BUFFER_BIT); }
  }
  return {Tela, BATE};
})();
