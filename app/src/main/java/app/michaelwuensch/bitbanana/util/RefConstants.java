package app.michaelwuensch.bitbanana.util;

import java.util.concurrent.TimeUnit;

import okhttp3.CipherSuite;
import okhttp3.TlsVersion;

public class RefConstants {

    /* This value has to be increased if any changes are made, that break the current implementation.
    It should ONLY be UPDATED ON BREAKING CHANGES.
    For example the hashing algorithm of the PIN. It will basically cause the app to reset itself on
    next startup. HANDLE THIS WITH CARE. IT MIGHT CAUSE LOSS OF IMPORTANT DATA FOR USERS.

    History:
    16: Biometrics and new Cryptography using Android Keystore
    17: Removed deviceID usage (0.2.5-alpha)
    18: Wallet name based WalletConfigs -> UUID based WalletConfigs (0.3.0-beta)
    19: Androidx.security implementation (0.4.0-beta)
    20: Added additional data to node connections: Implementation, Tor, Certificate verification (0.5.9-beta)
    21: Rebranding to BitBanana (0.6.0)
    22: Changed language selection (0.6.6)
    23: Changed currency codes (0.6.7)
    24: Changed balanceHide options (0.6.8)
    25: Added additional data to backup config: Network, VPNConfig. Changed values for backend (0.7.3)
    26: Changed certificate encoding from Base64Url to Base64 & macaroon to authenticationToken (0.7.6)
    27: Enabled certificate verification for Tor connections to clearnet hosts. Biometric unlock is disabled by default for new installations, existing installations keep the previous default
    28: LndHub connections use the certificate settings (verification and server certificate). They get reset to the defaults for existing LndHub connections
    */
    public static final int CURRENT_SETTINGS_VERSION = 28;

    // If any changes are done here, CURRENT_SETTINGS_VERSION has to be updated.

    // Password and PIN settings
    public static final int NUM_HASH_ITERATIONS = 5000;

    ///////////////////////////////////////////////////////////////////////////////////
    // All settings below here do not require an update of the CURRENT_SETTINGS_VERSION
    ///////////////////////////////////////////////////////////////////////////////////

    // App Lock settings
    public static final int PIN_MIN_LENGTH = 4;
    public static final int PIN_MAX_LENGTH = 10;
    public static final int APP_LOCK_MAX_FAILS = 3;
    public static final int APP_LOCK_START_DELAY_TIME = 30; // Start delay in seconds after APP_LOCK_MAX_FAILS failed attempts. It doubles with every further failed attempt.
    public static final int APP_LOCK_MAX_DELAY_TIME = 3600; // Upper limit in seconds for the doubling delay.

    /* This value has to be increased when something changes that affects the data backup.
    By keeping track of this number backwards compatibility can be ensured
    and new versions can restore backups from older versions.
    History:
    0: Initial release of data backup for phone migration (0.5.3-beta)
    1: Added additional data to node connections: Implementation, Tor, Certificate verification (0.5.9-beta)
    ----------- Change to BitBanana ------------
    2: Added additional data to backup config: Network. Changed values for backend (0.7.3)
    3: Changed certificate encoding from Base64Url to Base64, macaroon to authenticationToken (0.7.6)
    4: Added app settings to data backup. (Everything except PIN, StealthMode & language) (0.8.8)
    5: Fixed integers not being restored, added walletId to configs. (0.9.7)
    6: Same content as 5. New authenticated encryption (PBKDF2-HMAC-SHA256 + AES-256-GCM), the file header is authenticated as well.
    7: Same content as 6. The certificate settings of LndHub connections are a user choice.
    */
    public static final int DATA_BACKUP_VERSION = 7;
    public static final int DATA_BACKUP_LAST_SUPPORTED_VERSION = 0;
    // First backup version that uses the authenticated encryption. All versions before use the legacy encryption.
    public static final int DATA_BACKUP_FIRST_AUTHENTICATED_ENCRYPTION_VERSION = 6;
    public static final int DATA_BACKUP_NUM_HASH_ITERATIONS = 600000;

    // Versioning for JSON data structures
    public static final int CONTACTS_JSON_VERSION = 1;
    public static final int BACKEND_CONFIG_JSON_VERSION = 0;
    public static final int LABELS_JSON_VERSION = 0;

