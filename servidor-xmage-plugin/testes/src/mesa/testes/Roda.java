package mesa.testes;

import org.junit.Ignore;
import org.junit.Test;
import org.mage.test.serverside.base.MageTestPlayerBase;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;

/** Executa os métodos @Test das classes passadas. Chamado pelo Testar.java, que mostra só as linhas com a marca. */
public class Roda {
    static void diz(String s) { System.out.println("[teste] " + s); }

    public static void main(String[] classes) throws Exception {
        String filtro = System.getProperty("mesa.filtro", "").toLowerCase();
        int ok = 0, falhas = 0;
        MageTestPlayerBase.init();
        for (String c : classes) {
            Class<?> k = Class.forName(c);
            Method[] ms = k.getMethods();
            Arrays.sort(ms, (a, b) -> a.getName().compareTo(b.getName()));
            for (Method m : ms) {
                if (!m.isAnnotationPresent(Test.class) || m.isAnnotationPresent(Ignore.class)) continue;
                String nome = k.getSimpleName() + "." + m.getName();
                if (!nome.toLowerCase().contains(filtro)) continue;
                long t = System.currentTimeMillis();
                try {
                    Object o = k.getDeclaredConstructor().newInstance();
                    if (o instanceof org.mage.test.serverside.base.impl.CardTestPlayerAPIImpl) ((org.mage.test.serverside.base.impl.CardTestPlayerAPIImpl) o).reset();
                    m.invoke(o);
                    ok++;
                    diz("ok     " + nome + " (" + (System.currentTimeMillis() - t) + " ms)");
                } catch (Throwable e) {
                    Throwable x = e instanceof InvocationTargetException && e.getCause() != null ? e.getCause() : e;
                    falhas++;
                    diz("FALHOU " + nome);
                    for (String l : String.valueOf(x).split("\\R")) diz("         " + l);
                    for (StackTraceElement s : x.getStackTrace()) if (s.getClassName().startsWith("mesa.testes") || s.getClassName().startsWith("mage.game.Mesa")) diz("         em " + s);
                    x.printStackTrace(System.out);
                }
            }
        }
        if (ok + falhas == 0) { diz("Nenhum teste com \"" + filtro + "\" no nome."); falhas = 1; }
        diz("TOTAL: " + ok + " ok, " + falhas + " com falha");
        System.exit(falhas == 0 ? 0 : 1);
    }
}
