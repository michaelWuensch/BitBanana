package app.michaelwuensch.bitbanana;

import org.junit.Test;

import app.michaelwuensch.bitbanana.backendConfigs.BackendConfigsManager;

import static junit.framework.TestCase.assertEquals;
import static junit.framework.TestCase.assertFalse;
import static junit.framework.TestCase.assertNull;
import static junit.framework.TestCase.assertTrue;

public class LndHubCertificateSettingsMigrationTest {

    private static final String ONION = "abcdefghijklmnopqrstuvwxyz234567abcdefghijklmnopqrstuv.onion";

    private static String config(String id, String type, String host, boolean verify) {
        return "{\"id\":\"" + id + "\",\"alias\":\"" + id + "\",\"backendType\":\"" + type + "\",\"host\":\"" + host + "\",\"VerifyCertificate\":" + verify + "}";
    }

    private static BackendConfigsManager manager(String... configs) {
        return new BackendConfigsManager("{\"connections\":[" + String.join(",", configs) + "],\"version\":1}");
    }

    @Test
    public void lndHub_verificationGetsEnabled() {
        BackendConfigsManager manager = manager(
                config("public", "LND_HUB", "https://lndhub.example.com/", false),
                config("onionInPath", "LND_HUB", "https://lndhub.example.com/" + ONION, false));

        assertTrue(manager.resetCertificateSettingsOfLndHubConfigs());
        assertTrue(manager.getBackendConfigById("public").getVerifyCertificate());
        assertTrue(manager.getBackendConfigById("onionInPath").getVerifyCertificate());
    }

    @Test
    public void otherConfigs_stayUntouched() {
        BackendConfigsManager manager = manager(
                config("onion", "LND_HUB", "https://" + ONION + "/lndhub/ext/", false),
                config("lnd", "LND_GRPC", "node.example.com", false));

        assertFalse(manager.resetCertificateSettingsOfLndHubConfigs());
        assertFalse(manager.getBackendConfigById("onion").getVerifyCertificate());
        assertFalse(manager.getBackendConfigById("lnd").getVerifyCertificate());
    }

    @Test
    public void lndHub_unusedServerCertificateGetsRemoved() {
        BackendConfigsManager manager = new BackendConfigsManager("{\"connections\":["
                + "{\"id\":\"lndhub\",\"alias\":\"lndhub\",\"backendType\":\"LND_HUB\",\"host\":\"https://lndhub.example.com/\",\"cert\":\"AAAA\",\"VerifyCertificate\":true},"
                + "{\"id\":\"lnd\",\"alias\":\"lnd\",\"backendType\":\"LND_GRPC\",\"host\":\"node.example.com\",\"cert\":\"AAAA\",\"VerifyCertificate\":true}"
                + "],\"version\":1}");

        assertTrue(manager.resetCertificateSettingsOfLndHubConfigs());
        assertNull(manager.getBackendConfigById("lndhub").getServerCert());
        assertTrue(manager.getBackendConfigById("lndhub").getVerifyCertificate());
        assertEquals("AAAA", manager.getBackendConfigById("lnd").getServerCert());
    }
}
