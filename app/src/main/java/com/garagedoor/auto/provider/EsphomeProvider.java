package com.garagedoor.auto.provider;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import okhttp3.Credentials;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Talks directly to an ESPHome device's built-in web server (ratgdo, Konnected GDO blaQ, or any DIY
 * ESPHome cover) on the local network: no cloud, so it is the fastest option. Needs
 * {@code web_server:} enabled in the device's YAML (ratgdo firmware has it on by default).
 *
 * <p>Uses the current REST URL scheme, {@code /cover/<entity name>} with the name exactly as in the
 * YAML (URL-encoded here). A cover on an ESPHome sub-device is addressed as {@code Device/Door}.
 * On a 404 it falls back once to the older object-id form ({@code /cover/garage_door}) used by
 * firmware built before name-based URLs, and remembers whichever form worked.
 */
public final class EsphomeProvider implements GarageProvider {
    private final String baseUrl;
    private final List<String> doorNames = new ArrayList<>();
    private final String authHeader;
    private final OkHttpClient http;
    /** Door name → path segment that worked last (new or legacy form). */
    private final Map<String, String> resolvedPath = new ConcurrentHashMap<>();

    public EsphomeProvider(String baseUrl, String doorNames, String username, String password,
                           OkHttpClient http) throws GarageException {
        this.baseUrl = Http.normalizeBaseUrl(baseUrl);
        for (String n : (doorNames == null ? "" : doorNames).split(",")) {
            if (!n.trim().isEmpty()) this.doorNames.add(n.trim());
        }
        if (this.doorNames.isEmpty()) throw new GarageException("ESPHome door name is not set");
        boolean hasAuth = username != null && !username.trim().isEmpty();
        this.authHeader = hasAuth ? Credentials.basic(username.trim(), password == null ? "" : password) : null;
        this.http = http;
    }

    @Override
    public List<Door> listDoors() throws IOException {
        List<Door> doors = new ArrayList<>();
        for (String name : doorNames) {
            getState(name); // proves the address and name are right
            doors.add(new Door(name, name));
        }
        return doors;
    }

    @Override
    public DoorState getState(String doorId) throws IOException {
        try {
            JSONObject json = new JSONObject(call(doorId, "", false));
            return mapState(json.optString("state"), json.optString("current_operation"));
        } catch (JSONException e) {
            throw new GarageException("Unexpected ESPHome response: " + e.getMessage());
        }
    }

    @Override
    public void open(String doorId) throws IOException {
        call(doorId, "/open", true);
    }

    @Override
    public void close(String doorId) throws IOException {
        call(doorId, "/close", true);
    }

    static DoorState mapState(String state, String operation) {
        String op = operation == null ? "" : operation.toUpperCase(Locale.ROOT);
        if (op.equals("OPENING")) return DoorState.OPENING;
        if (op.equals("CLOSING")) return DoorState.CLOSING;
        String s = state == null ? "" : state.toUpperCase(Locale.ROOT);
        if (s.equals("OPEN")) return DoorState.OPEN;
        if (s.equals("CLOSED")) return DoorState.CLOSED;
        return DoorState.UNKNOWN;
    }

    /** ESPHome's pre-2026.1 object id: lower-case, anything but [a-z0-9_-] becomes '_'. */
    static String legacyObjectId(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "_");
    }

    /** URL-encodes each '/'-separated part, so "Device/Door" keeps its sub-device separator. */
    static String encodeName(String name) {
        StringBuilder sb = new StringBuilder();
        for (String part : name.split("/", -1)) {
            if (sb.length() > 0) sb.append('/');
            try {
                // The (String, Charset) overload needs Android 13; this one works on every version.
                sb.append(URLEncoder.encode(part.trim(), "UTF-8").replace("+", "%20"));
            } catch (UnsupportedEncodingException e) {
                throw new IllegalStateException(e); // UTF-8 is always supported
            }
        }
        return sb.toString();
    }

    private String call(String doorName, String action, boolean post) throws IOException {
        String known = resolvedPath.get(doorName);
        String[] candidates = known != null
                ? new String[]{known}
                : doorName.contains("/")
                        ? new String[]{encodeName(doorName)} // sub-devices postdate object-id URLs
                        : new String[]{encodeName(doorName), legacyObjectId(doorName)};
        Response last = null;
        try {
            for (String segment : candidates) {
                if (last != null) last.close();
                Request.Builder b = new Request.Builder().url(baseUrl + "/cover/" + segment + action);
                if (authHeader != null) b.header("Authorization", authHeader);
                b = post ? b.post(Http.json("")) : b.get();
                Request request = b.build();
                last = http.newCall(request).execute();
                if (last.code() == 404) continue;
                if (!last.isSuccessful()) throw Http.failure("ESPHome request", request, last);
                resolvedPath.put(doorName, segment);
                return Http.bodyOrEmpty(last);
            }
            throw new GarageException("ESPHome has no cover named \"" + doorName
                    + "\" (open the device's web page to see the exact name)");
        } finally {
            if (last != null) last.close();
        }
    }
}
