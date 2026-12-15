package com.garagedoor.auto.provider;

import java.io.IOException;

import okhttp3.MediaType;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/** Small helpers shared by providers. */
final class Http {
    static final MediaType JSON = MediaType.parse("application/json");

    private Http() {}

    static RequestBody json(String body) {
        return RequestBody.create(body, JSON);
    }

    /** Base URL without trailing slashes; adds http:// when no scheme was typed. */
    static String normalizeBaseUrl(String url) throws GarageException {
        String u = url == null ? "" : url.trim();
        if (u.isEmpty()) throw new GarageException("Address is not set");
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "http://" + u;
        while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
        return u;
    }

    static String bodyOrEmpty(Response response) throws IOException {
        return response.body() == null ? "" : response.body().string();
    }

    static GarageException failure(String what, Request request, Response response) {
        int code = response.code();
        String hint = "";
        if (code == 401 || code == 403) hint = " (check token / credentials)";
        else if (code == 404) hint = " (not found: check the door / entity name)";
        return new GarageException(what + " failed: HTTP " + code + hint);
    }
}
