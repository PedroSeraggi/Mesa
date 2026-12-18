package org.junit;

import java.util.Objects;

/** Substituto mínimo do JUnit 4: só o que a bancada do XMage usa (o JUnit não vem com o XMage instalado). */
public class Assert {
    public static void fail() { fail(""); }
    public static void fail(String m) { throw new AssertionError(m); }
    public static void assertTrue(boolean b) { assertTrue("", b); }
    public static void assertTrue(String m, boolean b) { if (!b) fail(m); }
    public static void assertFalse(boolean b) { assertTrue("", !b); }
    public static void assertFalse(String m, boolean b) { assertTrue(m, !b); }
    public static void assertEquals(Object a, Object b) { assertEquals("", a, b); }
    public static void assertEquals(String m, Object a, Object b) { if (!Objects.equals(a, b)) fail(m + " (esperado: " + a + ", veio: " + b + ")"); }
    public static void assertEquals(long a, long b) { assertEquals("", a, b); }
    public static void assertEquals(String m, long a, long b) { if (a != b) fail(m + " (esperado: " + a + ", veio: " + b + ")"); }
    public static void assertEquals(double a, double b, double d) { assertEquals("", a, b, d); }
    public static void assertEquals(String m, double a, double b, double d) { if (Math.abs(a - b) > d) fail(m + " (esperado: " + a + ", veio: " + b + ")"); }
    public static void assertNotEquals(Object a, Object b) { assertNotEquals("", a, b); }
    public static void assertNotEquals(String m, Object a, Object b) { if (Objects.equals(a, b)) fail(m + " (não devia ser " + a + ")"); }
    public static void assertNull(Object o) { assertNull("", o); }
    public static void assertNull(String m, Object o) { if (o != null) fail(m + " (devia ser nulo)"); }
    public static void assertNotNull(Object o) { assertNotNull("", o); }
    public static void assertNotNull(String m, Object o) { if (o == null) fail(m + " (veio nulo)"); }
    public static void assertSame(Object a, Object b) { if (a != b) fail("não é o mesmo objeto"); }
}
