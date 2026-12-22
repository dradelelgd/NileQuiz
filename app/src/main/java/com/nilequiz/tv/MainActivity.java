package com.nilequiz.tv;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** مسابقة العيلة — NileQuiz v2 (1,236 سؤال في 13 فئة). كل لاعب بدوره بالجيم باد، والنقط بتتجمع. */
public class MainActivity extends Activity {

    static final String VERSION = "2";
    static final int[] COLORS = {0xFFE5A00D, 0xFF4FC3F7, 0xFF81C784, 0xFFF06292};
    static final String[] CATS = {"دين", "تاريخ", "جغرافيا", "علوم", "رياضة", "معلومات عامة", "مصر",
            "لغة عربية", "جسم الإنسان", "حساب وألغاز", "فن وثقافة", "تكنولوجيا", "إنجليزي"};
    static final String[] LEVELS = {"مختلط", "سهل", "متوسط", "صعب"};
    static final int CATS_PER_ROW = 5;
    static final int[] ROUNDS = {3, 5, 7, 10};
    static final int SECONDS = 20;

    static final class Q { String cat, q, right; List<String> opts; int level; }

    final Handler h = new Handler(Looper.getMainLooper());
    SharedPreferences prefs;
    FrameLayout root;
    final List<Q> bank = new ArrayList<>();
    ToneGenerator tone;

