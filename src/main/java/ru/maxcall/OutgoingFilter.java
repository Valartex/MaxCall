package ru.maxcall;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

// Android 8.1 позволяет отменить исходящий SIM-вызов до передачи номера модему.
public class OutgoingFilter extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_NEW_OUTGOING_CALL.equals(intent.getAction()) || !isOrderedBroadcast()
                || !CallFilter.enabled(context) || !CallFilter.defaultPhone(context)) return;
        String number = getResultData();
        if (number == null) return;
        PendingResult pending = goAsync();
        CallFilter.check(context,Uri.fromParts("tel",number,null),true,allowed -> {
            if (!allowed) pending.setResultData(null);
            pending.finish();
        });
    }
}
