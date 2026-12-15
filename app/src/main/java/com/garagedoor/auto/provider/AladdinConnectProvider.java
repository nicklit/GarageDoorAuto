package com.garagedoor.auto.provider;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Aladdin Connect cloud API (Genie / Overhead Door openers sold with the Aladdin Connect app).
 * Signs in to AWS Cognito with the account email + password, then calls api.smartgarage.systems.
 *
 * <p>Sign-in also needs the Cognito app client ID and client secret of Aladdin's mobile app. They
 * identify the app, not your account, and are not shipped here: the user enters them in setup.
 *
 * <p>The access token is cached in the {@link KeyValueStore} so a button press after the app was
 * killed costs one request instead of three (sign-in, device lookup, command).
 */
public final class AladdinConnectProvider implements GarageProvider {
    static final String DEFAULT_AUTH_HOST = "https://cognito-idp.us-east-2.amazonaws.com";
    static final String DEFAULT_API_HOST = "https://api.smartgarage.systems";
    private static final MediaType AMZ_JSON = MediaType.parse("application/x-amz-json-1.1");

    private static final String K_TOKEN = "aladdin.token";
    private static final String K_EXPIRES = "aladdin.token_expires";
    private static final String K_USER = "aladdin.token_user";

    private final String email;
    private final String password;
    private final String clientId;
    private final String clientSecret;
    private final OkHttpClient http;
    private final KeyValueStore cache;
    private final String authHost;
    private final String apiHost;

    public AladdinConnectProvider(String email, String password, String clientId, String clientSecret,
                                  OkHttpClient http, KeyValueStore cache) {
        this(email, password, clientId, clientSecret, http, cache, DEFAULT_AUTH_HOST, DEFAULT_API_HOST);
    }

    AladdinConnectProvider(String email, String password, String clientId, String clientSecret,
                           OkHttpClient http, KeyValueStore cache, String authHost, String apiHost) {
        this.email = email == null ? "" : email.trim();
        this.password = password == null ? "" : password;
        this.clientId = clientId == null ? "" : clientId.trim();
        this.clientSecret = clientSecret == null ? "" : clientSecret.trim();
        this.http = http;
        this.cache = cache;
        this.authHost = authHost;
        this.apiHost = apiHost;
    }

    @Override
    public List<Door> listDoors() throws IOException {
        JSONArray devices = fetchDevices();
        List<Door> doors = new ArrayList<>();
        try {
            for (int i = 0; i < devices.length(); i++) {
                JSONObject device = devices.getJSONObject(i);
                String deviceId = device.get("id").toString();
                String deviceName = device.optString("name", "");
                JSONArray ds = device.optJSONArray("doors");
                if (ds == null) continue;
                for (int j = 0; j < ds.length(); j++) {
                    JSONObject door = ds.getJSONObject(j);
                    int index = door.getInt("door_index");
                    String name = door.optString("name", "");
                    if (name.isEmpty()) name = deviceName.isEmpty() ? "Garage door" : deviceName;
                    if (ds.length() > 1 && door.optString("name", "").isEmpty()) name += " #" + index;
                    doors.add(new Door(deviceId + ":" + index, name));
                }
            }
        } catch (JSONException e) {
            throw new GarageException("Unexpected Aladdin response: " + e.getMessage());
        }
        if (doors.isEmpty()) throw new GarageException("No doors found in this Aladdin account");
        return doors;
    }

    @Override
    public DoorState getState(String doorId) throws IOException {
        String[] parts = splitId(doorId);
        JSONArray devices = fetchDevices();
        try {
            for (int i = 0; i < devices.length(); i++) {
                JSONObject device = devices.getJSONObject(i);
                if (!device.get("id").toString().equals(parts[0])) continue;
                JSONArray doors = device.getJSONArray("doors");
                for (int j = 0; j < doors.length(); j++) {
                    JSONObject door = doors.getJSONObject(j);
                    if (String.valueOf(door.getInt("door_index")).equals(parts[1])) {
                        return mapStatus(door.optInt("status", 0));
                    }
                }
            }
        } catch (JSONException e) {
            throw new GarageException("Unexpected Aladdin response: " + e.getMessage());
        }
        throw new GarageException("Selected door no longer exists in the Aladdin account");
    }

    @Override
    public void open(String doorId) throws IOException {
        sendCommand(doorId, "OPEN_DOOR");
    }

    @Override
    public void close(String doorId) throws IOException {
        sendCommand(doorId, "CLOSE_DOOR");
    }

