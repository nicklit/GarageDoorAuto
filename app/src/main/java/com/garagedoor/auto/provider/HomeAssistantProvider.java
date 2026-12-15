package com.garagedoor.auto.provider;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Any garage door Home Assistant exposes as a {@code cover} entity (ratgdo, Meross, Tailwind,
 * Shelly, Konnected, myQ replacements, ...). Uses the HA REST API with a long-lived access token
 * (Profile → Security → Long-lived access tokens).
 */
public final class HomeAssistantProvider implements GarageProvider {
    private final String baseUrl;
    private final String token;
    private final OkHttpClient http;

    public HomeAssistantProvider(String baseUrl, String token, OkHttpClient http) throws GarageException {
        this.baseUrl = Http.normalizeBaseUrl(baseUrl);
        this.token = token == null ? "" : token.trim();
        this.http = http;
        if (this.token.isEmpty()) throw new GarageException("Home Assistant token is not set");
    }

    @Override
    public List<Door> listDoors() throws IOException {
        String body = get("/api/states");
        List<Door> garages = new ArrayList<>();
        List<Door> otherCovers = new ArrayList<>();
        try {
            JSONArray states = new JSONArray(body);
            for (int i = 0; i < states.length(); i++) {
                JSONObject s = states.getJSONObject(i);
                String id = s.getString("entity_id");
                if (!id.startsWith("cover.")) continue;
                JSONObject attrs = s.optJSONObject("attributes");
                String name = attrs != null ? attrs.optString("friendly_name", id) : id;
                boolean garage = attrs != null && "garage".equals(attrs.optString("device_class"));
                (garage ? garages : otherCovers).add(new Door(id, name));
            }
        } catch (JSONException e) {
            throw new GarageException("Unexpected Home Assistant response: " + e.getMessage());
        }
        // Prefer covers marked as garage doors; fall back to every cover if none are.
        List<Door> result = garages.isEmpty() ? otherCovers : garages;
        if (result.isEmpty()) throw new GarageException("No cover entities found in Home Assistant");
        return result;
    }

    @Override
    public DoorState getState(String doorId) throws IOException {
        try {
            return mapState(new JSONObject(get("/api/states/" + doorId)).optString("state"));
        } catch (JSONException e) {
            throw new GarageException("Unexpected Home Assistant response: " + e.getMessage());
        }
    }

    @Override
    public void open(String doorId) throws IOException {
        callService("open_cover", doorId);
    }

    @Override
    public void close(String doorId) throws IOException {
        callService("close_cover", doorId);
    }

    static DoorState mapState(String state) {
        switch (state == null ? "" : state) {
            case "open": return DoorState.OPEN;
            case "opening": return DoorState.OPENING;
            case "closed": return DoorState.CLOSED;
            case "closing": return DoorState.CLOSING;
            default: return DoorState.UNKNOWN; // "unavailable", "unknown"
        }
    }

    private void callService(String service, String entityId) throws IOException {
        String body;
        try {
            body = new JSONObject().put("entity_id", entityId).toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        Request request = request("/api/services/cover/" + service).post(Http.json(body)).build();
        try (Response r = http.newCall(request).execute()) {
            if (!r.isSuccessful()) throw Http.failure("Home Assistant " + service, request, r);
        }
    }

    private String get(String path) throws IOException {
        Request request = request(path).get().build();
        try (Response r = http.newCall(request).execute()) {
            if (!r.isSuccessful()) throw Http.failure("Home Assistant request", request, r);
            return Http.bodyOrEmpty(r);
        }
    }

    private Request.Builder request(String path) {
        return new Request.Builder().url(baseUrl + path).header("Authorization", "Bearer " + token);
    }
}
