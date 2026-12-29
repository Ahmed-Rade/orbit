package com.ahmed.zenallinone;

import android.content.ClipData;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import java.io.File;
import java.io.FileOutputStream;

/**
 * Renders a quote as a 1080x1350 share-card PNG and shares it through
 * QuoteImageProvider (cacheDir/quotes/). Falls back to text sharing.
 *
 * Deliberately DARK-BEAUTIFUL regardless of the app theme: the share card
 * is a standalone image that lands in other apps/feeds, so it keeps the
 * deep-navy Orbit look in both light and dark mode. Do not theme it.
 */
public final class QuoteShare {
    private QuoteShare() {}

    private static final int W = 1080;
    private static final int H = 1350;

    public static void shareQuoteImage(MainActivity a, String text,
                                       String second, String author,
                                       String category) {
        final String quoted = "\u201C" + text + "\u201D"
                + (second.isEmpty() ? "" : "\n\n\u201C" + second + "\u201D")
                + "\n\u2014 " + author;
        Bitmap bmp = null;
        try {
            bmp = render(text, second,
                    author == null ? "" : author,
                    category == null ? "" : category);
            File dir = new File(a.getCacheDir(), "quotes");
            if (!dir.exists() && !dir.mkdirs()) {
                throw new IllegalStateException("cache dir");
            }
            String name = "quote-"
                    + Integer.toHexString(quoted.hashCode())
                    + ".png";
            File out = new File(dir, name);
            // Keep the cache small; a day covers slow share targets.
            File[] old = dir.listFiles();
            if (old != null) {
                long cutoff = System.currentTimeMillis() - 86_400_000L;
                for (File f : old) if (f.lastModified() < cutoff) f.delete();
            }
            FileOutputStream fos = new FileOutputStream(out);
            try {
                if (!bmp.compress(Bitmap.CompressFormat.PNG, 100, fos)) {
                    throw new IllegalStateException("compress");
                }
                fos.flush();
            } finally {
                fos.close();
            }
            Uri uri = QuoteImageProvider.uriFor(name);
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("image/png");
            send.putExtra(Intent.EXTRA_STREAM, uri);
            send.putExtra(Intent.EXTRA_TEXT, quoted);
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            send.setClipData(ClipData.newRawUri("quote", uri));
            a.startActivity(Intent.createChooser(send, "Share quote"));
        } catch (Exception e) {
            a.toast("Couldn't create the image \u2014 sharing text instead");
            try {
                a.shareText(quoted);
            } catch (Exception ignored) {
                // Nothing sensible left to do.
            }
        } finally {
            if (bmp != null && !bmp.isRecycled()) bmp.recycle();
        }
    }

