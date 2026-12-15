package com.garagedoor.auto.provider;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;

import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class HomeAssistantProviderTest {
    private MockWebServer server;
    private HomeAssistantProvider provider;

    @Before
    public void setUp() throws Exception {
        server = new MockWebServer();
        server.start();
        provider = new HomeAssistantProvider(server.url("/").toString(), "tok", new OkHttpClient());
    }

    @After
    public void tearDown() throws Exception {
        server.shutdown();
    }

    @Test
    public void listsGarageCoversFirst() throws Exception {
        server.enqueue(new MockResponse().setBody("["
                + "{\"entity_id\":\"light.x\",\"state\":\"on\",\"attributes\":{}},"
                + "{\"entity_id\":\"cover.blinds\",\"state\":\"open\",\"attributes\":{\"device_class\":\"blind\"}},"
                + "{\"entity_id\":\"cover.garage\",\"state\":\"closed\",\"attributes\":"
                + "{\"device_class\":\"garage\",\"friendly_name\":\"Main Garage\"}}]"));
        List<Door> doors = provider.listDoors();
        assertEquals(1, doors.size());
        assertEquals("cover.garage", doors.get(0).id);
        assertEquals("Main Garage", doors.get(0).name);
        RecordedRequest r = server.takeRequest();
        assertEquals("/api/states", r.getPath());
        assertEquals("Bearer tok", r.getHeader("Authorization"));
    }

    @Test
    public void readsStateAndCallsServices() throws Exception {
        server.enqueue(new MockResponse().setBody("{\"state\":\"opening\"}"));
        assertEquals(DoorState.OPENING, provider.getState("cover.garage"));
        assertEquals("/api/states/cover.garage", server.takeRequest().getPath());

        server.enqueue(new MockResponse().setBody("[]"));
        provider.close("cover.garage");
        RecordedRequest r = server.takeRequest();
        assertEquals("POST", r.getMethod());
        assertEquals("/api/services/cover/close_cover", r.getPath());
        assertEquals("{\"entity_id\":\"cover.garage\"}", r.getBody().readUtf8());
    }

    @Test
    public void unauthorizedGivesHelpfulMessage() {
        server.enqueue(new MockResponse().setResponseCode(401));
        try {
            provider.getState("cover.garage");
        } catch (Exception e) {
            assertTrue(e.getMessage(), e.getMessage().contains("401") && e.getMessage().contains("token"));
            return;
        }
        throw new AssertionError("expected failure");
    }

    @Test
    public void unavailableIsUnknown() {
        assertEquals(DoorState.UNKNOWN, HomeAssistantProvider.mapState("unavailable"));
    }
}
