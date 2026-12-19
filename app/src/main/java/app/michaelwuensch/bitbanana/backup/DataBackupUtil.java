package app.michaelwuensch.bitbanana.backup;

import android.content.SharedPreferences;

import com.google.common.io.BaseEncoding;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.InvalidAlgorithmParameterException;
import java.security.InvalidKeyException;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.NoSuchProviderException;
import java.security.UnrecoverableEntryException;
import java.security.cert.CertificateException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.crypto.BadPaddingException;
import javax.crypto.IllegalBlockSizeException;
import javax.crypto.NoSuchPaddingException;

import app.michaelwuensch.bitbanana.backendConfigs.BackendConfig;
import app.michaelwuensch.bitbanana.backendConfigs.BackendConfigsManager;
import app.michaelwuensch.bitbanana.connection.vpn.VPNConfig;
import app.michaelwuensch.bitbanana.contacts.Contact;
import app.michaelwuensch.bitbanana.contacts.ContactsManager;
import app.michaelwuensch.bitbanana.labels.LabelsManager;
import app.michaelwuensch.bitbanana.util.AliasManager;
import app.michaelwuensch.bitbanana.util.AppLockUtil;
import app.michaelwuensch.bitbanana.util.BBLog;
import app.michaelwuensch.bitbanana.util.EncryptionUtil;
import app.michaelwuensch.bitbanana.util.GsonUtil;
import app.michaelwuensch.bitbanana.util.PrefsUtil;
import app.michaelwuensch.bitbanana.util.RefConstants;
import app.michaelwuensch.bitbanana.util.UtilFunctions;

public class DataBackupUtil {

    private static final String LOG_TAG = DataBackupUtil.class.getSimpleName();
    public static final String BACKUP_FILE_IDENTIFIER = "BB_Backup:";
    // To allow importing zap backups
    public static final String ZAP_BACKUP_FILE_IDENTIFIER = "ZapBackup:";


    // App lock settings belong to the device and are therefore neither included in backups nor restored from (older) backups.
    // PIN and password are stored in the encrypted preferences, which are not part of the backup anyway.
    private static final Set<String> APP_LOCK_SETTINGS = new HashSet<>(Arrays.asList(
            PrefsUtil.PIN_LENGTH,
            PrefsUtil.BIOMETRICS_ENABLED,
            PrefsUtil.BIOMETRICS_PREFERRED,
            PrefsUtil.BIOMETRICS_DISABLED_NOTICE_PENDING,
            PrefsUtil.APP_NUM_UNLOCK_FAILS,
            AppLockUtil.FAILED_UNLOCK_ELAPSED_REALTIME
    ));

    private static boolean isAppLockSetting(String key) {
        return APP_LOCK_SETTINGS.contains(key);
    }

    private static boolean isAliasCache(String key) {
        return key.equals(PrefsUtil.NODE_ALIAS_CACHE_JSON) || key.equals(PrefsUtil.NODE_ALIAS_CACHE);
    }

