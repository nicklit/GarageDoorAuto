package com.garagedoor.auto;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import com.garagedoor.auto.provider.ConfigField;
import com.garagedoor.auto.provider.Door;
import com.garagedoor.auto.provider.DoorState;
import com.garagedoor.auto.provider.ProviderType;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Phone setup screen: pick a backend, enter its settings, pick a door and the car's Bluetooth. */
public class ConfigActivity extends Activity {
    private static final int BG = Color.parseColor("#1a1a2e");
    private static final int FIELD_BG = Color.parseColor("#16213e");
    private static final int ACCENT = Color.parseColor("#0f3460");
    private static final int MUTED = Color.parseColor("#aaaaaa");
    private static final int OK = Color.parseColor("#52b788");
    private static final int ERROR = Color.parseColor("#e94560");

    private GarageController controller;
    private Settings settings;
    private ProviderType selectedType;
    private final Map<String, EditText> fieldInputs = new HashMap<>();

    private LinearLayout fieldsLayout;
    private TextView providerDescription;
    private LinearLayout doorListLayout;
    private TextView statusText;
    private Button toggleButton;
    private TextView btDeviceLabel;
    private LinearLayout btDeviceListLayout;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        controller = GarageController.get(this);
        settings = controller.settings();

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(60, 80, 60, 80);
        scroll.addView(layout);

        TextView title = text("Garage Door Controller", 28, Color.WHITE);
        title.setTypeface(null, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        layout.addView(title);
        layout.addView(spacer(40));

        // --- Backend choice -------------------------------------------------------------------
        layout.addView(heading("Door system"));
        Spinner providerSpinner = new Spinner(this);
        String[] names = new String[ProviderType.values().length];
        for (int i = 0; i < names.length; i++) names[i] = ProviderType.values()[i].displayName;
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, names);
        providerSpinner.setAdapter(adapter);
        providerSpinner.setBackgroundColor(Color.WHITE);
        layout.addView(providerSpinner);

        providerDescription = text("", 13, MUTED);
        providerDescription.setPadding(0, 10, 0, 20);
        layout.addView(providerDescription);

        fieldsLayout = new LinearLayout(this);
        fieldsLayout.setOrientation(LinearLayout.VERTICAL);
        layout.addView(fieldsLayout);

        ProviderType saved = settings.getProviderType();
        selectedType = saved != null ? saved : ProviderType.ALADDIN_CONNECT;
        providerSpinner.setSelection(selectedType.ordinal());
        showFields(selectedType);
        providerSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                ProviderType t = ProviderType.values()[position];
                if (t != selectedType) {
                    selectedType = t;
                    showFields(t);
                    doorListLayout.removeAllViews();
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        layout.addView(spacer(30));
        layout.addView(button("Save & Find Doors", ACCENT, v -> saveAndFindDoors()));

        doorListLayout = new LinearLayout(this);
        doorListLayout.setOrientation(LinearLayout.VERTICAL);
        doorListLayout.setPadding(0, 20, 0, 0);
        layout.addView(doorListLayout);

        layout.addView(spacer(30));
        statusText = text("", 15, MUTED);
        statusText.setGravity(Gravity.CENTER);
        layout.addView(statusText);
        layout.addView(spacer(30));

        toggleButton = button("OPEN / CLOSE", ACCENT, v -> toggleDoor());
        toggleButton.setTextSize(18);
        layout.addView(toggleButton);

        // --- Car Bluetooth --------------------------------------------------------------------
        layout.addView(spacer(60));
        layout.addView(heading("Car Bluetooth device"));
        layout.addView(text("The door buttons appear when the phone connects to this device:", 13, MUTED));
        btDeviceLabel = text("", 14, Color.parseColor("#4cc9f0"));
        btDeviceLabel.setPadding(0, 15, 0, 15);
        layout.addView(btDeviceLabel);
        updateBtDeviceLabel();
        btDeviceListLayout = new LinearLayout(this);
        btDeviceListLayout.setOrientation(LinearLayout.VERTICAL);
        layout.addView(btDeviceListLayout);
        layout.addView(button("Show Paired Devices", ACCENT, v -> showPairedDevices()));
        layout.addView(spacer(10));
        layout.addView(button("Use Any Bluetooth Device", Color.parseColor("#333333"), v -> {
            settings.saveBluetoothDevice("", "");
            updateBtDeviceLabel();
            btDeviceListLayout.removeAllViews();
            toast("Will trigger on any Bluetooth device");
        }));

        layout.addView(spacer(30));
        layout.addView(button("Test Notification (60 s)", Color.parseColor("#533483"), v -> {
            if (!controller.isConfigured()) {
                toast("Save your settings first");
                return;
            }
            Intent extras = new Intent().putExtra(GarageDoorNotificationService.EXTRA_AUTO_STOP_MS, 60_000L);
            GarageDoorNotificationService.start(this, extras);
            toast("Notification shown; it goes away in 60 s");
        }));

        layout.addView(spacer(40));
        TextView info = text("The OPEN / CLOSE notification appears automatically when your phone "
                + "connects to the car and disappears when it disconnects. Android Auto shows it "
                + "on the car's screen.", 13, Color.parseColor("#888888"));
        info.setGravity(Gravity.CENTER);
        layout.addView(info);

        setContentView(scroll);
        requestPermissionsIfNeeded();

        if (controller.isConfigured()) {
            setStatus("Checking door…", MUTED);
            controller.run(GarageController.Command.REFRESH, this::onDoorUpdate);
        }
    }

