package app.michaelwuensch.bitbanana.backends;

import androidx.annotation.Nullable;

import com.google.common.io.BaseEncoding;

import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;

import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

import app.michaelwuensch.bitbanana.backendConfigs.BackendConfig;
import app.michaelwuensch.bitbanana.connection.BlindTrustManager;
import app.michaelwuensch.bitbanana.connection.CaBlocklistTrustManager;
import app.michaelwuensch.bitbanana.util.BBLog;
import app.michaelwuensch.bitbanana.util.CertificateUtil;

/**
 * Decides which server certificates are trusted when connecting to a backend.
 * This is shared by all backends that connect using TLS, so the certificate settings have the same meaning for all of them.
 */
public class BackendTrustManager {

    private static final String LOG_TAG = BackendTrustManager.class.getSimpleName();

    private BackendTrustManager() {
        throw new AssertionError();
    }

    /**
     * Any certificate is trusted for Tor hidden services, as Tor authenticates them itself, and when the user turned off the certificate verification.
     */
    public static boolean isAnyCertificateTrusted(BackendConfig backendConfig) {
        return backendConfig.isTorHostAddress() || !backendConfig.getVerifyCertificate();
    }

    /**
     * Returns the trust manager matching the certificate settings of the backend config:
     * - Every certificate is trusted, see {@link #isAnyCertificateTrusted(BackendConfig)}
     * - Only the server certificate of the config is trusted, if there is one.
     * - Otherwise the system trust store extended by our CA blocklist is used.
     */
    public static X509TrustManager create(BackendConfig backendConfig) {
        if (isAnyCertificateTrusted(backendConfig))
            return new BlindTrustManager();

        if (backendConfig.getServerCert() != null && !backendConfig.getServerCert().isEmpty()) {
            try {
                return createPinned(backendConfig.getServerCert());
            } catch (Exception e) {
                BBLog.w(LOG_TAG, "Error creating TrustManager for server authentication.");
                BBLog.printStackTrace(e);
            }
        }

        BBLog.d(LOG_TAG, "System TrustManager is used.");
        return CaBlocklistTrustManager.getSystemInstance();
    }

    private static X509TrustManager createPinned(String serverCert) throws Exception {
        Certificate ca = CertificateUtil.certificateFromDER(BaseEncoding.base64().decode(serverCert));

        KeyStore keyStore = KeyStore.getInstance(KeyStore.getDefaultType());
        keyStore.load(null, null);
        keyStore.setCertificateEntry("ca", ca);

        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(keyStore);
        for (TrustManager trustManager : tmf.getTrustManagers()) {
            if (trustManager instanceof X509TrustManager)
                return (X509TrustManager) trustManager;
        }
        throw new IllegalStateException("No X509TrustManager available.");
    }

    /**
     * Returns true if the throwable or one of its causes says that the server certificate was rejected by the trust manager.
     */
    public static boolean isCertificateRejected(@Nullable Throwable throwable) {
        while (throwable != null) {
            if (throwable instanceof CertificateException)
                return true;
            throwable = throwable.getCause();
        }
        return false;
    }
}