    public static byte[] createBackup(String password, int backupVersion) {
        DataBackup backupObject = new DataBackup();

        // Contacts
        if (ContactsManager.getInstance().hasAnyContacts()) {
            List<Contact> contactsList = ContactsManager.getInstance().getAllContacts();
            Contact[] contacts = new Contact[contactsList.size()];
            for (int i = 0; i < contactsList.size(); i++) {
                contacts[i] = contactsList.get(i);
            }
            backupObject.setContacts(contacts);
        }

        // Wallets
        if (BackendConfigsManager.getInstance().hasAnyBackendConfigs()) {
            List<BackendConfig> backendConfigList = BackendConfigsManager.getInstance().getAllBackendConfigs(false);
            BackendConfig[] configs = new BackendConfig[backendConfigList.size()];
            for (int i = 0; i < backendConfigList.size(); i++) {
                configs[i] = backendConfigList.get(i);
            }
            backupObject.setWalletConfigs(configs);
        }

        // Settings
        Map<String, ?> allEntries = PrefsUtil.getPrefs().getAll();
        Map<String, Object> filteredEntries = new HashMap<>();
        for (Map.Entry<String, ?> entry : allEntries.entrySet()) {
            if (entry.getKey().startsWith("fiat_")) // don't include fiat exchange rates in backup
                continue;
            if (isAppLockSetting(entry.getKey()))
                continue;
            filteredEntries.put(entry.getKey(), entry.getValue());
        }

        // Labels
        backupObject.setLabelsJson(LabelsManager.getInstance().getWalletLabelsCollectionJson());

        String settingsJsonString = new Gson().toJson(filteredEntries);
        backupObject.setSettingsJson(settingsJsonString);

        // Serialize backupObject as JSON
        String backupJson = new Gson().toJson(backupObject);

        // Convert json backup to bytes
        byte[] backupBytes = backupJson.getBytes(StandardCharsets.UTF_8);

        // Construct final backup. (10 bytes file identifier + 4 bytes backupVersion + encrypted backup)
        // The file header is authenticated by the encryption, so it cannot be manipulated.
        byte[] fileHeader = getFileHeader(backupVersion);
        byte[] encryptedBackupBytes = EncryptionUtil.PasswordEncryptData(backupBytes, password, RefConstants.DATA_BACKUP_NUM_HASH_ITERATIONS, fileHeader);
        if (encryptedBackupBytes == null)
            return null;

        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        try {
            outputStream.write(fileHeader);
            outputStream.write(encryptedBackupBytes);
        } catch (IOException e) {
            BBLog.printStackTrace(e);
            return null;
        }
        return outputStream.toByteArray();
    }

    /**
     * Decrypts the encrypted part of a backup file (everything after the file header).
     *
     * @return The decrypted backup or null if the password is wrong or the file is invalid or manipulated.
     */
    public static byte[] decryptBackup(byte[] encryptedBackupBytes, int backupVersion, String password) {
        if (backupVersion >= RefConstants.DATA_BACKUP_FIRST_AUTHENTICATED_ENCRYPTION_VERSION)
            return EncryptionUtil.PasswordDecryptData(encryptedBackupBytes, password, getFileHeader(backupVersion));
        else
            return EncryptionUtil.PasswordDecryptDataLegacy(encryptedBackupBytes, password);
    }

    /**
     * The file header of backups created by BitBanana: 10 bytes file identifier + 4 bytes backupVersion
     */
    private static byte[] getFileHeader(int backupVersion) {
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        try {
            outputStream.write(BACKUP_FILE_IDENTIFIER.getBytes(StandardCharsets.UTF_8));
            outputStream.write(UtilFunctions.intToByteArray(backupVersion));
        } catch (IOException e) {
            BBLog.printStackTrace(e);
        }
        return outputStream.toByteArray();
    }

    public static boolean isThereAnythingToBackup() {
        return BackendConfigsManager.getInstance().hasAnyBackendConfigs() || ContactsManager.getInstance().hasAnyContacts();
    }