    private void showFields(ProviderType type) {
        providerDescription.setText(type.description);
        fieldsLayout.removeAllViews();
        fieldInputs.clear();
        Map<String, String> values = settings.getConfig(type);
        for (ConfigField f : type.fields) {
            TextView label = text(f.label + (f.optional ? " (optional)" : ""), 16, Color.WHITE);
            label.setPadding(0, 20, 0, 8);
            fieldsLayout.addView(label);
            EditText input = new EditText(this);
            input.setHint(f.hint);
            input.setText(values.get(f.key));
            input.setTextColor(Color.WHITE);
            input.setHintTextColor(Color.parseColor("#666666"));
            input.setBackgroundColor(FIELD_BG);
            input.setPadding(30, 30, 30, 30);
            input.setSingleLine(true);
            input.setInputType(InputType.TYPE_CLASS_TEXT | (f.secret
                    ? InputType.TYPE_TEXT_VARIATION_PASSWORD
                    : InputType.TYPE_TEXT_VARIATION_URI));
            fieldsLayout.addView(input);
            fieldInputs.put(f.key, input);
        }
    }

    private void saveAndFindDoors() {
        Map<String, String> config = new HashMap<>();
        for (Map.Entry<String, EditText> e : fieldInputs.entrySet()) {
            config.put(e.getKey(), e.getValue().getText().toString().trim());
        }
        if (!selectedType.isComplete(config)) {
            setStatus("Please fill in every required field.", ERROR);
            return;
        }
        settings.saveProvider(selectedType, config);
        doorListLayout.removeAllViews();
        setStatus("Connecting…", MUTED);

        new Thread(() -> {
            try {
                List<Door> doors = controller.listDoors();
                runOnUiThread(() -> showDoors(doors));
            } catch (Exception e) {
                runOnUiThread(() -> setStatus("Error: " + e.getMessage(), ERROR));
            }
        }).start();
    }

