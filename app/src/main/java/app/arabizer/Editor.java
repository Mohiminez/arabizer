package app.arabizer;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Color;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** محرر الترجمة: ابحث، اضغط على أي نص وعدّله، ثم أعد بناء الملف. */
final class Editor {
    static void show(Activity activity, Runnable rebuild) {
        Map<String, String> pairs = new TreeMap<>(JobService.load(JobService.lastPairs(activity)));
        if (pairs.isEmpty()) {
            Toast.makeText(activity, "عرّب تطبيق أولاً", Toast.LENGTH_SHORT).show();
            return;
        }
        List<String> visible = new ArrayList<>(pairs.keySet());

        BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return visible.size(); }
            @Override public Object getItem(int i) { return visible.get(i); }
            @Override public long getItemId(int i) { return i; }

            @Override
            public View getView(int i, View old, ViewGroup parent) {
                LinearLayout row = (LinearLayout) old;
                if (row == null) {
                    row = Ui.column(activity);
                    int pad = Ui.dp(activity, 12);
                    row.setPadding(pad, pad, pad, pad);
                    Ui.text(row, "", 13, Ui.MUTED);
                    Ui.text(row, "", 17, Color.WHITE);
                    Ui.applyFont(row);
                }
                ((TextView) row.getChildAt(0)).setText(visible.get(i));
                ((TextView) row.getChildAt(1)).setText(pairs.get(visible.get(i)));
                return row;
            }
        };

        Dialog dialog = new Dialog(activity, R.style.Glass);
        LinearLayout root = Ui.column(activity);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setFitsSystemWindows(true);
        int pad = Ui.dp(activity, 12);
        root.setPadding(pad, pad, pad, pad);
        Ui.title(root, "محرر الترجمة (" + pairs.size() + " نص)");
        EditText search = new EditText(activity);
        search.setHint("ابحث بالأصل أو بالعربي…");
        search.setSingleLine(true);
        Ui.add(root, search, 8);
        ListView list = new ListView(activity);
        list.setAdapter(adapter);
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        Ui.button(root, "🔁 أعد بناء الملف بالتعديلات", true, () -> {
            dialog.dismiss();
            rebuild.run();
        });

        list.setOnItemClickListener((parent, view, i, id) -> {
            String source = visible.get(i);
            EditText input = new EditText(activity);
            input.setText(pairs.get(source));
            AlertDialog edit = new AlertDialog.Builder(activity)
                    .setTitle(source)
                    .setView(input)
                    .setPositiveButton("حفظ", null)
                    .setNegativeButton("إلغاء", null)
                    .show();
            edit.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String arabic = input.getText().toString();
                if (!Text.sameTokens(source, arabic)) {
                    input.setError("لا تغيّر الرموز مثل %s و {x}");
                    return;
                }
                pairs.put(source, arabic);
                store(activity, source, arabic, pairs);
                adapter.notifyDataSetChanged();
                edit.dismiss();
            });
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {}

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                String q = s.toString().toLowerCase(Locale.ROOT);
                visible.clear();
                for (Map.Entry<String, String> e : pairs.entrySet()) {
                    if (e.getKey().toLowerCase(Locale.ROOT).contains(q) || e.getValue().contains(q)) {
                        visible.add(e.getKey());
                    }
                }
                adapter.notifyDataSetChanged();
            }
        });
        dialog.setContentView(root);
        Ui.applyFont(root);
        Ui.glassDialog(dialog);
        dialog.show();
    }

    private static void store(Activity activity, String source, String arabic, Map<String, String> pairs) {
        JobService.save(JobService.lastPairs(activity), pairs);
        for (boolean ai : new boolean[]{false, true}) {
            java.io.File file = JobService.cacheFile(activity, ai);
            Map<String, String> cache = JobService.load(file);
            cache.put(source, arabic);
            JobService.save(file, cache);
        }
    }
}