    // API request timeouts
    public static final int TOR_TIMEOUT_MULTIPLIER = 3;

    // Maximum gRPC message size
    public static final int MAX_GRPC_MESSAGE_SIZE = 10 * 1024 * 1024;

    // Error message durations (in milliseconds)
    public static final int ERROR_DURATION_SHORT = 3000;
    public static final int ERROR_DURATION_MEDIUM = 5000;
    public static final int ERROR_DURATION_LONG = 8000;
    public static final int ERROR_DURATION_VERY_LONG = 12000;

    // Number of seconds after moving the app to background until all connection is teared down.
    public static final int DISCONNECT_TIMEOUT = 300;

    // Number of seconds to wait for the VPN to start before throwing an error. This is only relevant for connections with VPN automation activated.
    public static final int VPN_START_TIMEOUT = 15;

    // Schedule intervals
    public static final int EXCHANGE_RATE_PERIOD = 90;
    public static final TimeUnit EXCHANGE_RATE_PERIOD_UNIT = TimeUnit.SECONDS;

    // Haptic vibration
    public static final int VIBRATE_SHORT = 50;
    public static final int VIBRATE_LONG = 200;

    /* This value is a threshold used to determine if the user specified fee limit should
    be taken into consideration.
    If the payment amount is below/equal to this threshold, the user setting is not used.
    If the payment amount is above this threshold, the user setting will be considered. */
    public static final int LN_PAYMENT_FEE_THRESHOLD = 100;

    // Max number of paths to use for multi path payments (mpp)
    public static final int LN_MAX_PARTS = 10;

    // URLS
    public static final String URL_HELP = "https://docs.bitbanana.app/";
    public static final String URL_HELP_SETUP = "https://docs.bitbanana.app/";
    public static final String URL_PRIVACY = "https://bitbanana.app/privacy";
    public static final String URL_CONTRIBUTE = "https://bitbanana.app/contribute";
    public static final String URL_DONATE = "https://bitbanana.app/donate";
    public static final String URL_ISSUES = "https://github.com/michaelWuensch/BitBanana/issues";
    public static final String URL_LNPLUS = "https://lightningnetwork.plus";
    public static final String URL_DOCS_QUICK_RECEIVE_SETUP = "https://docs.bitbanana.app/using-bitbanana/quick-receive-setup";
    public static final String URL_DOCS_LIGHTNING_ADDRESS = "https://docs.bitbanana.app/using-bitbanana/lightning-address";
    public static final String URL_DOCS_EMERGENCY_PASSWORD_PIN = "https://docs.bitbanana.app/using-bitbanana/emergency-password-pin";

    // Age in seconds for alias entries to be considered outdated.
    public static final int ALIAS_CACHE_AGE = 3600;

    // Other
    public static final String SETUP_MODE = "setupMode";
    public static final String BITBANANA_UTXO_LEASE_ID = "bb21212121212121212121212121212121212121212121212121212121212121";

    // TLS versions to use for SSL connections
    public static final String[] TLS_VERSIONS = {
            TlsVersion.TLS_1_2.javaName(),
            TlsVersion.TLS_1_3.javaName()
    };
    // Ciphers to use for SSL connections
    public static final String[] CIPHER_SUITES = {
            // TLS v1.3
            CipherSuite.TLS_AES_128_GCM_SHA256.javaName(),
            CipherSuite.TLS_AES_256_GCM_SHA384.javaName(),
            CipherSuite.TLS_CHACHA20_POLY1305_SHA256.javaName(),
            CipherSuite.TLS_AES_128_CCM_SHA256.javaName(),
            CipherSuite.TLS_AES_128_CCM_8_SHA256.javaName(),
            // TLS v1.2
            CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_128_GCM_SHA256.javaName(),
            CipherSuite.TLS_ECDHE_RSA_WITH_AES_128_GCM_SHA256.javaName(),
            CipherSuite.TLS_ECDHE_ECDSA_WITH_AES_256_GCM_SHA384.javaName(),
            CipherSuite.TLS_ECDHE_RSA_WITH_AES_256_GCM_SHA384.javaName(),
            CipherSuite.TLS_ECDHE_ECDSA_WITH_CHACHA20_POLY1305_SHA256.javaName(),
            CipherSuite.TLS_ECDHE_RSA_WITH_CHACHA20_POLY1305_SHA256.javaName()
    };
}
