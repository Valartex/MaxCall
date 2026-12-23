package ru.maxcall;

import android.content.Intent;
import android.os.Bundle;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;

public class ContactMenuActivity extends WatchActivity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.addView(settingsButton("‹  Назад",this::finish),-1,-2);

        ListView list = new ListView(this);
        list.setAdapter(ArrayAdapter.createFromResource(this,R.array.contact_menu,R.layout.settings_menu_item));
        list.setOnItemClickListener((parent,view,position,id) -> {
            Class<?> destination = position == 0 ? FilterSettings.class : BookActivity.class;
            startActivity(new Intent(this,destination));
        });
        setCrownAction(direction -> list.smoothScrollBy(direction * dp(60),120));
        column.addView(list,-1,-1);
        setBookContent(column);
    }
}
