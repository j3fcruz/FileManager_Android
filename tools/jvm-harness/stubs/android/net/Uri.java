package android.net;
/** JVM-harness stub: only Uri.decode is reachable from the pure-JVM subset (SAF recursion guard). */
public final class Uri {
    public static String decode(String s) { return java.net.URLDecoder.decode(s, java.nio.charset.StandardCharsets.UTF_8); }
}
