package com.yaad.pul;

import android.app.Activity;
import android.content.SharedPreferences;
import android.content.Context;
import android.graphics.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.*;

public class MainActivity extends Activity {
    static final int END = 200;
    final int[][] map = new int[END + 30][3];          // 0 floor, 1 gaddha, 2 deewar
    final boolean[][] body = new boolean[END + 30][3];
    SharedPreferences save;
    int lane = 1, deaths = 0, unused;
    float z = 0, x = 0, wait = 0;
    boolean won = false;
    long last = 0;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        SharedPreferences log = getSharedPreferences("log", MODE_PRIVATE);
        Thread.UncaughtExceptionHandler old = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            log.edit().putString("crash", android.util.Log.getStackTraceString(e)).commit();
            old.uncaughtException(t, e);
        });
        String crash = log.getString("crash", null);
        if (crash != null) {
            log.edit().clear().apply();
            TextView tv = new TextView(this);
            tv.setText(crash);
            tv.setTextIsSelectable(true);
            tv.setPadding(30, 90, 30, 30);
            ScrollView sv = new ScrollView(this);
            sv.addView(tv);
            setContentView(sv);
            return;
        }
        save = getSharedPreferences("yaad", MODE_PRIVATE);
        Random rnd = new Random(7);
        for (int r = 8; r < END; r += 4) {
            int k = rnd.nextInt(4), l = rnd.nextInt(3);
            if (k == 0) { map[r][0] = map[r][1] = map[r][2] = 1; }
            else {
                map[r][l] = k == 1 ? 1 : 2;
                if (k == 3) map[r][(l + 1) % 3] = 2;
            }
        }
        for (String s : save.getStringSet("bodies", new HashSet<>())) {
            String[] p = s.split(",");
            body[Integer.parseInt(p[0])][Integer.parseInt(p[1])] = true;
            deaths++;
        }
        setContentView(new Game(this));
    }

    void reset() {
        for (boolean[] row : body) Arrays.fill(row, false);
        save.edit().clear().apply();
        deaths = 0; z = 0; lane = 1; won = false;
    }

    @Override protected void onResume() { super.onResume(); last = 0; }

    void update(float dt) {
        if (won) return;
        if (wait > 0) {
            wait -= dt;
            if (wait <= 0) { z = 0; lane = 1; }
            return;
        }
        z += dt * 5;
        int r = Math.round(z);
        if (r >= END) { won = true; return; }
        if (map[r][lane] != 0 && !body[r][lane]) {
            body[r][lane] = true;
            deaths++;
            wait = 1;
            Set<String> set = new HashSet<>(save.getStringSet("bodies", new HashSet<>()));
            set.add(r + "," + lane);
            save.edit().putStringSet("bodies", set).apply();
        }
    }

    class Game extends View {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path path = new Path();
        float w, h, camZ;

        Game(Context c) { super(c); }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                if (won) reset();
                else if (wait <= 0) lane = Math.max(0, Math.min(2, lane + (e.getX() < w / 2 ? -1 : 1)));
            }
            return true;
        }

        // chaar 3D points (x, y, z) ko screen par ek face banata hai
        void face(Canvas c, int color, float shade, float... p) {
            path.reset();
            for (int i = 0; i < 12; i += 3) {
                float f = w * .9f / (p[i + 2] - camZ);
                float sx = w / 2 + p[i] * f, sy = h * .3f + (3.2f - p[i + 1]) * f;
                if (i == 0) path.moveTo(sx, sy); else path.lineTo(sx, sy);
            }
            path.close();
            paint.setColor(Color.rgb((int) (Color.red(color) * shade), (int) (Color.green(color) * shade), (int) (Color.blue(color) * shade)));
            c.drawPath(path, paint);
        }

        void box(Canvas c, float x, float y, float z, float sx, float sy, float sz, int color) {
            float a = x - sx / 2, b = x + sx / 2, d = y - sy / 2, t = y + sy / 2, n = z - sz / 2, f = z + sz / 2;
            if (n - camZ < .5f) return;
            face(c, color, 1f, a, t, n, b, t, n, b, t, f, a, t, f);
            face(c, color, .7f, a, d, n, b, d, n, b, t, n, a, t, n);
            if (x < -.3f) face(c, color, .5f, b, d, n, b, d, f, b, t, f, b, t, n);
            if (x > .3f) face(c, color, .5f, a, d, n, a, d, f, a, t, f, a, t, n);
        }

        @Override protected void onDraw(Canvas c) {
            long now = System.nanoTime();
            float dt = last == 0 ? 0 : Math.min(.05f, (now - last) / 1e9f);
            last = now;
            update(dt);
            x += ((lane - 1) - x) * Math.min(1, dt * 15);
            w = getWidth();
            h = getHeight();
            camZ = z - 3;
            c.drawColor(0xff0d0a1f);
            int here = Math.round(z);
            for (int r = here + 24; r >= Math.max(0, here - 1); r--) {
                if (r >= map.length) continue;
                for (int l : new int[]{0, 2, 1}) {
                    int t = map[r][l];
                    boolean d = body[r][l];
                    if (t != 1) box(c, l - 1, -.25f, r, .94f, .4f, .94f, r >= END ? 0xffffcc33 : 0xff405999);
                    if (t == 2 && !d) box(c, l - 1, .45f, r, .9f, 1, .5f, 0xffe6404d);
                    if (d) box(c, l - 1, t == 1 ? -.25f : 0, r, .8f, t == 1 ? .4f : .1f, .8f, 0xff80e6d9);
                }
                if (r == here && wait <= 0) box(c, x, .3f, z, .55f, .7f, .55f, 0xffffbf33);
            }
            paint.setColor(Color.WHITE);
            paint.setTextSize(w / 20);
            c.drawText(won ? "Jeet gaye! " + deaths + " qurbani. Tap karo" : "Doori " + (int) z + "/" + END + "   Qurbani " + deaths, 40, 120, paint);
            invalidate();
        }
    }
}
