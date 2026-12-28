package com.prism.insta;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.ImageView;

/**
 * Captures a lightweight downscaled snapshot of the WebView pixels directly
 * behind floating Liquid Glass surfaces (avoiding self-capture feedback loops
 * and PixelCopy surface crashes) and blurs them with GPU RenderEffect (API 31+)
 * or fast stack blur (API 26-30).
 */
final class LiquidGlassHelper {
    private static final float SAMPLE_SCALE = 0.22f;
    private static final long INITIAL_DELAY_MS = 220L;
    private static final long REFRESH_MS = 85L;

    private final Activity activity;
    private final View sourceView;
    private final View pillContainer;
    private final ImageView pillBackdrop;
    private final View bottomBlurContainer;
    private final ImageView bottomBackdrop;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private boolean running = false;
    private Bitmap rawBottomBitmap;
    private Bitmap maskedBottomBitmap;
    private Bitmap rawPillBitmap;

    private final int[] srcLoc = new int[2];
    private final int[] targetLoc = new int[2];
    private final int[] pillLoc = new int[2];

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            try {
                captureNextFrame();
            } catch (Throwable ignored) {
                // Never crash the app due to a transient window/canvas state
            }
            if (running) {
                handler.postDelayed(this, REFRESH_MS);
            }
        }
    };

    LiquidGlassHelper(
            Activity activity,
            View sourceView,
            View pillContainer,
            ImageView pillBackdrop,
            View bottomBlurContainer,
            ImageView bottomBackdrop) {
        this.activity = activity;
        this.sourceView = sourceView;
        this.pillContainer = pillContainer;
        this.pillBackdrop = pillBackdrop;
        this.bottomBlurContainer = bottomBlurContainer;
        this.bottomBackdrop = bottomBackdrop;

        applyPillClipping();
        applyHardwareBlurIfSupported();
    }

    private void applyPillClipping() {
        pillBackdrop.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                int w = view.getWidth();
                int h = view.getHeight();
                if (w > 0 && h > 0) {
                    outline.setRoundRect(0, 0, w, h, h / 2f);
                }
            }
        });
        pillBackdrop.setClipToOutline(true);
    }

    private void applyHardwareBlurIfSupported() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                pillBackdrop.setRenderEffect(
                        RenderEffect.createBlurEffect(26f, 26f, Shader.TileMode.CLAMP));
                bottomBackdrop.setRenderEffect(
                        RenderEffect.createBlurEffect(20f, 20f, Shader.TileMode.CLAMP));
            } catch (Throwable ignored) { }
        }
    }

    void start() {
        if (running) return;
        running = true;
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, INITIAL_DELAY_MS);
    }

    void stop() {
        running = false;
        handler.removeCallbacks(tick);
    }

    private void captureNextFrame() {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        if (!sourceView.isAttachedToWindow() || sourceView.getWidth() <= 0 || sourceView.getHeight() <= 0) {
            return;
        }
        if (bottomBlurContainer.getVisibility() != View.VISIBLE
                || bottomBlurContainer.getWidth() <= 0
                || bottomBlurContainer.getHeight() <= 0) {
            return;
        }

        sourceView.getLocationInWindow(srcLoc);
        bottomBlurContainer.getLocationInWindow(targetLoc);

        int relLeft = Math.max(0, targetLoc[0] - srcLoc[0]);
        int relTop = Math.max(0, targetLoc[1] - srcLoc[1]);
        int relRight = Math.min(sourceView.getWidth(), relLeft + bottomBlurContainer.getWidth());
        int relBottom = Math.min(sourceView.getHeight(), relTop + bottomBlurContainer.getHeight());
        int regionW = relRight - relLeft;
        int regionH = relBottom - relTop;
        if (regionW <= 0 || regionH <= 0) return;

        int bw = Math.max(16, Math.round(regionW * SAMPLE_SCALE));
        int bh = Math.max(12, Math.round(regionH * SAMPLE_SCALE));

        if (rawBottomBitmap == null || rawBottomBitmap.getWidth() != bw || rawBottomBitmap.getHeight() != bh) {
            rawBottomBitmap = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            maskedBottomBitmap = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        }

        // Draw ONLY the source WebView slice (no overlay feedback loop, no PixelCopy crash)
        rawBottomBitmap.eraseColor(0xFF000000);
        Canvas captureCanvas = new Canvas(rawBottomBitmap);
        captureCanvas.scale((float) bw / regionW, (float) bh / regionH);
        captureCanvas.translate(-relLeft, -relTop);
        sourceView.draw(captureCanvas);

        Bitmap displayBottom = rawBottomBitmap;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            displayBottom = fastStackBlur(rawBottomBitmap.copy(Bitmap.Config.ARGB_8888, true), 10);
        }

        // Apply smooth vertical fade-in mask for progressive bottom blur fade
        if (maskedBottomBitmap != null) {
            int w = displayBottom.getWidth();
            int h = displayBottom.getHeight();
            maskedBottomBitmap.eraseColor(0);
            Canvas c = new Canvas(maskedBottomBitmap);
            c.drawBitmap(displayBottom, 0, 0, null);
            Paint mask = new Paint(Paint.ANTI_ALIAS_FLAG);
            mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            mask.setShader(new LinearGradient(
                    0, 0, 0, h,
                    new int[] { 0x00FFFFFF, 0x99FFFFFF, 0xFFFFFFFF },
                    new float[] { 0f, 0.45f, 1f },
                    Shader.TileMode.CLAMP));
            c.drawRect(0, 0, w, h, mask);
            bottomBackdrop.setImageBitmap(maskedBottomBitmap);
        }

        // Crop the pill region from the exact same captured WebView bitmap
        if (pillContainer.getVisibility() == View.VISIBLE
                && pillContainer.getWidth() > 0
                && pillContainer.getHeight() > 0) {
            pillContainer.getLocationInWindow(pillLoc);
            int pRelLeft = pillLoc[0] - targetLoc[0];
            int pRelTop = pillLoc[1] - targetLoc[1];
            float scaleX = (float) displayBottom.getWidth() / Math.max(1, regionW);
            float scaleY = (float) displayBottom.getHeight() / Math.max(1, regionH);

            int px = clamp(Math.round(pRelLeft * scaleX), 0, displayBottom.getWidth() - 1);
            int py = clamp(Math.round(pRelTop * scaleY), 0, displayBottom.getHeight() - 1);
            int pw = clamp(Math.round(pillContainer.getWidth() * scaleX), 1, displayBottom.getWidth() - px);
            int ph = clamp(Math.round(pillContainer.getHeight() * scaleY), 1, displayBottom.getHeight() - py);

            if (rawPillBitmap == null || rawPillBitmap.getWidth() != pw || rawPillBitmap.getHeight() != ph) {
                rawPillBitmap = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888);
            }
            Canvas pc = new Canvas(rawPillBitmap);
            pc.drawBitmap(displayBottom, new Rect(px, py, px + pw, py + ph), new Rect(0, 0, pw, ph), null);
            pillBackdrop.setImageBitmap(rawPillBitmap);
        }
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    // Lightweight fallback blur for Android 8-11 devices without RenderEffect
    private static Bitmap fastStackBlur(Bitmap bitmap, int radius) {
        int w = bitmap.getWidth();
        int h = bitmap.getHeight();
        int[] pix = new int[w * h];
        bitmap.getPixels(pix, 0, w, 0, 0, w, h);
        int wm = w - 1;
        int hm = h - 1;
        int[] r = new int[w * h];
        int[] g = new int[w * h];
        int[] b = new int[w * h];
        int div = radius * 2 + 1;
        for (int y = 0; y < h; y++) {
            int row = y * w;
            int rsum = 0, gsum = 0, bsum = 0;
            for (int i = -radius; i <= radius; i++) {
                int p = pix[row + clamp(i, 0, wm)];
                rsum += (p >> 16) & 0xff;
                gsum += (p >> 8) & 0xff;
                bsum += p & 0xff;
            }
            for (int x = 0; x < w; x++) {
                r[row + x] = rsum / div;
                g[row + x] = gsum / div;
                b[row + x] = bsum / div;
                int pAdd = pix[row + clamp(x + radius + 1, 0, wm)];
                int pSub = pix[row + clamp(x - radius, 0, wm)];
                rsum += ((pAdd >> 16) & 0xff) - ((pSub >> 16) & 0xff);
                gsum += ((pAdd >> 8) & 0xff) - ((pSub >> 8) & 0xff);
                bsum += (pAdd & 0xff) - (pSub & 0xff);
            }
        }
        for (int x = 0; x < w; x++) {
            int rsum = 0, gsum = 0, bsum = 0;
            for (int i = -radius; i <= radius; i++) {
                int idx = clamp(i, 0, hm) * w + x;
                rsum += r[idx];
                gsum += g[idx];
                bsum += b[idx];
            }
            for (int y = 0; y < h; y++) {
                int idx = y * w + x;
                pix[idx] = 0xff000000 | ((rsum / div) << 16) | ((gsum / div) << 8) | (bsum / div);
                int idxAdd = clamp(y + radius + 1, 0, hm) * w + x;
                int idxSub = clamp(y - radius, 0, hm) * w + x;
                rsum += r[idxAdd] - r[idxSub];
                gsum += g[idxAdd] - g[idxSub];
                bsum += b[idxAdd] - b[idxSub];
            }
        }
        bitmap.setPixels(pix, 0, w, 0, 0, w, h);
        return bitmap;
    }
}
