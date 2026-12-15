package com.garagedoor.auto;

import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Shows the garage notification when the phone connects to the chosen car Bluetooth device and
 * removes it when that device disconnects. With no device chosen, any Bluetooth device counts.
 */
public class BluetoothConnectionReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        if (action == null) return;

        GarageController controller = GarageController.get(context);
        if (!controller.isConfigured()) return;

        BluetoothDevice device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
        if (device == null) return;

        String target = controller.settings().getBluetoothDeviceAddress();
        if (!target.isEmpty() && !target.equals(device.getAddress())) return; // not the car

        if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(action)) {
            GarageDoorNotificationService.start(context, null);
        } else if (BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(action)) {
            context.stopService(new Intent(context, GarageDoorNotificationService.class));
        }
    }
}
