package com.ahmed.zenallinone;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Notes: glass cards with a deterministic pastel accent per note. */
public final class NotesScreen {
    private NotesScreen() {}

    // ---- V4.2 motion state ----
    /** Set before an in-place rerender (pin/delete) so the list
     *  entrance stagger plays once per entry, not on every refresh. */
    private static boolean suppressStagger = false;
    /** Live cards by note id + their container, for pin FLIP glide. */
    private static final Map<Long, View> cardById = new HashMap<>();
    /** Pin buttons / footer badges by note id, for the V4.3 pin
     *  pop + badge settle after the reorder rebuild. */
    private static final Map<Long, View> pinBtnById = new HashMap<>();
    private static final Map<Long, View> badgeById = new HashMap<>();
    private static LinearLayout currentListBox = null;
    /** Freshly created note to pop on return to the list. */
    private static long highlightId = -1;
    private static long highlightAtMs = 0L;

    // ---- V4.3.1 pin glitch fix ----
    // the owner: tapping pin "activates, de-activates, re-activates
    // within a split second". Root cause was NOT a double data
    // toggle (one click path, no synthetic clicks): togglePin
    // flipped the data and rerendered, so the NEW card painted
    // fully pinned for a frame — then, 90ms later, the delayed
    // stamp shrank the pin to 55% and rotated it while the badge
    // faded out and back in. Painted state, vanished state,
    // painted state again = the triple flip he saw.
    // Fix, three parts: (1) one authoritative toggle per tap —
    // PinGate admits a single toggle per note per guard window
    // however the tap arrived (pin icon, menu row, double-tap
    // during the FLIP), and the new value derives from the
    // store, never a stale captured JSONObject; (2) the stamp
    // pose (small/rotated pin, hidden badge, dipped card) is
    // applied while the rebuilt card is BUILT, before its first
    // frame, so the visual state derives from the data exactly
    // once and only settles monotonically to rest; (3) the new
    // pin button stays non-clickable for the guard window.
    /** Pure once-per-window gate for pin toggles (JVM-testable). */
    static final class PinGate {
        static final long GUARD_MS = 450L;
        private final Map<Long, Long> lastById = new HashMap<>();

        /** True exactly once per id per guard window. */
        boolean tryAcquire(long id, long nowMs) {
            Long last = lastById.get(id);
            if (last != null && nowMs - last < GUARD_MS) return false;
            // Prune stale entries so the map stays tiny.
            lastById.entrySet().removeIf(
                    e -> nowMs - e.getValue() >= GUARD_MS);
            lastById.put(id, nowMs);
            return true;
        }

        boolean isGuarded(long id, long nowMs) {
            Long last = lastById.get(id);
            return last != null && nowMs - last < GUARD_MS;
        }
    }

    private static final PinGate pinGate = new PinGate();
    /** Just-toggled note whose rebuilt card must be posed (stamp
     *  start) during build; consumed by noteCard. */
    private static long pendingPinId = -1;
    private static boolean pendingPinPinned = false;
    private static long pendingPinAtMs = 0L;

    /**
     * Run {@code action} exactly once when the view's exit spring
     * settles — or via a Handler fallback if the view detaches first
     * (Motion drops end actions for detached views, which must never
     * swallow a confirmed delete).
     */
    private static void afterOut(View v, final Runnable action) {
        final boolean[] fired = {false};
        final Handler handler = new Handler(Looper.getMainLooper());
        final Runnable fire = () -> {
            if (fired[0]) return;
            fired[0] = true;
            // Post out of Motion's ticker: as a spring end action
            // this runs inside the ticker loop, and the action
            // (store delete + rerender) starts/cancels springs —
            // mutating the running list mid-iteration is the
            // V4.3.2 menu-crash class. One loop beat later is
            // invisible (the card is already faded out).
            handler.post(() -> {
                try { action.run(); } catch (Exception ignored) {}
            });
        };
        Motion.out(v, fire);
        handler.postDelayed(fire, 550L);
    }

    /** Stable accent colour for a note, derived from its title.
     *  Built per call so it follows the current theme palette. */
    static int accentFor(String title) {
        int[] palette = {Ui.TEAL, Ui.VIOLET, Ui.AMBER, Ui.PINK, Ui.BLUE, Ui.GREEN};
        int h = title == null ? 0 : title.hashCode();
        return palette[Math.floorMod(h, palette.length)];
    }

