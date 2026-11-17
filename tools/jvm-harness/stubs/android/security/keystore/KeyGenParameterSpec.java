package android.security.keystore;
/** Compile-only stub. KeystoreSecretCipher is NOT executed in the JVM harness (needs AndroidKeyStore). */
public final class KeyGenParameterSpec implements java.security.spec.AlgorithmParameterSpec {
    public static final class Builder {
        public Builder(String alias, int purposes) {}
        public Builder setBlockModes(String... m) { return this; }
        public Builder setEncryptionPaddings(String... p) { return this; }
        public Builder setKeySize(int n) { return this; }
        public Builder setRandomizedEncryptionRequired(boolean b) { return this; }
        public KeyGenParameterSpec build() { return new KeyGenParameterSpec(); }
    }
}
