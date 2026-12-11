import com.google.gson.*;

import javax.net.ssl.SSLSocketFactory;
import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.text.SimpleDateFormat;
import java.util.*;

/**
 * Envio de e-mail pela caixa da Hostinger (SMTP com SSL, porta 465). Sem bibliotecas: só o protocolo básico.
 *
 * Configuração em BASE/email.json:  {"host":"smtp.hostinger.com","porta":465,"usuario":"...@seraggi.com.br","remetente":"Mesa"}
 * A senha da caixa fica sozinha em BASE/email-senha.txt (só o dono lê). Ela nunca vai para o código nem para o git.
 */
public class Email {
    static void enviar(String para, String assunto, String texto) throws IOException {
        Path base = Portaria.BASE;
        JsonObject c = JsonParser.parseString(new String(Files.readAllBytes(base.resolve("email.json")), StandardCharsets.UTF_8)).getAsJsonObject();
        String host = c.get("host").getAsString(), usuario = c.get("usuario").getAsString();
        int porta = c.has("porta") ? c.get("porta").getAsInt() : 465;
        String nomeRemetente = c.has("remetente") ? c.get("remetente").getAsString() : "Mesa";
        String senha = new String(Files.readAllBytes(base.resolve("email-senha.txt")), StandardCharsets.UTF_8).trim();
        if (senha.isEmpty()) throw new IOException("sem senha da caixa de e-mail");
        if (!para.matches("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")) throw new IOException("e-mail inválido");

        try (Socket s = SSLSocketFactory.getDefault().createSocket(host, porta)) {
            s.setSoTimeout(20000);
            BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            Writer out = new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8);
            esperar(in, "220");
            comando(out, in, "EHLO mesa.seraggi.com.br", "250");
            comando(out, in, "AUTH LOGIN", "334");
            comando(out, in, b64(usuario), "334");
            comando(out, in, b64(senha), "235");
            comando(out, in, "MAIL FROM:<" + usuario + ">", "250");
            comando(out, in, "RCPT TO:<" + para + ">", "250");
            comando(out, in, "DATA", "354");
            SimpleDateFormat df = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.US);
            StringBuilder m = new StringBuilder();
            m.append("From: =?UTF-8?B?").append(b64(nomeRemetente)).append("?= <").append(usuario).append(">\r\n");
            m.append("To: <").append(para).append(">\r\n");
            m.append("Subject: =?UTF-8?B?").append(b64(assunto)).append("?=\r\n");
            m.append("Date: ").append(df.format(new Date())).append("\r\n");
            m.append("Message-ID: <").append(UUID.randomUUID()).append("@seraggi.com.br>\r\n");
            m.append("MIME-Version: 1.0\r\nContent-Type: text/plain; charset=UTF-8\r\nContent-Transfer-Encoding: base64\r\n\r\n");
            String corpo = Base64.getMimeEncoder(76, "\r\n".getBytes()).encodeToString(texto.replace("\n", "\r\n").getBytes(StandardCharsets.UTF_8));
            m.append(corpo).append("\r\n.\r\n");
            out.write(m.toString()); out.flush();
            esperar(in, "250");
            comando(out, in, "QUIT", "221");
        }
    }

    static String b64(String s) { return Base64.getEncoder().encodeToString(s.getBytes(StandardCharsets.UTF_8)); }

    static void comando(Writer out, BufferedReader in, String cmd, String espera) throws IOException {
        out.write(cmd + "\r\n"); out.flush();
        esperar(in, espera);
    }

    static void esperar(BufferedReader in, String codigo) throws IOException {
        String linha;
        do {
            linha = in.readLine();
            if (linha == null) throw new IOException("o servidor de e-mail fechou a conexão");
        } while (linha.length() > 3 && linha.charAt(3) == '-');   // respostas de várias linhas: "250-..." até "250 ..."
        if (!linha.startsWith(codigo)) throw new IOException("servidor de e-mail respondeu: " + (linha.startsWith("535") ? "usuário ou senha da caixa errados" : linha));
    }

    /** Teste: java Email <destino>  (manda um e-mail de teste usando a mesma configuração) */
    public static void main(String[] a) throws Exception {
        enviar(a[0], "Mesa: e-mail de teste", "Se você recebeu isto, o envio de e-mails do site da Mesa está funcionando.\n\nMesa · mesa.seraggi.com.br");
        System.out.println("enviado");
    }
}