    private static Bitmap render(String main, String second,
                                 String author, String category) {
        CharSequence text = main;
        if (!second.isEmpty()) {
            android.text.SpannableString both =
                    new android.text.SpannableString(main + "\n\n" + second);
            both.setSpan(new android.text.style.RelativeSizeSpan(0.7f),
                    main.length(), both.length(), 0);
            text = both;
        }
        boolean arabic = main.matches("(?s).*[\\u0600-\\u06FF].*");
        Bitmap bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        // Rich diagonal gradient: navy -> deep teal -> violet.
        p.setShader(new LinearGradient(0, 0, W, H,
                new int[]{Color.parseColor("#0B1530"),
                        Color.parseColor("#0A2E33"),
                        Color.parseColor("#123B3A"),
                        Color.parseColor("#241A4D")},
                new float[]{0f, 0.45f, 0.72f, 1f},
                Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, p);
        p.setShader(null);

        // Soft glow circles.
        glow(c, 180, 210, 460, Color.argb(120, 45, 212, 191));
        glow(c, 960, 1080, 560, Color.argb(110, 139, 92, 246));
        glow(c, 930, 160, 300, Color.argb(70, 96, 165, 250));

        // Hairline glass border.
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.5f);
        p.setColor(Color.argb(70, 255, 255, 255));
        c.drawRoundRect(new RectF(36, 36, W - 36, H - 36), 44, 44, p);
        p.setStyle(Paint.Style.FILL);

        // Category label, top center, letterspaced.
        if (category.length() > 0) {
            p.setColor(Color.parseColor("#2DD4BF"));
            p.setTextSize(34);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            p.setTextAlign(Paint.Align.CENTER);
            p.setLetterSpacing(category.matches(".*[\\u0600-\\u06FF].*") ? 0f : 0.32f);
            c.drawText(category.toUpperCase(), W / 2f, 150, p);
            p.setLetterSpacing(0f);
        }

        // Decorative giant quote mark.
        p.setColor(Color.argb(90, 45, 212, 191));
        p.setTypeface(Typeface.create(Typeface.SERIF, Typeface.BOLD));
        p.setTextSize(300);
        p.setTextAlign(Paint.Align.CENTER);
        c.drawText("\u201C", W / 2f, 430, p);

        // Quote body: serif italic, auto-shrinking to fit the middle band.
        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(Color.parseColor("#F4F7FA"));
        tp.setTypeface(Typeface.create(Typeface.SERIF,
                arabic ? Typeface.NORMAL : Typeface.ITALIC));
        int textWidth = W - 220;
        StaticLayout layout = null;
        float size = 68f;
        while (size >= (second.isEmpty() ? 34f : 28f)) {
            tp.setTextSize(size);
            layout = StaticLayout.Builder.obtain(
                    text, 0, text.length(), tp, textWidth)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setLineSpacing(10f, 1.18f)
                    .setIncludePad(false)
                    .build();
            if (layout.getHeight() <= 560) break;
            size -= 4f;
        }
        if (layout.getHeight() > 560) {
            // Still too tall at the smallest size: end with an ellipsis
            // instead of drawing over the author and wordmark.
            int lines = Math.max(1, layout.getLineForVertical(560));
            layout = StaticLayout.Builder.obtain(
                    text, 0, text.length(), tp, textWidth)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setLineSpacing(10f, 1.18f)
                    .setIncludePad(false)
                    .setMaxLines(lines)
                    .setEllipsize(android.text.TextUtils.TruncateAt.END)
                    .build();
        }
        float quoteTop = 470f + Math.max(0, (560 - layout.getHeight()) / 2f);
        c.save();
        c.translate((W - textWidth) / 2f, quoteTop);
        layout.draw(c);
        c.restore();
        float afterQuote = quoteTop + layout.getHeight();

        // Accent divider.
        p.setShader(new LinearGradient(W / 2f - 70, 0, W / 2f + 70, 0,
                Color.parseColor("#2DD4BF"), Color.parseColor("#A78BFA"),
                Shader.TileMode.CLAMP));
        c.drawRoundRect(new RectF(W / 2f - 70, afterQuote + 46,
                W / 2f + 70, afterQuote + 52), 3, 3, p);
        p.setShader(null);

        // Author.
        p.setColor(Color.parseColor("#C9B8FF"));
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(author.length() > 42 ? 34 : 40);
        p.setTextAlign(Paint.Align.CENTER);
        c.drawText("\u2014 " + author, W / 2f, afterQuote + 130, p);

        drawWordmark(c);
        return bmp;
    }

    private static void glow(Canvas c, float x, float y, float r, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new RadialGradient(x, y, r,
                new int[]{color, Color.TRANSPARENT},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, p);
    }

    /** Small orbit mark + "Orbit" wordmark along the bottom. */
    private static void drawWordmark(Canvas c) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float cy = H - 108;
        float cx = W / 2f - 92;

        // Planet.
        p.setShader(new LinearGradient(cx - 22, cy - 22, cx + 22, cy + 22,
                Color.parseColor("#2DD4BF"), Color.parseColor("#818CF8"),
                Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, 21, p);
        p.setShader(null);

        // Tilted orbit ring + satellite dot.
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(4f);
        p.setColor(Color.argb(200, 167, 139, 250));
        c.save();
        c.rotate(-22f, cx, cy);
        c.drawOval(new RectF(cx - 46, cy - 16, cx + 46, cy + 16), p);
        c.restore();
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.parseColor("#FBBF24"));
        c.drawCircle(cx + 40, cy - 18, 7, p);

        p.setColor(Color.argb(220, 244, 247, 250));
        p.setTypeface(Typeface.DEFAULT_BOLD);
        p.setTextSize(44);
        p.setTextAlign(Paint.Align.LEFT);
        p.setLetterSpacing(0.06f);
        c.drawText("Orbit", cx + 62, cy + 15, p);
    }
}
