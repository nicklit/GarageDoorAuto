package com.garagedoor.auto;

import android.content.Context;
import android.content.SharedPreferences;

import com.garagedoor.auto.provider.Door;
import com.garagedoor.auto.provider.DoorState;
import com.garagedoor.auto.provider.GarageException;
import com.garagedoor.auto.provider.GarageProvider;
import com.garagedoor.auto.provider.ProviderType;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import okhttp3.OkHttpClient;

/**
 * The single entry point the UI surfaces (phone screen, notification, Android Auto) use to drive
 * the door. Runs network calls off the main thread and reports progress through a {@link Listener}
 * (called on a background thread).
 */
public final class GarageController {
    /** How often to re-check the door while it moves, and for how long. */
    private static final long POLL_INTERVAL_MS = 2_000;
    private static final long POLL_TIMEOUT_MS = 45_000;

    public interface Listener {
        /** {@code message} is a short human-readable line such as "Opening…" or "Open". */
        void onUpdate(DoorState state, String message);
    }

    public enum Command { OPEN, CLOSE, TOGGLE, REFRESH }

    private static GarageController instance;

    private final Settings settings;
    private final OkHttpClient http = new OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build();
    private final ExecutorService executor = Executors.newCachedThreadPool();
    /** Bumped on every command so an older poll loop stops when a newer command arrives. */
    private final AtomicInteger generation = new AtomicInteger();
    /** Rebuild the provider when setup changes (but not when it merely caches a token). */
    private final SharedPreferences.OnSharedPreferenceChangeListener invalidator = (p, k) -> {
        if (k == null || !k.startsWith(Settings.CACHE_PREFIX)) clearProvider();
    };

    private GarageProvider provider;
    private volatile DoorState lastState = DoorState.UNKNOWN;

    private GarageController(Context context) {
        settings = new Settings(context);
        settings.registerListener(invalidator);
    }

    public static synchronized GarageController get(Context context) {
        if (instance == null) instance = new GarageController(context.getApplicationContext());
        return instance;
    }

    public Settings settings() {
        return settings;
    }

    public DoorState lastState() {
        return lastState;
    }

    public boolean isConfigured() {
        return settings.isConfigured();
    }

    /** Blocking: list the doors the current setup can see. Call off the main thread. */
    public List<Door> listDoors() throws IOException {
        return provider().listDoors();
    }

    /** Runs a command in the background, then (for OPEN/CLOSE/TOGGLE) polls until the door stops. */
    public void run(Command command, Listener listener) {
        int gen = generation.incrementAndGet();
        executor.execute(() -> {
            try {
                execute(command, listener, gen);
            } catch (IOException e) {
                listener.onUpdate(lastState, "Error: " + e.getMessage());
            } catch (RuntimeException e) {
                listener.onUpdate(lastState, "Error: " + e);
            }
        });
    }

    private void execute(Command command, Listener listener, int gen) throws IOException {
        GarageProvider p = provider();
        String doorId = doorId(p);

        if (command == Command.REFRESH) {
            report(p.getState(doorId), listener);
            return;
        }

        boolean open;
        if (command == Command.TOGGLE) {
            // Use the freshest state we can get so a stale screen never sends the wrong command.
            open = !report(p.getState(doorId), listener).isOpenish();
        } else {
            open = command == Command.OPEN;
        }
        listener.onUpdate(open ? DoorState.OPENING : DoorState.CLOSING, open ? "Opening…" : "Closing…");
        if (open) p.open(doorId);
        else p.close(doorId);

        DoorState target = open ? DoorState.OPEN : DoorState.CLOSED;
        long deadline = System.currentTimeMillis() + POLL_TIMEOUT_MS;
        while (System.currentTimeMillis() < deadline && generation.get() == gen) {
            sleep(POLL_INTERVAL_MS);
            if (generation.get() != gen) return; // a newer command took over
            DoorState s = p.getState(doorId);
            lastState = s;
            if (s == target) {
                listener.onUpdate(s, s.label);
                return;
            }
            listener.onUpdate(s, s.isSettled() ? s.label : s.label + "…");
        }
    }

    private DoorState report(DoorState s, Listener listener) {
        lastState = s;
        listener.onUpdate(s, s.label);
        return s;
    }

    /** The selected door, or the first one if none was picked yet (single-door accounts need no setup). */
    private String doorId(GarageProvider p) throws IOException {
        String id = settings.getDoorId();
        if (!id.isEmpty()) return id;
        List<Door> doors = p.listDoors();
        if (doors.isEmpty()) throw new GarageException("No doors found");
        settings.saveDoor(doors.get(0).id, doors.get(0).name);
        return doors.get(0).id;
    }

    private synchronized GarageProvider provider() throws GarageException {
        if (provider == null) {
            ProviderType type = settings.getProviderType();
            if (type == null || !settings.isConfigured()) {
                throw new GarageException("Not set up yet: open the Garage Door app on your phone");
            }
            provider = type.create(settings.getConfig(type), http, settings);
        }
        return provider;
    }

    private synchronized void clearProvider() {
        provider = null;
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
