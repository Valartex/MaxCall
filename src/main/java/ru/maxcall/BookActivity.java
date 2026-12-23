package ru.maxcall;

import android.content.Intent;
import android.os.Bundle;
import android.widget.*;

public class BookActivity extends DirectoryActivity {
    private ListView list;
    private Button add;
    private TextView empty;
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        add = button("+ Добавить",this::addContact);
        add.setPadding(dp(2),0,dp(2),0);
        add.setSingleLine(true);
        add.setAutoSizeTextTypeUniformWithConfiguration(10,18,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        LinearLayout bar = new LinearLayout(this);
        bar.setBaselineAligned(false);
        Button back = button("‹",this::finish);
        back.setPadding(0,0,0,0);
        back.setTextSize(28);
        back.setContentDescription("Назад");
        bar.addView(back,dp(56),dp(64));
        bar.addView(add,new LinearLayout.LayoutParams(0,dp(64),1));
        Button settings = button("⚙",() -> startActivity(new Intent(this,FilterSettings.class)));
        settings.setPadding(0,0,0,0);
        settings.setTextSize(26);
        settings.setContentDescription("Фильтр звонков");
        bar.addView(settings,dp(56),dp(64));
        column.addView(bar,-1,-2);
        empty = new TextView(this);
        empty.setTextSize(18);
        empty.setGravity(android.view.Gravity.CENTER);
        column.addView(empty,-1,-2);
        list = new ListView(this);
        setCrownAction(direction -> list.smoothScrollBy(direction * dp(60),120));
        column.addView(list,-1,-1);
        list.setEmptyView(empty);
        list.setOnItemClickListener((parent,v,i,id) ->
                startActivity(new Intent(this,EditorActivity.class).setData(people.get(i).lookup())));
        setBookContent(column);
    }
    private void addContact() { startActivity(new Intent(this,EditorActivity.class)); }
    @Override void showPeople() {
        empty.setText("Книга пуста");
        add.setText("+ Добавить");
        add.setOnClickListener(v -> addContact());
        list.setAdapter(new ArrayAdapter<>(this,R.layout.settings_menu_item,people));
    }
    @Override void unavailable(String reason) {
        empty.setText(reason);
        add.setText("Доступ к книге");
        add.setOnClickListener(v -> readBook());
    }
}
