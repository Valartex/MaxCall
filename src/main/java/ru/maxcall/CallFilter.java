package ru.maxcall;

import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;
import android.provider.ContactsContract.PhoneLookup;
import android.telecom.TelecomManager;
import android.telephony.PhoneNumberUtils;
import android.telephony.TelephonyManager;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

final class CallFilter {
    private static final Executor lookups = Executors.newFixedThreadPool(2);
    private static final Handler main = new Handler(Looper.getMainLooper());

    static boolean enabled(Context c) {
        return c.getSharedPreferences("calls",0).getBoolean("contactsOnly",false);
    }
    static void enable(Context c, boolean value) {
        c.getSharedPreferences("calls",0).edit().putBoolean("contactsOnly",value).apply();
    }
    static boolean defaultPhone(Context c) {
        TelecomManager manager = c.getSystemService(TelecomManager.class);
        return manager != null && c.getPackageName().equals(manager.getDefaultDialerPackage());
    }
    static Intent choosePhone(Context c) {
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            android.app.role.RoleManager roles = c.getSystemService(android.app.role.RoleManager.class);
            return roles != null && roles.isRoleAvailable(android.app.role.RoleManager.ROLE_DIALER)
                    ? roles.createRequestRoleIntent(android.app.role.RoleManager.ROLE_DIALER) : null;
        }
        return new Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER)
                .putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME,c.getPackageName());
    }
    // Вызывается в главном потоке. Отвечаем вовремя, даже если провайдер книги завис.
    static void check(Context context, Uri handle, boolean outgoing, Consumer<Boolean> reply) {
        if (!enabled(context)) { reply.accept(true); return; }
        Context app = context.getApplicationContext();
        String number = handle != null && "tel".equals(handle.getScheme()) ? handle.getSchemeSpecificPart() : null;
        if (number == null || number.trim().isEmpty()) { reply.accept(false); return; }
        if (outgoing && PhoneNumberUtils.isLocalEmergencyNumber(app,number)) { reply.accept(true); return; }
        CancellationSignal cancel = new CancellationSignal();
        Runnable timeout = () -> { cancel.cancel(); reply.accept(!enabled(app)); };
        main.postDelayed(timeout,2000);
        lookups.execute(() -> {
            if (cancel.isCanceled()) return;
            boolean found = false;
            Uri query = Uri.withAppendedPath(PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number));
            try (Cursor rows = app.getContentResolver().query(query,new String[]{PhoneLookup.NUMBER,PhoneLookup.NORMALIZED_NUMBER},null,null,null,cancel)) {
                TelephonyManager phone = app.getSystemService(TelephonyManager.class);
                String country = phone == null ? "" : phone.getNetworkCountryIso();
                if (phone != null && (country == null || country.isEmpty())) country = phone.getSimCountryIso();
                if (country == null || country.isEmpty()) country = Locale.getDefault().getCountry();
                country = country.toUpperCase(Locale.ROOT);
                String dialled = PhoneNumberUtils.stripSeparators(number);
                String international = PhoneNumberUtils.formatNumberToE164(dialled,country);
                while (rows != null && rows.moveToNext()) {
                    String saved = PhoneNumberUtils.stripSeparators(rows.getString(0));
                    if (dialled.equals(saved) || dialled.equals(rows.getString(1)) || (international != null
                            && (international.equals(rows.getString(1))
                                || international.equals(PhoneNumberUtils.formatNumberToE164(saved,country))))) {
                        found = true;
                        break;
                    }
                }
            } catch (RuntimeException unavailable) {
                // Без подтверждения из книги вызов проходит только при выключенном фильтре.
            }
            boolean allowed = found;
            main.post(() -> {
                if (cancel.isCanceled()) return;
                main.removeCallbacks(timeout);
                reply.accept(allowed || !enabled(app));
            });
        });
    }
}
