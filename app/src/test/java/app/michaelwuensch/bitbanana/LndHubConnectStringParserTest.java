package app.michaelwuensch.bitbanana;

import org.junit.Test;

import app.michaelwuensch.bitbanana.backendConfigs.BackendConfig;
import app.michaelwuensch.bitbanana.backendConfigs.lndHub.LndHubConnectStringParser;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LndHubConnectStringParserTest {

    private static BackendConfig parse(String connectString) {
        LndHubConnectStringParser parser = new LndHubConnectStringParser(connectString).parse();
        assertFalse(parser.hasError());
        return parser.getBackendConfig();
    }

    @Test
    public void givenClearnetHost_thenCertificateVerificationIsEnabled() {
        BackendConfig config = parse("lndhub://admin:secret@https://192.168.1.5:5001/lndhub/ext/");

        assertEquals("https://192.168.1.5:5001/lndhub/ext/", config.getHost());
        assertTrue(config.getVerifyCertificate());
        assertFalse(config.getUseTor());
    }

    @Test
    public void givenTorHost_thenCertificateVerificationIsDisabled() {
        BackendConfig config = parse("lndhub://admin:secret@https://ABCDEFGHIJKLMNOPQRSTUVWXYZ234567abcdefghijklmnopqrstuv.ONION/lndhub/ext/");

        assertFalse(config.getVerifyCertificate());
        assertTrue(config.getUseTor());
    }
}
