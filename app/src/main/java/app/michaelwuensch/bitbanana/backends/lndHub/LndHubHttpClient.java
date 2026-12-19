package app.michaelwuensch.bitbanana.backends.lndHub;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

import com.google.gson.Gson;

import org.json.JSONObject;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.util.concurrent.TimeUnit;

import app.michaelwuensch.bitbanana.backendConfigs.BackendConfig;
import app.michaelwuensch.bitbanana.backendConfigs.BackendConfigsManager;
import app.michaelwuensch.bitbanana.backends.BackendManager;
import app.michaelwuensch.bitbanana.backends.BackendTrustManager;
import app.michaelwuensch.bitbanana.backends.InterceptingSSLSocketFactory;
import app.michaelwuensch.bitbanana.backends.lnd.connection.LndSSLSocketFactory;
import app.michaelwuensch.bitbanana.backends.lndHub.models.LndHubAuthResponse;
import app.michaelwuensch.bitbanana.connection.CleartextInterceptor;
import app.michaelwuensch.bitbanana.connection.tor.TorManager;
import app.michaelwuensch.bitbanana.util.ApiUtil;
import app.michaelwuensch.bitbanana.util.BBLog;
import okhttp3.Authenticator;
import okhttp3.HttpUrl;
import okhttp3.Interceptor;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.Route;

/**
 * Singleton to handle the LndHub http client
 */
public class LndHubHttpClient {
    private static LndHubHttpClient mHttpClientInstance;
    private OkHttpClient mHttpClient;
    private OkHttpClient mAuthHttpClient;
    private static final String LOG_TAG = LndHubHttpClient.class.getSimpleName();


    private LndHubHttpClient() {
    }

    public void createHttpClient() {
        // Base client that is used for authentication. It must use the same network path (e.g. Tor) and TLS settings as all other requests.
        OkHttpClient.Builder baseBuilder = createTlsClientBuilder(BackendManager.getCurrentBackendConfig())
                .addNetworkInterceptor(new CleartextInterceptor())
                .connectTimeout(ApiUtil.getBackendTimeout(), TimeUnit.SECONDS);

        if (BackendManager.getCurrentBackendConfig().getUseTor()) {
            Proxy torProxy = new Proxy(Proxy.Type.SOCKS, new InetSocketAddress("127.0.0.1", TorManager.getInstance().getSocksProxyPort()));
            baseBuilder.proxy(torProxy);
            BBLog.d(LOG_TAG, "LndHubHttpClient created. Socks Proxy Port: " + TorManager.getInstance().getSocksProxyPort());
        } else {
            BBLog.d(LOG_TAG, "LndHubHttpClient created.");
        }

        mAuthHttpClient = baseBuilder.build();
        mHttpClient = mAuthHttpClient.newBuilder()
                .addInterceptor(new AccessTokenInterceptor())
                .authenticator(new TokenRefreshAuthenticator())
                .build();
    }

    /**
     * Returns a client builder that applies the certificate settings of the backend config.
     */
    @VisibleForTesting
    static OkHttpClient.Builder createTlsClientBuilder(BackendConfig backendConfig) {
        OkHttpClient.Builder builder = new OkHttpClient.Builder()
                .sslSocketFactory(new InterceptingSSLSocketFactory(LndSSLSocketFactory.create(backendConfig)), BackendTrustManager.create(backendConfig));

        if (BackendTrustManager.isAnyCertificateTrusted(backendConfig)) {
            // This only applies to the host of the config. A redirect must not lead to an unverified connection to another host.
            HttpUrl url = HttpUrl.parse(backendConfig.getHostWithOverride());
            builder.hostnameVerifier((hostname, session) -> url != null && hostname.equalsIgnoreCase(url.host()));
        }
        return builder;
    }

    public void restartHttpClient() {
        BBLog.d(LOG_TAG, "Restarting LndHubHttpClient.");
        if (mHttpClient != null)
            mHttpClient.dispatcher().cancelAll();
        createHttpClient();
    }

    public static synchronized LndHubHttpClient getInstance() {
        if (mHttpClientInstance == null) {
            mHttpClientInstance = new LndHubHttpClient();
        }
        return mHttpClientInstance;
    }

    public OkHttpClient getClient() {
        return mHttpClient;
    }

    /**
     * Client for the authentication requests. Same network configuration as getClient(), but without the token handling.
     */
    public OkHttpClient getAuthClient() {
        return mAuthHttpClient;
    }

    public void cancelAllRequests() {
        if (mHttpClient != null)
            mHttpClient.dispatcher().cancelAll();
    }

