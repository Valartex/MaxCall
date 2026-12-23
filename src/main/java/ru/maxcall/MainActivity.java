package ru.maxcall;

import android.Manifest;
import android.app.AlertDialog;
import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.telecom.TelecomManager;
import android.view.*;
import android.widget.EditText;

public class MainActivity extends DirectoryActivity {
    private Card card;
    private boolean dragging;
    private int touchSlop;
    private int position;
    private String selected, pendingNumber;
    private boolean waiting, deniedRead;
    private float downX, downY;
    private TelecomManager telecom() { return getSystemService(TelecomManager.class); }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        card = new Card(this);
        setCrownAction(this::turnCard);
        touchSlop = ViewConfiguration.get(this).getScaledTouchSlop();
        selected = state == null ? getPreferences(0).getString("contact",null) : state.getString("selected");
        pendingNumber = state == null ? null : state.getString("pending");
        View surface = findViewById(R.id.contactCard);
        surface.setFocusableInTouchMode(true);
        surface.requestFocus();
        View.OnLongClickListener openMenu = v -> {
            if (canBrowse()) startActivity(new Intent(this,ContactMenuActivity.class));
            return true;
        };
        surface.setOnLongClickListener(openMenu);
        card.action.setOnLongClickListener(openMenu);
        card.action.setVisibility(View.INVISIBLE);
        if (state == null) {
            if (Intent.ACTION_DIAL.equals(getIntent().getAction())) {
                Uri data = getIntent().getData();
                dialDialog(data == null ? "" : data.getSchemeSpecificPart());
            } else if (!allowed(Manifest.permission.READ_CONTACTS)) readBook();
        }
    }
    @Override protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putString("selected",selected);
        b.putString("pending",pendingNumber);
    }
    @Override protected void onResume() {
        super.onResume();
        if (PhoneService.current() != null) startActivity(new Intent(this,CallActivity.class));
    }
    private boolean canBrowse() {
        return !deniedRead && !waiting
                && pendingNumber == null && PhoneService.current() == null;
    }
    private void turnCard(int direction) {
        if (!canBrowse() || people.size() < 2) return;
        position = Math.floorMod(position + direction,people.size());
        draw();
    }
    @Override void unavailable(String reason) {
        deniedRead = true;
        card.show(reason,"",null);
        card.action.setVisibility(View.VISIBLE);
        card.action.setImageResource(R.drawable.book);
        card.action.setContentDescription("Разрешить доступ к контактам");
        card.action.setOnClickListener(v -> readBook());
    }
    @Override void showPeople() {
        deniedRead = false;
        position = Math.min(position,Math.max(0,people.size()-1));
        for (int i=0;i<people.size();i++) if (people.get(i).key.equals(selected)) { position=i; break; }
        card.refreshPhoto();
        draw();
    }
    private void draw() {
        card.action.setVisibility(View.VISIBLE);
        if (people.isEmpty()) {
            card.show("Добавить контакт","",null);
            card.initial.setText("");
            card.action.setAlpha(1f);
            card.action.setImageResource(R.drawable.book);
            card.action.setEnabled(true);
            card.action.setContentDescription("Добавить контакт");
            card.action.setOnClickListener(v -> startActivity(new Intent(this,EditorActivity.class)));
            return;
        }
        Contacts.Person p = people.get(position);
        selected = p.key;
        getPreferences(0).edit().putString("contact",selected).apply();
        card.show(p.name, p.number.isEmpty() ? "Нет номера" : "",p.photo);
        card.action.setImageResource(R.drawable.phone);
        card.action.setEnabled(!waiting && !p.number.isEmpty());
        card.action.setAlpha(p.number.isEmpty() ? .45f : 1f);
        card.action.setContentDescription("Позвонить: " + p.name);
        card.action.setOnClickListener(v -> begin(p.number));
    }
    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            dragging = false;
            downX = event.getX(); downY = event.getY();
        }
        float dx = event.getX()-downX, dy = event.getY()-downY;
        if (!dragging && (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP)
                && (Math.abs(dx) > touchSlop || Math.abs(dy) > touchSlop)) {
            dragging = true;
            MotionEvent cancel = MotionEvent.obtain(event);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            super.dispatchTouchEvent(cancel);
            cancel.recycle();
        }
        if (dragging) {
            if (action == MotionEvent.ACTION_UP && Math.abs(dx) > dp(32) && Math.abs(dx) > 1.4f*Math.abs(dy))
                turnCard(dx < 0 ? 1 : -1);
            return true;
        }
        return super.dispatchTouchEvent(event);
    }
    private void dialDialog(String number) {
        EditText input = new EditText(this);
        input.setSingleLine();
        input.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
        input.setText(number);
        new AlertDialog.Builder(this).setTitle("Набор номера").setView(input)
                .setPositiveButton("Вызов",(d,w) -> begin(input.getText().toString().trim()))
                .setNegativeButton("Назад",null).show();
    }
    private void begin(String number) {
        if (number.isEmpty() || waiting) return;
        if (PhoneService.current() != null) {
            startActivity(new Intent(this,CallActivity.class)); return;
        }
        pendingNumber = number;
        TelecomManager tm = telecom();
        if (tm == null) { pendingNumber = null; message("Телефония недоступна"); return; }
        if (getPackageName().equals(tm.getDefaultDialerPackage())) { permissionToCall(); return; }
        Intent choose = CallFilter.choosePhone(this);
        if (choose == null) { fallback(); return; }
        try { startActivityForResult(choose,21); }
        catch (ActivityNotFoundException | SecurityException ex) { fallback(); }
    }
    @Override protected void onActivityResult(int code,int result,Intent data) {
        super.onActivityResult(code,result,data);
        if (code == 21 && pendingNumber != null) {
            if (getPackageName().equals(telecom().getDefaultDialerPackage())) permissionToCall();
            else fallback();
        }
    }
    private void fallback() {
        new AlertDialog.Builder(this).setMessage("Отбоем будет управлять штатный телефон. Позвонить через него?")
                .setPositiveButton("Позвонить",(d,w) -> permissionToCall())
                .setNegativeButton("Отмена",(d,w) -> pendingNumber=null)
                .setOnCancelListener(d -> pendingNumber=null).show();
    }
    private void permissionToCall() {
        if (allowed(Manifest.permission.CALL_PHONE)) place();
        else requestPermissions(new String[]{Manifest.permission.CALL_PHONE},22);
    }
    @Override public void onRequestPermissionsResult(int code,String[] names,int[] results) {
        super.onRequestPermissionsResult(code,names,results);
        if (code == 22) {
            if (allowed(Manifest.permission.CALL_PHONE)) place();
            else { pendingNumber=null; message("Для звонка разрешите телефонные вызовы"); }
        }
    }
    private void place() {
        if (pendingNumber == null) return;
        if (checkSelfPermission(Manifest.permission.CALL_PHONE) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            pendingNumber = null;
            message("Для звонка разрешите телефонные вызовы");
            return;
        }
        Uri uri = Uri.fromParts("tel",pendingNumber,null);
        pendingNumber = null;
        waiting = true;
        card.action.setEnabled(false);
        CallFilter.check(this,uri,true,allowed -> {
            if (isFinishing() || isDestroyed()) return;
            if (allowed) { placeApproved(uri); return; }
            waiting = false;
            if (!deniedRead) draw();
            message("Вызов заблокирован: номер не подтверждён в контактах");
        });
    }
    private void placeApproved(Uri uri) {
        try {
            telecom().placeCall(uri,new Bundle());
            handler.postDelayed(() -> {
                waiting = false;
                if (!isDestroyed() && !deniedRead) draw();
            },2500);
        } catch (SecurityException e) {
            waiting = false;
            if (!deniedRead) draw();
            message("Для звонка разрешите телефонные вызовы");
        } catch (RuntimeException e) {
            waiting = false;
            if (!deniedRead) draw();
            message("Не удалось начать звонок");
        }
    }
}
