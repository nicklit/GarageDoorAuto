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

public class AladdinConnectProviderTest {
    private static final String AUTH_OK =
            "{\"AuthenticationResult\":{\"AccessToken\":\"T1\",\"ExpiresIn\":3600}}";
    private static final String DEVICES = "{\"devices\":[{\"id\":42,\"name\":\"Opener\",\"doors\":["
            + "{\"door_index\":1,\"name\":\"Left\",\"status\":4},"
            + "{\"door_index\":2,\"name\":\"Right\",\"status\":2}]}]}";

    private MockWebServer auth;
    private MockWebServer api;
    private KeyValueStore cache;

    @Before
    public void setUp() throws Exception {
        auth = new MockWebServer();
        api = new MockWebServer();
        auth.start();
        api.start();
        cache = new KeyValueStore.InMemory();
    }

    @After
    public void tearDown() throws Exception {
        auth.shutdown();
        api.shutdown();
    }

    private AladdinConnectProvider provider() {
        String apiUrl = api.url("/").toString();
        return new AladdinConnectProvider("me@example.com", "pw", "test-client", "test-secret", new OkHttpClient(), cache,
                auth.url("/").toString(), apiUrl.substring(0, apiUrl.length() - 1));
    }

    @Test
    public void listsEveryDoorAndReadsState() throws Exception {
        auth.enqueue(new MockResponse().setBody(AUTH_OK));
        api.enqueue(new MockResponse().setBody(DEVICES));
        api.enqueue(new MockResponse().setBody(DEVICES));
        AladdinConnectProvider p = provider();

        List<Door> doors = p.listDoors();
        assertEquals(2, doors.size());
        assertEquals("42:2", doors.get(1).id);
        assertEquals("Right", doors.get(1).name);
        assertEquals(DoorState.OPENING, p.getState("42:2"));

        RecordedRequest signIn = auth.takeRequest();
        assertEquals("AWSCognitoIdentityProviderService.InitiateAuth", signIn.getHeader("X-Amz-Target"));
        String body = signIn.getBody().readUtf8();
        assertTrue(body, body.contains("\"ClientId\":\"test-client\""));
        assertTrue(body, body.contains("\"SECRET_HASH\":\""
                + AladdinConnectProvider.secretHash("me@example.com", "test-client", "test-secret") + "\""));
        assertEquals("Bearer T1", api.takeRequest().getHeader("Authorization"));
        assertEquals(1, auth.getRequestCount()); // token reused for the second call
    }

    @Test
    public void cachedTokenSurvivesNewInstanceAndCommandHitsDoor() throws Exception {
        auth.enqueue(new MockResponse().setBody(AUTH_OK));
        api.enqueue(new MockResponse().setBody(DEVICES));
        provider().listDoors();

        api.enqueue(new MockResponse());
        provider().open("42:1"); // fresh instance, as after the app process was killed
        assertEquals(1, auth.getRequestCount());
        api.takeRequest();
        RecordedRequest cmd = api.takeRequest();
        assertEquals("/command/devices/42/doors/1", cmd.getPath());
        assertEquals("{\"command\":\"OPEN_DOOR\"}", cmd.getBody().readUtf8());
    }

    @Test
    public void rejectedTokenTriggersOneReSignIn() throws Exception {
        cache.put("aladdin.token", "STALE");
        cache.put("aladdin.token_user", "me@example.com");
        cache.put("aladdin.token_expires", Long.toString(System.currentTimeMillis() + 600_000));
        auth.enqueue(new MockResponse().setBody(AUTH_OK));
        api.enqueue(new MockResponse().setResponseCode(401));
        api.enqueue(new MockResponse());

        provider().close("42:1");
        assertEquals("Bearer STALE", api.takeRequest().getHeader("Authorization"));
        assertEquals("Bearer T1", api.takeRequest().getHeader("Authorization"));
        assertEquals(1, auth.getRequestCount());
    }

    @Test
    public void statusMapping() {
        assertEquals(DoorState.OPEN, AladdinConnectProvider.mapStatus(1));
        assertEquals(DoorState.STOPPED, AladdinConnectProvider.mapStatus(3));
        assertEquals(DoorState.CLOSED, AladdinConnectProvider.mapStatus(4));
        assertEquals(DoorState.UNKNOWN, AladdinConnectProvider.mapStatus(7));
    }

    @Test(expected = GarageException.class)
    public void missingClientCredentialsFailBeforeAnyRequest() throws Exception {
        try {
            new AladdinConnectProvider("me@example.com", "pw", "", "", new OkHttpClient(), cache,
                    auth.url("/").toString(), "http://unused").listDoors();
        } finally {
            assertEquals(0, auth.getRequestCount());
        }
    }
}
