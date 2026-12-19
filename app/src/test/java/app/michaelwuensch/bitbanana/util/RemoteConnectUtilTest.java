package app.michaelwuensch.bitbanana.util;

import org.junit.Test;

import app.michaelwuensch.bitbanana.backendConfigs.BackendConfig;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class RemoteConnectUtilTest {

    private static final String ONION = "abcdefghijklmnopqrstuvwxyz234567abcdefghijklmnopqrstuv.onion";
    private static final String CLEARNET = "node.example.com";

    private static BackendConfig config(String host, boolean useTor, boolean verify, String serverCert) {
        BackendConfig config = new BackendConfig();
        config.setBackendType(BackendConfig.BackendType.LND_GRPC);
        config.setHost(host);
        config.setUseTor(useTor);
        config.setVerifyCertificate(verify);
        config.setServerCert(serverCert);
        return config;
    }

    @Test
    public void givenTorConfig_whenClearnetHostIsScanned_thenCertificateGetsVerified() {
        BackendConfig existing = config(ONION, true, false, null);
        RemoteConnectUtil.updateTarget(existing, config(CLEARNET, false, true, null), 10009);

        assertTrue(existing.getVerifyCertificate());
        assertTrue(existing.getUseTor());
        assertEquals(CLEARNET, existing.getHost());
        assertEquals(10009, existing.getPort());
    }

    @Test
    public void givenVerificationDisabled_whenOtherBackendTypeIsScanned_thenCertificateGetsVerified() {
        BackendConfig existing = config(CLEARNET, false, false, null);
        existing.setBackendType(BackendConfig.BackendType.LND_HUB);
        RemoteConnectUtil.updateTarget(existing, config(CLEARNET, false, true, null), 10009);

        assertTrue(existing.getVerifyCertificate());
        assertEquals(BackendConfig.BackendType.LND_GRPC, existing.getBackendType());
    }

    @Test
    public void givenVerificationDisabled_whenOtherHostIsScanned_thenCertificateGetsVerified() {
        BackendConfig existing = config("192.168.1.5", false, false, null);
        RemoteConnectUtil.updateTarget(existing, config(CLEARNET, false, true, null), 10009);

        assertTrue(existing.getVerifyCertificate());
    }

    @Test
    public void givenVerificationDisabled_whenSameNodeIsScanned_thenSettingsAreKept() {
        BackendConfig existing = config(CLEARNET, false, false, "oldCert");
        RemoteConnectUtil.updateTarget(existing, config(CLEARNET, false, true, null), 10009);

        assertFalse(existing.getVerifyCertificate());
        assertEquals("oldCert", existing.getServerCert());
    }

    @Test
    public void givenServerCertificate_whenOtherHostIsScanned_thenCertificateIsNotKept() {
        BackendConfig existing = config("192.168.1.5", false, true, "oldCert");
        RemoteConnectUtil.updateTarget(existing, config(CLEARNET, false, true, null), 10009);

        assertNull(existing.getServerCert());
    }

    @Test
    public void givenClearnetConfig_whenTorHostIsScanned_thenTorGetsEnabled() {
        BackendConfig existing = config(CLEARNET, false, true, null);
        RemoteConnectUtil.updateTarget(existing, config(ONION, true, false, null), 10009);

        assertTrue(existing.getUseTor());
        assertFalse(existing.getVerifyCertificate());
    }
}
