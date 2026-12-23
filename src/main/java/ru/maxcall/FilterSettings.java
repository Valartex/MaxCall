package ru.maxcall;

import android.Manifest;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.widget.*;

public class FilterSettings extends WatchActivity {
    private Button toggle;
    private TextView status;
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll = new ScrollView(this);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(column);
        column.addView(settingsButton("‹  Назад",this::finish));
        status = new TextView(this);
        status.setTextSize(16);
        toggle = settingsButton("", () -> {
            if (CallFilter.enabled(this)) { CallFilter.enable(this,false); refresh(); }
            else enableFilter();
        });
        column.addView(toggle);
        column.addView(status);
        setBookContent(scroll);
    }
    @Override protected void onResume() { super.onResume(); refresh(); }
    private void refresh() {
        boolean on = CallFilter.enabled(this);
        status.setText(on && !CallFilter.defaultPhone(this) ? R.string.filter_needs_dialer : R.string.filter_description);
        toggle.setText(on ? "Отключить фильтр" : "Включить фильтр");
    }
    private void enableFilter() {
        if (!CallFilter.defaultPhone(this)) {
            Intent choose = CallFilter.choosePhone(this);
            if (choose != null) {
                try { startActivityForResult(choose,1); return; }
                catch (ActivityNotFoundException | SecurityException ignored) {}
            }
            message("Прошивка не предоставила выбор основного телефона");
            return;
        }
        String[] permissions = Build.VERSION.SDK_INT <= 28
                ? new String[]{Manifest.permission.READ_CONTACTS,Manifest.permission.PROCESS_OUTGOING_CALLS}
                : new String[]{Manifest.permission.READ_CONTACTS};
        for (String permission : permissions) {
            if (!allowed(permission)) { requestPermissions(permissions,2); return; }
        }
        CallFilter.enable(this,true);
        refresh();
    }
    @Override protected void onActivityResult(int code,int result,Intent data) {
        super.onActivityResult(code,result,data);
        if (code==1 && CallFilter.defaultPhone(this)) enableFilter();
        else if (code==1) message("Фильтр выключен. Требуется основной телефон Max Call");
    }
    @Override public void onRequestPermissionsResult(int code,String[] names,int[] results) {
        super.onRequestPermissionsResult(code,names,results);
        if (code!=2) return;
        if (results.length==0) return;
        for (int result : results) {
            if (result!=android.content.pm.PackageManager.PERMISSION_GRANTED) {
                message("Для фильтра нужны разрешения на контакты и звонки"); return;
            }
        }
        enableFilter();
    }
}
