package android.util;
/** JVM-harness stub delegating to java.util.Base64 (no custom encoding). */
public final class Base64 {
    public static final int NO_WRAP = 2;
    public static String encodeToString(byte[] b, int flags) { return java.util.Base64.getEncoder().encodeToString(b); }
    public static byte[] decode(String s, int flags) { return java.util.Base64.getDecoder().decode(s); }
}
