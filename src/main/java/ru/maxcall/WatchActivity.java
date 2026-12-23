package ru.maxcall;

import android.app.*;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.view.*;
import android.widget.*;
import android.os.Bundle;
import android.os.PowerManager;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

abstract class WatchActivity extends Activity {
    private Crown crown;
    private IntConsumer crownAction;
    private boolean foreground;
    private static final long CROWN_IDLE_MS = 2000;
    private boolean holdingScreen;
    private final Runnable releaseScreen = () -> {
        if (holdingScreen) {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            holdingScreen = false;
        }
    };
    private final BroadcastReceiver screenChanges = new BroadcastReceiver() {
        @Override public void onReceive(Context context,Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) syncCrown(false);
            else syncCrown(hasWindowFocus());
        }
    };
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        crown = new Crown(this);
        IntentFilter events = new IntentFilter(Intent.ACTION_SCREEN_ON);
        events.addAction(Intent.ACTION_SCREEN_OFF);
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(screenChanges,events,RECEIVER_NOT_EXPORTED);
        else registerReceiver(screenChanges,events);
    }
    void setCrownAction(IntConsumer turn) { crownAction = turn; }
    void rotate(int direction) {
        View decor = getWindow().getDecorView();
        if (!holdingScreen) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            holdingScreen = true;
        }
        decor.removeCallbacks(releaseScreen);
        decor.postDelayed(releaseScreen,CROWN_IDLE_MS);
        if (crownAction != null && acceptsCrown()) crownAction.accept(direction);
    }
    boolean acceptsCrown() { return true; }
    private void syncCrown(boolean focus) {
        boolean active = foreground && focus && getSystemService(PowerManager.class).isInteractive();
        if (crown != null) crown.active(active);
        if (!active && holdingScreen) {
            getWindow().getDecorView().removeCallbacks(releaseScreen);
            releaseScreen.run();
        }
    }
    @Override protected void onResume() {
        super.onResume();
        foreground = true;
        syncCrown(hasWindowFocus());
    }
    @Override protected void onPause() {
        foreground = false;
        syncCrown(false);
        super.onPause();
    }
    @Override protected void onDestroy() {
        if (crown != null) {
            crown.active(false);
            unregisterReceiver(screenChanges);
        }
        super.onDestroy();
    }
    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        syncCrown(focus);
        if (focus) getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN |
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        return (crown != null && crown.key(event) && crownAction != null && acceptsCrown()) || super.dispatchKeyEvent(event);
    }
    @Override public boolean dispatchGenericMotionEvent(MotionEvent event) {
        return (crown != null && crown.motion(event) && crownAction != null && acceptsCrown()) || super.dispatchGenericMotionEvent(event);
    }
    boolean allowed(String permission) { return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED; }
    void message(String text) { Toast.makeText(this,text,Toast.LENGTH_LONG).show(); }
    <T> void work(Callable<T> job, Consumer<T> done, Runnable failure) {
        Contacts.worker.execute(() -> {
            try {
                T result = job.call();
                runOnUiThread(() -> { if (!isDestroyed() && !isFinishing()) done.accept(result); });
            } catch (Exception ex) {
                runOnUiThread(() -> { if (!isDestroyed() && !isFinishing()) failure.run(); });
            }
        });
    }
    int dp(int size) { return Math.round(getResources().getDisplayMetrics().density * size); }
    void setBookContent(View content) {
        FrameLayout viewport = new FrameLayout(this) {
            @Override protected void onMeasure(int widthSpec,int heightSpec) {
                int width = MeasureSpec.getSize(widthSpec);
                int height = MeasureSpec.getSize(heightSpec);
                int side = Math.min(width,height);
                boolean round = getResources().getConfiguration().isScreenRound() && Math.abs(width-height) < side / 10;
                int horizontal = round ? (int)Math.ceil(side * .15f) : Math.min(dp(20),side / 16);
                int vertical = round ? horizontal : Math.min(dp(16),side / 20);
                setPadding(horizontal,vertical,horizontal,vertical);
                super.onMeasure(widthSpec,heightSpec);
            }
        };
        viewport.setBackgroundResource(R.color.watch_surface);
        viewport.addView(content);
        setContentView(viewport);
    }
    Button button(String label, Runnable action) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(label);
        b.setOnClickListener(v -> action.run());
        return b;
    }
    Button settingsButton(String label, Runnable action) {
        Button b = button(label,action);
        b.setMinHeight(dp(64));
        b.setTextSize(18);
        return b;
    }
}
