package app.olauncher.probewidget;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Build;
import android.widget.RemoteViews;

/**
 * Draws itself with the calls Google Calendar makes once signed in (an image set from a
 * resource and from a bitmap, backgrounds set on a text and a button, a list of rows), so the
 * emulator test can tell whether the launcher shows such a widget or Android's
 * "Couldn't add widget" instead.
 */
public class ProbeWidget extends AppWidgetProvider {

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) manager.updateAppWidget(id, build(context));
    }

    private static RemoteViews build(Context context) {
        String pkg = context.getPackageName();
        RemoteViews views = new RemoteViews(pkg, R.layout.probe_widget);

        views.setImageViewResource(R.id.probe_icon, android.R.drawable.ic_menu_today);
        views.setContentDescription(R.id.probe_icon, "Probe icon");

        Bitmap bitmap = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888);
        bitmap.eraseColor(Color.rgb(255, 152, 0));
        views.setImageViewBitmap(R.id.probe_bitmap, bitmap);
        views.setContentDescription(R.id.probe_bitmap, "Probe bitmap");

        views.setTextViewText(R.id.probe_title, "Probe OK");
        views.setTextColor(R.id.probe_title, Color.WHITE);
        views.setInt(R.id.probe_title, "setBackgroundResource", R.drawable.probe_shape);

        views.setTextViewText(R.id.probe_button, "Probe button");
        views.setInt(R.id.probe_button, "setBackgroundResource", R.drawable.probe_shape);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            RemoteViews.RemoteCollectionItems.Builder rows = new RemoteViews.RemoteCollectionItems.Builder();
            for (int i = 1; i <= 3; i++) {
                RemoteViews row = new RemoteViews(pkg, R.layout.probe_row);
                row.setTextViewText(R.id.probe_row, "Probe row " + i);
                row.setTextColor(R.id.probe_row, Color.WHITE);
                row.setInt(R.id.probe_row, "setBackgroundResource", R.drawable.probe_shape);
                rows.addItem(i, row);
            }
            views.setRemoteAdapter(R.id.probe_list, rows.setViewTypeCount(1).build());
        }
        return views;
    }
}
