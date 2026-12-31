package com.yaad.pul;

import android.app.Activity;
import android.content.SharedPreferences;
import android.opengl.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.nio.*;
import java.util.*;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public class MainActivity extends Activity implements GLSurfaceView.Renderer {
    static final int END = 200;
    final int[][] map = new int[END + 30][3];          // 0 floor, 1 gaddha, 2 deewar
    final boolean[][] body = new boolean[END + 30][3];
    GLSurfaceView gl;
    TextView hud;
    SharedPreferences save;
    int lane = 1, deaths = 0, prog, uPos, uCol, uMvp, aPos, aShade, shown = -1;
    float z = 0, x = 0, wait = 0;
    boolean won = false;
    long last = 0;
    final float[] proj = new float[16], view = new float[16], vp = new float[16], m = new float[16], mvp = new float[16];
    FloatBuffer cube;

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
        gl = new GLSurfaceView(this);
        gl.setEGLContextClientVersion(2);
        gl.setRenderer(this);
        gl.setOnTouchListener((v, e) -> {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                boolean left = e.getX() < v.getWidth() / 2f;
                gl.queueEvent(() -> {
                    if (won) reset();
                    else if (wait <= 0) lane = Math.max(0, Math.min(2, lane + (left ? -1 : 1)));
                });
            }
            return true;
        });
        hud = new TextView(this);
        hud.setTextSize(20);
        hud.setTextColor(0xffffffff);
        hud.setPadding(40, 90, 40, 0);
        FrameLayout f = new FrameLayout(this);
        f.addView(gl);
        f.addView(hud);
        setContentView(f);
    }

    void reset() {
        for (boolean[] row : body) Arrays.fill(row, false);
        save.edit().clear().apply();
        deaths = 0; z = 0; lane = 1; won = false; shown = -1;
    }

    @Override protected void onPause() { super.onPause(); if (gl != null) gl.onPause(); }
    @Override protected void onResume() { super.onResume(); last = 0; if (gl != null) gl.onResume(); }

    int shader(int type, String src) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        return s;
    }

    public void onSurfaceCreated(GL10 g, EGLConfig c) {
        prog = GLES20.glCreateProgram();
        GLES20.glAttachShader(prog, shader(GLES20.GL_VERTEX_SHADER,
            "uniform mat4 m;attribute vec3 p;attribute float s;varying float v;void main(){v=s;gl_Position=m*vec4(p,1.0);}"));
        GLES20.glAttachShader(prog, shader(GLES20.GL_FRAGMENT_SHADER,
            "precision mediump float;uniform vec3 c;varying float v;void main(){gl_FragColor=vec4(c*v,1.0);}"));
        GLES20.glLinkProgram(prog);
        uMvp = GLES20.glGetUniformLocation(prog, "m");
        uCol = GLES20.glGetUniformLocation(prog, "c");
        aPos = GLES20.glGetAttribLocation(prog, "p");
        aShade = GLES20.glGetAttribLocation(prog, "s");
        // har face: 2 triangles, x y z shade
        float[] data = new float[6 * 6 * 4];
        int[][] q = {{0,0},{1,0},{1,1},{0,0},{1,1},{0,1}};
        float[] shade = {.6f, .75f, .4f, 1f, .5f, .85f};
        int n = 0;
        for (int face = 0; face < 6; face++)
            for (int[] uv : q) {
                float[] p = new float[3];
                int axis = face / 2;
                p[axis] = face % 2 - .5f;
                p[(axis + 1) % 3] = uv[0] - .5f;
                p[(axis + 2) % 3] = uv[1] - .5f;
                for (float val : p) data[n++] = val;
                data[n++] = shade[face];
            }
        cube = ByteBuffer.allocateDirect(data.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        cube.put(data);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glClearColor(.05f, .04f, .12f, 1);
    }

    public void onSurfaceChanged(GL10 g, int w, int h) {
        GLES20.glViewport(0, 0, w, h);
        Matrix.perspectiveM(proj, 0, 65, (float) w / h, .1f, 60);
    }

    void box(float px, float py, float pz, float sx, float sy, float sz, float r, float gr, float b) {
        Matrix.setIdentityM(m, 0);
        Matrix.translateM(m, 0, px, py, -pz);
        Matrix.scaleM(m, 0, sx, sy, sz);
        Matrix.multiplyMM(mvp, 0, vp, 0, m, 0);
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0);
        GLES20.glUniform3f(uCol, r, gr, b);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 36);
    }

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

    public void onDrawFrame(GL10 g) {
        long now = System.nanoTime();
        float dt = last == 0 ? 0 : Math.min(.05f, (now - last) / 1e9f);
        last = now;
        update(dt);
        x += ((lane - 1) - x) * Math.min(1, dt * 15);

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        GLES20.glUseProgram(prog);
        cube.position(0);
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 16, cube);
        cube.position(3);
        GLES20.glVertexAttribPointer(aShade, 1, GLES20.GL_FLOAT, false, 16, cube);
        GLES20.glEnableVertexAttribArray(aPos);
        GLES20.glEnableVertexAttribArray(aShade);
        Matrix.setLookAtM(view, 0, 0, 3.5f, -z + 3.5f, 0, 0, -z - 3, 0, 1, 0);
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0);

        int start = Math.max(0, Math.round(z) - 3);
        for (int r = start; r < Math.min(map.length, start + 30); r++)
            for (int l = 0; l < 3; l++) {
                int t = map[r][l];
                boolean d = body[r][l];
                if (t != 1) box(l - 1, -.25f, r, .94f, .4f, .94f, r >= END ? 1 : .25f, r >= END ? .8f : .35f, r >= END ? .2f : .6f);
                if (t == 2 && !d) box(l - 1, .45f, r, .9f, 1, .5f, .9f, .25f, .3f);
                if (d) box(l - 1, t == 1 ? -.25f : 0, r, .8f, t == 1 ? .4f : .1f, .8f, .5f, .9f, .85f);
            }
        if (wait <= 0) box(x, .3f, z, .55f, .7f, .55f, 1, .75f, .2f);

        int key = won ? -2 : (int) z * 1000 + deaths;
        if (key != shown) {
            shown = key;
            String text = won ? "Jeet gaye! " + deaths + " qurbani.\nNaya khel: tap karo"
                              : "Doori " + (int) z + "/" + END + "   Qurbani " + deaths;
            runOnUiThread(() -> hud.setText(text));
        }
    }
}
