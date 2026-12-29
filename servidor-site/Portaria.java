import com.google.gson.*;
import com.sun.net.httpserver.*;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;

/**
 * Portaria do site da Mesa (mesa.seraggi.com.br): cadastro e login com nome e senha, e uma Ponte para cada
 * jogador conectado. O Caddy entrega o https e repassa tudo para cá (127.0.0.1:8800); a Portaria confere a
 * sessão, liga a Ponte do jogador (se ainda não estiver ligada) e repassa os pedidos para ela.
 *
 * Pastas (BASE, padrão /srv/web):
 *   usuarios.json, sessoes.json   contas (senha com PBKDF2, nunca em texto) e sessões abertas
 *   jogadores/<nome>/             a pasta da Mesa de cada jogador (decks, perfil, config)
 *   app/classes, app/web          a Ponte e a tela
 *   cliente/                      bibliotecas do XMage (lib/) e o banco de cartas (db/), compartilhado
 *   portaria/                     páginas de entrar/cadastrar
 */
public class Portaria {
    static final Path BASE = Paths.get(System.getProperty("site.base", "/srv/web"));
    static final int PORTA = Integer.getInteger("site.porta", 8800);
    static final int MAX_PONTES = Integer.getInteger("site.maxPontes", 8);
    static final String MEMORIA_PONTE = System.getProperty("site.memPonte", "450m");
    static final String XMAGE = System.getProperty("site.xmage", "144.22.186.6");
    static final String AMIGOS = System.getProperty("site.amigos", "127.0.0.1:17190");
    static final long OCIOSO_MS = 30 * 60_000L;           // página fechada há 30 min, ou 30 min sem mexer (AFK); o mesmo tempo está na página (index.html, LIMITE): desliga a Ponte
    static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    static final SecureRandom RND = new SecureRandom();

    // rotas da Ponte que não fazem sentido (ou não são seguras) no site
    static final String[] BLOQUEADAS = {"/api/desligar", "/api/atualizar", "/api/atualizacao", "/api/deck/importar",
            "/api/ia", "/api/salasRede", "/api/novo"};   // /api/novo = partida contra até 5 bots (pesado demais para o servidor)

    static final Object trava = new Object();
    static JsonObject usuarios, sessoes;
    static final Map<String, Ponte> pontes = new ConcurrentHashMap<>();
    static final Map<String, Long> fila = Collections.synchronizedMap(new LinkedHashMap<>());   // nome -> última vez que olhou a fila
    static final Map<String, int[]> tentativas = new ConcurrentHashMap<>();      // ip|nome -> {erros, ...}
    static final Map<String, Long> bloqueio = new ConcurrentHashMap<>();
    static final Map<String, List<Long>> cadastrosPorIp = new ConcurrentHashMap<>();

    static class Ponte {
        String nome; int porta; Process proc; volatile long ultimo = System.currentTimeMillis(); final long inicio = System.currentTimeMillis();
        volatile long ativo = System.currentTimeMillis();   // última vez que a pessoa mexeu na página (mouse, teclado, toque)
        final java.util.concurrent.atomic.AtomicInteger eventos = new java.util.concurrent.atomic.AtomicInteger();
        boolean pronta() {
            try (Socket s = new Socket()) { s.connect(new InetSocketAddress("127.0.0.1", porta), 300); return true; } catch (IOException e) { return false; }
        }
    }

    // ---------------------------------------------------------------- painel do administrador

    static boolean ehAdmin(String nome) {
        try {
            Path f = BASE.resolve("admins.json");
            if (!Files.exists(f)) return false;
            for (JsonElement e : JsonParser.parseString(new String(Files.readAllBytes(f), StandardCharsets.UTF_8)).getAsJsonArray())
                if (e.getAsString().equalsIgnoreCase(nome)) return true;
        } catch (Exception ignored) { }
        return false;
    }

    // amostras a cada 30 s (24 h): núcleos, memória, carga, gente online e na fila
    static final Deque<Map<String, Object>> historico = new ArrayDeque<>();
    static long[][] cpuAntes = null;
    static long[][] lerCpus() {
        try {
            List<long[]> l = new ArrayList<>();
            for (String linha : Files.readAllLines(Paths.get("/proc/stat"))) {
                if (!linha.matches("cpu\\d+ .*")) continue;
                String[] p = linha.trim().split("\\s+");
                long tot = 0; for (int i = 1; i < p.length; i++) tot += Long.parseLong(p[i]);
                long ocioso = Long.parseLong(p[4]) + (p.length > 5 ? Long.parseLong(p[5]) : 0);
                l.add(new long[]{tot, ocioso});
            }
            return l.toArray(new long[0][]);
        } catch (Exception e) { return new long[0][]; }
    }
    static Map<String, Long> lerMem() {
        Map<String, Long> m = new HashMap<>();
        try { for (String l : Files.readAllLines(Paths.get("/proc/meminfo"))) { String[] p = l.split("[:\\s]+"); if (p.length >= 2) m.put(p[0], Long.parseLong(p[1]) / 1024); } } catch (Exception ignored) { }
        return m;
    }
    static Map<String, Object> amostra() {
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("t", System.currentTimeMillis());
        long[][] agora = lerCpus(); List<Double> nucleos = new ArrayList<>();
        if (cpuAntes != null && cpuAntes.length == agora.length)
            for (int i = 0; i < agora.length; i++) {
                long dt = agora[i][0] - cpuAntes[i][0], di = agora[i][1] - cpuAntes[i][1];
                nucleos.add(dt <= 0 ? 0 : Math.round(1000.0 * (dt - di) / dt) / 10.0);
            }
        cpuAntes = agora;
        a.put("nucleos", nucleos);
        Map<String, Long> m = lerMem();
        a.put("memTotalMB", m.getOrDefault("MemTotal", 0L)); a.put("memUsadaMB", m.getOrDefault("MemTotal", 0L) - m.getOrDefault("MemAvailable", 0L));
        try { a.put("carga", new String(Files.readAllBytes(Paths.get("/proc/loadavg"))).split(" ")[0]); } catch (Exception ignored) { }
        a.put("online", pontes.size()); a.put("fila", fila.size()); a.put("app", doApp(presenca()).size());
        return a;
    }

