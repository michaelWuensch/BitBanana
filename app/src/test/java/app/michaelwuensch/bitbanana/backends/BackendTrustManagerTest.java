package app.michaelwuensch.bitbanana.backends;

import org.junit.Test;

import app.michaelwuensch.bitbanana.backendConfigs.BackendConfig;
import app.michaelwuensch.bitbanana.connection.BlindTrustManager;
import app.michaelwuensch.bitbanana.connection.CaBlocklistTrustManager;

import static org.junit.Assert.assertTrue;

public class BackendTrustManagerTest {

    private static final String ONION = "abcdefghijklmnopqrstuvwxyz234567abcdefghijklmnopqrstuv.onion";

    private static BackendConfig config(String host, boolean verify, String serverCert) {
        BackendConfig config = new BackendConfig() {
            @Override
            public String getHostWithOverride() {
                // The override is read from the preferences, which are not available in unit tests.
                return getHost();
            }
        };
        config.setHost(host);
        config.setVerifyCertificate(verify);
        config.setServerCert(serverCert);
        return config;
    }

    @Test
    public void givenNoServerCertificate_thenCaBlocklistIsUsed() {
        assertTrue(BackendTrustManager.create(config("https://lndhub.example.com/", true, null)) instanceof CaBlocklistTrustManager);
        assertTrue(BackendTrustManager.create(config("node.example.com", true, "")) instanceof CaBlocklistTrustManager);
    }

    @Test
    public void givenInvalidServerCertificate_thenCaBlocklistIsUsed() {
        assertTrue(BackendTrustManager.create(config("https://lndhub.example.com/", true, "AAAA")) instanceof CaBlocklistTrustManager);
        assertTrue(BackendTrustManager.create(config("https://lndhub.example.com/", true, "not base64!")) instanceof CaBlocklistTrustManager);
    }

    @Test
    public void givenTorHiddenService_thenAnyCertificateIsTrusted() {
        assertTrue(BackendTrustManager.create(config(ONION, true, null)) instanceof BlindTrustManager);
        assertTrue(BackendTrustManager.create(config("https://" + ONION + "/lndhub/ext/", true, null)) instanceof BlindTrustManager);
    }

    @Test
    public void givenOnionAddressOnlyInPath_thenCertificateIsVerified() {
        assertTrue(BackendTrustManager.create(config("https://lndhub.example.com/" + ONION, true, null)) instanceof CaBlocklistTrustManager);
    }
}
