package ru.maxcall;

import android.app.*;
import android.content.Intent;
import android.os.Bundle;
import android.telecom.*;
import java.util.ArrayList;

public class PhoneService extends InCallService {
    private static final ArrayList<Call> calls = new ArrayList<>();
    private final java.util.HashSet<Call> checking = new java.util.HashSet<>();
    private boolean speakerRequested;
    static Runnable listener;
    private final Call.Callback callback = new Call.Callback() {
        @Override public void onStateChanged(Call call,int state) { update(); }
        @Override public void onDetailsChanged(Call call,Call.Details details) { update(); }
    };

    static Call current() {
        Call best = null;
        for (Call call : calls) {
            if (call.getState() == Call.STATE_DISCONNECTED) continue;
            if (best == null || priority(call.getState()) < priority(best.getState())) best = call;
        }
        return best;
    }
    private static int priority(int state) {
        switch (state) {
            case Call.STATE_RINGING: return 0;
            case Call.STATE_SELECT_PHONE_ACCOUNT: return 1;
            case Call.STATE_CONNECTING:
            case Call.STATE_DIALING: return 2;
            case Call.STATE_ACTIVE: return 3;
            case Call.STATE_HOLDING: return 4;
            default: return 5;
        }
    }
    @Override public void onCallAdded(Call call) {
        super.onCallAdded(call);
        Call.Details details = call.getDetails();
        boolean incoming = call.getState() == Call.STATE_RINGING;
        boolean outgoing = android.os.Build.VERSION.SDK_INT >= 29
                && details.getCallDirection() == Call.Details.DIRECTION_OUTGOING
                && details.getHandle() != null && call.getState() != Call.STATE_ACTIVE;
        if (CallFilter.enabled(this) && (incoming || outgoing)
                && !details.hasProperty(Call.Details.PROPERTY_EMERGENCY_CALLBACK_MODE)
                && !details.hasProperty(Call.Details.PROPERTY_NETWORK_IDENTIFIED_EMERGENCY_CALL)) {
            checking.add(call);
            android.net.Uri number = incoming && details.getHandlePresentation()!=TelecomManager.PRESENTATION_ALLOWED
                    ? null : details.getHandle();
            CallFilter.check(this,number,outgoing,allowed -> {
                if (!checking.remove(call) || call.getState()==Call.STATE_DISCONNECTED) return;
                if (allowed) present(call);
                else if (call.getState()==Call.STATE_RINGING) call.reject(false,null);
                else call.disconnect();
            });
            return;
        }
        present(call);
    }
    private void present(Call call) {
        calls.add(call);
        call.registerCallback(callback);
        update();
        showScreen();
    }
    @Override public void onCallRemoved(Call call) {
        checking.remove(call);
        call.unregisterCallback(callback);
        calls.remove(call);
        update();
        super.onCallRemoved(call);
    }
    @Override public void onBringToForeground(boolean showDialpad) { if (current()!=null) showScreen(); }
    private Intent screen() {
        return new Intent(this,CallActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }
    private void showScreen() { startActivity(screen()); }
    @Override public void onCallAudioStateChanged(CallAudioState state) {
        super.onCallAudioStateChanged(state);
        selectWatchSpeaker(state);
    }
    private void selectWatchSpeaker(CallAudioState audio) {
        boolean active = false;
        for (Call call : calls) {
            if (call.getState() == Call.STATE_ACTIVE) { active = true; break; }
        }
        if (!active) { speakerRequested = false; return; }
        if (audio == null) return;
        int routes = audio.getSupportedRouteMask();
        if ((routes & (CallAudioState.ROUTE_BLUETOOTH | CallAudioState.ROUTE_WIRED_HEADSET)) != 0) {
            speakerRequested = false;
            return;
        }
        if (!speakerRequested && audio.getRoute() == CallAudioState.ROUTE_EARPIECE
                && (routes & CallAudioState.ROUTE_SPEAKER) != 0) {
            speakerRequested = true;
            setAudioRoute(CallAudioState.ROUTE_SPEAKER);
        }
    }
    private void update() {
        selectWatchSpeaker(getCallAudioState());
        if (listener != null) listener.run();
        Call call = current();
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (call == null) { manager.cancel(1); return; }
        if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) return;
        boolean incoming = call.getState() == Call.STATE_RINGING;
        boolean fullScreenNotice = incoming && android.os.Build.VERSION.SDK_INT >= 29;
        String channel = fullScreenNotice ? "incoming" : "ongoing";
        NotificationChannel settings = new NotificationChannel(channel,fullScreenNotice ? "Входящие" : "Вызовы",
                fullScreenNotice ? NotificationManager.IMPORTANCE_HIGH : NotificationManager.IMPORTANCE_LOW);
        settings.setSound(null,null);
        manager.createNotificationChannel(settings);
        PendingIntent open = PendingIntent.getActivity(this,0,screen(),PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder n = new Notification.Builder(this,channel).setSmallIcon(R.drawable.phone)
                .setContentTitle(incoming ? "Входящий звонок" : "Телефонный вызов").setCategory(Notification.CATEGORY_CALL)
                .setOnlyAlertOnce(true).setOngoing(true).setContentIntent(open);
        if (fullScreenNotice) n.setFullScreenIntent(open,true);
        manager.notify(1,n.build());
    }
    @Override public void onDestroy() {
        checking.clear();
        for (Call c : calls) c.unregisterCallback(callback);
        calls.clear();
        update();
        super.onDestroy();
    }
}
