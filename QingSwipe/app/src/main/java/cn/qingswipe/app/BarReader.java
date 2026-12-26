package cn.qingswipe.app;

/** Detect a light circular thumb on a thin horizontal track. No fixed coordinates or app IDs. */
final class BarReader {
    static float fraction(int[] pixels, int w, int h) {
        int min = Math.max(3, w / 260), max = Math.max(min + 2, w / 26);
        int best = 0, at = -1;
        for (int y = min / 2; y < h - min / 2; y++) {
            int row = y * w;
            for (int x = w / 55; x < w - w / 55; x++) {
                if (!bright(pixels[row+x])) continue;
                int start = x;
                while (x < w && bright(pixels[row+x])) x++;
                int width = x - start;
                if (width < min || width > max) continue;
                int cx = (x + start - 1) / 2;
                int top = y, bottom = y;
                while (top > 0 && y-top <= max && bright(pixels[(top-1)*w+cx])) top--;
                while (bottom < h-1 && bottom-y <= max && bright(pixels[(bottom+1)*w+cx])) bottom++;
                int height = bottom - top + 1;
                if (height < min || height > max || Math.abs(height-width) > width*.4f
                        || Math.abs((top+bottom)/2 - y) > 1) continue;
                // A real seek track runs under the thumb to both sides across the player.
                int gap = Math.max(2, height * 3 / 4);
                if (y < gap || y + gap >= h) continue;
                int score = 0;
                for (int k = 1; k < 24; k++) {
                    int p = row + k * w / 24;
                    int line = light(pixels[p]);
                    int before = light(pixels[p-gap*w]), after = light(pixels[p+gap*w]);
                    if (line >= Math.min(before,after)+12 && Math.abs(line-before) > 6
                            && Math.abs(line-after) > 6) score++;
                }
                if (score >= 15 && score > best) { best = score; at = cx; }
            }
        }
        if (at < 0) return -1;
        return Math.max(0, Math.min(1, (at / (float)w - .028f) / .944f));
    }
    private static int light(int pixel) {
        return ((pixel >> 16 & 255) + (pixel >> 8 & 255) + (pixel & 255)) / 3;
    }
    private static boolean bright(int p) {
        return (p & 255) > 221 && (p >> 8 & 255) > 221 && (p >> 16 & 255) > 221;
    }
}
