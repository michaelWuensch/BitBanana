package app.michaelwuensch.bitbanana.backends.coreLightning.connection;

import com.google.common.io.BaseEncoding;

import java.security.KeyFactory;
import java.security.KeyManagementException;
import java.security.KeyStore;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.cert.Certificate;
import java.security.spec.PKCS8EncodedKeySpec;

import javax.net.ssl.KeyManager;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;

import app.michaelwuensch.bitbanana.backendConfigs.BackendConfig;
import app.michaelwuensch.bitbanana.backends.BackendTrustManager;
import app.michaelwuensch.bitbanana.util.BBLog;
import app.michaelwuensch.bitbanana.util.CertificateUtil;

/**
 * Creates an SSLSocketFactory instance for use with CoreLightning providing mutual TLS authentication.
 * This can be fed into HttpsURLConnection, as well as networking libraries such as OkHttp's OkHttpClient.
 */
public class CoreLightningSSLSocketFactory {

    private static final String LOG_TAG = CoreLightningSSLSocketFactory.class.getSimpleName();

    private CoreLightningSSLSocketFactory() {
        throw new AssertionError();
    }

    public static SSLSocketFactory create(BackendConfig backendConfig) {
        BBLog.d(LOG_TAG, "Creating CoreLightningSSLSocketFactory.");
        SSLContext sslCtx = null;

        try {
            sslCtx = SSLContext.getInstance("TLS");
        } catch (NoSuchAlgorithmException e) {
            BBLog.printStackTrace(e);
            BBLog.e(LOG_TAG, "SSLSocketFactory creation failed.");
            return null;
        }

        // Otherwise the error would only show up during the TLS handshake with a technical message.
        if (!isClientKeyMatchingClientCert(backendConfig)) {
            BBLog.e(LOG_TAG, "The client key is invalid or does not belong to the client certificate.");
            return null;
        }

        KeyManager[] km = null;
        try {
            // Initialize KeyManager for client authentication
            KeyStore clientKeyStore = createClientKeyStore(backendConfig);
            KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            kmf.init(clientKeyStore, null);
            km = kmf.getKeyManagers();
        } catch (Exception e) {
            BBLog.e(LOG_TAG, "Error initializing key manager for client authentication.");
            return null;
        }

        try {
            sslCtx.init(km, new TrustManager[]{BackendTrustManager.create(backendConfig)}, new SecureRandom());
        } catch (KeyManagementException e) {
            BBLog.printStackTrace(e);
            BBLog.e(LOG_TAG, "SSLSocketFactory creation failed.");
            return null;
        }
        return sslCtx.getSocketFactory();
    }

    private static KeyStore createClientKeyStore(BackendConfig backendConfig) throws Exception {
        // get client's key
        KeyFactory keyFactory = KeyFactory.getInstance("EC");  // Polar uses EC, ToDo: See if RSA is used by other implementations
        PrivateKey clientPrivateKey = keyFactory.generatePrivate(getClientEncodedKeySpec(backendConfig));

        // get client's certificate
        Certificate clientCert = createClientCertificate(backendConfig);
        Certificate[] certChain = {clientCert};

        // create and init key store
        KeyStore keyStore = KeyStore.getInstance(KeyStore.getDefaultType());

        // clear key store before use
        keyStore.load(null, null);

        // init key store with client's certificate and key
        keyStore.setKeyEntry("client-key", clientPrivateKey, null, certChain);
        return keyStore;
    }

    private static boolean isClientKeyMatchingClientCert(BackendConfig backendConfig) {
        try {
            return CertificateUtil.isPrivateKeyMatchingCertificate(BaseEncoding.base64().decode(backendConfig.getClientKey()), createClientCertificate(backendConfig));
        } catch (Exception e) {
            return false;
        }
    }

    private static PKCS8EncodedKeySpec getClientEncodedKeySpec(BackendConfig backendConfig) {
        byte[] encoded = BaseEncoding.base64().decode(backendConfig.getClientKey());
        return new PKCS8EncodedKeySpec(encoded);
    }

    private static Certificate createClientCertificate(BackendConfig backendConfig) throws Exception {
        byte[] clientCertificateBytes = BaseEncoding.base64().decode(backendConfig.getClientCert());
        return CertificateUtil.certificateFromDER(clientCertificateBytes);
    }
}
