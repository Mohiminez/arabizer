package app.arabizer;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.TileService;

/** زر بالإعدادات السريعة يشغّل الترجمة فوق الشاشة. */
public class OverlayTile extends TileService {
    @SuppressWarnings("deprecation")
    @Override
    public void onClick() {
        Intent intent = new Intent(this, MainActivity.class)
                .setAction(MainActivity.ACTION_OVERLAY)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 2, intent,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        } else {
            startActivityAndCollapse(intent);
        }
    }
}
