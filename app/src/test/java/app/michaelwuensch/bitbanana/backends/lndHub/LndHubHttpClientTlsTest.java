package app.michaelwuensch.bitbanana.backends.lndHub;

import com.google.common.io.BaseEncoding;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.spec.PKCS8EncodedKeySpec;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLPeerUnverifiedException;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;

import app.michaelwuensch.bitbanana.backendConfigs.BackendConfig;
import app.michaelwuensch.bitbanana.backends.BackendTrustManager;
import app.michaelwuensch.bitbanana.util.CertificateUtil;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Connects to a local server that uses a self-signed certificate.
 * The certificate does not contain a hostname, so a trusted certificate still fails the hostname verification.
 */
public class LndHubHttpClientTlsTest {

    private static final String SERVER_CERT = "test_only_rsa_client_cert.pem";
    private static final String SERVER_KEY = "test_only_rsa_client_key.pem";
    private static final String OTHER_CERT = "test_only_ec_client_cert.pem";

    private SSLServerSocket mServer;
    private volatile String mResponse = "HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nok";

    @Before
    public void startServer() throws Exception {
        Certificate certificate = CertificateUtil.certificateFromDER(CertificateUtil.cert_PEM_To_DER(readFile(SERVER_CERT)));
        KeyStore keyStore = KeyStore.getInstance(KeyStore.getDefaultType());
        keyStore.load(null, null);
        keyStore.setKeyEntry("server", KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(CertificateUtil.privateKey_PEM_To_DER(readFile(SERVER_KEY)))), new char[0], new Certificate[]{certificate});
        KeyManagerFactory keyManagerFactory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keyManagerFactory.init(keyStore, new char[0]);
        SSLContext sslContext = SSLContext.getInstance("TLS");
        sslContext.init(keyManagerFactory.getKeyManagers(), null, null);
        mServer = (SSLServerSocket) sslContext.getServerSocketFactory().createServerSocket(0, 10, InetAddress.getByName("127.0.0.1"));

        Thread thread = new Thread(() -> {
            while (!mServer.isClosed()) {
                try (SSLSocket socket = (SSLSocket) mServer.accept()) {
                    socket.getInputStream().read(new byte[4096]);
                    socket.getOutputStream().write(mResponse.getBytes(StandardCharsets.UTF_8));
                    socket.getOutputStream().flush();
                } catch (IOException ignored) {
                    // The client aborts the connection if it does not trust the certificate.
                }
            }
        });
        thread.setDaemon(true);
        thread.start();
    }

    @After
    public void stopServer() throws Exception {
        mServer.close();
    }

    @Test
    public void givenVerificationDisabled_thenSelfSignedCertificateIsAccepted() throws Exception {
        assertEquals("ok", call(config(false, null)));
    }

    @Test
    public void givenVerificationEnabled_thenSelfSignedCertificateIsRejected() throws Exception {
        assertCertificateRejected(config(true, null));
    }

    @Test
    public void givenOtherCertificatePinned_thenCertificateIsRejected() throws Exception {
        assertCertificateRejected(config(true, OTHER_CERT));
    }

    @Test
    public void givenCertificatePinned_thenCertificateIsTrustedButHostnameIsVerified() throws Exception {
        try {
            call(config(true, SERVER_CERT));
            fail("The hostname must still be verified.");
        } catch (SSLPeerUnverifiedException expected) {
            assertFalse(BackendTrustManager.isCertificateRejected(expected));
        }
    }

    @Test
    public void givenVerificationDisabled_whenRedirectedToOtherHost_thenConnectionIsRefused() throws Exception {
        mResponse = "HTTP/1.1 302 Found\r\nLocation: https://localhost:" + mServer.getLocalPort() + "/\r\nContent-Length: 0\r\nConnection: close\r\n\r\n";
        try {
            call(config(false, null));
            fail("Only the host of the config may be unverified.");
        } catch (SSLPeerUnverifiedException expected) {
            assertTrue(expected.getMessage().contains("localhost"));
        }
    }

    private void assertCertificateRejected(BackendConfig config) throws Exception {
        try {
            call(config);
            fail("The certificate must not be trusted.");
        } catch (IOException expected) {
            assertTrue(BackendTrustManager.isCertificateRejected(expected));
        }
    }

    private String call(BackendConfig config) throws Exception {
        OkHttpClient client = LndHubHttpClient.createTlsClientBuilder(config).build();
        try (Response response = client.newCall(new Request.Builder().url(config.getHost() + "balance").build()).execute()) {
            return response.body().string();
        }
    }

    private BackendConfig config(boolean verify, String pinnedCert) throws Exception {
        BackendConfig config = new BackendConfig() {
            @Override
            public String getHostWithOverride() {
                // The override is read from the preferences, which are not available in unit tests.
                return getHost();
            }
        };
        config.setHost("https://127.0.0.1:" + mServer.getLocalPort() + "/");
        config.setVerifyCertificate(verify);
        if (pinnedCert != null)
            config.setServerCert(BaseEncoding.base64().encode(CertificateUtil.cert_PEM_To_DER(readFile(pinnedCert))));
        return config;
    }

    private String readFile(String filename) throws Exception {
        try (InputStream inputStream = this.getClass().getClassLoader().getResourceAsStream(filename)) {
            return new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
