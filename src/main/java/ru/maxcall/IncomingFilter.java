package ru.maxcall;

import android.telecom.Call;
import android.telecom.CallScreeningService;
import android.os.Build;

public class IncomingFilter extends CallScreeningService {
    @Override public void onScreenCall(Call.Details details) {
        if (Build.VERSION.SDK_INT >= 29 && details.getCallDirection() == Call.Details.DIRECTION_OUTGOING) return;
        if (details.hasProperty(Call.Details.PROPERTY_EMERGENCY_CALLBACK_MODE)) { respond(details,true); return; }
        CallFilter.check(this,details.getHandle(),false,allowed -> respond(details,allowed));
    }
    private void respond(Call.Details details, boolean allowed) {
        respondToCall(details,new CallResponse.Builder().setDisallowCall(!allowed).setRejectCall(!allowed)
                .setSkipNotification(!allowed).build());
    }
}
