package ru.maxcall;

import android.Manifest;
import android.database.ContentObserver;
import android.os.Handler;
import java.util.ArrayList;

abstract class DirectoryActivity extends WatchActivity {
    ArrayList<Contacts.Person> people = new ArrayList<>();
    private boolean observing, loading, dirty, visible;
    final Handler handler = new Handler();
    private final Runnable reload = this::load;
    private final ContentObserver observer = new ContentObserver(handler) {
        @Override public void onChange(boolean self) {
            handler.removeCallbacks(reload);
            handler.postDelayed(reload,120);
        }
    };
    abstract void showPeople();
    abstract void unavailable(String reason);
    void readBook() {
        if (!allowed(Manifest.permission.READ_CONTACTS))
            requestPermissions(new String[]{Manifest.permission.READ_CONTACTS},10);
        else startReading();
    }
    @Override protected void onStart() {
        super.onStart();
        visible = true;
        if (allowed(Manifest.permission.READ_CONTACTS)) startReading();
        else unavailable("Нужен доступ к контактам");
    }
    private void startReading() {
        if (!visible) return;
        if (!observing) {
            getContentResolver().registerContentObserver(android.provider.ContactsContract.AUTHORITY_URI,true,observer);
            observing = true;
        }
        load();
    }
    private void load() {
        if (!visible) return;
        if (loading) { dirty = true; return; }
        loading = true;
        work(() -> Contacts.list(getContentResolver()), result -> {
            loading = false;
            if (visible) { people = result; showPeople(); }
            if (dirty) { dirty = false; load(); }
        }, () -> { loading = false; if (visible) unavailable("Не удалось прочитать контакты"); });
    }
    @Override protected void onStop() {
        visible = false;
        if (observing) getContentResolver().unregisterContentObserver(observer);
        observing = false;
        handler.removeCallbacks(reload);
        super.onStop();
    }
    @Override public void onRequestPermissionsResult(int code,String[] names,int[] results) {
        super.onRequestPermissionsResult(code,names,results);
        if (code == 10) {
            if (allowed(Manifest.permission.READ_CONTACTS)) startReading();
            else unavailable("Нужен доступ к контактам");
        }
    }
}