    public static boolean restoreBackup(String backup, int backupVersion) {
        if (backupVersion <= 7) {
            DataBackup dataBackup = new Gson().fromJson(backup, DataBackup.class);

            // restore backend configs
            if (dataBackup.getBackendConfigs() != null && dataBackup.getBackendConfigs().length > 0) {
                BBLog.d(LOG_TAG, "Restoring connections ...");
                BackendConfigsManager.getInstance().removeAllBackendConfigs();
                for (BackendConfig backendConfig : dataBackup.getBackendConfigs()) {
                    BackendConfigsManager.getInstance().addBackendConfig(backendConfig);
                }
                try {
                    BackendConfigsManager.getInstance().apply();
                } catch (GeneralSecurityException | IOException e) {
                    BBLog.printStackTrace(e);
                    return false;
                }
            }
            if (backupVersion < 5) {
                // AvatarMaterial -> WalletID
                BBLog.d(LOG_TAG, "Updating connections from old backup version (<5) ...");
                List<BackendConfig> backendConfigs = BackendConfigsManager.getInstance().getAllBackendConfigs(false);
                for (BackendConfig backendConfig : backendConfigs) {
                    backendConfig.setWalletID(backendConfig.getAvatarMaterial());
                    BackendConfigsManager.getInstance().updateBackendConfig(backendConfig);
                }
                try {
                    BackendConfigsManager.getInstance().apply();
                    BBLog.d(LOG_TAG, "Connections updated.");
                } catch (GeneralSecurityException | IOException e) {
                    BBLog.printStackTrace(e);
                }
            }

            if (backupVersion > 4) {
                // restore settings with the new method
                if (dataBackup.getSettingsJson() != null) {
                    BBLog.d(LOG_TAG, "Restoring settings ...");
                    Type type = new TypeToken<Map<String, Object>>() {
                    }.getType();
                    Map<String, Object> restoredMap = GsonUtil.getTypeSafeGson().fromJson(dataBackup.getSettingsJson(), type);

                    // Save to SharedPreferences
                    SharedPreferences.Editor editor = PrefsUtil.editPrefs();

                    for (Map.Entry<String, ?> entry : restoredMap.entrySet()) {
                        Object value = entry.getValue();

                        if (entry.getKey().equals(PrefsUtil.SETTINGS_VERSION))  // this should not be loaded from backup
                            continue;
                        if (entry.getKey().equals("stealthModeActive")) // stealth mode changes require additional code to execute. Ignore for backups.
                            continue;
                        if (entry.getKey().equals("language")) // language change causes problems during restore...
                            continue;
                        if (entry.getKey().startsWith("fiat_")) // we don't want outdated fiat exchange rates...
                            continue;
                        if (isAppLockSetting(entry.getKey())) // App lock settings belong to the device. Older backups still contain them.
                            continue;
                        if (isAliasCache(entry.getKey())) {
                            // The alias cache is merged instead of overwritten, see AliasManager.mergeRestoredAliasCache()
                            if (value instanceof String)
                                AliasManager.getInstance().mergeRestoredAliasCache(entry.getKey(), (String) value);
                            continue;
                        }

                        if (value instanceof Boolean) {
                            editor.putBoolean(entry.getKey(), (Boolean) value);
                        } else if (value instanceof Float) {
                            editor.putFloat(entry.getKey(), (Float) value);
                        } else if (value instanceof Integer) {
                            editor.putInt(entry.getKey(), (Integer) value);
                        } else if (value instanceof Long) {
                            editor.putLong(entry.getKey(), (Long) value);
                        } else if (value instanceof String) {
                            editor.putString(entry.getKey(), (String) value);
                        }
                    }
                    editor.apply();
                    BBLog.d(LOG_TAG, "Settings restored.");
                }

                // restore labels
                BBLog.d(LOG_TAG, "Restoring labels ...");
                LabelsManager.getInstance().restoreWalletLabelsCollectionJson(dataBackup.getLabelsJson());
                BBLog.d(LOG_TAG, "Labels restored.");
            }

            if (backupVersion == 4) {
                // restore settings with the old method
                if (dataBackup.getSettings() != null) {
                    BBLog.d(LOG_TAG, "Restoring settings ...");
                    Map<String, ?> restoredMap = dataBackup.getSettings();

                    // Save to SharedPreferences
                    SharedPreferences.Editor editor = PrefsUtil.editPrefs();

                    for (Map.Entry<String, ?> entry : restoredMap.entrySet()) {
                        Object value = entry.getValue();

                        if (entry.getKey().equals(PrefsUtil.SETTINGS_VERSION))  // this should not be loaded from backup
                            continue;
                        if (entry.getKey().equals("stealthModeActive")) // stealth mode changes require additional code to execute. Ignore for backups.
                            continue;
                        if (entry.getKey().equals("language")) // language change causes problems during restore...
                            continue;
                        if (entry.getKey().startsWith("fiat_")) // we don't want outdated fiat exchange rates...
                            continue;
                        if (isAppLockSetting(entry.getKey())) // App lock settings belong to the device. Older backups still contain them.
                            continue;
                        if (isAliasCache(entry.getKey())) {
                            // The alias cache is merged instead of overwritten, see AliasManager.mergeRestoredAliasCache()
                            if (value instanceof String)
                                AliasManager.getInstance().mergeRestoredAliasCache(entry.getKey(), (String) value);
                            continue;
                        }

                        if (value instanceof Boolean) {
                            editor.putBoolean(entry.getKey(), (Boolean) value);
                        } else if (value instanceof Float) {
                            editor.putFloat(entry.getKey(), (Float) value);
                        } else if (value instanceof Integer) {
                            editor.putInt(entry.getKey(), (Integer) value);
                        } else if (value instanceof Long) {
                            editor.putLong(entry.getKey(), (Long) value);
                        } else if (value instanceof String) {
                            editor.putString(entry.getKey(), (String) value);
                        }
                    }
                    editor.apply();
                    BBLog.d(LOG_TAG, "Settings restored.");
                }
            }

            if (backupVersion == 2) {
                // This is an old backup that did not contain info for network. Apply defaults. Moreover backend values changed therefore, set it to default.
                BBLog.d(LOG_TAG, "Updating connections from old backup version (2) ...");
                List<BackendConfig> backendConfigs = BackendConfigsManager.getInstance().getAllBackendConfigs(false);
                for (BackendConfig backendConfig : backendConfigs) {
                    if (backendConfig.getMacaroon() != null) {
                        backendConfig.setAuthenticationToken(backendConfig.getMacaroon().toLowerCase());
                        backendConfig.setMacaroon(null);
                    }
                    if (backendConfig.getServerCert() != null)
                        backendConfig.setServerCert(BaseEncoding.base64().encode(BaseEncoding.base64Url().decode(backendConfig.getServerCert())));
                    BackendConfigsManager.getInstance().updateBackendConfig(backendConfig);
                }
                try {
                    BackendConfigsManager.getInstance().apply();
                    BBLog.d(LOG_TAG, "Connections restored.");
                } catch (GeneralSecurityException | IOException e) {
                    BBLog.printStackTrace(e);
                }
            }

            if (backupVersion == 1) {
                // This is an old backup that did not contain info for network. Apply defaults. Moreover backend values changed therefore, set it to default.
                BBLog.d(LOG_TAG, "Updating connections from old backup version (1) ...");
                List<BackendConfig> backendConfigs = BackendConfigsManager.getInstance().getAllBackendConfigs(false);
                for (BackendConfig backendConfig : backendConfigs) {
                    // Adds the defaults to the newly introduced or renamed config properties.
                    backendConfig.setLocation(BackendConfig.Location.REMOTE);
                    backendConfig.setNetwork(BackendConfig.Network.UNKNOWN);
                    backendConfig.setBackendType(BackendConfig.BackendType.LND_GRPC);
                    backendConfig.setVpnConfig(new VPNConfig());
                    if (backendConfig.getMacaroon() != null) {
                        backendConfig.setAuthenticationToken(backendConfig.getMacaroon().toLowerCase());
                        backendConfig.setMacaroon(null);
                    }
                    if (backendConfig.getServerCert() != null)
                        backendConfig.setServerCert(BaseEncoding.base64().encode(BaseEncoding.base64Url().decode(backendConfig.getServerCert())));
                    BackendConfigsManager.getInstance().updateBackendConfig(backendConfig);
                }
                try {
                    BackendConfigsManager.getInstance().apply();
                    BBLog.d(LOG_TAG, "Connections restored.");
                } catch (GeneralSecurityException | IOException e) {
                    BBLog.printStackTrace(e);
                }
            }

            if (backupVersion == 0) {
                // This is an old backup that did not contain info for backend, network, useTor & verify certificate. Apply defaults.
                BBLog.d(LOG_TAG, "Updating connections from old backup version (0) ...");
                List<BackendConfig> backendConfigs = BackendConfigsManager.getInstance().getAllBackendConfigs(false);
                for (BackendConfig backendConfig : backendConfigs) {
                    // Adds the defaults to the newly introduced or renamed config properties.
                    backendConfig.setLocation(BackendConfig.Location.REMOTE);
                    backendConfig.setNetwork(BackendConfig.Network.UNKNOWN);
                    backendConfig.setBackendType(BackendConfig.BackendType.LND_GRPC);
                    backendConfig.setUseTor(backendConfig.isTorHostAddress());
                    backendConfig.setVerifyCertificate(!backendConfig.isTorHostAddress());
                    backendConfig.setVpnConfig(new VPNConfig());
                    if (backendConfig.getMacaroon() != null) {
                        backendConfig.setAuthenticationToken(backendConfig.getMacaroon().toLowerCase());
                        backendConfig.setMacaroon(null);
                    }
                    if (backendConfig.getServerCert() != null)
                        backendConfig.setServerCert(BaseEncoding.base64().encode(BaseEncoding.base64Url().decode(backendConfig.getServerCert())));
                    BackendConfigsManager.getInstance().updateBackendConfig(backendConfig);
                }
                try {
                    BackendConfigsManager.getInstance().apply();
                    BBLog.d(LOG_TAG, "Connections restored.");
                } catch (GeneralSecurityException | IOException e) {
                    BBLog.printStackTrace(e);
                }
            }

            if (backupVersion < 6) {
                // Backups up to version 5 were created by app versions that silently disabled the certificate verification for Tor connections to clearnet hosts.
                if (BackendConfigsManager.getInstance().enableCertificateVerificationForTorClearnetConfigs()) {
                    try {
                        BackendConfigsManager.getInstance().apply();
                    } catch (GeneralSecurityException | IOException e) {
                        BBLog.printStackTrace(e);
                    }
                }
            }

            if (backupVersion < 7 && dataBackup.getBackendConfigs() != null && dataBackup.getBackendConfigs().length > 0) {
                // In backups up to version 6 the certificate settings of LndHub connections are no user choice.
                // If the backup does not contain connections, the existing ones stay in place and must not be changed.
                if (BackendConfigsManager.getInstance().resetCertificateSettingsOfLndHubConfigs()) {
                    try {
                        BackendConfigsManager.getInstance().apply();
                    } catch (GeneralSecurityException | IOException e) {
                        BBLog.printStackTrace(e);
                    }
                }
            }

            // restore contacts
            if (dataBackup.getContacts() != null && dataBackup.getContacts().length > 0) {
                BBLog.d(LOG_TAG, "Restoring contacts ...");
                ContactsManager.getInstance().removeAllContacts();
                for (Contact contact : dataBackup.getContacts()) {
                    ContactsManager.getInstance().addContact(contact.getContactType(), contact.getContactData(), contact.getAlias(), contact.wasAddedInEmergencyMode());
                }
                try {
                    ContactsManager.getInstance().apply();
                    BBLog.d(LOG_TAG, "Contacts restored.");
                } catch (IOException | CertificateException | NoSuchAlgorithmException |
                         InvalidKeyException | UnrecoverableEntryException |
                         InvalidAlgorithmParameterException | NoSuchPaddingException |
                         NoSuchProviderException | BadPaddingException | KeyStoreException |
                         IllegalBlockSizeException e) {
                    BBLog.printStackTrace(e);
                    return false;
                }
            }
            return true;
        }
        return false;
    }
}