    private void showDoors(List<Door> doors) {
        doorListLayout.removeAllViews();
        String current = settings.getDoorId();
        boolean currentStillExists = false;
        for (Door d : doors) currentStillExists |= d.id.equals(current);
        if (!currentStillExists) {
            settings.saveDoor(doors.get(0).id, doors.get(0).name);
            current = doors.get(0).id;
        }
        if (doors.size() > 1) {
            doorListLayout.addView(text("Choose the door the buttons control:", 13, MUTED));
            for (Door d : doors) {
                Button b = button(d.name, d.id.equals(current) ? Color.parseColor("#2d6a4f") : FIELD_BG, v -> {
                    settings.saveDoor(d.id, d.name);
                    showDoors(doors);
                    controller.run(GarageController.Command.REFRESH, this::onDoorUpdate);
                });
                doorListLayout.addView(b);
            }
        }
        setStatus("Connected. Checking " + settings.getDoorName() + "…", OK);
        controller.run(GarageController.Command.REFRESH, this::onDoorUpdate);
    }

    private void toggleDoor() {
        if (!controller.isConfigured()) {
            setStatus("Save your settings first.", ERROR);
            return;
        }
        setStatus("Working…", MUTED); // pressing again mid-move is fine: the newer command wins
        controller.run(GarageController.Command.TOGGLE, this::onDoorUpdate);
    }

    /** Called from a background thread by GarageController. */
    private void onDoorUpdate(DoorState state, String message) {
        runOnUiThread(() -> {
            boolean error = message.startsWith("Error");
            setStatus(settings.getDoorName() + ": " + message, error ? ERROR : OK);
            if (state.isOpenish()) {
                toggleButton.setText("CLOSE DOOR");
                toggleButton.setBackgroundColor(Color.parseColor("#d00000"));
            } else {
                toggleButton.setText("OPEN DOOR");
                toggleButton.setBackgroundColor(Color.parseColor("#2d6a4f"));
            }
        });
    }

    private void updateBtDeviceLabel() {
        String address = settings.getBluetoothDeviceAddress();
        btDeviceLabel.setText(address.isEmpty()
                ? "Current: any Bluetooth device"
                : "Current: " + settings.getBluetoothDeviceName() + " (" + address + ")");
    }

    @SuppressWarnings("MissingPermission")
    private void showPairedDevices() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 101);
            toast("Grant Bluetooth permission first");
            return;
        }
        btDeviceListLayout.removeAllViews();
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null) {
            toast("Bluetooth not available");
            return;
        }
        Set<BluetoothDevice> paired = adapter.getBondedDevices();
        if (paired.isEmpty()) {
            toast("No paired devices found");
            return;
        }
        String currentAddr = settings.getBluetoothDeviceAddress();
        for (BluetoothDevice device : paired) {
            String name = device.getName() != null ? device.getName() : "Unknown";
            String address = device.getAddress();
            Button b = button(name + "\n" + address,
                    address.equals(currentAddr) ? Color.parseColor("#2d6a4f") : FIELD_BG, v -> {
                        settings.saveBluetoothDevice(address, name);
                        updateBtDeviceLabel();
                        toast("Selected: " + name);
                        showPairedDevices();
                    });
            btDeviceListLayout.addView(b);
        }
    }

    private void requestPermissionsIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 100);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT}, 101);
        }
    }

    // --- small view helpers ---------------------------------------------------------------------

    private void setStatus(String message, int color) {
        statusText.setTextColor(color);
        statusText.setText(message);
    }

    private TextView text(String s, int sizeSp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sizeSp);
        t.setTextColor(color);
        return t;
    }

    private TextView heading(String s) {
        TextView t = text(s, 18, Color.WHITE);
        t.setTypeface(null, Typeface.BOLD);
        t.setPadding(0, 0, 0, 10);
        return t;
    }

    private Button button(String label, int color, View.OnClickListener onClick) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(14);
        b.setAllCaps(false);
        b.setBackgroundColor(color);
        b.setTextColor(Color.WHITE);
        b.setPadding(30, 20, 30, 20);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.setMargins(0, 6, 0, 6);
        b.setLayoutParams(p);
        b.setOnClickListener(onClick);
        return b;
    }

    private View spacer(int heightPx) {
        View v = new View(this);
        v.setMinimumHeight(heightPx);
        return v;
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
