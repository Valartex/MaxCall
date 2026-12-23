package ru.maxcall;

import android.net.Uri;
import android.view.View;
import android.widget.*;

final class Card {
    final WatchActivity host;
    final ImageButton action, answer;
    final TextView name, status, initial;
    final ImageView photo;
    private volatile Uri requested;
    Card(WatchActivity host) {
        this.host = host;
        host.setContentView(R.layout.card);
        action = host.findViewById(R.id.action);
        answer = host.findViewById(R.id.answer);
        name = host.findViewById(R.id.name);
        status = host.findViewById(R.id.status);
        initial = host.findViewById(R.id.initial);
        photo = host.findViewById(R.id.photo);
    }
    void show(String title, String subtitle, Uri uri) {
        name.setText(title);
        status.setText(subtitle);
        status.setVisibility(subtitle.isEmpty() ? View.GONE : View.VISIBLE);
        initial.setText(title.isEmpty() ? "" : title.substring(0,title.offsetByCodePoints(0,1)));
        if (java.util.Objects.equals(requested,uri)) return;
        requested = uri;
        photo.setImageDrawable(null);
        initial.setVisibility(View.VISIBLE);
        if (uri == null) return;
        int size = Math.min(640,Math.max(160,host.getResources().getDisplayMetrics().widthPixels));
        host.work(() -> uri.equals(requested) ? Contacts.bitmap(host,uri,size) : null, bitmap -> {
            if (uri.equals(requested) && bitmap != null) {
                photo.setImageBitmap(bitmap);
                initial.setVisibility(View.GONE);
            }
        }, () -> {});
    }
    void refreshPhoto() { requested = null; photo.setImageDrawable(null); initial.setVisibility(View.VISIBLE); }
}