    // quem está com a Mesa aberta segundo o servidor de contas: é a única forma de ver quem joga pelo aplicativo, que não passa por aqui
    static volatile JsonArray presencaUltima = new JsonArray(); static volatile long presencaEm = 0;
    static JsonArray presenca() {
        if (System.currentTimeMillis() - presencaEm < 4000) return presencaUltima;
        JsonArray l = new JsonArray();
        try {
            HttpURLConnection c = (HttpURLConnection) new URL("http://" + AMIGOS + "/presenca").openConnection();
            c.setConnectTimeout(1000); c.setReadTimeout(2000); c.setRequestMethod("POST"); c.setDoOutput(true);
            try (OutputStream o = c.getOutputStream()) { o.write('{'); o.write('}'); }
            l = JsonParser.parseString(new String(lerTudo(c.getInputStream()), StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("lista");
        } catch (Exception ignored) { }
        presencaUltima = l; presencaEm = System.currentTimeMillis(); return l;
    }
    static String str(JsonObject o, String k) { return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : ""; }
    static JsonObject ativ(JsonObject u) { return u.has("atividade") ? u.getAsJsonObject("atividade") : new JsonObject(); }
    /** Quem está online pelo aplicativo: diz isso na atividade ou, nas versões antigas, não tem Mesa ligada aqui. */
    static List<JsonObject> doApp(JsonArray l) {
        List<JsonObject> r = new ArrayList<>();
        for (JsonElement e : l) {
            JsonObject u = e.getAsJsonObject(); String onde = str(ativ(u), "onde");
            if (!u.get("online").getAsBoolean() || onde.equals("site")) continue;
            if (onde.isEmpty() && pontes.keySet().stream().anyMatch(n -> n.equalsIgnoreCase(str(u, "xmage")) || n.equalsIgnoreCase(str(u, "nome")))) continue;
            r.add(u);
        }
        return r;
    }
    static final String[] DA_ATIVIDADE = {"tela", "visivel", "versao", "fase", "turno", "mesa", "assistindo"};
    static Map<String, Object> dadosAdmin() {
        Map<String, Object> r = new LinkedHashMap<>();
        Map<String, Object> agora = amostra();
        r.put("agora", agora);
        synchronized (historico) { r.put("historico", new ArrayList<>(historico)); }
        r.put("maximo", MAX_PONTES);
        // quem está conectado e o que está fazendo (pergunta para a Mesa de cada um)
        List<Map<String, Object>> js = new ArrayList<>();
        List<Ponte> lista = new ArrayList<>(pontes.values());
        ExecutorService ex = Executors.newFixedThreadPool(Math.max(1, Math.min(8, lista.size())));
        List<Future<Map<String, Object>>> fs = new ArrayList<>();
        for (Ponte p : lista) fs.add(ex.submit(() -> situacao(p)));
        for (Future<Map<String, Object>> f : fs) try { js.add(f.get(4, TimeUnit.SECONDS)); } catch (Exception ignored) { }
        ex.shutdownNow();
        JsonArray pres = presenca();
        for (JsonElement e : pres) {   // a tela aberta de quem está no site
            JsonObject at = ativ(e.getAsJsonObject()); if (!str(at, "onde").equals("site")) continue;
            for (Map<String, Object> j : js) if (str(at, "conta").equalsIgnoreCase((String) j.get("nome"))) { for (String k : new String[]{"tela", "visivel"}) if (at.has(k)) j.put(k, at.get(k)); if (at.has("parado")) j.put("paradoHa", at.get("parado")); }
        }
        for (JsonObject u : doApp(pres)) {
            JsonObject at = ativ(u); Map<String, Object> m = new LinkedHashMap<>();
            m.put("nome", str(u, "nome")); m.put("app", true); m.put("status", str(u, "status")); m.put("ligadaHa", u.get("ligadaHa"));
            for (String k : DA_ATIVIDADE) if (at.has(k)) m.put(k, at.get(k));
            if (at.has("parado")) m.put("paradoHa", at.get("parado"));
            js.add(m);
        }
        r.put("jogadores", js);
        List<Map<String, Object>> vistos = new ArrayList<>();
        for (JsonElement e : pres) { JsonObject u = e.getAsJsonObject(); if (!u.get("online").getAsBoolean()) { Map<String, Object> m = new LinkedHashMap<>(); m.put("nome", str(u, "nome")); m.put("ha", u.get("vistoHa")); vistos.add(m); } }
        vistos.sort((x, y) -> Long.compare(((JsonElement) x.get("ha")).getAsLong(), ((JsonElement) y.get("ha")).getAsLong()));
        r.put("vistos", vistos.subList(0, Math.min(30, vistos.size())));
        synchronized (fila) { r.put("fila", new ArrayList<>(fila.keySet())); }
        // contas
        Map<String, Object> c = new LinkedHashMap<>();
        List<Map<String, Object>> novas = new ArrayList<>();
        long dia = 86400_000L, t = System.currentTimeMillis(); int d1 = 0, d7 = 0, semEmail = 0, provisoria = 0;
        synchronized (trava) {
            c.put("total", usuarios.size());
            for (Map.Entry<String, JsonElement> e : usuarios.entrySet()) {
                JsonObject u = e.getValue().getAsJsonObject();
                long cr = u.has("criado") ? u.get("criado").getAsLong() : 0;
                if (t - cr < dia) d1++; if (t - cr < 7 * dia) d7++;
                if (!u.has("email")) semEmail++;
                if (u.has("trocarSenha")) provisoria++;
                Map<String, Object> n = new LinkedHashMap<>(); n.put("nome", e.getKey()); n.put("criado", cr); n.put("migrado", u.has("migrado"));
                novas.add(n);
            }
            c.put("sessoes", sessoes.size());
        }
        novas.sort((x, y) -> Long.compare((Long) y.get("criado"), (Long) x.get("criado")));
        c.put("novas24h", d1); c.put("novas7d", d7); c.put("semEmail", semEmail); c.put("senhaProvisoria", provisoria);
        c.put("recentes", novas.subList(0, Math.min(12, novas.size())));
        r.put("contas", c);
        try { r.put("servidor", JsonParser.parseString(new String(Files.readAllBytes(BASE.resolve("admin/host.json")), StandardCharsets.UTF_8))); } catch (Exception ignored) { }
        return r;
    }
    static Map<String, Object> situacao(Ponte p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("nome", p.nome); m.put("ligadaHa", (System.currentTimeMillis() - p.inicio) / 1000); m.put("paradoHa", (System.currentTimeMillis() - p.ativo) / 1000);
        m.put("abas", p.eventos.get());
        try {
            HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:" + p.porta + "/api/estado").openConnection();
            c.setConnectTimeout(1000); c.setReadTimeout(3000);
            JsonObject e = JsonParser.parseString(new String(Portaria.lerTudo(c.getInputStream()), StandardCharsets.UTF_8)).getAsJsonObject();
            m.put("fase", e.has("fase") && !e.get("fase").isJsonNull() ? e.get("fase").getAsString() : "?");
            if (e.has("jogo") && e.get("jogo").isJsonObject()) {
                JsonObject j = e.getAsJsonObject("jogo");
                if (j.has("turno")) m.put("turno", j.get("turno"));
                List<String> nomes = new ArrayList<>();
                if (j.has("jogadores")) for (JsonElement x : j.getAsJsonArray("jogadores")) if (x.getAsJsonObject().has("nome")) nomes.add(x.getAsJsonObject().get("nome").getAsString());
                m.put("mesa", nomes);
            }
        } catch (Exception e) { m.put("fase", "sem resposta"); }
        return m;
    }
    static byte[] lerTudo(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        try (InputStream i = in) { copiar(i, bo, 20_000_000, false); }
        return bo.toByteArray();
    }

    public static void main(String[] a) throws Exception {
        Files.createDirectories(BASE.resolve("jogadores"));
        usuarios = ler("usuarios.json");
        sessoes = ler("sessoes.json");
        HttpServer srv = HttpServer.create(new InetSocketAddress("127.0.0.1", PORTA), 100);
        srv.setExecutor(Executors.newCachedThreadPool());
        srv.createContext("/", Portaria::tudo);
        srv.start();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> pontes.values().forEach(p -> p.proc.destroy())));
        Thread reaper = new Thread(() -> {
            while (true) {
                try { Thread.sleep(60_000); } catch (InterruptedException e) { return; }
                long agora = System.currentTimeMillis();
                for (Ponte p : new ArrayList<>(pontes.values())) {
                    if (!p.proc.isAlive() || (p.eventos.get() <= 0 && agora - p.ultimo > OCIOSO_MS) || agora - p.ativo > OCIOSO_MS) {
                        if (p.proc.isAlive() && agora - p.ativo > OCIOSO_MS) System.out.println(new Date() + " " + p.nome + " ficou parado 30 min: desligando");
                        desligarPonte(p.nome);
                    }
                }
            }
        }, "reaper");
        reaper.setDaemon(true); reaper.start();
        Thread amostrador = new Thread(() -> {
            amostra();
            while (true) {
                try { Thread.sleep(30_000); } catch (InterruptedException e) { return; }
                Map<String, Object> am = amostra();
                synchronized (historico) { historico.addLast(am); while (historico.size() > 2880) historico.removeFirst(); }
            }
        }, "amostrador");
        amostrador.setDaemon(true); amostrador.start();
        System.out.println("Portaria no ar em 127.0.0.1:" + PORTA + " (máx " + MAX_PONTES + " jogadores ao mesmo tempo)");
    }