    // setup
    int players = 2, level = 0, roundsIdx = 1;
    final boolean[] catOn = new boolean[CATS.length];
    final java.util.Set<String> seen = new java.util.HashSet<>();   // questions already asked, so they don't repeat
    final String[] names = new String[4];
    // game
    final int[] score = new int[4];
    final List<Q> deck = new ArrayList<>();
    int turn, total, current;
    long turnStart;
    boolean answered;
    View timerBar;
    Runnable tick;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        prefs = getSharedPreferences("quiz", MODE_PRIVATE);
        for (int i = 0; i < 4; i++) names[i] = prefs.getString("name" + i, "لاعب " + (i + 1));
        players = prefs.getInt("players", 2);
        level = prefs.getInt("level", 0) % LEVELS.length;
        roundsIdx = prefs.getInt("rounds", 1) % ROUNDS.length;
        for (int i = 0; i < CATS.length; i++) catOn[i] = prefs.getBoolean("cat" + i, true);
        seen.addAll(prefs.getStringSet("seen", new java.util.HashSet<>()));
        try { tone = new ToneGenerator(AudioManager.STREAM_MUSIC, 70); } catch (Exception ignored) { }
        loadBank();
        root = new FrameLayout(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF1B1D3A, 0xFF0E0F1C});
        root.setBackground(bg);
        setContentView(root);
        showSetup();
    }

    void loadBank() {
        try (InputStream in = getAssets().open("questions.json")) {
            byte[] buf = new byte[in.available()];
            int n = 0, r;
            while (n < buf.length && (r = in.read(buf, n, buf.length - n)) > 0) n += r;
            JSONArray a = new JSONArray(new String(buf, 0, n, StandardCharsets.UTF_8));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Q q = new Q();
                q.cat = o.getString("c"); q.q = o.getString("q"); q.level = o.optInt("l", 1);
                JSONArray ans = o.getJSONArray("a");
                q.right = ans.getString(0);
                q.opts = new ArrayList<>();
                for (int k = 0; k < ans.length(); k++) q.opts.add(ans.getString(k));
                bank.add(q);
            }
        } catch (Exception ignored) { }
    }

    // ---------------- helpers ----------------
    int dp(float v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics())); }

    TextView tv(float sp, boolean bold, int color) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL));
        return t;
    }

    GradientDrawable round(int color, int stroke, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(14));
        g.setColor(color);
        if (stroke > 0) g.setStroke(stroke, strokeColor);
        return g;
    }

    /** button with a clear white frame when focused */
    TextView button(String label, float sp, int baseColor, View.OnClickListener l) {
        TextView b = tv(sp, true, Color.WHITE);
        b.setText(label);
        b.setGravity(Gravity.CENTER);
        b.setFocusable(true);
        b.setClickable(true);
        b.setPadding(dp(20), dp(12), dp(20), dp(12));
        StateListDrawable sl = new StateListDrawable();
        sl.addState(new int[]{android.R.attr.state_focused}, round(lighten(baseColor), dp(4), Color.WHITE));
        sl.addState(new int[]{}, round(baseColor, 0, 0));
        b.setBackground(sl);
        b.setOnClickListener(l);
        b.setOnFocusChangeListener((v, f) -> v.animate().scaleX(f ? 1.05f : 1f).scaleY(f ? 1.05f : 1f).setDuration(120).start());
        return b;
    }

    static int lighten(int c) {
        int r = Math.min(255, Color.red(c) + 30), g = Math.min(255, Color.green(c) + 30), b = Math.min(255, Color.blue(c) + 30);
        return Color.rgb(r, g, b);
    }

    void beep(boolean good) {
        if (tone == null) return;
        try { tone.startTone(good ? ToneGenerator.TONE_PROP_ACK : ToneGenerator.TONE_PROP_NACK, good ? 250 : 400); } catch (Exception ignored) { }
    }

    LinearLayout page() {
        h.removeCallbacksAndMessages(null);
        root.removeAllViews();
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setPadding(dp(48), dp(28), dp(48), dp(28));
        sv.addView(col, new ScrollView.LayoutParams(-1, -2));
        root.addView(sv, new FrameLayout.LayoutParams(-1, -1));
        return col;
    }

    LinearLayout hrow(LinearLayout parent) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(10);
        parent.addView(r, lp);
        return r;
    }

    void add(LinearLayout r, View v, float weight) {
        LinearLayout.LayoutParams lp = weight > 0 ? new LinearLayout.LayoutParams(0, -2, weight) : new LinearLayout.LayoutParams(-2, -2);
        lp.setMargins(dp(6), dp(4), dp(6), dp(4));
        r.addView(v, lp);
    }

    // ---------------- setup ----------------
    void showSetup() {
        LinearLayout col = page();
        TextView t = tv(40, true, Color.WHITE);
        t.setText("🏆 مسابقة العيلة");
        col.addView(t);
        TextView s = tv(14, false, 0xFFAAB0D0);
        s.setText("الإصدار " + VERSION + " · كل واحد بدوره · " + bank.size() + " سؤال");
        col.addView(s);

        TextView lp = tv(18, true, Color.WHITE);
        lp.setText("عدد اللاعبين");
        lp.setPadding(0, dp(18), 0, 0);
        col.addView(lp);
        LinearLayout pr = hrow(col);
        for (int n = 2; n <= 4; n++) {
            final int fn = n;
            add(pr, button(n + (n == players ? "  ✓" : ""), 20, n == players ? 0xFF3949AB : 0xFF2A2D52, v -> { players = fn; saveNames(); showSetup(); }), 1);
        }

        TextView ln = tv(18, true, Color.WHITE);
        ln.setText("الأسامي (دوس OK على الاسم عشان تغيّره)");
        ln.setPadding(0, dp(14), 0, 0);
        col.addView(ln);
        LinearLayout nr = hrow(col);
        for (int i = 0; i < players; i++) {
            final int fi = i;
            EditText e = new EditText(this);
            e.setText(names[i]);
            e.setSingleLine(true);
            e.setTextColor(Color.WHITE);
            e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
            e.setGravity(Gravity.CENTER);
            e.setInputType(InputType.TYPE_CLASS_TEXT);
            e.setImeOptions(EditorInfo.IME_ACTION_DONE);
            StateListDrawable sl = new StateListDrawable();
            sl.addState(new int[]{android.R.attr.state_focused}, round(0xFF2A2D52, dp(4), Color.WHITE));
            sl.addState(new int[]{}, round(0xFF2A2D52, dp(3), COLORS[i]));
            e.setBackground(sl);
            e.setPadding(dp(10), dp(10), dp(10), dp(10));
            e.setOnFocusChangeListener((v, f) -> { if (!f) { names[fi] = e.getText().toString().trim().isEmpty() ? "لاعب " + (fi + 1) : e.getText().toString().trim(); saveNames(); } });
            add(nr, e, 1);
        }

        TextView lc = tv(18, true, Color.WHITE);
        lc.setText("الأسئلة");
        lc.setPadding(0, dp(14), 0, 0);
        col.addView(lc);
        LinearLayout cr = null;
        for (int i = 0; i < CATS.length; i++) {
            final int fi = i;
            if (i % CATS_PER_ROW == 0) cr = hrow(col);
            add(cr, button((catOn[i] ? "✓ " : "") + CATS[i], 16, catOn[i] ? 0xFF00897B : 0xFF2A2D52, v -> {
                catOn[fi] = !catOn[fi];
                boolean any = false; for (boolean c : catOn) any |= c;
                if (!any) catOn[fi] = true;
                saveNames(); showSetup(); focusText("✓ " + CATS[fi], CATS[fi]);
            }), 1);
        }

        LinearLayout or = hrow(col);
        add(or, button("المستوى: " + LEVELS[level], 16, 0xFF2A2D52, v -> { level = (level + 1) % LEVELS.length; saveNames(); showSetup(); focusText("المستوى: " + LEVELS[level], null); }), 1);
        add(or, button("أسئلة لكل لاعب: " + ROUNDS[roundsIdx], 16, 0xFF2A2D52, v -> { roundsIdx = (roundsIdx + 1) % ROUNDS.length; saveNames(); showSetup(); focusText("أسئلة لكل لاعب: " + ROUNDS[roundsIdx], null); }), 1);

        LinearLayout go = hrow(col);
        TextView start = button("▶  يلا نبدأ", 24, 0xFFE5A00D, v -> { saveNames(); startGame(); });
        start.setTextColor(0xFF1C1C1E);
        add(go, start, 0);
        start.requestFocus();
    }

    void focusText(String a, String b) {
        h.post(() -> {
            ArrayList<View> out = new ArrayList<>();
            root.findViewsWithText(out, a, View.FIND_VIEWS_WITH_TEXT);
            if (out.isEmpty() && b != null) root.findViewsWithText(out, b, View.FIND_VIEWS_WITH_TEXT);
            if (!out.isEmpty()) out.get(0).requestFocus();
        });
    }

    void saveNames() {
        View f = getCurrentFocus();
        if (f instanceof EditText) f.clearFocus();
        SharedPreferences.Editor e = prefs.edit().putInt("players", players).putInt("level", level).putInt("rounds", roundsIdx);
        for (int i = 0; i < 4; i++) e.putString("name" + i, names[i]);
        for (int i = 0; i < CATS.length; i++) e.putBoolean("cat" + i, catOn[i]);
        e.apply();
    }

    // ---------------- game ----------------
    void startGame() {
        deck.clear();
        for (Q q : bank) {
            int ci = -1;
            for (int i = 0; i < CATS.length; i++) if (CATS[i].equals(q.cat)) ci = i;
            if (ci < 0 || !catOn[ci]) continue;
            if (level > 0 && q.level != level) continue;
            deck.add(q);
        }
        Collections.shuffle(deck);
        int want = ROUNDS[roundsIdx] * players;
        // unseen questions first; once too few are left, start that pool over
        List<Q> fresh = new ArrayList<>();
        for (Q q : deck) if (!seen.contains(q.q)) fresh.add(q);
        if (fresh.size() < want) {
            for (Q q : deck) seen.remove(q.q);
            fresh = new ArrayList<>(deck);
        }
        deck.clear();
        deck.addAll(fresh);
        total = Math.min(deck.size(), want);
        total -= total % players;               // everyone gets the same number of questions
        if (total == 0) { showSetup(); return; }
        for (int i = 0; i < 4; i++) score[i] = 0;
        current = 0;
        showQuestion();
    }

    void showQuestion() {
        if (current >= total) { showResults(); return; }
        turn = current % players;
        final Q q = deck.get(current);
        answered = false;
        LinearLayout col = page();

        // scores bar
        LinearLayout sb = hrow(col);
        for (int i = 0; i < players; i++) {
            TextView s = tv(16, i == turn, Color.WHITE);
            s.setText(names[i] + "  " + score[i]);
            s.setGravity(Gravity.CENTER);
            s.setPadding(dp(12), dp(6), dp(12), dp(6));
            s.setBackground(round(i == turn ? COLORS[i] : 0x33FFFFFF, 0, 0));
            if (i == turn) s.setTextColor(0xFF111111);
            add(sb, s, 1);
        }

        TextView who = tv(26, true, COLORS[turn]);
        who.setText("دور " + names[turn] + "  ·  سؤال " + (current / players + 1) + " من " + (total / players));
        who.setPadding(0, dp(16), 0, 0);
        col.addView(who);
        TextView cat = tv(14, false, 0xFFAAB0D0);
        cat.setText(q.cat);
        col.addView(cat);

        TextView qt = tv(32, true, Color.WHITE);
        qt.setText(q.q);
        qt.setGravity(Gravity.CENTER);
        qt.setPadding(0, dp(18), 0, dp(14));
        boolean english = q.q.matches("^[A-Za-z«\"'].*");
        qt.setTextDirection(english ? View.TEXT_DIRECTION_LTR : View.TEXT_DIRECTION_RTL);
        col.addView(qt, new LinearLayout.LayoutParams(-1, -2));

        timerBar = new View(this);
        timerBar.setBackgroundColor(COLORS[turn]);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, dp(6));
        tl.bottomMargin = dp(10);
        col.addView(timerBar, tl);

        List<String> opts = new ArrayList<>(q.opts);
        Collections.shuffle(opts);
        final List<TextView> btns = new ArrayList<>();
        LinearLayout r1 = hrow(col), r2 = hrow(col);
        for (int i = 0; i < opts.size(); i++) {
            final String o = opts.get(i);
            TextView b = button(o, 22, 0xFF2A2D52, null);
            b.setOnClickListener(v -> answer(q, o, btns));
            b.setMinHeight(dp(72));
            btns.add(b);
            add(i < 2 ? r1 : r2, b, 1);
        }
        btns.get(0).requestFocus();

        turnStart = System.currentTimeMillis();
        tick = new Runnable() {
            @Override public void run() {
                if (answered) return;
                long left = SECONDS * 1000L - (System.currentTimeMillis() - turnStart);
                if (left <= 0) { answer(q, null, btns); return; }
                timerBar.setScaleX(left / (SECONDS * 1000f));
                timerBar.setPivotX(0);
                h.postDelayed(this, 100);
            }
        };
        h.post(tick);
    }

    void answer(Q q, String chosen, List<TextView> btns) {
        if (answered) return;
        answered = true;
        boolean ok = q.right.equals(chosen);
        seen.add(q.q);
        prefs.edit().putStringSet("seen", new java.util.HashSet<>(seen)).apply();
        long used = System.currentTimeMillis() - turnStart;
        int fast = (int) Math.max(0, (SECONDS * 1000L - used) / 2000);   // 0..10 for answering quickly
        int pts = ok ? 10 * Math.max(1, Math.min(3, q.level)) + fast : 0;   // easy 10 · medium 20 · hard 30
        score[turn] += pts;
        beep(ok);
        for (TextView b : btns) {
            String t = b.getText().toString();
            b.setFocusable(false);
            if (t.equals(q.right)) b.setBackground(round(0xFF2E7D32, dp(4), Color.WHITE));
            else if (t.equals(chosen)) b.setBackground(round(0xFFC62828, 0, 0));
            else b.setAlpha(0.45f);
        }
        TextView res = tv(26, true, ok ? 0xFF81C784 : 0xFFEF9A9A);
        res.setText(ok ? "✓ صح! +" + pts + " " + (fast >= 8 ? "⚡" : "") : (chosen == null ? "⏰ الوقت خلص" : "✗ الإجابة الصح متلوّنة بالأخضر"));
        res.setGravity(Gravity.CENTER);
        res.setPadding(0, dp(14), 0, 0);
        ((LinearLayout) ((ScrollView) root.getChildAt(0)).getChildAt(0)).addView(res);
        current++;
        h.postDelayed(this::showQuestion, ok ? 2200 : 3200);
    }

    void showResults() {
        LinearLayout col = page();
        TextView t = tv(40, true, Color.WHITE);
        t.setText("🏁 النتيجة");
        col.addView(t);
        Integer[] order = new Integer[players];
        for (int i = 0; i < players; i++) order[i] = i;
        java.util.Arrays.sort(order, (a, b) -> score[b] - score[a]);
        String[] medal = {"🏆", "🥈", "🥉", "🎖"};
        for (int k = 0; k < players; k++) {
            int i = order[k];
            boolean tie = k > 0 && score[i] == score[order[k - 1]];
            TextView r = tv(k == 0 ? 30 : 24, k == 0, Color.WHITE);
            r.setText(medal[tie ? Math.max(0, k - 1) : k] + "  " + names[i] + "   " + score[i] + " نقطة");
            r.setGravity(Gravity.CENTER);
            r.setPadding(dp(20), dp(12), dp(20), dp(12));
            r.setBackground(round(k == 0 ? 0x55E5A00D : 0x22FFFFFF, dp(3), COLORS[i]));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(520), -2);
            lp.topMargin = dp(12);
            col.addView(r, lp);
        }
        if (players > 1 && score[order[0]] == score[order[1]]) {
            TextView tie = tv(18, false, 0xFFE5C07B);
            tie.setText("تعادل على المركز الأول! 🤝");
            tie.setPadding(0, dp(10), 0, 0);
            col.addView(tie);
        }
        beep(true);
        LinearLayout r = hrow(col);
        TextView again = button("🔁 العب تاني", 20, 0xFFE5A00D, v -> startGame());
        again.setTextColor(0xFF1C1C1E);
        add(r, again, 0);
        add(r, button("⚙ غيّر الإعدادات", 20, 0xFF2A2D52, v -> showSetup()), 0);
        again.requestFocus();
    }

    @Override
    public void onBackPressed() {
        // during a game, Back goes to the setup screen instead of closing the app
        if (total > 0 && current < total) { total = 0; showSetup(); return; }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (tone != null) tone.release();
        super.onDestroy();
    }
}
