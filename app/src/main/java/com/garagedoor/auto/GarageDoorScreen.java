package com.garagedoor.auto;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.car.app.CarContext;
import androidx.car.app.Screen;
import androidx.car.app.model.Action;
import androidx.car.app.model.ActionStrip;
import androidx.car.app.model.CarColor;
import androidx.car.app.model.MessageTemplate;
import androidx.car.app.model.Template;

import com.garagedoor.auto.provider.DoorState;

/** Android Auto screen (used when the app runs as a real car app; see GarageDoorCarAppService). */
public class GarageDoorScreen extends Screen {
    private final Handler main = new Handler(Looper.getMainLooper());
    private final GarageController controller;
    private DoorState state;
    private String message = "Checking…";

    public GarageDoorScreen(@NonNull CarContext carContext) {
        super(carContext);
        controller = GarageController.get(carContext);
        state = controller.lastState();
        run(GarageController.Command.REFRESH);
    }

    @NonNull
    @Override
    public Template onGetTemplate() {
        boolean open = state.isOpenish();
        Action toggle = new Action.Builder()
                .setTitle(open ? "CLOSE DOOR" : "OPEN DOOR")
                .setBackgroundColor(open ? CarColor.RED : CarColor.GREEN)
                .setOnClickListener(() -> run(open ? GarageController.Command.CLOSE : GarageController.Command.OPEN))
                .build();
        ActionStrip strip = new ActionStrip.Builder()
                .addAction(new Action.Builder()
                        .setTitle("Refresh")
                        .setOnClickListener(() -> run(GarageController.Command.REFRESH))
                        .build())
                .build();
        return new MessageTemplate.Builder(message)
                .setTitle(controller.settings().getDoorName())
                .setHeaderAction(Action.APP_ICON)
                .addAction(toggle)
                .setActionStrip(strip)
                .build();
    }

    private void run(GarageController.Command command) {
        controller.run(command, (s, msg) -> main.post(() -> {
            state = s;
            message = msg;
            invalidate(); // Screen methods must be called on the main thread
        }));
    }
}