    static List<JSONObject> sortedNotes(MainActivity a) {
        List<JSONObject> list = new ArrayList<>();
        JSONArray arr = a.store.notes();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null) list.add(o);
        }
        Collections.sort(list, (x, y) -> {
            boolean xp = x.optBoolean("pinned"), yp = y.optBoolean("pinned");
            if (xp != yp) return xp ? -1 : 1;
            return Long.compare(y.optLong("edited"), x.optLong("edited"));
        });
        return list;
    }

    /** "Just now", "2h ago", "Yesterday", "12 Jan", "12 Jan 2025". */
    static String relativeTime(long millis) {
        if (millis <= 0) return "";
        long diff = System.currentTimeMillis() - millis;
        if (diff < 60_000) return SettingsScreen.t("Just now", "الآن");
        if (diff < 3_600_000) return SettingsScreen.t((diff / 60_000) + "m ago", "قبل " + (diff / 60_000) + " د");
        if (diff < 86_400_000) {
            Calendar then = Calendar.getInstance();
            then.setTimeInMillis(millis);
            Calendar now = Calendar.getInstance();
            if (then.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)
                    && then.get(Calendar.YEAR) == now.get(Calendar.YEAR)) {
                return SettingsScreen.t((diff / 3_600_000) + "h ago", "قبل " + (diff / 3_600_000) + " س");
            }
            return SettingsScreen.t("Yesterday", "أمس");
        }
        if (diff < 172_800_000) return SettingsScreen.t("Yesterday", "أمس");
        Calendar then = Calendar.getInstance();
        then.setTimeInMillis(millis);
        String pattern = then.get(Calendar.YEAR) == Calendar.getInstance().get(Calendar.YEAR)
                ? "d MMM" : "d MMM yyyy";
        return new SimpleDateFormat(pattern, Ui.dateLocale()).format(new Date(millis));
    }

    public static Runnable buildList(final MainActivity a, LinearLayout root) {
        root.setLayoutDirection(Ui.dir());
        int count = sortedNotes(a).size();
        root.addView(Ui.toolHeader(a, "notes", Ui.title(a, SettingsScreen.t("Notes", "الملاحظات"))));
        root.addView(Ui.subtitle(a, count == 0
                ? SettingsScreen.t("Everything you jot down, kept on this device.", "كل ما تدوّنه محفوظ على هذا الجهاز.")
                : Ui.count(count, "note", "notes", "ملاحظة واحدة", "ملاحظتان", "ملاحظات", "ملاحظة", "ملاحظة")
                        + SettingsScreen.t(" · kept on this device.", " · محفوظة على هذا الجهاز.")));

        Button add = Ui.button(a, SettingsScreen.t("+  New note", "+  ملاحظة جديدة"), true);
        add.setMinHeight(Ui.dp(a, 58));   // min, not fixed: grows with font
        LinearLayout.LayoutParams alp = Ui.matchWrap();
        alp.bottomMargin = Ui.dp(a, 16);
        add.setLayoutParams(alp);
        add.setTextSize(17);
        add.setOnClickListener(v -> openEditor(a, null));
        root.addView(add);
        Tour.mark(add, "notes.add");

        // Search field with a leading search icon, inside one glass pill.
        LinearLayout searchBox = Ui.row(a);
        searchBox.setBackground(Ui.controlBg(a, 16));
        searchBox.setPadding(Ui.dp(a, 14), 0, Ui.dp(a, 6), 0);
        searchBox.addView(Icons.make(a, "search", Ui.FAINT, 20));
        final EditText search = new EditText(a);
        search.setHint(SettingsScreen.t("Search notes…", "ابحث في الملاحظات…"));
        search.setHintTextColor(Ui.FAINT);
        search.setTextColor(Ui.TEXT);
        search.setTextSize(16);
        search.setBackgroundColor(Color.TRANSPARENT);
        search.setSingleLine(true);
        search.setIncludeFontPadding(false);
        search.setMinWidth(0);
        Ui.tintEditText(search);
        search.setPadding(Ui.dp(a, 10), Ui.dp(a, 14), Ui.dp(a, 8), Ui.dp(a, 14));
        searchBox.addView(search, Ui.weight(1f));
        LinearLayout.LayoutParams slp = Ui.matchWrap();
        slp.bottomMargin = Ui.dp(a, 18);
        searchBox.setLayoutParams(slp);
        root.addView(searchBox);

        final LinearLayout listBox = Ui.column(a);
        root.addView(listBox);
        // Entrance stagger once per entry; in-place rerenders
        // (pin/delete) set suppressStagger and animate their own way.
        boolean animateEntry = !suppressStagger;
        suppressStagger = false;
        fillList(a, listBox, "", animateEntry);

        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int st, int c, int af) {}
            public void onTextChanged(CharSequence s, int st, int b, int c) {
                // No stagger per keystroke — results just swap.
                fillList(a, listBox, s.toString().trim().toLowerCase(Locale.ROOT),
                        false);
            }
            public void afterTextChanged(Editable s) {}
        });
        return null;
    }

    private static void fillList(final MainActivity a, LinearLayout box,
                                 String query, boolean animateEntry) {
        box.removeAllViews();
        currentListBox = box;
        cardById.clear();
        pinBtnById.clear();
        badgeById.clear();
        final List<JSONObject> matches = new ArrayList<>();
        for (final JSONObject n : sortedNotes(a)) {
            String title = n.optString("title", SettingsScreen.t("Untitled", "بلا عنوان"));
            if (title.trim().isEmpty()) title = SettingsScreen.t("Untitled", "بلا عنوان");
            String body = n.optString("body", "");
            if (!query.isEmpty()
                    && !title.toLowerCase(Locale.ROOT).contains(query)
                    && !body.toLowerCase(Locale.ROOT).contains(query)) continue;
            matches.add(n);
        }
        Ui.inChunks(box, matches.size(), a.buildAllRows, i -> {
            JSONObject n = matches.get(i);
            String title = n.optString("title", SettingsScreen.t("Untitled", "بلا عنوان"));
            if (title.trim().isEmpty()) title = SettingsScreen.t("Untitled", "بلا عنوان");
            LinearLayout card = noteCard(a, n, title, n.optString("body", ""));
            cardById.put(n.optLong("id"), card);
            box.addView(card);
        });
        if (matches.isEmpty()) box.addView(emptyCard(a, query.isEmpty()));
        if (animateEntry) Ui.stagger(box);
        // A just-created note pops in place on top of the entrance.
        if (highlightId != -1
                && System.currentTimeMillis() - highlightAtMs < 5000L) {
            View fresh = cardById.get(highlightId);
            if (fresh != null && !Motion.reducedMotion(a)) {
                int index = box.indexOfChild(fresh);
                long delay = animateEntry
                        ? MotionLogic.staggerDelayMs(Math.max(0, index)) : 0L;
                fresh.setScaleX(0.96f);
                fresh.setScaleY(0.96f);
                Motion.to(fresh, Float.NaN, Float.NaN, Float.NaN, 1f,
                        MotionLogic.BOUNCY, delay, null);
            }
        }
        if (query.isEmpty()) highlightId = -1;
    }

    private static LinearLayout noteCard(final MainActivity a, final JSONObject n,
                                         String title, String body) {
        final boolean pinned = n.optBoolean("pinned");
        int accent = accentFor(title);
        LinearLayout card = Ui.card(a);
        if (pinned) card.setBackground(Ui.glassTint(a, 22, accent));
        card.setPadding(Ui.dp(a, 14), Ui.dp(a, 16), Ui.dp(a, 12), Ui.dp(a, 16));
        card.setClickable(true);
        card.setLongClickable(true);
        card.setContentDescription(title + SettingsScreen.t(". Long press for actions.", ". اضغط مطولًا لعرض الإجراءات."));
        card.setOnClickListener(v -> openEditor(a, n));
        // Remember the finger position so the long-press popup can
        // grow out of the touch point (pressFeedback keeps the scale).
        final float[] touch = {-1f, -1f};
        Ui.pressFeedback(card, ev -> {
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN
                    || ev.getActionMasked() == MotionEvent.ACTION_MOVE) {
                touch[0] = ev.getRawX();
                touch[1] = ev.getRawY();
            }
        });
        card.setOnLongClickListener(v -> {
            showNoteMenu(a, v, n, title, body, touch[0], touch[1]);
            return true;   // consumed: don't also open the editor
        });

        LinearLayout row = Ui.row(a);
        row.setGravity(Gravity.TOP);
        // Pastel accent strip.
        android.view.View strip = new android.view.View(a);
        strip.setBackground(Ui.shape(accent, 999, a));
        LinearLayout.LayoutParams stripLp = new LinearLayout.LayoutParams(
                Ui.dp(a, 4), LinearLayout.LayoutParams.MATCH_PARENT);
        stripLp.setMarginEnd(Ui.dp(a, 14));
        stripLp.topMargin = Ui.dp(a, 3);
        stripLp.bottomMargin = Ui.dp(a, 3);
        row.addView(strip, stripLp);

        LinearLayout mid = Ui.column(a);
        LinearLayout titleRow = Ui.row(a);
        titleRow.setGravity(Gravity.TOP);
        TextView titleTv = Ui.text(a, title, 17, Ui.TEXT, true);
        titleTv.setMaxLines(1);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleRow.addView(titleTv, Ui.weight(1f));
        LinearLayout pinBtn = pinToggle(a, n, pinned);
        pinBtnById.put(n.optLong("id"), pinBtn);
        titleRow.addView(pinBtn);
        mid.addView(titleRow);

        String preview = body.replaceAll("\\s+", " ").trim();
        if (!preview.isEmpty()) {
            TextView pv = Ui.text(a, preview, 14, Ui.MUTED, false);
            pv.setMaxLines(2);
            pv.setEllipsize(TextUtils.TruncateAt.END);
            pv.setPadding(0, Ui.dp(a, 5), Ui.dp(a, 6), 0);
            mid.addView(pv);
        }

        LinearLayout foot = Ui.row(a);
        foot.setPadding(0, Ui.dp(a, 10), 0, 0);
        android.view.View dot = new android.view.View(a);
        dot.setBackground(Ui.shape(accent, 999, a));
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(
                Ui.dp(a, 7), Ui.dp(a, 7));
        dotLp.setMarginEnd(Ui.dp(a, 7));
        foot.addView(dot, dotLp);
        String when = relativeTime(n.optLong("edited"));
        TextView whenTv = Ui.text(a, pinned ? SettingsScreen.t("Pinned · ", "مثبّتة · ") + when : when, 12,
                pinned ? Ui.AMBER : Ui.FAINT, pinned);
        Ui.singleLine(whenTv);
        badgeById.put(n.optLong("id"), whenTv);
        foot.addView(whenTv, Ui.weight(1f));
        mid.addView(foot);

        row.addView(mid, Ui.weight(1f));
        card.addView(row);

        // V4.3.1: pose the just-toggled card BEFORE its first
        // frame (see pin glitch note above). The data state is
        // already final in every colour/text above; only
        // transforms start offset and settle to rest in
        // togglePin's FLIP post — the pin never paints full,
        // vanishes, and repaints.
        if (pendingPinId == n.optLong("id", -2)) {
            boolean fresh = System.currentTimeMillis() - pendingPinAtMs
                    < 1500L;
            boolean posePinned = pendingPinPinned;
            pendingPinId = -1;   // consumed by this build, once
            if (fresh && !Motion.reducedMotion(a)) {
                card.setScaleX(0.97f);
                card.setScaleY(0.97f);
                pinBtn.setScaleX(0.68f);
                pinBtn.setScaleY(0.68f);
                pinBtn.setRotation(posePinned ? -16f : 16f);
                pinBtn.setClickable(false);
                pinBtn.postDelayed(() -> pinBtn.setClickable(true),
                        PinGate.GUARD_MS);
                whenTv.setAlpha(0f);
                whenTv.setTranslationY(Ui.dp(a, 6));
            }
        }
        return card;
    }

    /** Pin button: filled tinted circle + amber pin when pinned. */
    private static LinearLayout pinToggle(final MainActivity a, final JSONObject n,
                                          final boolean pinned) {
        LinearLayout btn = Ui.column(a);
        btn.setGravity(Gravity.CENTER);
        if (pinned) btn.setBackground(Ui.glassTint(a, 999, Ui.AMBER));
        btn.addView(Icons.make(a, "pin", pinned ? Ui.AMBER : Ui.FAINT, 19));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                Ui.dp(a, 40), Ui.dp(a, 40));
        lp.setMarginStart(Ui.dp(a, 6));
        btn.setLayoutParams(lp);
        btn.setClickable(true);
        btn.setContentDescription(pinned ? SettingsScreen.t("Unpin note", "إلغاء تثبيت الملاحظة") : SettingsScreen.t("Pin note", "تثبيت الملاحظة"));
        Ui.pressFeedback(btn);
        btn.setOnClickListener(v -> {
            Motion.tick(v);
            togglePin(a, n);
        });
        return btn;
    }

    /**
     * The single authoritative pin toggle. Every entry point
     * (pin icon, context-menu row) funnels here; PinGate admits
     * one toggle per note per guard window, and the new value
     * derives from the store row itself — a stale captured
     * JSONObject can never flip the wrong way. Returns true if
     * this call performed the toggle.
     */
    private static boolean togglePin(final MainActivity a, JSONObject n) {
        // Menu row actions run after the exit spring; never trust
        // the captured activity/note blindly (V4.3.2).
        if (a == null || n == null || a.store == null) return false;
        final long id = n.optLong("id", -1);
        if (id == -1) return false;
        long nowMs = System.currentTimeMillis();
        if (!pinGate.tryAcquire(id, nowMs)) return false;

        JSONArray arr = a.store.notes();
        if (arr == null) return false;
        JSONObject target = null;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null && o.optLong("id", -2) == id) target = o;
        }
        if (target == null) return false;   // deleted under us
        final boolean nowPinned = !target.optBoolean("pinned");
        try { target.put("pinned", nowPinned); }
        catch (JSONException ignored) {}
        a.store.saveNotes(arr);

        // FLIP: remember where every card sits before the reorder…
        final Map<Long, Integer> oldTops = new HashMap<>();
        for (Map.Entry<Long, View> e : cardById.entrySet()) {
            oldTops.put(e.getKey(), e.getValue().getTop());
        }
        // Arm the build-time stamp pose BEFORE rerendering, so the
        // rebuilt card's first frame is already the stamp start.
        pendingPinId = id;
        pendingPinPinned = nowPinned;
        pendingPinAtMs = nowMs;
        suppressStagger = true;
        a.rerender();
        // …then spring each card from its old slot to its new one
        // (transform only; layout is already final). The toggled
        // card/pin/badge were posed during build and only settle
        // to rest here — no delayed shrink, no fade-out/in, so
        // the state can never appear to flip twice.
        final LinearLayout box = currentListBox;
        if (box == null || Motion.reducedMotion(a)) return true;
        box.post(() -> {
            // Navigated away / list rebuilt again before this
            // landed: the data toggle already saved; animating
            // detached or stale cards is how FLIP goes wrong.
            if (!box.isAttachedToWindow()) return;
            for (Map.Entry<Long, View> e : cardById.entrySet()) {
                Integer oldTop = oldTops.get(e.getKey());
                final View card = e.getValue();
                if (card == null || !card.isAttachedToWindow()) continue;
                boolean isToggled = e.getKey() == id;
                int delta = oldTop == null ? 0 : oldTop - card.getTop();
                int cap = Ui.dp(a, 720);
                delta = Math.max(-cap, Math.min(cap, delta));
                if (Math.abs(delta) <= 2 && !isToggled) continue;
                card.setTranslationY(delta);
                card.setTranslationZ(Ui.dp(a, isToggled ? 12 : 4));
                Motion.to(card, Float.NaN, Float.NaN, 0f,
                        isToggled ? 1f : Float.NaN,
                        isToggled ? MotionLogic.BOUNCY
                                : MotionLogic.GENTLE, 0L,
                        () -> card.setTranslationZ(0f));
            }
            View pinBtn = pinBtnById.get(id);
            if (pinBtn != null && pinBtn.isAttachedToWindow()) {
                // Continue from the build-time pose; the pin stamps in or lifts out.
                Motion.popRotate(pinBtn, 0.68f,
                        nowPinned ? -16f : 16f);
            }
            View badge = badgeById.get(id);
            if (badge != null && badge.isAttachedToWindow()) {
                // Posed invisible at build; fades in exactly once.
                Motion.to(badge, 1f, Float.NaN, 0f, Float.NaN,
                        MotionLogic.GENTLE, 70L, null);
            }
        });
        return true;
    }

    /**
     * Long-press menu (V4.3.1): premium iOS-grade context menu —
     * lifted preview of this note over a compact glass menu on a
     * dimmed blur-look scrim (GlassDialog.contextMenu, shared
     * with Tasks). the owner on V4.3: "better but still not the one
     * in my head, I want something good and nice."
     */
    private static void showNoteMenu(final MainActivity a,
                                     final View anchor,
                                     final JSONObject n,
                                     final String title,
                                     final String body,
                                     float rawX, float rawY) {
        if (a == null || anchor == null || n == null) return;
        final String safeTitle = title == null ? "" : title;
        final String safeBody = body == null ? "" : body;
        final boolean pinned = n.optBoolean("pinned");
        int accent = accentFor(safeTitle);
        String when = relativeTime(n.optLong("edited"));
        GlassDialog.MenuPreview preview = new GlassDialog.MenuPreview(
                safeTitle, safeBody,
                pinned ? SettingsScreen.t("Pinned · ", "مثبّتة · ") + when : when,
                accent, pinned ? Ui.AMBER : Ui.FAINT);
        GlassDialog.contextMenu(a, anchor, rawX, rawY, preview,
                Arrays.asList(
                new GlassDialog.MenuItem("pin", pinned ? SettingsScreen.t("Unpin", "إلغاء التثبيت") : SettingsScreen.t("Pin", "تثبيت"),
                        Ui.AMBER, false, pinned,
                        () -> togglePin(a, n)),
                new GlassDialog.MenuItem("edit", SettingsScreen.t("Edit", "تعديل"), Ui.TEAL,
                        () -> openEditor(a, n)),
                new GlassDialog.MenuItem("share", SettingsScreen.t("Share", "مشاركة"), Ui.BLUE,
                        () -> shareNote(a, safeTitle, safeBody)),
                new GlassDialog.MenuItem("trash", SettingsScreen.t("Delete", "حذف"), Ui.RED,
                        true, false,
                        () -> GlassDialog.confirm(a,
                                SettingsScreen.t("Delete this note?", "حذف هذه الملاحظة؟"),
                                SettingsScreen.t("This can't be undone.", "لا يمكن التراجع عن هذا الإجراء."), SettingsScreen.t("Delete", "حذف"), true,
                                () -> {
                                    // Card springs out first, then
                                    // the list rebuilds quietly.
                                    anchor.setClickable(false);
                                    anchor.setLongClickable(false);
                                    afterOut(anchor, () -> {
                                        if (a.store == null) return;
                                        a.store.saveNotes(
                                                Store.removeById(
                                                        a.store.notes(),
                                                        n.optLong("id")));
                                        if ("notes".equals(
                                                a.currentTab())) {
                                            suppressStagger = true;
                                            a.rerender();
                                        }
                                    });
                                }))));
    }

    /**
     * Share from the long-press menu. Runs after the menu exit
     * spring with both popup windows already dismissed and
     * outside Motion's ticker (GlassDialog V4.3.2 fix — the
     * chooser launch itself was fine; the crash was the ticker
     * frame it used to run inside). Still guarded end-to-end:
     * live Activity context only, null-safe text, and a missing
     * share handler toasts instead of throwing
     * ActivityNotFoundException.
     */
    private static void shareNote(MainActivity a, String title,
                                  String body) {
        if (!GlassDialog.live(a)) return;
        String safeTitle = title == null ? "" : title;
        String safeBody = body == null ? "" : body.trim();
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, safeTitle);
        send.putExtra(Intent.EXTRA_TEXT,
                safeBody.isEmpty() ? safeTitle
                        : safeTitle + "\n\n" + safeBody);
        try {
            a.startActivity(Intent.createChooser(send, SettingsScreen.t("Share note", "مشاركة الملاحظة")));
        } catch (ActivityNotFoundException e) {
            a.toast(SettingsScreen.t("No app available to share", "لا يوجد تطبيق للمشاركة"));
        } catch (RuntimeException e) {
            a.toast(SettingsScreen.t("Couldn't share this note", "تعذّرت مشاركة الملاحظة"));
        }
    }

    private static LinearLayout emptyCard(final MainActivity a, boolean noNotesAtAll) {
        LinearLayout card = Ui.card(a);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(Ui.dp(a, 24), Ui.dp(a, 36), Ui.dp(a, 24), Ui.dp(a, 36));
        LinearLayout circle = Ui.column(a);
        circle.setGravity(Gravity.CENTER);
        int[] tint = Ui.toolTint("notes");
        circle.setBackground(Ui.shape(tint[1], 999, a));
        circle.addView(Icons.make(a, "notes", tint[0], 34));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                Ui.dp(a, 76), Ui.dp(a, 76));
        clp.bottomMargin = Ui.dp(a, 18);
        circle.setLayoutParams(clp);
        card.addView(circle);
        TextView head = Ui.text(a, noNotesAtAll ? SettingsScreen.t("No notes yet", "لا توجد ملاحظات بعد") : SettingsScreen.t("Nothing found", "لا توجد نتائج"),
                19, Ui.TEXT, true);
        head.setGravity(Gravity.CENTER);
        card.addView(head);
        TextView msg = Ui.text(a, noNotesAtAll
                ? SettingsScreen.t("Ideas, lists, half-formed plans —\nwrite your first one.", "أفكار وقوائم وخطط لم تكتمل —\nاكتب أولى ملاحظاتك.")
                : SettingsScreen.t("No note matches that search.\nTry different words.", "لا توجد ملاحظة تطابق البحث.\nجرّب كلمات أخرى."), 14, Ui.MUTED, false);
        msg.setGravity(Gravity.CENTER);
        msg.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 20));
        card.addView(msg);
        if (noNotesAtAll) {
            Button b = Ui.button(a, SettingsScreen.t("+  New note", "+  ملاحظة جديدة"), true);
            b.setMinHeight(Ui.dp(a, 54));
            b.setLayoutParams(Ui.matchWrap());
            b.setOnClickListener(v -> openEditor(a, null));
            card.addView(b);
        }
        return card;
    }

    /** The saved row for this id, or the fallback when there is none. */
    private static JSONObject latest(MainActivity a, long id, JSONObject fallback) {
        JSONArray arr = a.store.notes();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null && o.optLong("id", -2) == id) return o;
        }
        return fallback;
    }

    public static void openEditor(final MainActivity a, final JSONObject opened) {
        if (!GlassDialog.live(a)) return;
        // Outlives rebuilds (theme / font change) of this editor.
        final long[] savedId = {opened != null ? opened.optLong("id") : -1};
        a.openSub("notes", (act, root) -> {
        root.setLayoutDirection(Ui.dir());
            // Re-read on every build: a stale copy would overwrite newer text.
            final JSONObject existing = savedId[0] == -1 ? opened
                    : latest(act, savedId[0], opened);
            final boolean[] pinned = {existing != null && existing.optBoolean("pinned")};
            final boolean[] deleted = {false};

            LinearLayout head = Ui.row(act);
            head.setClipChildren(false);
            // Back is the floating button; autosave runs via the cleanup
            // runnable when navigating away, so going back never loses the note.
            head.setLayoutDirection(CurrencyScreen.arabic()
                    ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            head.addView(Ui.backButton(act, false));
            TextView label = Ui.sectionLabel(act,
                    existing == null ? SettingsScreen.t("New note", "ملاحظة جديدة") : SettingsScreen.t("Edit note", "تعديل الملاحظة"));
            LinearLayout.LayoutParams labelLp = Ui.weight(1f);
            labelLp.topMargin = 0;
            labelLp.bottomMargin = 0;
            label.setLayoutParams(labelLp);
            Ui.singleLine(label);
            label.setPaddingRelative(Ui.dp(act, Ui.BACK_GAP_DP), 0, 0, 0);
            head.addView(label);
            final LinearLayout pinBtn = Ui.column(act);
            pinBtn.setGravity(Gravity.CENTER);
            final android.view.View pinIcon = Icons.make(act, "pin",
                    pinned[0] ? Ui.AMBER : Ui.FAINT, 20);
            pinBtn.addView(pinIcon);
            pinBtn.setLayoutParams(new LinearLayout.LayoutParams(
                    Ui.dp(act, 44), Ui.dp(act, 44)));
            pinBtn.setClickable(true);
            pinBtn.setContentDescription(SettingsScreen.t("Pin note", "تثبيت الملاحظة"));
            Ui.pressFeedback(pinBtn);
            final Runnable paintPin = () -> {
                pinBtn.setBackground(pinned[0] ? Ui.glassTint(act, 999, Ui.AMBER) : null);
                if (pinIcon instanceof Icons.IconView) {
                    ((Icons.IconView) pinIcon).setColor(pinned[0] ? Ui.AMBER : Ui.FAINT);
                }
            };
            paintPin.run();
            pinBtn.setOnClickListener(v -> {
                pinned[0] = !pinned[0];
                paintPin.run();
                pinBtn.setContentDescription(
                        pinned[0] ? SettingsScreen.t("Unpin note", "إلغاء تثبيت الملاحظة") : SettingsScreen.t("Pin note", "تثبيت الملاحظة"));
                Motion.tick(v);
            });
            head.addView(pinBtn);
            root.addView(head);

            // Big, borderless title.
            final EditText titleIn = new EditText(act);
            titleIn.setHint(SettingsScreen.t("Title", "العنوان"));
            titleIn.setHintTextColor(Ui.FAINT);
            titleIn.setTextColor(Ui.TEXT);
            titleIn.setTextSize(27);
            titleIn.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            titleIn.setBackgroundColor(Color.TRANSPARENT);
            titleIn.setSingleLine(true);
            titleIn.setIncludeFontPadding(false);
            titleIn.setMinWidth(0);
            Ui.tintEditText(titleIn);
            titleIn.setPadding(Ui.dp(act, 2), Ui.dp(act, 6), Ui.dp(act, 2), Ui.dp(act, 6));
            if (existing != null) titleIn.setText(existing.optString("title", ""));
            root.addView(titleIn, Ui.matchWrap());
            root.addView(Ui.divider(act));

            final EditText bodyIn = Ui.input(act, SettingsScreen.t("Write something…", "اكتب شيئًا…"), true);
            bodyIn.setMinLines(14);
            bodyIn.setTextSize(16);
            if (existing != null) bodyIn.setText(existing.optString("body", ""));
            LinearLayout.LayoutParams blp = Ui.matchWrap();
            blp.bottomMargin = Ui.dp(act, 10);
            bodyIn.setLayoutParams(blp);
            root.addView(bodyIn);

            final TextView meta = Ui.text(act, "", 12, Ui.FAINT, false);
            final Runnable paintMeta = () -> {
                String b = bodyIn.getText().toString().trim();
                int words = b.isEmpty() ? 0 : b.split("\\s+").length;
                String edited = existing != null
                        ? SettingsScreen.t("Edited ", "آخر تعديل: ") + relativeTime(existing.optLong("edited")) + " · " : "";
                meta.setText(edited + Ui.count(words, "word", "words", "كلمة واحدة", "كلمتان", "كلمات", "كلمة", "كلمة")
                        + SettingsScreen.t(" · auto-saves when you leave", " · تُحفظ تلقائيًا عند المغادرة"));
            };
            paintMeta.run();
            bodyIn.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s, int st, int c, int af) {}
                public void onTextChanged(CharSequence s, int st, int b, int c) {
                    paintMeta.run();
                }
                public void afterTextChanged(Editable s) {}
            });
            root.addView(meta);
            root.addView(Ui.spacer(act, 16));

            // What was last announced by the save sound (starts as stored).
            final String[] sounded = {titleIn.getText().toString().trim() + '\u0000'
                    + bodyIn.getText().toString().trim() + '\u0000' + pinned[0]};
            final Runnable saveSound = () -> {
                String now = titleIn.getText().toString().trim() + '\u0000'
                        + bodyIn.getText().toString().trim() + '\u0000' + pinned[0];
                if (now.equals(sounded[0])) return;
                sounded[0] = now;
                SoundFx.play(SoundLogic.SAVE);
            };

            // Persist current contents; returns false if there's nothing to save.
            final java.util.concurrent.Callable<Boolean> persist = () -> {
                if (deleted[0]) return false;
                String title = titleIn.getText().toString().trim();
                String body = bodyIn.getText().toString().trim();
                if (title.isEmpty() && body.isEmpty()) return false;
                // Untouched existing note: don't bump its edited time on leave.
                if (existing != null && savedId[0] == existing.optLong("id")
                        && title.equals(existing.optString("title", "").trim())
                        && body.equals(existing.optString("body", "").trim())
                        && pinned[0] == existing.optBoolean("pinned")) return true;
                if (title.isEmpty()) {
                    String first = body.split("\\n")[0].trim();
                    title = first.length() > 48 ? first.substring(0, 48) + "…" : first;
                }
                JSONArray arr = act.store.notes();
                try {
                    JSONObject target = null;
                    if (savedId[0] != -1) {
                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject o = arr.optJSONObject(i);
                            if (o != null && o.optLong("id") == savedId[0]) target = o;
                        }
                    }
                    if (target == null) {
                        target = new JSONObject();
                        savedId[0] = Store.newId();
                        target.put("id", savedId[0]);
                        arr.put(target);
                        // Pop the fresh card when the list reappears.
                        highlightId = savedId[0];
                        highlightAtMs = System.currentTimeMillis();
                    }
                    target.put("title", title);
                    target.put("body", body);
                    target.put("pinned", pinned[0]);
                    target.put("edited", System.currentTimeMillis());
                } catch (JSONException ignored) {}
                act.store.saveNotes(arr);
                return true;
            };

            Button save = Ui.button(act, SettingsScreen.t("Save note", "حفظ الملاحظة"), true);
            save.setMinHeight(Ui.dp(act, 58));
            LinearLayout.LayoutParams svlp = Ui.matchWrap();
            svlp.bottomMargin = Ui.dp(act, 12);
            save.setLayoutParams(svlp);
            save.setTextSize(17);
            save.setOnClickListener(v -> {
                try {
                    if (persist.call()) {
                        saveSound.run();
                        act.goTab("notes");
                    } else {
                        act.toast(SettingsScreen.t("Write something first", "اكتب شيئًا أولًا"));
                    }
                } catch (Exception ignored) {}
            });
            SoundFx.quiet(save);
            root.addView(save);

            // Equal thirds at normal font; wrapping natural-width
            // buttons at large font so labels never crush.
            boolean wrapActions = Ui.largeFont(act);
            LinearLayout actions = wrapActions ? Ui.wrapRow(act) : Ui.row(act);
            Button copy = Ui.button(act, SettingsScreen.t("Copy", "نسخ"), false);
            copy.setLayoutParams(actionLp(act, true, wrapActions));
            copy.setOnClickListener(v -> act.copyText("note",
                    noteText(titleIn, bodyIn)));
            actions.addView(copy);
            Button share = Ui.button(act, SettingsScreen.t("Share", "مشاركة"), false);
            share.setLayoutParams(actionLp(act, existing != null, wrapActions));
            share.setOnClickListener(v -> act.shareText(noteText(titleIn, bodyIn)));
            actions.addView(share);
            if (existing != null) {
                Button del = Ui.button(act, SettingsScreen.t("Delete", "حذف"), false);
                del.setTextColor(Ui.RED);
                del.setLayoutParams(actionLp(act, false, wrapActions));
                del.setOnClickListener(v -> GlassDialog.confirm(act,
                        SettingsScreen.t("Delete this note?", "حذف هذه الملاحظة؟"), SettingsScreen.t("This can't be undone.", "لا يمكن التراجع عن هذا الإجراء."),
                        SettingsScreen.t("Delete", "حذف"), true, () -> {
                            deleted[0] = true;
                            act.store.saveNotes(Store.removeById(
                                    act.store.notes(), existing.optLong("id")));
                            act.goTab("notes");
                        }));
                actions.addView(del);
            }
            root.addView(actions);

            if (existing == null) titleIn.requestFocus();
            act.draftSaver = () -> {
                try { persist.call(); } catch (Exception ignored) {}
            };
            // Save on back / any navigation away (cleanup runs before re-render).
            return () -> {
                try {
                    // Sound only when Back lands on the list, not on a
                    // theme/font rebuild of the editor or app teardown.
                    if (persist.call() && act.isListPage()) saveSound.run();
                } catch (Exception ignored) {}
            };
        });
    }

    private static LinearLayout.LayoutParams actionLp(MainActivity a,
                                                      boolean gapAfter,
                                                      boolean wrap) {
        // No fixed height: button minHeight (52dp+) grows with font.
        LinearLayout.LayoutParams lp = wrap
                ? Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT)
                : Ui.weight(1f);
        if (gapAfter && !wrap) lp.setMarginEnd(Ui.dp(a, 12));
        return lp;
    }

    private static String noteText(EditText titleIn, EditText bodyIn) {
        String t = titleIn.getText().toString().trim();
        String b = bodyIn.getText().toString().trim();
        return t.isEmpty() ? b : (b.isEmpty() ? t : t + "\n\n" + b);
    }
}
