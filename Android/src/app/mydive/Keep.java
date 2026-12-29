package app.mydive;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.time.YearMonth;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** What stays on this device. The API key is locked with a key the phone never gives out. */
final class Keep {
    private final SharedPreferences store;
    Keep(Context context) { store = context.getSharedPreferences("mydive", Context.MODE_PRIVATE); }

    private static SecretKey lock() throws Exception {
        KeyStore keys = KeyStore.getInstance("AndroidKeyStore");
        keys.load(null);
        if (keys.getKey("api", null) instanceof SecretKey had) return had;
        KeyGenerator maker = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        maker.init(new KeyGenParameterSpec.Builder("api", KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return maker.generateKey();
    }
    void key(String value) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, lock());
        byte[] sealed = cipher.doFinal(value.getBytes(StandardCharsets.UTF_8));
        store.edit().putString("key", Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP) + ":" + Base64.encodeToString(sealed, Base64.NO_WRAP)).apply();
    }
    /** Empty when there is none, or it can't be opened any more. */
    String key() {
        try {
            String[] parts = store.getString("key", "").split(":");
            if (parts.length != 2) return "";
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, lock(), new GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)));
            return new String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), StandardCharsets.UTF_8);
        } catch (Exception e) { return ""; }
    }
    boolean hasKey() { return !key().isEmpty(); }

    String model() { return store.getString("model", "claude-sonnet-5-6"); }
    void model(String value) { store.edit().putString("model", value).apply(); }
    boolean aloud() { return store.getBoolean("aloud", true); }
    void aloud(boolean on) { store.edit().putBoolean("aloud", on).apply(); }
    boolean always() { return store.getBoolean("always", true); }
    void always(boolean on) { store.edit().putBoolean("always", on).apply(); }
    boolean clean() { return store.getBoolean("clean", false); }
    void clean(boolean on) { store.edit().putBoolean("clean", on).apply(); }
    int barY() { return store.getInt("barY", -1); }
    void barY(int y) { store.edit().putInt("barY", y).apply(); }
    int cap() { return store.getInt("cap", 10); }
    void cap(int dollars) { store.edit().putInt("cap", dollars).apply(); }

    synchronized double spent() {
        return YearMonth.now().toString().equals(store.getString("month", "")) ? store.getFloat("spent", 0) : 0;
    }
    synchronized void spend(double dollars) {
        store.edit().putFloat("spent", (float) (spent() + dollars)).putString("month", YearMonth.now().toString()).apply();
    }
}