    // ---------------------------------------------------------------- roteamento

    static void tudo(HttpExchange ex) throws IOException {
        try {
            String caminho = ex.getRequestURI().getPath();
            // páginas para o Google: versão em inglês da página inicial, robots.txt e sitemap
            if (caminho.equals("/en") || caminho.equals("/en/")) { arquivo(ex, BASE.resolve("portaria/inicio-en.html"), "text/html; charset=utf-8"); return; }
            if (caminho.equals("/robots.txt")) { enviar(ex, 200, "text/plain; charset=utf-8", ("User-agent: *\nAllow: /$\nAllow: /en\nAllow: /privacidade\nAllow: /portaria/\nDisallow: /\n\nSitemap: https://mesa.seraggi.com.br/sitemap.xml\n").getBytes(StandardCharsets.UTF_8)); return; }
            if (caminho.equals("/sitemap.xml")) {
                String u = "<url><loc>%s</loc><xhtml:link rel=\"alternate\" hreflang=\"pt\" href=\"https://mesa.seraggi.com.br/\"/><xhtml:link rel=\"alternate\" hreflang=\"en\" href=\"https://mesa.seraggi.com.br/en\"/></url>";
                String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\" xmlns:xhtml=\"http://www.w3.org/1999/xhtml\">"
                        + String.format(u, "https://mesa.seraggi.com.br/") + String.format(u, "https://mesa.seraggi.com.br/en")
                        + "<url><loc>https://mesa.seraggi.com.br/privacidade</loc></url></urlset>\n";
                enviar(ex, 200, "application/xml; charset=utf-8", xml.getBytes(StandardCharsets.UTF_8)); return;
            }
            if (caminho.equals("/privacidade")) { arquivo(ex, BASE.resolve("portaria/privacidade.html"), "text/html; charset=utf-8"); return; }
            if (caminho.equals("/conta")) { arquivo(ex, BASE.resolve("portaria/conta.html"), "text/html; charset=utf-8"); return; }
            if (caminho.equals("/auth/apagar") && "POST".equals(ex.getRequestMethod())) { apagarConta(ex); return; }
            if (caminho.equals("/auth/fila")) { posicaoFila(ex); return; }
            if (caminho.equals("/entrar") || caminho.equals("/cadastro") || caminho.equals("/esqueci") || caminho.equals("/redefinir") || caminho.equals("/email") || caminho.equals("/trocar")) { arquivo(ex, BASE.resolve("portaria/entrar.html"), "text/html; charset=utf-8"); return; }
            if (caminho.startsWith("/portaria/")) {
                Path f = BASE.resolve("portaria").resolve(caminho.substring(10)).normalize();
                if (!f.startsWith(BASE.resolve("portaria"))) { texto(ex, 404, "não achei"); return; }
                arquivo(ex, f, tipo(f.toString())); return;
            }
            if (caminho.equals("/auth/cadastro") && "POST".equals(ex.getRequestMethod())) { cadastro(ex); return; }
            if (caminho.equals("/auth/entrar") && "POST".equals(ex.getRequestMethod())) { entrar(ex); return; }
            if (caminho.equals("/auth/sair")) { sair(ex); return; }
            if (caminho.equals("/auth/esqueci") && "POST".equals(ex.getRequestMethod())) { esqueci(ex); return; }
            if (caminho.equals("/auth/redefinir") && "POST".equals(ex.getRequestMethod())) { redefinir(ex); return; }

            String nome = sessao(ex);
            if (nome == null) {
                if (caminho.startsWith("/api/") || caminho.startsWith("/img")) texto(ex, 401, "{\"erro\":\"Entre na sua conta de novo.\"}");
                else if (caminho.equals("/") || caminho.equals("/index.html")) arquivo(ex, BASE.resolve("portaria/inicio.html"), "text/html; charset=utf-8");
                else redirecionar(ex, "/entrar");
                return;
            }
            for (String b : BLOQUEADAS) if (caminho.equals(b) || caminho.startsWith(b + "/")) { json(ex, 403, Collections.singletonMap("erro", "Não disponível no site.")); return; }
            if (caminho.equals("/api/config") && "POST".equals(ex.getRequestMethod())) { json(ex, 403, Collections.singletonMap("erro", "Não disponível no site.")); return; }
            if (caminho.equals("/auth/ativo") && "POST".equals(ex.getRequestMethod())) {   // a página avisa que a pessoa está mexendo
                Ponte pa = pontes.get(nome); if (pa != null) pa.ativo = System.currentTimeMillis();
                json(ex, 200, Collections.singletonMap("ligada", pa != null && pa.proc.isAlive())); return;
            }
            if (caminho.equals("/auth/eu")) { json(ex, 200, Collections.singletonMap("nome", nome)); return; }
            // painel do administrador: só para os nomes em admins.json; para os outros, a página nem existe
            if (caminho.equals("/admin") || caminho.startsWith("/admin/")) {
                if (!ehAdmin(nome)) { texto(ex, 404, "{\"erro\":\"não achei\"}"); return; }
                if (caminho.equals("/admin")) { arquivo(ex, BASE.resolve("portaria/admin.html"), "text/html; charset=utf-8"); return; }
                if (caminho.equals("/admin/dados")) { json(ex, 200, dadosAdmin()); return; }
                if (caminho.equals("/admin/desligar") && "POST".equals(ex.getRequestMethod())) {
                    JsonObject b = corpo(ex); String n = b.has("nome") ? b.get("nome").getAsString() : "";
                    desligarPonte(n); json(ex, 200, Collections.singletonMap("ok", true)); return;
                }
                texto(ex, 404, "{}"); return;
            }
            if (caminho.equals("/auth/email") && "POST".equals(ex.getRequestMethod())) { trocarEmail(ex, nome); return; }
            if (caminho.equals("/auth/trocar") && "POST".equals(ex.getRequestMethod())) { primeiraTroca(ex, nome); return; }
            if (caminho.equals("/auth/situacao")) { json(ex, 200, Collections.singletonMap("temEmail", temEmail(nome))); return; }
            // conta criada com senha provisória: troca a senha (e cadastra o e-mail) antes de jogar
            if (precisaTrocar(nome)) {
                if (caminho.startsWith("/api/") || caminho.startsWith("/img")) { json(ex, 403, Collections.singletonMap("erro", "Troque a sua senha provisória para continuar.")); return; }
                redirecionar(ex, "/trocar"); return;
            }
            // conta antiga sem e-mail: pede o e-mail antes de entrar na Mesa (agora é obrigatório)
            if (!temEmail(nome)) {
                if (caminho.startsWith("/api/") || caminho.startsWith("/img")) { json(ex, 403, Collections.singletonMap("erro", "Cadastre o seu e-mail para continuar.")); return; }
                redirecionar(ex, "/email"); return;
            }

            Ponte p = garantirPonte(nome);
            if (p == null) {
                if (caminho.startsWith("/api/") || caminho.startsWith("/img")) { json(ex, 503, Collections.singletonMap("erro", "O servidor está cheio. Você está na fila.")); return; }
                arquivo(ex, BASE.resolve("portaria/fila.html"), "text/html; charset=utf-8"); return;
            }
            if (!p.pronta()) {
                if (caminho.startsWith("/api/") || caminho.startsWith("/img")) { json(ex, 503, Collections.singletonMap("erro", "Preparando a sua mesa...")); return; }
                String al = String.valueOf(ex.getRequestHeaders().getFirst("Accept-Language")).toLowerCase();
                if (!al.startsWith("pt")) pagina(ex, 200, "Preparing your table...", "This takes about 20 seconds the first time. The page refreshes by itself.<meta http-equiv=refresh content=4>");
                else pagina(ex, 200, "Preparando a sua mesa...", "Isso leva uns 20 segundos na primeira vez. A página atualiza sozinha.<meta http-equiv=refresh content=4>");
                return;
            }
            repassar(ex, p);
        } catch (Throwable t) {
            t.printStackTrace();
            try { json(ex, 500, Collections.singletonMap("erro", "Erro na portaria")); } catch (Exception ignored) { }
        }
    }

