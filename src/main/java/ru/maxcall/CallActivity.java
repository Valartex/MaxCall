package ru.maxcall;

import android.Manifest;
import android.app.AlertDialog;
import android.database.Cursor;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.ContactsContract.PhoneLookup;
import android.telecom.*;
import android.view.View;
import android.view.ViewStub;
import android.widget.ProgressBar;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.Objects;

public class CallActivity extends WatchActivity {
    private Card card;
    private AudioManager audio;
    private View volumePanel;
    private TextView volumeLabel;
    private ProgressBar volumeMeter;
    private int lastVolume = -1, lastMax = -1;
    private final Runnable sampleVolume = new Runnable() {
        @Override public void run() {
            refreshVolume();
            volumePanel.postDelayed(this,600);
        }
    };
    private boolean resumed;
    private String identity, title;
    private Uri photo;
    private Call visibleCall, accountCall;
    private AlertDialog accounts;
    private final Runnable changed = this::render;
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        card = new Card(this);
        audio = getSystemService(AudioManager.class);
        setVolumeControlStream(AudioManager.STREAM_VOICE_CALL);
        volumePanel = ((ViewStub)findViewById(R.id.volumeStub)).inflate();
        volumeLabel = volumePanel.findViewById(R.id.volumeLabel);
        volumeMeter = volumePanel.findViewById(R.id.volumeMeter);
        volumePanel.setVisibility(View.GONE);
        setCrownAction(direction -> {
            if (audio == null) return;
            audio.adjustStreamVolume(AudioManager.STREAM_VOICE_CALL,
                    direction < 0 ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER,0);
            refreshVolume();
        });
        card.action.setBackgroundColor(0xFFB42E3B);
        card.action.setImageResource(R.drawable.hangup);
        card.action.setOnClickListener(v -> endCall());
        card.answer.setOnClickListener(v -> {
            Call c = visibleCall;
            if (c != null && c.getState()==Call.STATE_RINGING) c.answer(VideoProfile.STATE_AUDIO_ONLY);
        });
    }
    private void endCall() {
        Call c = visibleCall;
        if (c == null) return;
        int state = c.getState();
        if (state == Call.STATE_RINGING) c.reject(false,null);
        else if (state != Call.STATE_DISCONNECTED && state != Call.STATE_DISCONNECTING) c.disconnect();
    }
    @Override public void onBackPressed() {
        if (visibleCall == null) super.onBackPressed();
        else endCall();
    }
    @Override protected void onStart() { super.onStart(); PhoneService.listener=changed; render(); }
    @Override protected void onResume() { super.onResume(); resumed=true; render(); }
    @Override protected void onPause() { resumed=false; volumeControls(false); super.onPause(); }
    private void volumeControls(boolean active) {
        if (active == (volumePanel.getVisibility() == View.VISIBLE)) return;
        volumePanel.setVisibility(active ? View.VISIBLE : View.GONE);
        if (active) {
            // С фокусом на шкале первый шаг DPAD после касания тоже меняет громкость.
            volumePanel.setFocusableInTouchMode(true);
            volumePanel.requestFocus();
            sampleVolume.run();
        } else volumePanel.removeCallbacks(sampleVolume);
    }
    private void refreshVolume() {
        if (audio == null) return;
        int stream = AudioManager.STREAM_VOICE_CALL;
        int current = audio.getStreamVolume(stream);
        int max = audio.getStreamMaxVolume(stream);
        if (lastVolume == current && lastMax == max) return;
        lastVolume = current;
        lastMax = max;
        volumeMeter.setMax(max);
        volumeMeter.setProgress(current);
        volumeLabel.setText(getString(R.string.call_volume,current,max));
    }
    @Override boolean acceptsCrown() {
        return resumed && visibleCall != null && visibleCall.getState()==Call.STATE_ACTIVE;
    }
    @Override protected void onStop() {
        if (PhoneService.listener==changed) PhoneService.listener=null;
        super.onStop();
    }
    private void render() {
        Call c = PhoneService.current();
        if (c == null) { volumeControls(false); finishAndRemoveTask(); return; }
        int state = c.getState();
        volumeControls(resumed && state==Call.STATE_ACTIVE);
        Call.Details details = c.getDetails();
        Uri handle = details.getHandle();
        boolean disclosed = details.getHandlePresentation()==TelecomManager.PRESENTATION_ALLOWED && handle!=null;
        String number = disclosed ? handle.getSchemeSpecificPart() : "";
        if (visibleCall != c || !Objects.equals(identity,number)) {
            visibleCall=c;
            identity=number;
            title=number.isEmpty() ? "Неизвестный номер" : number;
            photo=null;
            if (!number.isEmpty() && allowed(Manifest.permission.READ_CONTACTS)) {
                work(() -> {
                    Uri uri = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI,Uri.encode(number));
                    try (Cursor cursor = getContentResolver().query(uri,new String[]{"display_name","photo_uri"},null,null,null)) {
                        return cursor!=null && cursor.moveToFirst() ? new String[]{cursor.getString(0),cursor.getString(1)} : null;
                    }
                }, data -> {
                    if (visibleCall==c && Objects.equals(identity,number) && data!=null) {
                        if (data[0]!=null) title=data[0];
                        photo=data[1]==null ? null : Uri.parse(data[1]);
                        render();
                    }
                }, () -> {});
            }
        }
        String status;
        switch (state) {
            case Call.STATE_RINGING: status="Входящий звонок"; break;
            case Call.STATE_ACTIVE: status="Разговор"; break;
            case Call.STATE_HOLDING: status="На удержании"; break;
            case Call.STATE_DISCONNECTING: status="Завершение"; break;
            case Call.STATE_SELECT_PHONE_ACCOUNT: status="Выберите SIM"; break;
            default: status="Набор номера";
        }
        card.show(title,status,photo);
        card.answer.setVisibility(state==Call.STATE_RINGING ? View.VISIBLE : View.GONE);
        card.action.setContentDescription(state==Call.STATE_RINGING ? "Отклонить" : "Завершить вызов");
        card.action.setEnabled(state!=Call.STATE_DISCONNECTING);
        if (state==Call.STATE_SELECT_PHONE_ACCOUNT) selectAccount(c);
        else if (accounts!=null) { accounts.dismiss(); accounts=null; accountCall=null; }
    }
    private void selectAccount(Call c) {
        if (accountCall==c || c.getDetails().getIntentExtras()==null) return;
        ArrayList<PhoneAccountHandle> choices = c.getDetails().getIntentExtras()
                .getParcelableArrayList(Call.AVAILABLE_PHONE_ACCOUNTS);
        if (choices==null || choices.isEmpty()) return;
        if (accounts!=null) accounts.dismiss();
        accountCall=c;
        String[] labels = new String[choices.size()];
        for (int i=0;i<labels.length;i++) {
            labels[i]="SIM " + (i+1);
            try {
                PhoneAccount info=getSystemService(TelecomManager.class).getPhoneAccount(choices.get(i));
                if (info!=null && info.getLabel()!=null) labels[i]=info.getLabel().toString();
            } catch (SecurityException ignored) {}
        }
        accounts=new AlertDialog.Builder(this).setTitle("Выберите SIM").setItems(labels,(d,i) ->
                c.phoneAccountSelected(choices.get(i),false)).setOnCancelListener(d -> c.disconnect()).show();
    }
}
