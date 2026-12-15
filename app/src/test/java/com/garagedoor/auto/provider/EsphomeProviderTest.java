package com.garagedoor.auto.provider;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class EsphomeProviderTest {
    private MockWebServer server;

    @Before
    public void setUp() throws Exception {
        server = new MockWebServer();
        server.start();
    }

    @After
    public void tearDown() throws Exception {
        server.shutdown();
    }

    private EsphomeProvider provider(String names, String user) throws Exception {
        String hostPort = server.getHostName() + ":" + server.getPort(); // no scheme: should get http://
        return new EsphomeProvider(hostPort, names, user, "pw", new OkHttpClient());
    }

    @Test
    public void usesUrlEncodedNameAndMapsOperation() throws Exception {
        server.enqueue(new MockResponse().setBody(
                "{\"id\":\"cover-garage_door\",\"state\":\"OPEN\",\"current_operation\":\"CLOSING\"}"));
        assertEquals(DoorState.CLOSING, provider("Garage Door", null).getState("Garage Door"));
        assertEquals("/cover/Garage%20Door", server.takeRequest().getPath());
    }

    @Test
    public void fallsBackToLegacyObjectIdAndRemembersIt() throws Exception {
        EsphomeProvider p = provider("Garage Door", "admin");
        server.enqueue(new MockResponse().setResponseCode(404));
        server.enqueue(new MockResponse().setBody("{\"state\":\"CLOSED\",\"current_operation\":\"IDLE\"}"));
        assertEquals(DoorState.CLOSED, p.getState("Garage Door"));
        assertEquals("/cover/Garage%20Door", server.takeRequest().getPath());
        RecordedRequest legacy = server.takeRequest();
        assertEquals("/cover/garage_door", legacy.getPath());
        assertNotNull(legacy.getHeader("Authorization"));

        server.enqueue(new MockResponse());
        p.open("Garage Door");
        RecordedRequest open = server.takeRequest();
        assertEquals("POST", open.getMethod());
        assertEquals("/cover/garage_door/open", open.getPath());
    }

    @Test
    public void listDoorsSplitsCommaSeparatedNames() throws Exception {
        server.enqueue(new MockResponse().setBody("{\"state\":\"CLOSED\"}"));
        server.enqueue(new MockResponse().setBody("{\"state\":\"OPEN\"}"));
        assertEquals(2, provider("Left, Right", null).listDoors().size());
    }

    @Test
    public void subDeviceNameKeepsSlashAndSkipsLegacyFallback() throws Exception {
        server.enqueue(new MockResponse().setBody("{\"state\":\"OPEN\",\"current_operation\":\"IDLE\"}"));
        assertEquals(DoorState.OPEN, provider("Garage Opener/Left Door", null).getState("Garage Opener/Left Door"));
        assertEquals("/cover/Garage%20Opener/Left%20Door", server.takeRequest().getPath());
    }

    @Test(expected = GarageException.class)
    public void unknownNameFailsClearly() throws Exception {
        server.enqueue(new MockResponse().setResponseCode(404));
        server.enqueue(new MockResponse().setResponseCode(404));
        provider("Nope", null).getState("Nope");
    }
}
