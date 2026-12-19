package app.michaelwuensch.bitbanana.backends.lnd.connection;

import java.security.KeyManagementException;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;

import app.michaelwuensch.bitbanana.backendConfigs.BackendConfig;
import app.michaelwuensch.bitbanana.backends.BackendTrustManager;
import app.michaelwuensch.bitbanana.util.BBLog;

/**
 * Creates an SSLSocketFactory instance for use with a self signed Certificate,
 * which would otherwise be considered "not trustworthy".
 * This can be fed into HttpsURLConnection, as well as networking libraries such as OkHttp's OkHttpClient.
 */
public class LndSSLSocketFactory {

    private static final String LOG_TAG = LndSSLSocketFactory.class.getSimpleName();

    private LndSSLSocketFactory() {
        throw new AssertionError();
    }

    public static SSLSocketFactory create(BackendConfig backendConfig) {
        BBLog.d(LOG_TAG, "Creating LndSSLSocketFactory.");
        try {
            SSLContext sslCtx = SSLContext.getInstance("TLS");
            sslCtx.init(null, new TrustManager[]{BackendTrustManager.create(backendConfig)}, new SecureRandom());
            return sslCtx.getSocketFactory();
        } catch (NoSuchAlgorithmException | KeyManagementException e) {
            BBLog.printStackTrace(e);
            BBLog.e(LOG_TAG, "SSLSocketFactory creation failed.");
            return null;
        }
    }
}
