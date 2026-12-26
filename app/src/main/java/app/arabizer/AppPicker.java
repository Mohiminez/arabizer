package app.arabizer;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** قائمة التطبيقات المثبتة بأيقوناتها مع بحث. */
final class AppPicker {
    private static final class App {
        String name, id;
        Drawable icon;
    }

    static void show(Activity activity, Consumer<String> chosen) {
        PackageManager manager = activity.getPackageManager();
        List<App> all = new ArrayList<>();
        for (ResolveInfo info : manager.queryIntentActivities(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            App app = new App();
            app.id = info.activityInfo.packageName;
            if (app.id.equals(activity.getPackageName())) continue;
            app.name = info.loadLabel(manager).toString();
            app.icon = info.loadIcon(manager);
            all.add(app);
        }
        all.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        List<App> visible = new ArrayList<>(all);

        BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return visible.size(); }
            @Override public Object getItem(int i) { return visible.get(i); }
            @Override public long getItemId(int i) { return i; }

            @Override
            public View getView(int i, View old, ViewGroup parent) {
                LinearLayout row = (LinearLayout) old;
                if (row == null) {
                    row = new LinearLayout(activity);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    int pad = Ui.dp(activity, 10);
                    row.setPadding(pad, pad, pad, pad);
                    ImageView icon = new ImageView(activity);
                    row.addView(icon, Ui.dp(activity, 44), Ui.dp(activity, 44));
                    TextView label = new TextView(activity);
                    label.setTextColor(Color.WHITE);
                    label.setTextSize(16);
                    label.setPadding(pad, 0, pad, 0);
                    row.addView(label);
                    Ui.applyFont(row);
                }
                ((ImageView) row.getChildAt(0)).setImageDrawable(visible.get(i).icon);
                ((TextView) row.getChildAt(1)).setText(visible.get(i).name);
                return row;
            }
        };

        Dialog dialog = new Dialog(activity, R.style.Glass);
        LinearLayout root = Ui.column(activity);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setFitsSystemWindows(true);
        EditText search = new EditText(activity);
        search.setHint("ابحث عن تطبيق أو لعبة…");
        search.setSingleLine(true);
        root.addView(search);
        ListView list = new ListView(activity);
        list.setAdapter(adapter);
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        list.setOnItemClickListener((parent, view, i, id) -> {
            dialog.dismiss();
            chosen.accept(visible.get(i).id);
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {}

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                String q = s.toString().toLowerCase(Locale.ROOT);
                visible.clear();
                for (App app : all) {
                    if (app.name.toLowerCase(Locale.ROOT).contains(q)) visible.add(app);
                }
                adapter.notifyDataSetChanged();
            }
        });
        dialog.setContentView(root);
        Ui.applyFont(root);
        Ui.glassDialog(dialog);
        dialog.show();
    }
}
