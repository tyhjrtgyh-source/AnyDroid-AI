package com.anydroid.ai.plus;

import android.content.Intent;
import android.service.quicksettings.TileService;
import com.anydroid.ai.MainActivity;

public class QuickLaunchTileService extends TileService {
    @Override
    public void onClick() {
        super.onClick();
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        try {
            startActivityAndCollapse(intent);
        } catch (Throwable ignored) {
            try { startActivity(intent); } catch (Throwable ignored2) {}
        }
    }
}