    public static class AccessTokenInterceptor implements Interceptor {
        @NonNull
        @Override
        public Response intercept(Chain chain) throws IOException {
            Request originalRequest = chain.request();
            Request.Builder builder = originalRequest.newBuilder();
            String accessToken = BackendManager.getCurrentBackendConfig().getTempAccessToken();
            if (accessToken != null) {
                builder.header("Authorization", "Bearer " + accessToken);
            }
            Request requestWithTempAccessToken = builder.build();
            Response response = chain.proceed(requestWithTempAccessToken);

            // Normally the TokenRefreshAuthenticators authenticate method gets called automatically through a 401 response.
            // But the original LndHub implementation does return success with the following json instead:
            // {"error":true,"code":1,"message":"bad auth"}
            // Therefore, we also check if the response body contains the "error": true structure
            if (response.isSuccessful() && response.body() != null) {
                String responseBody = response.peekBody(Long.MAX_VALUE).string();
                try {
                    JSONObject jsonResponse = new JSONObject(responseBody);
                    if (jsonResponse.optBoolean("error") && jsonResponse.optInt("code") == 1 && "bad auth".equals(jsonResponse.optString("message"))) {
                        BBLog.i(LOG_TAG, "Detected bad auth error, refreshing token");

                        // Call the TokenRefreshAuthenticator to get a new token
                        TokenRefreshAuthenticator authenticator = new TokenRefreshAuthenticator();
                        Request newRequest = authenticator.authenticate(null, response);

                        if (newRequest != null) {
                            response.close(); // Close the original response
                            return chain.proceed(newRequest); // Retry with the new token
                        }
                    }
                } catch (Exception ignore) {

                }
            }

            // LnBits seems to sometimes als throw strange messages when not authenticated that have an response code of 500 and look like this: Unexpected error! ID: 4fKnRv56AwHEzUD4FZTJop
            // So for maximum compatibility, whenever a call fails, we try do authentication.
            if (!response.isSuccessful()) {
                // Call the TokenRefreshAuthenticator to get a new token
                TokenRefreshAuthenticator authenticator = new TokenRefreshAuthenticator();
                Request newRequest = authenticator.authenticate(null, response);

                if (newRequest != null) {
                    response.close(); // Close the original response
                    return chain.proceed(newRequest); // Retry with the new token
                }
            }

            return response; // Return the original response if no authentication is needed
        }
    }

    public static class TokenRefreshAuthenticator implements Authenticator {

        public TokenRefreshAuthenticator() {

        }

        @Override
        public Request authenticate(Route route, Response response) throws IOException {
            LndHubAuthResponse newTokens = refreshTokens();

            if (newTokens != null) {
                // Save access & refresh token
                BackendManager.getCurrentBackendConfig().setTempAccessToken(newTokens.getAccessToken());
                BackendManager.getCurrentBackendConfig().setTempRefreshToken(newTokens.getRefreshToken());
                BackendConfigsManager.getInstance().updateBackendConfig(BackendManager.getCurrentBackendConfig());
                try {
                    BackendConfigsManager.getInstance().apply();
                } catch (Exception e) {
                    BBLog.e(LOG_TAG, "Failed to save access and refresh token in backend config");
                }

                return response.request().newBuilder()
                        .header("Authorization", "Bearer " + newTokens.getAccessToken())
                        .build();
            }

            return null;
        }

        private LndHubAuthResponse refreshTokens() {
            LndHubAuthResponse newTokens = null;
            newTokens = authWithRefreshToken();
            if (newTokens != null)
                return newTokens;
            else
                return authWithUserCredentials();
        }

        private LndHubAuthResponse authWithRefreshToken() {
            if (BackendManager.getCurrentBackendConfig().getTempRefreshToken() == null)
                return null;

            BBLog.i(LOG_TAG, "New authentication with refresh token requested.");

            MediaType JSON = MediaType.get("application/json; charset=utf-8");
            JSONObject json = new JSONObject();
            try {
                json.put("refresh_token", BackendManager.getCurrentBackendConfig().getTempRefreshToken());
            } catch (Exception e) {
                BBLog.printStackTrace(e);
            }
            RequestBody body = RequestBody.create(json.toString(), JSON);

            // Create the request to the authentication endpoint
            Request request = new Request.Builder()
                    .url(BackendManager.getCurrentBackendConfig().getHostWithOverride() + "auth?type=refresh_token")
                    .post(body)
                    .build();

            return makeAuthCall(request);
        }

        private LndHubAuthResponse authWithUserCredentials() {
            BBLog.i(LOG_TAG, "New authentication with user credentials requested.");
            MediaType JSON = MediaType.get("application/json; charset=utf-8");
            JSONObject json = new JSONObject();
            try {
                json.put("login", BackendManager.getCurrentBackendConfig().getUser());
                json.put("password", BackendManager.getCurrentBackendConfig().getPassword());
            } catch (Exception e) {
                BBLog.printStackTrace(e);
            }
            RequestBody body = RequestBody.create(json.toString(), JSON);


            // Create the request to the authentication endpoint
            Request request = new Request.Builder()
                    .url(BackendManager.getCurrentBackendConfig().getHostWithOverride() + "auth?type=auth")
                    .post(body)
                    .build();

            return makeAuthCall(request);
        }

        private LndHubAuthResponse makeAuthCall(Request request) {
            OkHttpClient authClient = LndHubHttpClient.getInstance().getAuthClient();
            if (authClient == null) {
                BBLog.e(LOG_TAG, "Lnd Hub auth failed. No http client available.");
                return null;
            }
            try {
                // Execute the request synchronously
                Response response = authClient.newCall(request).execute();

                // Check if the request was successful
                if (response.isSuccessful() && response.body() != null) {
                    String responseBody = response.body().string();
                    return new Gson().fromJson(responseBody, LndHubAuthResponse.class);
                } else {
                    BBLog.e(LOG_TAG, "Lnd Hub auth failed: " + response.body().string());
                }
            } catch (Exception e) {
                BBLog.e(LOG_TAG, "Lnd Hub auth failed.");
                BBLog.printStackTrace(e);
            }
            return null;
        }
    }
}
