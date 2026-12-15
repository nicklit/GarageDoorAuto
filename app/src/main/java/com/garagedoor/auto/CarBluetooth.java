package com.garagedoor.auto;

import android.Manifest;
import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import com.garagedoor.auto.bt.BtDevice;
import com.garagedoor.auto.bt.CarPicker;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Android Bluetooth lookups for choosing the car. All callbacks run on the main thread. */
final class CarBluetooth {
    /** Profiles a car connects on: hands-free calls and media audio. */
    private static final int[] CAR_PROFILES = {BluetoothProfile.HEADSET, BluetoothProfile.A2DP};
    private static final long QUERY_TIMEOUT_MS = 3_000;

    private CarBluetooth() {}

    static boolean hasPermission(Context context) {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S
                || context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                == PackageManager.PERMISSION_GRANTED;
    }

    @SuppressLint("MissingPermission") // callers check hasPermission first
    static BtDevice describe(BluetoothDevice d) {
        BluetoothClass c = d.getBluetoothClass();
        int cls = c == null ? 0 : c.getDeviceClass();
        boolean car = cls == BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO
                || cls == BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE;
        return new BtDevice(d.getName(), d.getAddress(), car);
    }

    /** Every paired device, cars first. */
    @SuppressLint("MissingPermission")
    static List<BtDevice> paired(BluetoothAdapter adapter) {
        List<BtDevice> list = new ArrayList<>();
        for (BluetoothDevice d : adapter.getBondedDevices()) list.add(describe(d));
        return CarPicker.sorted(list);
    }

    /**
     * Devices connected right now on the call or media profile, cars first. Calls back exactly
     * once, after both profiles answered or after a timeout.
     */
    @SuppressLint("MissingPermission")
    static void connected(Context context, BluetoothAdapter adapter, Consumer<List<BtDevice>> callback) {
        Handler main = new Handler(Looper.getMainLooper());
        List<BtDevice> found = new ArrayList<>();
        int[] pending = {CAR_PROFILES.length};
        boolean[] done = {false};
        Runnable finish = () -> {
            if (done[0]) return;
            done[0] = true;
            callback.accept(CarPicker.sorted(found));
        };
        for (int profile : CAR_PROFILES) {
            boolean requested = adapter.getProfileProxy(context, new BluetoothProfile.ServiceListener() {
                @Override
                public void onServiceConnected(int p, BluetoothProfile proxy) {
                    try {
                        for (BluetoothDevice d : proxy.getConnectedDevices()) found.add(describe(d));
                    } catch (SecurityException ignored) {
                        // permission revoked meanwhile: report what we have
                    } finally {
                        adapter.closeProfileProxy(p, proxy);
                    }
                    if (--pending[0] == 0) finish.run();
                }

                @Override
                public void onServiceDisconnected(int p) {}
            }, profile);
            if (!requested) pending[0]--;
        }
        if (pending[0] == 0) main.post(finish);
        else main.postDelayed(finish, QUERY_TIMEOUT_MS);
    }
}