    // ---------------------------------------------------------------- contas

    static void cadastro(HttpExchange ex) throws IOException {
        String ip = ip(ex);
        List<Long> l = cadastrosPorIp.computeIfAbsent(ip, k -> new ArrayList<>());
        synchronized (l) {
            l.removeIf(t -> System.currentTimeMillis() - t > 3600_000L);
            if (l.size() >= 3) { json(ex, 429, Collections.singletonMap("erro", "Muitas contas criadas daqui. Tente de novo mais tarde.")); return; }
        }
        JsonObject b = corpo(ex);
        String nome = b.has("nome") ? b.get("nome").getAsString().trim() : "";
        String senha = b.has("senha") ? b.get("senha").getAsString() : "";
        String email = b.has("email") ? b.get("email").getAsString().trim().toLowerCase() : "";
        if (!emailValido(email)) { json(ex, 400, Collections.singletonMap("erro", "Digite um e-mail válido. Ele é usado só para recuperar a senha.")); return; }
        if (!nome.matches("[A-Za-z0-9_]{3,14}")) { json(ex, 400, Collections.singletonMap("erro", "O nome precisa ter de 3 a 14 letras, números ou _ (sem espaço nem acento).")); return; }
        if (senha.length() < 8 || senha.length() > 100) { json(ex, 400, Collections.singletonMap("erro", "A senha precisa ter pelo menos 8 caracteres.")); return; }
        if (nome.toLowerCase().matches("(admin|mesa|sistema|bot|computer.*|chefe.*|oraculo)")) { json(ex, 400, Collections.singletonMap("erro", "Esse nome é reservado. Escolha outro.")); return; }
        synchronized (trava) {
            for (String n : usuarios.keySet()) if (n.equalsIgnoreCase(nome)) { json(ex, 409, Collections.singletonMap("erro", "Esse nome já está em uso.")); return; }
            if (donoDoEmail(email) != null) { json(ex, 409, Collections.singletonMap("erro", "Esse e-mail já tem uma conta. Use \"Esqueci minha senha\" se não lembrar dela.")); return; }
            JsonObject u = new JsonObject();
            u.addProperty("email", email);
            byte[] sal = new byte[16]; RND.nextBytes(sal);
            u.addProperty("sal", Base64.getEncoder().encodeToString(sal));
            u.addProperty("hash", hash(senha, sal, 150_000));
            u.addProperty("iter", 150_000);
            u.addProperty("criado", System.currentTimeMillis());
            usuarios.add(nome, u);
            salvar("usuarios.json", usuarios);
        }
        synchronized (l) { l.add(System.currentTimeMillis()); }
        // conta nova já começa com um deck montado (o do Krenko) para ir direto ao Chefe do Dia
        try {
            Path decks = BASE.resolve("jogadores").resolve(nome).resolve("decks"); Files.createDirectories(decks);
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(BASE.resolve("app/web/decks-iniciais"), "*.dck")) {
                for (Path d : ds) { Path alvo = decks.resolve(d.getFileName().toString()); if (!Files.exists(alvo)) Files.copy(d, alvo); }
            }
        } catch (Exception e) { System.out.println(new Date() + " deck inicial de " + nome + ": " + e); }
        novaSessao(ex, nome);
        json(ex, 200, Collections.singletonMap("ok", true));
    }

    static void entrar(HttpExchange ex) throws IOException {
        JsonObject b = corpo(ex);
        String nome = b.has("nome") ? b.get("nome").getAsString().trim() : "";
        String senha = b.has("senha") ? b.get("senha").getAsString() : "";
        String chave = ip(ex) + "|" + nome.toLowerCase();
        Long ate = bloqueio.get(chave);
        if (ate != null && ate > System.currentTimeMillis()) { json(ex, 429, Collections.singletonMap("erro", "Muitas tentativas erradas. Espere 15 minutos.")); return; }
        String certo = null; JsonObject u = null;
        synchronized (trava) { for (String n : usuarios.keySet()) if (n.equalsIgnoreCase(nome)) { certo = n; u = usuarios.getAsJsonObject(n); } }
        boolean ok = false;
        if (u != null) {
            byte[] sal = Base64.getDecoder().decode(u.get("sal").getAsString());
            ok = MessageDigestIgual(hash(senha, sal, u.get("iter").getAsInt()), u.get("hash").getAsString());
        } else hash(senha, new byte[16], 150_000);   // mesmo tempo de resposta com ou sem conta
        if (!ok) {
            int[] t = tentativas.computeIfAbsent(chave, k -> new int[1]);
            synchronized (t) { if (++t[0] >= 8) { bloqueio.put(chave, System.currentTimeMillis() + 15 * 60_000L); t[0] = 0; } }
            json(ex, 401, Collections.singletonMap("erro", "Nome ou senha errados."));
            return;
        }
        tentativas.remove(chave);
        novaSessao(ex, certo);
        json(ex, 200, Collections.singletonMap("ok", true));
    }

    static void sair(HttpExchange ex) throws IOException {
        String tok = cookie(ex);
        String nome = sessao(ex);
        if (tok != null) synchronized (trava) { sessoes.remove(tok); salvar("sessoes.json", sessoes); }
        if (nome != null) desligarPonte(nome);
        ex.getResponseHeaders().add("Set-Cookie", "mesa_sessao=; Path=/; Max-Age=0; HttpOnly; Secure; SameSite=Lax");
        redirecionar(ex, "/entrar");
    }

    static void novaSessao(HttpExchange ex, String nome) {
        byte[] b = new byte[32]; RND.nextBytes(b);
        String tok = Base64.getUrlEncoder().withoutPadding().encodeToString(b);
        synchronized (trava) {
            JsonObject s = new JsonObject();
            s.addProperty("nome", nome); s.addProperty("quando", System.currentTimeMillis());
            sessoes.add(tok, s);
            salvar("sessoes.json", sessoes);
        }
        ex.getResponseHeaders().add("Set-Cookie", "mesa_sessao=" + tok + "; Path=/; Max-Age=2592000; HttpOnly; Secure; SameSite=Lax");
    }

    static String sessao(HttpExchange ex) {
        String tok = cookie(ex);
        if (tok == null) return null;
        synchronized (trava) {
            JsonObject s = sessoes.has(tok) ? sessoes.getAsJsonObject(tok) : null;
            if (s == null) return null;
            if (System.currentTimeMillis() - s.get("quando").getAsLong() > 30L * 86400_000L) { sessoes.remove(tok); return null; }
            String n = s.get("nome").getAsString();
            return usuarios.has(n) ? n : null;
        }
    }

    static String cookie(HttpExchange ex) {
        for (String h : ex.getRequestHeaders().getOrDefault("Cookie", Collections.emptyList()))
            for (String c : h.split(";")) { c = c.trim(); if (c.startsWith("mesa_sessao=")) return c.substring(12); }
        return null;
    }

    static String hash(String senha, byte[] sal, int iter) {
        try {
            PBEKeySpec spec = new PBEKeySpec(senha.toCharArray(), sal, iter, 256);
            return Base64.getEncoder().encodeToString(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded());
        } catch (Exception e) { throw new RuntimeException(e); }
    }
    static boolean MessageDigestIgual(String a, String b) {
        return java.security.MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    // ---------------------------------------------------------------- e-mail (obrigatório, só para recuperar a senha)

    static final Map<String, Object[]> resets = new ConcurrentHashMap<>();        // hash do código -> {nome, expira}
    static final Map<String, List<Long>> pedidosReset = new ConcurrentHashMap<>();  // ip -> quando pediu
    static final Map<String, Long> ultimoResetConta = new ConcurrentHashMap<>();

    static boolean emailValido(String e) {
        return e != null && e.length() <= 120 && e.matches("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    }
    static boolean temEmail(String nome) {
        synchronized (trava) { JsonObject u = usuarios.getAsJsonObject(nome); return u != null && u.has("email") && !u.get("email").getAsString().isEmpty(); }
    }
    static String donoDoEmail(String email) {
        synchronized (trava) {
            for (Map.Entry<String, JsonElement> e : usuarios.entrySet()) {
                JsonObject u = e.getValue().getAsJsonObject();
                if (u.has("email") && u.get("email").getAsString().equalsIgnoreCase(email)) return e.getKey();
            }
        }
        return null;
    }
    static void trocarEmail(HttpExchange ex, String nome) throws IOException {
        JsonObject b = corpo(ex);
        String email = b.has("email") ? b.get("email").getAsString().trim().toLowerCase() : "";
        if (!emailValido(email)) { json(ex, 400, Collections.singletonMap("erro", "Digite um e-mail válido.")); return; }
        synchronized (trava) {
            String dono = donoDoEmail(email);
            if (dono != null && !dono.equals(nome)) { json(ex, 409, Collections.singletonMap("erro", "Esse e-mail já está em outra conta.")); return; }
            usuarios.getAsJsonObject(nome).addProperty("email", email);
            salvar("usuarios.json", usuarios);
        }
        json(ex, 200, Collections.singletonMap("ok", true));
    }

    static boolean precisaTrocar(String nome) {
        synchronized (trava) { JsonObject u = usuarios.getAsJsonObject(nome); return u != null && u.has("trocarSenha") && u.get("trocarSenha").getAsBoolean(); }
    }
    static void primeiraTroca(HttpExchange ex, String nome) throws IOException {
        JsonObject b = corpo(ex);
        String senha = b.has("senha") ? b.get("senha").getAsString() : "";
        String email = b.has("email") ? b.get("email").getAsString().trim().toLowerCase() : "";
        if (senha.length() < 8 || senha.length() > 100) { json(ex, 400, Collections.singletonMap("erro", "A senha precisa ter pelo menos 8 caracteres.")); return; }
        if (senha.equals("123123123")) { json(ex, 400, Collections.singletonMap("erro", "Escolha uma senha diferente da provisória.")); return; }
        synchronized (trava) {
            JsonObject u = usuarios.getAsJsonObject(nome);
            boolean semEmail = !u.has("email") || u.get("email").getAsString().isEmpty();
            if (semEmail) {
                if (!emailValido(email)) { json(ex, 400, Collections.singletonMap("erro", "Digite um e-mail válido.")); return; }
                String dono = donoDoEmail(email);
                if (dono != null && !dono.equals(nome)) { json(ex, 409, Collections.singletonMap("erro", "Esse e-mail já está em outra conta.")); return; }
                u.addProperty("email", email);
            }
            byte[] sal = new byte[16]; RND.nextBytes(sal);
            u.addProperty("sal", Base64.getEncoder().encodeToString(sal));
            u.addProperty("hash", hash(senha, sal, 150_000));
            u.addProperty("iter", 150_000);
            u.remove("trocarSenha");
            salvar("usuarios.json", usuarios);
        }
        json(ex, 200, Collections.singletonMap("ok", true));
    }

    static void esqueci(HttpExchange ex) throws IOException {
        String ip = ip(ex);
        List<Long> l = pedidosReset.computeIfAbsent(ip, k -> new ArrayList<>());
        synchronized (l) {
            l.removeIf(t -> System.currentTimeMillis() - t > 3600_000L);
            if (l.size() >= 5) { json(ex, 429, Collections.singletonMap("erro", "Muitos pedidos daqui. Tente de novo mais tarde.")); return; }
            l.add(System.currentTimeMillis());
        }
        JsonObject b = corpo(ex);
        String quem = b.has("quem") ? b.get("quem").getAsString().trim() : "";
        String nome = null, email = null;
        final boolean en = b.has("lingua") && "en".equals(b.get("lingua").getAsString());
        synchronized (trava) {
            for (Map.Entry<String, JsonElement> e : usuarios.entrySet()) {
                JsonObject u = e.getValue().getAsJsonObject();
                String em = u.has("email") ? u.get("email").getAsString() : "";
                if (e.getKey().equalsIgnoreCase(quem) || (!em.isEmpty() && em.equalsIgnoreCase(quem))) { nome = e.getKey(); email = em; break; }
            }
        }
        // a resposta é sempre a mesma: não dá para descobrir quais nomes ou e-mails têm conta
        Map<String, Object> r = Collections.singletonMap("ok", "Se existir uma conta com esse nome ou e-mail, mandamos um link para redefinir a senha. Ele vale 30 minutos. Confira também o spam.");
        Long ult = nome == null ? null : ultimoResetConta.get(nome);
        if (nome != null && !email.isEmpty() && (ult == null || System.currentTimeMillis() - ult > 120_000L)) {
            ultimoResetConta.put(nome, System.currentTimeMillis());
            byte[] bt = new byte[32]; RND.nextBytes(bt);
            String codigo = Base64.getUrlEncoder().withoutPadding().encodeToString(bt);
            resets.put(sha(codigo), new Object[]{nome, System.currentTimeMillis() + 30 * 60_000L});
            final String n = nome, em = email;
            new Thread(() -> {
                try {
                    String link = "https://mesa.seraggi.com.br/redefinir?c=" + codigo;
                    if (en) Email.enviar(em, "Mesa: reset your password",
                            "Hi, " + n + "!\n\nSomeone (probably you) asked to reset the password of your Mesa account.\n\n"
                            + "To choose a new password, open this link (valid for 30 minutes, works only once):\n" + link + "\n\n"
                            + "If it wasn't you, just ignore this email: your password stays the same.\n\nMesa · mesa.seraggi.com.br");
                    else Email.enviar(em, "Mesa: redefinir a sua senha",
                            "Oi, " + n + "!\n\nAlguém (provavelmente você) pediu para redefinir a senha da sua conta na Mesa.\n\n"
                            + "Para escolher uma senha nova, abra este link (vale 30 minutos e funciona uma vez só):\n" + link + "\n\n"
                            + "Se não foi você, é só ignorar este e-mail: a sua senha continua a mesma.\n\nMesa · mesa.seraggi.com.br");
                    System.out.println(new Date() + " e-mail de redefinição enviado para a conta " + n);
                } catch (Exception e) { System.out.println(new Date() + " falhou o e-mail de redefinição da conta " + n + ": " + e); }
            }, "email").start();
        }
        json(ex, 200, r);
    }

    static void redefinir(HttpExchange ex) throws IOException {
        JsonObject b = corpo(ex);
        String codigo = b.has("c") ? b.get("c").getAsString() : "";
        String senha = b.has("senha") ? b.get("senha").getAsString() : "";
        Object[] r = resets.get(sha(codigo));
        if (r == null || (Long) r[1] < System.currentTimeMillis()) { resets.remove(sha(codigo)); json(ex, 400, Collections.singletonMap("erro", "Esse link venceu ou já foi usado. Peça outro em \"Esqueci minha senha\".")); return; }
        if (senha.length() < 8 || senha.length() > 100) { json(ex, 400, Collections.singletonMap("erro", "A senha precisa ter pelo menos 8 caracteres.")); return; }
        String nome = (String) r[0];
        resets.remove(sha(codigo));
        synchronized (trava) {
            JsonObject u = usuarios.getAsJsonObject(nome);
            if (u == null) { json(ex, 400, Collections.singletonMap("erro", "Conta não encontrada.")); return; }
            byte[] sal = new byte[16]; RND.nextBytes(sal);
            u.addProperty("sal", Base64.getEncoder().encodeToString(sal));
            u.addProperty("hash", hash(senha, sal, 150_000));
            u.addProperty("iter", 150_000);
            salvar("usuarios.json", usuarios);
            sessoes.entrySet().removeIf(e -> nome.equals(e.getValue().getAsJsonObject().get("nome").getAsString()));   // derruba as sessões antigas
            salvar("sessoes.json", sessoes);
        }
        novaSessao(ex, nome);
        json(ex, 200, Collections.singletonMap("ok", true));
    }

    static String sha(String s) {
        try { return Base64.getEncoder().encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception e) { throw new RuntimeException(e); }
    }

    // ---------------------------------------------------------------- fila e apagar conta

    static void posicaoFila(HttpExchange ex) throws IOException {
        String nome = sessao(ex);
        Map<String, Object> r = new LinkedHashMap<>();
        if (nome == null) { r.put("entrar", true); json(ex, 200, r); return; }
        long agora = System.currentTimeMillis();
        synchronized (pontes) {
            if (pontes.containsKey(nome)) { r.put("pode", true); json(ex, 200, r); return; }
            fila.entrySet().removeIf(e -> agora - e.getValue() > 20_000L);
            boolean vaga = pontes.size() < MAX_PONTES;
            if (vaga && (fila.isEmpty() || nome.equals(fila.keySet().iterator().next()))) { r.put("pode", true); json(ex, 200, r); return; }
            if (!fila.containsKey(nome)) fila.put(nome, agora); else fila.put(nome, agora);
            int pos = 1; for (String n : fila.keySet()) { if (n.equals(nome)) break; pos++; }
            r.put("posicao", pos); r.put("jogando", pontes.size()); r.put("maximo", MAX_PONTES);
        }
        json(ex, 200, r);
    }

    /** Apaga a conta de quem está logado: confirma a senha, apaga login, sessões e a pasta do jogador.
     *  O progresso no Amigos do site é apagado pela limpeza da madrugada (lista em apagar-amigos.txt). */
    static void apagarConta(HttpExchange ex) throws IOException {
        String nome = sessao(ex);
        if (nome == null) { json(ex, 401, Collections.singletonMap("erro", "Entre na sua conta primeiro.")); return; }
        JsonObject b = corpo(ex);
        String senha = b.has("senha") ? b.get("senha").getAsString() : "";
        String confirma = b.has("confirma") ? b.get("confirma").getAsString().trim() : "";
        if (!confirma.equalsIgnoreCase(nome)) { json(ex, 400, Collections.singletonMap("erro", "Digite o seu nome exatamente como na conta para confirmar.")); return; }
        synchronized (trava) {
            JsonObject u = usuarios.getAsJsonObject(nome);
            byte[] sal = Base64.getDecoder().decode(u.get("sal").getAsString());
            if (!MessageDigestIgual(hash(senha, sal, u.get("iter").getAsInt()), u.get("hash").getAsString())) { json(ex, 401, Collections.singletonMap("erro", "Senha errada.")); return; }
        }
        desligarPonte(nome);
        Path dir = BASE.resolve("jogadores").resolve(nome);
        String idMesa = null;
        try {
            Path cfg = dir.resolve("config.json");
            if (Files.exists(cfg)) { JsonObject c = JsonParser.parseString(new String(Files.readAllBytes(cfg), StandardCharsets.UTF_8)).getAsJsonObject(); if (c.has("idMesa")) idMesa = c.get("idMesa").getAsString(); }
        } catch (Exception ignored) { }
        if (idMesa != null) Files.write(BASE.resolve("apagar-amigos.txt"), (idMesa + "\n").getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        apagarPasta(dir);
        synchronized (trava) {
            usuarios.remove(nome);
            sessoes.entrySet().removeIf(e -> nome.equals(e.getValue().getAsJsonObject().get("nome").getAsString()));
            salvar("usuarios.json", usuarios); salvar("sessoes.json", sessoes);
        }
        System.out.println(new Date() + " conta apagada a pedido do dono");
        ex.getResponseHeaders().add("Set-Cookie", "mesa_sessao=; Path=/; Max-Age=0; HttpOnly; Secure; SameSite=Lax");
        json(ex, 200, Collections.singletonMap("ok", true));
    }
    static void apagarPasta(Path p) {
        try {
            if (!p.normalize().startsWith(BASE.resolve("jogadores")) || !Files.exists(p)) return;
            Files.walk(p).sorted(Comparator.reverseOrder()).forEach(f -> { try { Files.delete(f); } catch (IOException ignored) { } });
        } catch (IOException ignored) { }
    }

    // ---------------------------------------------------------------- Pontes

    static Ponte garantirPonte(String nome) throws IOException {
        synchronized (pontes) {
            Ponte p = pontes.get(nome);
            if (p != null && p.proc.isAlive()) { p.ultimo = System.currentTimeMillis(); return p; }
            if (p != null) pontes.remove(nome);
            // servidor cheio: fila de espera. Quem está na fila e ainda olhando a página (pediu a posição há < 20 s)
            // entra na ordem de chegada; os outros não passam na frente.
            long agora = System.currentTimeMillis();
            fila.entrySet().removeIf(e -> agora - e.getValue() > 20_000L);
            if (pontes.size() >= MAX_PONTES || (!fila.isEmpty() && !nome.equals(fila.keySet().iterator().next()))) {
                fila.putIfAbsent(nome, agora); fila.put(nome, agora);
                return null;
            }
            fila.remove(nome);
            Set<Integer> usadas = new HashSet<>();
            for (Ponte x : pontes.values()) usadas.add(x.porta);
            int porta = 9001; while (usadas.contains(porta)) porta++;
            Path dir = BASE.resolve("jogadores").resolve(nome);
            Files.createDirectories(dir.resolve("decks"));
            Files.createDirectories(BASE.resolve("cache"));   // imagens das cartas: uma pasta para todos
            Files.deleteIfExists(dir.resolve("cache"));       // (versão anterior usava um atalho aqui)
            List<String> cmd = Arrays.asList("java", "-Xmx" + MEMORIA_PONTE, "-XX:+UseSerialGC", "-Dfile.encoding=UTF-8",
                    "-Dmesa.site=true", "-Dmesa.dir=" + dir, "-Dmesa.cache=" + BASE.resolve("cache"), "-Dmesa.web=" + BASE.resolve("app/web"),
                    "-Dmesa.porta=" + porta, "-Dmesa.zera=" + XMAGE, "-Dmesa.amigos=" + AMIGOS,
                    "-Dmesa.nomeServidor=" + nome, "-Dxmage.dir=/nao-tem-xmage-local",
                    "-cp", BASE.resolve("app/classes") + ":" + BASE.resolve("cliente/lib") + "/*", "Ponte");
            ProcessBuilder pb = new ProcessBuilder(cmd).directory(BASE.resolve("cliente").toFile());
            pb.redirectErrorStream(true);
            pb.redirectOutput(ProcessBuilder.Redirect.appendTo(dir.resolve("saida.log").toFile()));
            p = new Ponte(); p.nome = nome; p.porta = porta; p.proc = pb.start();
            pontes.put(nome, p);
            System.out.println(new Date() + " ligou a Ponte de " + nome + " na porta " + porta + " (" + pontes.size() + " ligadas)");
            return p;
        }
    }

    static void desligarPonte(String nome) {
        Ponte p = pontes.remove(nome);
        if (p == null) return;
        try {   // pede para sair direito (desiste da partida, desconecta do XMage); se não sair, força
            HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:" + p.porta + "/api/desligar").openConnection();
            c.setRequestMethod("POST"); c.setDoOutput(true); c.setConnectTimeout(1000); c.setReadTimeout(3000);
            c.getOutputStream().write("{}".getBytes()); c.getResponseCode();
        } catch (Exception ignored) { }
        try { if (!p.proc.waitFor(8, TimeUnit.SECONDS)) p.proc.destroyForcibly(); } catch (InterruptedException ignored) { }
        System.out.println(new Date() + " desligou a Ponte de " + nome + " (" + pontes.size() + " ligadas)");
    }

    static void repassar(HttpExchange ex, Ponte p) throws IOException {
        String caminho = ex.getRequestURI().getRawPath(), q = ex.getRequestURI().getRawQuery();
        boolean eventos = caminho.equals("/api/eventos");
        HttpURLConnection c = (HttpURLConnection) new URL("http://127.0.0.1:" + p.porta + caminho + (q == null ? "" : "?" + q)).openConnection();
        c.setRequestMethod(ex.getRequestMethod());
        c.setConnectTimeout(5000);
        c.setReadTimeout(eventos ? 0 : 180_000);
        c.setInstanceFollowRedirects(false);
        for (String h : new String[]{"Content-Type", "Accept", "Range", "If-None-Match", "If-Modified-Since"}) {
            String v = ex.getRequestHeaders().getFirst(h);
            if (v != null) c.setRequestProperty(h, v);
        }
        if ("POST".equals(ex.getRequestMethod()) || "PUT".equals(ex.getRequestMethod())) {
            c.setDoOutput(true);
            try (InputStream in = ex.getRequestBody(); OutputStream o = c.getOutputStream()) { copiar(in, o, 4_000_000, false); }
        }
        int code;
        try { code = c.getResponseCode(); } catch (IOException e) { json(ex, 502, Collections.singletonMap("erro", "A sua mesa não respondeu.")); return; }
        for (String h : new String[]{"Content-Type", "Cache-Control", "Location", "ETag", "Last-Modified", "Content-Range", "Accept-Ranges"}) {
            String v = c.getHeaderField(h);
            if (v != null) ex.getResponseHeaders().set(h, v);
        }
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        long tam = eventos ? 0 : c.getContentLengthLong();
        if ("HEAD".equals(ex.getRequestMethod())) { ex.sendResponseHeaders(code, -1); ex.close(); return; }
        if (eventos) p.eventos.incrementAndGet();
        try {
            ex.sendResponseHeaders(code, in == null ? -1 : (tam > 0 ? tam : 0));
            if (in != null) try (InputStream i = in; OutputStream o = ex.getResponseBody()) { copiar(i, o, Long.MAX_VALUE, eventos); }
        } catch (IOException fechou) {
            // o navegador fechou a conexão (trocou de página, por exemplo): normal
        } finally {
            if (eventos) { p.eventos.decrementAndGet(); p.ultimo = System.currentTimeMillis(); }
            ex.close();
        }
    }

    static void copiar(InputStream in, OutputStream o, long max, boolean descarregarSempre) throws IOException {
        byte[] b = new byte[16384]; int n; long tot = 0;
        while ((n = in.read(b)) > 0) {
            tot += n; if (tot > max) throw new IOException("grande demais");
            o.write(b, 0, n);
            if (descarregarSempre) o.flush();
        }
    }

    // ---------------------------------------------------------------- utilidades

    static String ip(HttpExchange ex) {
        String f = ex.getRequestHeaders().getFirst("X-Forwarded-For");   // o Caddy põe o IP de quem acessou
        if (f != null && !f.isEmpty()) return f.split(",")[0].trim();
        return ex.getRemoteAddress().getAddress().getHostAddress();
    }
    static JsonObject corpo(HttpExchange ex) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        try (InputStream in = ex.getRequestBody()) { copiar(in, bo, 10_000, false); }
        try { return JsonParser.parseString(new String(bo.toByteArray(), StandardCharsets.UTF_8)).getAsJsonObject(); } catch (Exception e) { return new JsonObject(); }
    }
    static JsonObject ler(String nome) {
        try { Path f = BASE.resolve(nome); if (Files.exists(f)) return JsonParser.parseString(new String(Files.readAllBytes(f), StandardCharsets.UTF_8)).getAsJsonObject(); }
        catch (Exception e) { e.printStackTrace(); }
        return new JsonObject();
    }
    static void salvar(String nome, JsonObject o) {
        try {
            Path tmp = BASE.resolve(nome + ".tmp");
            Files.write(tmp, GSON.toJson(o).getBytes(StandardCharsets.UTF_8));
            Files.move(tmp, BASE.resolve(nome), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) { e.printStackTrace(); }
    }
    static void json(HttpExchange ex, int code, Object o) throws IOException { enviar(ex, code, "application/json; charset=utf-8", new Gson().toJson(o).getBytes(StandardCharsets.UTF_8)); }
    static void texto(HttpExchange ex, int code, String s) throws IOException { enviar(ex, code, "application/json; charset=utf-8", s.getBytes(StandardCharsets.UTF_8)); }
    static void pagina(HttpExchange ex, int code, String titulo, String msg) throws IOException {
        String h = "<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'><title>Mesa</title>"
                + "<body style='background:#140f0a;color:#e8c98a;font-family:Georgia,serif;display:grid;place-items:center;height:100vh;margin:0'>"
                + "<div style='text-align:center;max-width:420px'><h1 style='letter-spacing:.3em'>MESA</h1><h3>" + titulo + "</h3><p style='color:#c9b58a'>" + msg + "</p></div>";
        enviar(ex, code, "text/html; charset=utf-8", h.getBytes(StandardCharsets.UTF_8));
    }
    static void redirecionar(HttpExchange ex, String para) throws IOException {
        ex.getResponseHeaders().set("Location", para);
        ex.sendResponseHeaders(302, -1); ex.close();
    }
    static void arquivo(HttpExchange ex, Path f, String tipo) throws IOException {
        if (!Files.isRegularFile(f)) { texto(ex, 404, "{\"erro\":\"não achei\"}"); return; }
        enviar(ex, 200, tipo, Files.readAllBytes(f));
    }
    static void enviar(HttpExchange ex, int code, String tipo, byte[] b) throws IOException {
        ex.getResponseHeaders().set("Content-Type", tipo);
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(code, b.length);
        try (OutputStream o = ex.getResponseBody()) { o.write(b); }
    }
    static String tipo(String n) {
        n = n.toLowerCase();
        return n.endsWith(".css") ? "text/css" : n.endsWith(".js") ? "text/javascript" : n.endsWith(".png") ? "image/png"
                : n.endsWith(".jpg") || n.endsWith(".jpeg") ? "image/jpeg" : n.endsWith(".svg") ? "image/svg+xml" : n.endsWith(".webp") ? "image/webp" : "application/octet-stream";
    }
}
