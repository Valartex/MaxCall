package ru.maxcall;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.InputType;
import android.view.View;
import android.widget.*;
import java.io.*;
import java.nio.file.Files;

public class EditorActivity extends WatchActivity {
    private EditText name,number;
    private ImageView preview;
    private Button save,remove,pick;
    private FrameLayout pages;
    private ScrollView editor,confirmation;
    private Contacts.Entry entry;
    private File pendingPhoto;
    private Bundle draft;
    private boolean saving, picking, delegated;
    private Uri lookup() { return getIntent().getData(); }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        draft = state;
        pages = new FrameLayout(this);
        editor = new ScrollView(this);
        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.VERTICAL);
        fields.setFocusableInTouchMode(true);
        editor.addView(fields);
        pages.addView(editor);
        name = input(fields,"Имя",InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        number = input(fields,"Телефон",InputType.TYPE_CLASS_PHONE);
        preview = new ImageView(this);
        preview.setScaleType(ImageView.ScaleType.CENTER_CROP);
        preview.setVisibility(View.GONE);
        fields.addView(preview,-1,dp(76));
        pick = settingsButton("Фотография",this::pickPhoto);
        save = settingsButton("Сохранить",this::save);
        remove = settingsButton("Удалить",this::confirmDelete);
        fields.addView(pick);
        fields.addView(save);
        if (lookup()!=null) fields.addView(remove);
        fields.addView(settingsButton("Назад",this::finish));
        setBookContent(pages);
        enabled(false);
        if (allowed(Manifest.permission.WRITE_CONTACTS) && allowed(Manifest.permission.READ_CONTACTS)) load();
        else requestPermissions(new String[]{Manifest.permission.READ_CONTACTS,Manifest.permission.WRITE_CONTACTS},31);
    }
    private EditText input(LinearLayout parent,String hint,int type) {
        EditText field = new EditText(this);
        field.setHint(hint);
        field.setContentDescription(hint);
        field.setSingleLine(true);
        field.setInputType(type);
        field.setMinHeight(dp(60));
        field.setTextSize(20);
        parent.addView(field,-1,-2);
        return field;
    }
    private void enabled(boolean value) {
        for (View v : new View[]{name,number,pick,save,remove}) v.setEnabled(value);
    }
    private void load() {
        work(() -> Contacts.read(getContentResolver(),lookup()), result -> {
            entry = result;
            if (entry.systemEditor) {
                if (!delegated) {
                    delegated = true;
                    try { startActivity(new Intent(Intent.ACTION_EDIT,lookup())); }
                    catch (ActivityNotFoundException e) { message("Штатный редактор контактов недоступен"); }
                    finish();
                }
                return;
            }
            name.setText(draft == null ? entry.name : draft.getString("name",entry.name));
            number.setText(draft == null ? entry.number : draft.getString("number",entry.number));
            if (draft != null && draft.containsKey("photo")) pendingPhoto = new File(getCacheDir(),draft.getString("photo"));
            Uri photo = pendingPhoto == null ? entry.photo : Uri.fromFile(pendingPhoto);
            if (photo != null) work(() -> Contacts.bitmap(this,photo,320),this::displayPhoto,() -> {});
            enabled(true);
            if (draft != null && draft.getBoolean("confirmDelete") && lookup()!=null) confirmDelete();
        },() -> { message("Контакт недоступен"); finish(); });
    }
    @Override public void onRequestPermissionsResult(int code,String[] names,int[] results) {
        super.onRequestPermissionsResult(code,names,results);
        if (code == 31) {
            if (allowed(Manifest.permission.WRITE_CONTACTS) && allowed(Manifest.permission.READ_CONTACTS)) load();
            else { message("Для изменения книги разрешите доступ к контактам"); finish(); }
        }
    }
    @Override protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        if (entry != null) {
            b.putString("name",name.getText().toString());
            b.putString("number",number.getText().toString());
            b.putBoolean("confirmDelete",confirmation!=null);
            if (pendingPhoto != null) b.putString("photo",pendingPhoto.getName());
        } else if (draft != null) b.putAll(draft);
    }
    private void pickPhoto() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE);
        try { startActivityForResult(intent,32); }
        catch (ActivityNotFoundException e) {
            try { startActivityForResult(new Intent(Intent.ACTION_PICK,MediaStore.Images.Media.EXTERNAL_CONTENT_URI),32); }
            catch (ActivityNotFoundException unavailable) { message("На часах нет приложения для выбора фото"); }
        }
    }
    @Override protected void onActivityResult(int code,int result,Intent data) {
        super.onActivityResult(code,result,data);
        if (code != 32 || result != RESULT_OK || data == null || data.getData()==null) return;
        Uri uri = data.getData();
        picking = true;
        enabled(false);
        work(() -> {
            Bitmap bitmap = Contacts.bitmap(this,uri,480);
            File file = File.createTempFile("photo-",".jpg",getCacheDir());
            try (OutputStream output = new FileOutputStream(file)) {
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG,86,output)) throw new IOException();
            }
            return file;
        }, file -> {
            if (pendingPhoto != null) pendingPhoto.delete();
            pendingPhoto = file;
            picking = false;
            enabled(entry!=null);
            work(() -> Contacts.bitmap(this,Uri.fromFile(file),320),this::displayPhoto,() -> {});
        }, () -> { picking = false; enabled(entry!=null); message("Не удалось прочитать фотографию"); });
    }
    private void displayPhoto(Bitmap image) {
        preview.setImageBitmap(image);
        preview.setVisibility(View.VISIBLE);
    }
    private void save() {
        String newName = name.getText().toString().trim(), newNumber = number.getText().toString().trim();
        if (newName.isEmpty()) { name.setError("Введите имя"); name.requestFocus(); return; }
        if (newNumber.isEmpty()) { number.setError("Введите номер"); number.requestFocus(); return; }
        if (saving || picking) return;
        saving = true;
        enabled(false);
        work(() -> {
            byte[] photo = pendingPhoto == null ? null : Files.readAllBytes(pendingPhoto.toPath());
            Contacts.save(getContentResolver(),entry,newName,newNumber,photo);
            return true;
        }, ok -> finish(), () -> { saving=false; enabled(true); message("Не удалось сохранить. Откройте контакт заново"); });
    }
    private void confirmDelete() {
        if (confirmation!=null || saving) return;
        getSystemService(android.view.inputmethod.InputMethodManager.class)
                .hideSoftInputFromWindow(editor.getWindowToken(),0);
        confirmation = new ScrollView(this);
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.VERTICAL);
        TextView prompt = new TextView(this);
        prompt.setText(getString(R.string.confirm_delete,entry.name));
        prompt.setTextSize(17);
        actions.addView(prompt);
        actions.addView(settingsButton("Отмена",this::cancelDelete));
        actions.addView(settingsButton("Удалить",this::deleteContact));
        confirmation.addView(actions);
        editor.setVisibility(View.GONE);
        pages.addView(confirmation);
    }
    private void cancelDelete() {
        if (saving) return;
        pages.removeView(confirmation);
        confirmation = null;
        editor.setVisibility(View.VISIBLE);
    }
    private void deleteContact() {
        if (saving) return;
        saving = true;
        work(() -> getContentResolver().delete(lookup(),null,null), count -> {
            if (count == 0) message("Контакт уже удалён или недоступен");
            finish();
        }, () -> { saving=false; message("Не удалось удалить контакт"); });
    }
    @Override public void onBackPressed() {
        if (confirmation != null) cancelDelete();
        else super.onBackPressed();
    }
    @Override protected void onDestroy() {
        if (isFinishing() && pendingPhoto != null) pendingPhoto.delete();
        super.onDestroy();
    }
}
