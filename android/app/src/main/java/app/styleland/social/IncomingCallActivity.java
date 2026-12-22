package app.styleland.social;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.app.NotificationManagerCompat;

import java.lang.ref.WeakReference;

/**
 * Gelen arama ekranı: telefon kilitliyken ya da ekran kapalıyken StylePushService bunu tam ekran açar. Sayfanın
 * yüklenmesi beklenmez; arayanın adı, Reddet ve Cevapla hemen görünür. Zil ve titreşim bildirimden gelir.
 * Arayan vazgeçerse / başka cihazda açılırsa close(id) ile, yanıt yoksa çalma süresi sonunda kapanır.
 */
public class IncomingCallActivity extends Activity {
    static final String EXTRA_ID = "callId";
    static final String EXTRA_NAME = "caller";
    static final String EXTRA_PATH = "path";
    static final String EXTRA_UNTIL = "until";
    private static WeakReference<IncomingCallActivity> current = new WeakReference<>(null);

    private String id;
    private String path;
    private final Handler handler = new Handler(Looper.getMainLooper());

    /** Arama bitti ya da başka yerden yanıtlandı (id null: hangisi olursa olsun). */
    static void close(String id) {
        IncomingCallActivity a = current.get();
        if (a == null || (id != null && !id.equalsIgnoreCase(a.id))) return;
        a.runOnUiThread(a::finishAndRemoveTask);
    }

    static Intent intent(Context c, String id, String name, String path, long until) {
        return new Intent(c, IncomingCallActivity.class)
            .putExtra(EXTRA_ID, id).putExtra(EXTRA_NAME, name).putExtra(EXTRA_PATH, path).putExtra(EXTRA_UNTIL, until)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        show(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        show(intent);
    }

    private void show(Intent i) {
        id = i.getStringExtra(EXTRA_ID);
        path = i.getStringExtra(EXTRA_PATH);
        long left = i.getLongExtra(EXTRA_UNTIL, 0) - System.currentTimeMillis();
        if (id == null || path == null || left <= 0) {
            finishAndRemoveTask();
            return;
        }
        current = new WeakReference<>(this);
        handler.removeCallbacksAndMessages(null);
        handler.postDelayed(this::finishAndRemoveTask, left);
        setContentView(build(i.getStringExtra(EXTRA_NAME)));
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (current.get() == this) current = new WeakReference<>(null);
        super.onDestroy();
    }

    private void answer() {
        startActivity(StylePushService.answerIntent(this, "call-" + id, path));
        finishAndRemoveTask();
    }

    private void decline() {
        sendBroadcast(new Intent(this, CallActionReceiver.class).setAction(CallActionReceiver.ACTION_DECLINE).putExtra(CallActionReceiver.EXTRA_ID, id));
        NotificationManagerCompat.from(this).cancel("call-" + id, 1);
        finishAndRemoveTask();
    }

    // ---- görünüm (tek ekran; ayrı düzen dosyası yok)

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    private View button(int color, int icon, String label, Runnable action) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        GradientDrawable round = new GradientDrawable();
        round.setShape(GradientDrawable.OVAL);
        round.setColor(color);
        ImageView b = new ImageView(this);
        b.setImageResource(icon);
        b.setImageTintList(ColorStateList.valueOf(Color.WHITE));
        b.setPadding(dp(22), dp(22), dp(22), dp(22));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x55FFFFFF), round, null));
        b.setContentDescription(label);
        b.setClickable(true);
        b.setFocusable(true);
        b.setOnClickListener(v -> action.run());
        box.addView(b, new LinearLayout.LayoutParams(dp(76), dp(76)));
        TextView t = text(label, 15, Color.WHITE, false);
        t.setPadding(0, dp(10), 0, 0);
        t.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        box.addView(t);
        return box;
    }

    private View build(String caller) {
        String name = caller == null || caller.trim().isEmpty() ? "Styleland" : caller.trim();
        Window w = getWindow();
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        // arka plan durum ve gezinme çubuğunun altına da uzanır
        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] { 0xFF3A1620, 0xFF141012 }));
        root.setPadding(dp(24), dp(96), dp(24), dp(72));

        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(0xFF6E1F2E);
        TextView avatar = text(name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase(new java.util.Locale("tr")), 44, Color.WHITE, true);
        avatar.setBackground(circle);
        avatar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        root.addView(avatar, new LinearLayout.LayoutParams(dp(112), dp(112)));
        TextView title = text(name, 30, Color.WHITE, true);
        title.setPadding(0, dp(24), 0, dp(8));
        title.setMaxLines(2);
        root.addView(title);
        root.addView(text(getString(R.string.call_incoming), 16, 0xCCFFFFFF, false));
        root.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        row.addView(button(0xFFD93025, R.drawable.ic_call_end, getString(R.string.call_decline), this::decline), half);
        row.addView(button(0xFF1E8E3E, R.drawable.ic_call, getString(R.string.call_answer), this::answer), half);
        root.addView(row, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return root;
    }
}
