package com.onda.tv;

import android.graphics.Bitmap;

/** sfocatura veloce (box blur a 3 passate) su bitmap già rimpicciolita */
final class Blur {
    static Bitmap apply(Bitmap src, int radius) {
        Bitmap b = src.copy(Bitmap.Config.ARGB_8888, true);
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h], tmp = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        for (int pass = 0; pass < 3; pass++) {
            boxH(px, tmp, w, h, radius);
            boxV(tmp, px, w, h, radius);
        }
        b.setPixels(px, 0, w, 0, 0, w, h);
        return b;
    }

    private static void boxH(int[] in, int[] out, int w, int h, int r) {
        int div = r * 2 + 1;
        for (int y = 0; y < h; y++) {
            int row = y * w, sr = 0, sg = 0, sb = 0;
            for (int i = -r; i <= r; i++) {
                int c = in[row + clamp(i, w)];
                sr += (c >> 16) & 255; sg += (c >> 8) & 255; sb += c & 255;
            }
            for (int x = 0; x < w; x++) {
                out[row + x] = 0xff000000 | ((sr / div) << 16) | ((sg / div) << 8) | (sb / div);
                int a = in[row + clamp(x - r, w)], d = in[row + clamp(x + r + 1, w)];
                sr += ((d >> 16) & 255) - ((a >> 16) & 255);
                sg += ((d >> 8) & 255) - ((a >> 8) & 255);
                sb += (d & 255) - (a & 255);
            }
        }
    }

    private static void boxV(int[] in, int[] out, int w, int h, int r) {
        int div = r * 2 + 1;
        for (int x = 0; x < w; x++) {
            int sr = 0, sg = 0, sb = 0;
            for (int i = -r; i <= r; i++) {
                int c = in[clamp(i, h) * w + x];
                sr += (c >> 16) & 255; sg += (c >> 8) & 255; sb += c & 255;
            }
            for (int y = 0; y < h; y++) {
                out[y * w + x] = 0xff000000 | ((sr / div) << 16) | ((sg / div) << 8) | (sb / div);
                int a = in[clamp(y - r, h) * w + x], d = in[clamp(y + r + 1, h) * w + x];
                sr += ((d >> 16) & 255) - ((a >> 16) & 255);
                sg += ((d >> 8) & 255) - ((a >> 8) & 255);
                sb += (d & 255) - (a & 255);
            }
        }
    }

    private static int clamp(int v, int n) { return v < 0 ? 0 : (v >= n ? n - 1 : v); }
}