    static DoorState mapStatus(int status) {
        switch (status) {
            case 1: return DoorState.OPEN;
            case 2: return DoorState.OPENING;
            case 3: return DoorState.STOPPED; // timed out while opening
            case 4: return DoorState.CLOSED;
            case 5: return DoorState.CLOSING;
            case 6: return DoorState.STOPPED; // timed out while closing
            default: return DoorState.UNKNOWN; // 0 / 7 = unknown / not configured
        }
    }

    private void sendCommand(String doorId, String command) throws IOException {
        String[] parts = splitId(doorId);
        String body;
        try {
            body = new JSONObject().put("command", command).toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        String url = apiHost + "/command/devices/" + parts[0] + "/doors/" + parts[1];
        try (Response r = authorized(new Request.Builder().url(url).post(Http.json(body)))) {
            if (!r.isSuccessful()) throw new GarageException("Door command failed: HTTP " + r.code());
        }
    }

    private JSONArray fetchDevices() throws IOException {
        try (Response r = authorized(new Request.Builder().url(apiHost + "/devices").get())) {
            if (!r.isSuccessful()) throw new GarageException("Reading devices failed: HTTP " + r.code());
            return new JSONObject(Http.bodyOrEmpty(r)).getJSONArray("devices");
        } catch (JSONException e) {
            throw new GarageException("Unexpected Aladdin response: " + e.getMessage());
        }
    }

    /** Runs the request with a bearer token, signing in again once if the cached token was rejected. */
    private Response authorized(Request.Builder builder) throws IOException {
        Response r = http.newCall(builder.header("Authorization", "Bearer " + token(false)).build()).execute();
        if (r.code() == 401 || r.code() == 403) {
            r.close();
            r = http.newCall(builder.header("Authorization", "Bearer " + token(true)).build()).execute();
        }
        return r;
    }

    private synchronized String token(boolean forceNew) throws IOException {
        if (email.isEmpty() || password.isEmpty()) {
            throw new GarageException("Aladdin email and password are not set");
        }
        if (clientId.isEmpty() || clientSecret.isEmpty()) {
            throw new GarageException("Aladdin app client ID and secret are not set");
        }
        if (!forceNew) {
            String cached = cache.get(K_TOKEN);
            long expires = parseLong(cache.get(K_EXPIRES));
            if (cached != null && email.equals(cache.get(K_USER)) && System.currentTimeMillis() < expires) {
                return cached;
            }
        }
        String body;
        try {
            JSONObject params = new JSONObject()
                    .put("USERNAME", email)
                    .put("PASSWORD", password)
                    .put("SECRET_HASH", secretHash(email, clientId, clientSecret));
            body = new JSONObject()
                    .put("ClientId", clientId)
                    .put("AuthFlow", "USER_PASSWORD_AUTH")
                    .put("AuthParameters", params)
                    .toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        Request request = new Request.Builder()
                .url(authHost)
                .header("X-Amz-Target", "AWSCognitoIdentityProviderService.InitiateAuth")
                .post(RequestBody.create(body, AMZ_JSON))
                .build();
        try (Response r = http.newCall(request).execute()) {
            if (r.code() == 400) {
                throw new GarageException("Aladdin sign-in rejected: check email, password, client ID and secret");
            }
            if (!r.isSuccessful()) throw new GarageException("Aladdin sign-in failed: HTTP " + r.code());
            JSONObject result = new JSONObject(Http.bodyOrEmpty(r)).getJSONObject("AuthenticationResult");
            String token = result.getString("AccessToken");
            long expiresAt = System.currentTimeMillis() + (result.getInt("ExpiresIn") - 60) * 1000L;
            cache.put(K_TOKEN, token);
            cache.put(K_EXPIRES, Long.toString(expiresAt));
            cache.put(K_USER, email);
            return token;
        } catch (JSONException e) {
            throw new GarageException("Unexpected Aladdin sign-in response: " + e.getMessage());
        }
    }

    static String secretHash(String username, String clientId, String clientSecret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(clientSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            mac.update(username.getBytes(StandardCharsets.UTF_8));
            byte[] raw = mac.doFinal(clientId.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(raw);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String[] splitId(String doorId) throws GarageException {
        int sep = doorId == null ? -1 : doorId.lastIndexOf(':');
        if (sep <= 0) throw new GarageException("No door selected");
        return new String[]{doorId.substring(0, sep), doorId.substring(sep + 1)};
    }

    private static long parseLong(String s) {
        try {
            return s == null ? 0 : Long.parseLong(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
