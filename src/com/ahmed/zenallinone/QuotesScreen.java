package com.ahmed.zenallinone;

import android.graphics.Typeface;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * Quotes: category chips, a FIXED-height glass quote card (long quotes
 * scroll inside it) and a FIXED action bar. v3: next/prev/shuffle/
 * category/favorite update ONLY the quote views via Ui.crossfade — never
 * a.rerender(), which flashed the whole page. The favorites list below is
 * the only container ever rebuilt, and only when its contents change.
 */
public final class QuotesScreen {
    private QuotesScreen() {}

    private static final String[] CHIPS = {
            "All", "Islamic", "Motivation", "Wisdom", "Life", "Love",
            "Humor", "Favorites"};

    private static int index = -1;
    private static String category = "All";

    public static Runnable build(final MainActivity a, LinearLayout root) {
        if (index < 0) index = Quotes.ofTheDay(MainActivity.todayKey());

        root.addView(Ui.toolHeader(a, "quote", Ui.title(a, "Quotes")));
        root.addView(Ui.subtitle(a, Quotes.count()
                + " quotes \u2014 including an Islamic collection. Zero ads, all yours."));

        // ---- Category chips (horizontally scrollable, repainted in place) ----
        HorizontalScrollView chipScroll = new HorizontalScrollView(a);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.setLayoutParams(Ui.matchWrap());
        LinearLayout chipRow = Ui.row(a);
        chipRow.setPadding(0, 0, Ui.dp(a, 4), Ui.dp(a, 4));
        final Button[] chipBtns = new Button[CHIPS.length];
        for (int i = 0; i < CHIPS.length; i++) {
            String label = Quotes.categoryLabel(CHIPS[i], CurrencyScreen.arabic());
            if ("Favorites".equals(CHIPS[i])) label = "\u2665 " + label;
            chipBtns[i] = Ui.chip(a, label, CHIPS[i].equals(category));
            chipBtns[i].setSingleLine(true);
            chipBtns[i].setEllipsize(android.text.TextUtils.TruncateAt.END);
            chipRow.addView(chipBtns[i]);
        }
        chipScroll.addView(chipRow, new HorizontalScrollView.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(chipScroll);
        root.addView(Ui.spacer(a, 14));

        // ---- Fixed-height quote card: quote box + empty box, toggled ----
        final LinearLayout card = Ui.card(a);
        card.setLayoutParams(fixedCardLp(a));
        card.setPadding(Ui.dp(a, 26), Ui.dp(a, 20), Ui.dp(a, 26), Ui.dp(a, 22));
        card.setClipChildren(false);

        final LinearLayout quoteBox = Ui.column(a);
        quoteBox.setClipChildren(false);
        LinearLayout top = Ui.row(a);
        final TextView catTv = Ui.text(a, "", 12, Ui.TEAL, true);
        catTv.setLetterSpacing(CurrencyScreen.arabic() ? 0f : 0.18f);
        catTv.setSingleLine(true);
        catTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        top.addView(catTv, Ui.weight(1f));
        final TextView posTv = Ui.text(a, "", 12, Ui.FAINT, true);
        posTv.setSingleLine(true);
        top.addView(posTv);
        quoteBox.addView(top);

        // Decorative mark shrinks at large font so the quote keeps room.
        final TextView mark = Ui.text(a, "\u201C",
                Ui.largeFont(a) ? 36 : 54, Ui.TEAL, true);
        mark.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        mark.setGravity(Gravity.CENTER);
        mark.setIncludeFontPadding(false);
        LinearLayout.LayoutParams markLp = Ui.matchWrap();
        markLp.topMargin = Ui.dp(a, 2);
        markLp.bottomMargin = Ui.dp(a, -14);
        mark.setLayoutParams(markLp);
        quoteBox.addView(mark);

        ScrollView inner = new ScrollView(a);
        inner.setVerticalScrollBarEnabled(false);
        inner.setVerticalScrollBarEnabled(false);
        inner.setFillViewport(true);
        inner.setClipChildren(false);
        inner.setOnTouchListener((v, ev) -> {
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN
                    || ev.getActionMasked() == MotionEvent.ACTION_MOVE) {
                v.getParent().requestDisallowInterceptTouchEvent(true);
            }
            return false;
        });
        LinearLayout innerCol = Ui.column(a);
        innerCol.setGravity(Gravity.CENTER);
        innerCol.setClipChildren(false);
        final TextView quoteTv = Ui.text(a, "", 25, Ui.TEXT, false);
        quoteTv.setTypeface(Typeface.create(Typeface.SERIF, Typeface.ITALIC));
        quoteTv.setGravity(Gravity.CENTER);
        quoteTv.setLineSpacing(Ui.dp(a, 7), 1.08f);
        innerCol.addView(quoteTv);
        final TextView enTv = Ui.text(a, "", 16, Ui.MUTED, false);
        enTv.setGravity(Gravity.CENTER);
        enTv.setPadding(0, Ui.dp(a, 12), 0, 0);
        innerCol.addView(enTv);
        quoteTv.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        enTv.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        inner.addView(innerCol, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams innerLp = Ui.weight(1f);
        innerLp.width = ViewGroup.LayoutParams.MATCH_PARENT;
        innerLp.height = 0;
        inner.setLayoutParams(innerLp);
        quoteBox.addView(inner);

        final TextView authorTv = Ui.text(a, "", 15, Ui.VIOLET, true);
        authorTv.setGravity(Gravity.CENTER);
        authorTv.setPadding(0, Ui.dp(a, 14), 0, 0);
        authorTv.setMaxLines(2);
        authorTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        quoteBox.addView(authorTv);
        card.addView(quoteBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        final LinearLayout emptyBox = emptyBox(a);
        emptyBox.setVisibility(View.GONE);
        card.addView(emptyBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        root.addView(card);

        // Favorites list container (rebuilt only when its contents change).
        final LinearLayout favList = Ui.column(a);
        // Action bar + today shortcut are added before favList in layout
        // order below; favList itself is appended last.
        final View[] heartBtnHolder = new View[1];

        // ---- Paint current state into the existing views (no rebuild) ----
        final Runnable paint = () -> {
            for (int i = 0; i < CHIPS.length; i++) {
                Ui.styleChip(chipBtns[i], CHIPS[i].equals(category));
            }
            Set<Integer> favs = a.store.favQuotes();
            List<Integer> pool = pool(favs);
            boolean empty = pool.isEmpty();
            if (!empty && !pool.contains(index)) index = pool.get(0);
            int tint = empty ? Ui.PINK : tintFor(Quotes.category(index));
            card.setBackground(Ui.glassTint(a, 26, tint));
            quoteBox.setVisibility(empty ? View.GONE : View.VISIBLE);
            emptyBox.setVisibility(empty ? View.VISIBLE : View.GONE);
            if (!empty) {
                String text = Quotes.primary(index, CurrencyScreen.arabic());
                String second = Quotes.secondary(index, CurrencyScreen.arabic());
                catTv.setText(Quotes.categoryLabel(Quotes.category(index), CurrencyScreen.arabic()).toUpperCase());
                // Letter spacing breaks Arabic joining.
                catTv.setLetterSpacing(CurrencyScreen.arabic() ? 0f : 0.18f);
                catTv.setTextColor(tint);
                posTv.setText((pool.indexOf(index) + 1) + " / " + pool.size());
                mark.setTextColor((tint & 0x00FFFFFF) | 0x8C000000);
                quoteTv.setText(text);
                enTv.setText(second);
                enTv.setVisibility(second.isEmpty() ? View.GONE : View.VISIBLE);
                quoteTv.setTextSize(text.length() > 200 ? 19f
                        : text.length() > 120 ? 21.5f : 25f);
                authorTv.setText("\u2014 " + Quotes.author(index, CurrencyScreen.arabic()));
            }
            View heart = heartBtnHolder[0];
            if (heart != null && heart.getTag() instanceof Icons.IconView) {
                boolean fav = !empty && favs.contains(index);
                Icons.IconView iv = (Icons.IconView) heart.getTag();
                iv.setKind(fav ? "heartFill" : "heart");
                iv.setColor(fav ? Ui.PINK : Ui.MUTED);
            }
        };
        // Fav-list jumps need showQuote, which needs paint: wire via holder.
        final Runnable[] showQuote = new Runnable[1];
        final java.util.function.IntConsumer jumpTo = idx -> {
            index = idx;
            if (showQuote[0] != null) showQuote[0].run();
        };
        // paint + favorites-list refresh (list rebuilt only here).
        final Runnable paintReal = () -> {
            paint.run();
            Set<Integer> favs = a.store.favQuotes();
            List<Integer> pool = pool(favs);
            fillFavList(a, favList, pool, pool.isEmpty(), jumpTo);
        };
        showQuote[0] = () -> {
            if (quoteBox.getVisibility() != View.VISIBLE) {
                paintReal.run();
            } else {
                Ui.crossfade(paintReal, 1, quoteTv, enTv, authorTv, catTv, posTv, mark);
            }
        };
        final java.util.function.IntConsumer showDir = dir -> {
            if (quoteBox.getVisibility() != View.VISIBLE) {
                paintReal.run();
            } else {
                Ui.crossfade(paintReal, dir, quoteTv, enTv, authorTv, catTv, posTv, mark);
            }
        };

        for (int i = 0; i < CHIPS.length; i++) {
            final String chip = CHIPS[i];
            chipBtns[i].setOnClickListener(v -> {
                if (chip.equals(category)) return;
                category = chip;
                List<Integer> pool = pool(a.store.favQuotes());
                if (!pool.isEmpty() && !pool.contains(index)) index = pool.get(0);
                showDir.accept(1);
            });
        }

        // ---- Fixed action bar (never moves with quote length) ----
        LinearLayout bar = Ui.row(a);
        bar.setLayoutParams(Ui.matchWrap());
        bar.addView(actionBtn(a, "chevL", "Prev", Ui.TEXT, v -> {
            List<Integer> pool = pool(a.store.favQuotes());
            if (!pool.isEmpty()) { step(pool, -1); showDir.accept(-1); }
        }));
        final View heartBtn = actionBtn(a, "heart", "Fav", Ui.MUTED, v -> {
            List<Integer> pool = pool(a.store.favQuotes());
            if (pool.isEmpty()) return;
            Set<Integer> favs = a.store.favQuotes();
            boolean removing = favs.contains(index);
            if (removing) favs.remove(index); else favs.add(index);
            a.store.saveFavQuotes(favs);
            // No toast: the heart fill + pop is the feedback. Pop the
            // icon itself (tag), not the whole pill, so it doesn't
            // fight the pill's press scale; tick on favorite.
            if (!removing) Motion.tick(v);
            if (removing && "Favorites".equals(category)) {
                List<Integer> left = pool(favs);
                if (!left.isEmpty()) {
                    int pos = Math.min(pool.indexOf(index), left.size() - 1);
                    index = left.get(Math.max(0, pos));
                }
                showDir.accept(1);
            } else {
                paintReal.run(); // heart state (+ fav list) only
            }
        });
        heartBtnHolder[0] = heartBtn;
        bar.addView(heartBtn);
        bar.addView(actionBtn(a, "copy", "Copy", Ui.TEXT, v -> {
            if (!pool(a.store.favQuotes()).isEmpty()) {
                a.copyText("quote", Quotes.formatted(index, CurrencyScreen.arabic()));
            }
        }));
        bar.addView(actionBtn(a, "image", "Image", Ui.TEAL, v -> {
            if (!pool(a.store.favQuotes()).isEmpty()) {
                QuoteShare.shareQuoteImage(a, Quotes.primary(index, CurrencyScreen.arabic()),
                        Quotes.secondary(index, CurrencyScreen.arabic()), Quotes.author(index, CurrencyScreen.arabic()),
                        Quotes.categoryLabel(Quotes.category(index), CurrencyScreen.arabic()));
            }
        }));
        bar.addView(actionBtn(a, "share", "Share", Ui.VIOLET, v -> {
            if (!pool(a.store.favQuotes()).isEmpty()) {
                a.shareText(Quotes.formatted(index, CurrencyScreen.arabic()));
            }
        }));
        bar.addView(actionBtn(a, "chevR", "Next", Ui.TEXT, v -> {
            List<Integer> pool = pool(a.store.favQuotes());
            if (!pool.isEmpty()) { step(pool, 1); showDir.accept(1); }
        }));
        bar.addView(actionBtn(a, "shuffle", "Shuffle", Ui.AMBER, v -> {
            List<Integer> pool = pool(a.store.favQuotes());
            if (pool.size() < 2) return;
            int next;
            do {
                next = pool.get((int) (Math.random() * pool.size()));
            } while (next == index);
            index = next;
            showDir.accept(1);
        }));
        // At large font give each icon button room and scroll.
        if (Ui.largeFont(a)) {
            for (int i = 0; i < bar.getChildCount(); i++) {
                View b = bar.getChildAt(i);
                b.setMinimumWidth(Ui.dp(a, 56));
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                blp.setMargins(Ui.dp(a, 3), 0, Ui.dp(a, 3), 0);
                b.setLayoutParams(blp);
            }
            root.addView(Ui.scrollRow(a, bar));
        } else {
            root.addView(bar);
        }

        // ---- Quote of the day shortcut ----
        root.addView(Ui.spacer(a, 14));
        LinearLayout todayRow = Ui.row(a);
        todayRow.setGravity(Gravity.CENTER);
        Button today = Ui.chip(a, "\u2600  Quote of the day", false);
        today.setSingleLine(true);
        today.setEllipsize(android.text.TextUtils.TruncateAt.END);
        today.setOnClickListener(v -> {
            category = "All";
            index = Quotes.ofTheDay(MainActivity.todayKey());
            showDir.accept(1);
        });
        todayRow.addView(today);
        root.addView(todayRow);
        root.addView(favList);

        paintReal.run();
        return null;
    }

    /** Favorites jump list; only populated in the Favorites category. */
    private static void fillFavList(final MainActivity a, LinearLayout favList,
                                    List<Integer> pool, boolean empty,
                                    final java.util.function.IntConsumer jumpTo) {
        favList.removeAllViews();
        if (!"Favorites".equals(category) || empty || pool.size() <= 1) return;
        favList.addView(Ui.sectionLabel(a, "Your favorites"));
        for (final int fi : pool) {
            LinearLayout c = Ui.card(a);
            c.setPadding(Ui.dp(a, 16), Ui.dp(a, 12), Ui.dp(a, 16), Ui.dp(a, 12));
            if (fi == index) c.setBackground(Ui.glassTint(a, 22, Ui.PINK));
            TextView favQuote = Ui.text(a,
                    "\u201C" + Quotes.primary(fi, CurrencyScreen.arabic()) + "\u201D", 14, Ui.TEXT, false);
            favQuote.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
            favQuote.setMaxLines(3);
            favQuote.setEllipsize(android.text.TextUtils.TruncateAt.END);
            c.addView(favQuote);
            String favSecond = Quotes.secondary(fi, CurrencyScreen.arabic());
            if (!favSecond.isEmpty()) {
                TextView favEn = Ui.text(a, favSecond, 13, Ui.MUTED, false);
                favEn.setMaxLines(2);
                favEn.setEllipsize(android.text.TextUtils.TruncateAt.END);
                c.addView(favEn);
            }
            TextView favAuthor = Ui.text(a, "\u2014 " + Quotes.author(fi, CurrencyScreen.arabic())
                    + "  \u00B7  " + Quotes.categoryLabel(Quotes.category(fi), CurrencyScreen.arabic()), 12, Ui.VIOLET, true);
            favAuthor.setSingleLine(true);
            favAuthor.setEllipsize(android.text.TextUtils.TruncateAt.END);
            c.addView(favAuthor);
            c.setClickable(true);
            Ui.pressFeedback(c);
            c.setOnClickListener(v -> { if (fi != index) jumpTo.accept(fi); });
            favList.addView(c);
        }
    }

    private static LinearLayout emptyBox(MainActivity a) {
        LinearLayout box = Ui.column(a);
        box.setGravity(Gravity.CENTER);
        View heart = Icons.make(a, "heart", Ui.toolTint("quote")[0], 44);
        LinearLayout.LayoutParams heartLp = Ui.lp(Ui.dp(a, 44), Ui.dp(a, 44));
        heartLp.gravity = Gravity.CENTER_HORIZONTAL;
        heart.setLayoutParams(heartLp);
        box.addView(heart);
        TextView msg = Ui.text(a,
                "No favorites yet.\nTap the heart on a quote you love\n"
                        + "and it will live here.",
                16, Ui.MUTED, false);
        msg.setGravity(Gravity.CENTER);
        msg.setPadding(0, Ui.dp(a, 16), 0, Ui.dp(a, 20));
        box.addView(msg);
        return box;
    }

    /** V4.4.3: icon-only solid glass pill; equal width. Tag = IconView.
     *  Label lives in contentDescription + tooltip (long-press). */
    private static View actionBtn(MainActivity a, String icon, String label,
                                  int color, View.OnClickListener onClick) {
        LinearLayout btn = Ui.column(a);
        btn.setGravity(Gravity.CENTER);
        btn.setBackground(Ui.iconButtonBg(a, color, Ui.R_CONTROL));
        btn.setClickable(true);
        btn.setFocusable(true);
        btn.setContentDescription(label);
        btn.setTooltipText(label);
        View iv = Icons.make(a, icon, color, 24);
        LinearLayout.LayoutParams ivLp = Ui.lp(Ui.dp(a, 24), Ui.dp(a, 24));
        ivLp.gravity = Gravity.CENTER_HORIZONTAL;
        iv.setLayoutParams(ivLp);
        btn.addView(iv);
        btn.setTag(iv);
        btn.setMinimumHeight(Ui.dp(a, 52));
        btn.setMinimumWidth(Ui.dp(a, 48));
        LinearLayout.LayoutParams lp = Ui.weight(1f);
        lp.height = Ui.dp(a, 52);
        lp.setMargins(Ui.dp(a, 3), 0, Ui.dp(a, 3), 0);
        btn.setLayoutParams(lp);
        Ui.pressFeedback(btn);
        btn.setOnClickListener(onClick);
        return btn;
    }

    private static LinearLayout.LayoutParams fixedCardLp(MainActivity a) {
        LinearLayout.LayoutParams lp = Ui.lp(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 380));
        lp.bottomMargin = Ui.dp(a, 14);
        return lp;
    }

    private static int tintFor(String cat) {
        if ("Islamic".equals(cat)) return Ui.TEAL;
        if ("Motivation".equals(cat)) return Ui.AMBER;
        if ("Wisdom".equals(cat)) return Ui.VIOLET;
        if ("Life".equals(cat)) return Ui.PINK;
        if ("Love".equals(cat)) return Ui.RED;
        if ("Humor".equals(cat)) return Ui.GREEN;
        return Ui.TEAL;
    }

    private static List<Integer> pool(Set<Integer> favs) {
        if ("Favorites".equals(category)) {
            List<Integer> pool = new ArrayList<>();
            for (int f : favs) {
                if (f >= 0 && f < Quotes.count()) pool.add(f);
            }
            Collections.sort(pool);
            return pool;
        }
        return Quotes.indicesFor(category);
    }

    private static void step(List<Integer> pool, int delta) {
        int pos = pool.indexOf(index);
        if (pos < 0) pos = 0;
        index = pool.get(Math.floorMod(pos + delta, pool.size()));
    }
}
