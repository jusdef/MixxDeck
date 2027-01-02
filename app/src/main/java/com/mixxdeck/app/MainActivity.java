package com.mixxdeck.app;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.provider.DocumentsContract;
import android.text.*;
import android.view.*;
import android.hardware.display.DisplayManager;
import android.widget.*;
import android.app.DownloadManager;
import java.io.*;
import java.net.*;
import org.json.JSONObject;
import java.util.*;
import java.util.concurrent.*;

/**
 * MixxDeck 0.1.10 — an original retro frontend for Android handhelds.
 * Launcher icon: puzzle M on vinyl (7B). Splash: groove M (9B).
 * Library scanning via SAF, RetroArch-first launching, standalone fallback.
 * No ROMs, BIOS, emulators or cores are bundled.
 */
public class MainActivity extends Activity {
    // ---------- palette ----------
    static final int BG = 0xFF0B1220, PANEL = 0xFF14213A, PANEL2 = 0xFF1B2C4D;
    static final int TEXT = 0xFFF2F5FA, MUTED = 0xFF9FB2CC, RED = 0xFFED174C;
    static final int[] ACCENTS = {0xFF006BB6, 0xFFED174C, 0xFF00A651, 0xFFF5A800, 0xFF7B2FF7, 0xFF00B8C4};
    static final String[] ACCENT_NAMES = {"Sixers Blue","Sixers Red","Green","Gold","Purple","Teal"};

    // ---------- in-app updates ----------
    // Update manifest hosted on GitHub (jusdef/MixxDeck); APKs live in releases/.
    // The URL is editable in Settings > Updates (persisted) if hosting ever moves.
    // Manifest format: {"versionCode":5,"versionName":"0.1.4","apkUrl":"https://…/mixxdeck-0.1.4.apk","notes":"…"}
    static final String DEFAULT_UPDATE_MANIFEST_URL =
            "https://raw.githubusercontent.com/jusdef/MixxDeck/main/update-manifest.json";
    static final long UPDATE_CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000; // once a day

    SharedPreferences prefs;
    int accent, cols;
    final List<Uri> rootUris = new ArrayList<>();
    final List<Game> games = new ArrayList<>();
    final Map<String, List<Game>> bySystem = new LinkedHashMap<>();
    Set<String> favorites = new HashSet<>();
    List<String> recents = new ArrayList<>();
    LinearLayout content;
    TextView statusLine;
    final ExecutorService io = Executors.newFixedThreadPool(3);
    final Map<String, Bitmap> artCache = new HashMap<>();
    String currentView = "home";
    View firstFocus;
    long lastStickMove = 0;
    int gamesLimit = 240;
    // cached update info (from last successful check, persisted)
    int updateVersionCode = 0;
    String updateVersionName = "", updateApkUrl = "", updateNotes = "";
    long pendingDownloadId = -1;
    BroadcastReceiver downloadReceiver;
    CompanionPanel companion;
    Game companionGame;
    Systems.Sys companionSys;
    boolean scraping = false;
    Game pendingArtGame;
    static final int REQ_ART = 43, REQ_BACKUP_SAVE = 44, REQ_BACKUP_OPEN = 45, REQ_FRONTEND_ART = 46;

    static class Game {
        String title, fileName, systemId;
        Uri uri, artUri;
        String key() { return uri.toString(); }
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("mixxdeck", MODE_PRIVATE);
        accent = prefs.getInt("accent", ACCENTS[0]);
        cols = prefs.getInt("cols", 5);
        favorites = new HashSet<>(prefs.getStringSet("favorites", new HashSet<>()));
        String r = prefs.getString("recents", "");
        if (!r.isEmpty()) recents = new ArrayList<>(Arrays.asList(r.split("\n")));
        String roots = prefs.getString("rootUris", null);
        if (roots == null) roots = prefs.getString("rootUri", null); // migrate 0.1.5
        if (roots != null) for (String one : roots.split("\n"))
            if (!one.trim().isEmpty()) rootUris.add(Uri.parse(one.trim()));
        updateVersionCode = prefs.getInt("updateVersionCode", 0);
        updateVersionName = prefs.getString("updateVersionName", "");
        updateApkUrl = prefs.getString("updateApkUrl", "");
        updateNotes = prefs.getString("updateNotes", "");
        buildShell();
        if (!rootUris.isEmpty()) scan(); else showHome();
        showCompanion();
        if (b == null) showSplash();
        maybeAutoCheckForUpdates();
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 99);
        UpdateNotifier.schedule(this);
    }

    @Override protected void onResume() {
        super.onResume();
        showCompanion();
    }
    @Override protected void onPause() {
        // Free the second screen for the emulator we're launching into.
        dismissCompanion();
        super.onPause();
    }

    // ---------- splash (groove M artwork, ~1.2s, tap/key to skip) ----------
    void showSplash() {
        final FrameLayout decor = (FrameLayout) getWindow().getDecorView();
        final ImageView splash = new ImageView(this);
        splash.setImageResource(R.drawable.splash);
        splash.setScaleType(ImageView.ScaleType.FIT_CENTER);
        splash.setBackgroundColor(0xFF101434);
        splash.setClickable(true);
        decor.addView(splash, new FrameLayout.LayoutParams(-1, -1));
        final Handler handler = new Handler(Looper.getMainLooper());
        final Runnable dismiss = new Runnable() {
            @Override public void run() {
                // Remove outright: a fading overlay still intercepts touches/focus.
                splash.setClickable(false);
                splash.setFocusable(false);
                splash.setVisibility(View.GONE);
                if (splash.getParent() != null) decor.removeView(splash);
                focusFirst();
            }
        };
        splash.setOnClickListener(v -> { handler.removeCallbacks(dismiss); dismiss.run(); });
        handler.postDelayed(dismiss, 1200);
    }

    void focusFirst() {
        final View target = (firstFocus != null && firstFocus.isAttachedToWindow())
                ? firstFocus : null;
        content.postDelayed(() -> {
            View t = target;
            if (t == null || !t.isAttachedToWindow()) {
                List<View> all = new ArrayList<>();
                collectFocusables((ViewGroup) getWindow().getDecorView(), all);
                t = all.isEmpty() ? null : all.get(0);
            }
            if (t != null) {
                t.requestFocus();
                t.requestRectangleOnScreen(new Rect(0, 0, t.getWidth(), t.getHeight()), false);
            }
        }, 60);
    }

    void collectFocusables(ViewGroup root, List<View> out) {
        for (int i = 0; i < root.getChildCount(); i++) {
            View v = root.getChildAt(i);
            if (v.getVisibility() != View.VISIBLE) continue;
            if (v.isFocusable() && (v.isClickable() || v instanceof EditText)
                    && v.getWidth() > 0 && v.getHeight() > 0) out.add(v);
            if (v instanceof ViewGroup) collectFocusables((ViewGroup) v, out);
        }
    }

    long lastMoveTime = 0;
    int lastMoveDir = 0;

    boolean isFocusableTarget(View v) {
        return v.getVisibility() == View.VISIBLE && v.isFocusable()
                && (v.isClickable() || v instanceof EditText);
    }

    void focusView(View v) {
        v.requestFocus();
        v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), v.getHeight()), false);
    }

    /**
     * Structural focus movement. Tiles live in horizontal row layouts inside
     * a vertical content column, so navigation follows the grid exactly:
     * left/right = sibling in the row, up/down = same column in the next row.
     * (Pure geometric nearest-center wandered between nav bar, chips and
     * tiles, and a D-pad that reports both a keycode and a hat axis moved
     * twice per press \u2014 the 0.1.5/0.1.6 navigation bug.)
     */
    boolean moveFocus(int dir) {
        long now = System.currentTimeMillis();
        if (dir == lastMoveDir && now - lastMoveTime < 140) return true; // dedupe key+hat
        lastMoveDir = dir; lastMoveTime = now;

        View cur = getCurrentFocus();
        if (cur == null || !cur.isAttachedToWindow()) { focusFirst(); return true; }
        boolean horiz = dir == View.FOCUS_LEFT || dir == View.FOCUS_RIGHT;
        int step = (dir == View.FOCUS_RIGHT || dir == View.FOCUS_DOWN) ? 1 : -1;

        ViewParent parent = cur.getParent();
        if (parent instanceof LinearLayout) {
            LinearLayout row = (LinearLayout) parent;
            int idx = row.indexOfChild(cur);
            if (horiz && row.getOrientation() == LinearLayout.HORIZONTAL) {
                for (int i = idx + step; i >= 0 && i < row.getChildCount(); i += step) {
                    View v = row.getChildAt(i);
                    if (isFocusableTarget(v)) { focusView(v); return true; }
                }
                return true; // edge of row: stay (no wrap, no jump to nav)
            }
            if (!horiz && row.getOrientation() == LinearLayout.HORIZONTAL
                    && row.getParent() instanceof LinearLayout) {
                LinearLayout col = (LinearLayout) row.getParent();
                int rowIdx = col.indexOfChild(row);
                for (int r = rowIdx + step; r >= 0 && r < col.getChildCount(); r += step) {
                    View rowView = col.getChildAt(r);
                    if (rowView instanceof LinearLayout
                            && ((LinearLayout) rowView).getOrientation() == LinearLayout.HORIZONTAL) {
                        LinearLayout target = (LinearLayout) rowView;
                        View best = null; int bestDist = Integer.MAX_VALUE;
                        for (int i = 0; i < target.getChildCount(); i++) {
                            View v = target.getChildAt(i);
                            if (!isFocusableTarget(v)) continue;
                            int d = Math.abs(i - idx);
                            if (d < bestDist) { bestDist = d; best = v; }
                        }
                        if (best != null) { focusView(best); return true; }
                    } else if (isFocusableTarget(rowView)) {
                        focusView(rowView); return true;
                    }
                }
                // Above the first content row sits the nav bar / chips:
                // fall through to geometric for that hop only.
            }
            if (!horiz && row.getOrientation() == LinearLayout.VERTICAL) {
                for (int i = idx + step; i >= 0 && i < row.getChildCount(); i += step) {
                    View v = row.getChildAt(i);
                    if (isFocusableTarget(v)) { focusView(v); return true; }
                    if (v instanceof LinearLayout
                            && ((LinearLayout) v).getOrientation() == LinearLayout.HORIZONTAL) {
                        LinearLayout target = (LinearLayout) v;
                        for (int j = 0; j < target.getChildCount(); j++) {
                            View c = target.getChildAt(j);
                            if (isFocusableTarget(c)) { focusView(c); return true; }
                        }
                    }
                }
                return true;
            }
        }
        return moveFocusGeometric(dir, cur);
    }

    /** Fallback for hops between regions (nav bar <-> content). Strict cone. */
    boolean moveFocusGeometric(int dir, View cur) {
        List<View> all = new ArrayList<>();
        collectFocusables((ViewGroup) getWindow().getDecorView(), all);
        if (all.isEmpty()) return false;
        int[] cl = new int[2]; cur.getLocationOnScreen(cl);
        int cx = cl[0] + cur.getWidth() / 2, cy = cl[1] + cur.getHeight() / 2;
        View best = null; long bestScore = Long.MAX_VALUE;
        for (View v : all) {
            if (v == cur) continue;
            int[] l = new int[2]; v.getLocationOnScreen(l);
            int vx = l[0] + v.getWidth() / 2, vy = l[1] + v.getHeight() / 2;
            int dx = vx - cx, dy = vy - cy;
            long primary, perp;
            if (dir == View.FOCUS_LEFT)       { if (dx >= -4) continue; primary = -dx; perp = Math.abs(dy); }
            else if (dir == View.FOCUS_RIGHT) { if (dx <= 4) continue;  primary = dx;  perp = Math.abs(dy); }
            else if (dir == View.FOCUS_UP)    { if (dy >= -4) continue; primary = -dy; perp = Math.abs(dx); }
            else                              { if (dy <= 4) continue;  primary = dy;  perp = Math.abs(dx); }
            if (perp > primary) continue; // stay inside a 45-degree cone
            long score = primary * 4 + perp * 3;
            if (score < bestScore) { bestScore = score; best = v; }
        }
        if (best != null) focusView(best);
        return true;
    }

    // ---------- shell ----------
    int widthDp() {
        return Math.round(getResources().getDisplayMetrics().widthPixels
                / getResources().getDisplayMetrics().density);
    }
    int effectiveCols(int minTileDp, int maxCols) {
        // Respect the user's Grid columns setting exactly (3-8). Tiles
        // shrink to fit; the old width cap silently ignored 7 and 8.
        return Math.max(2, maxCols);
    }

    void buildShell() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        int w = widthDp();
        boolean narrow = w < 760;

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(narrow ? 10 : 16), dp(8), dp(8), dp(6));
        float logoSize = narrow ? 20 : 26;
        top.addView(tv("Mixx", logoSize, accent, true));
        top.addView(tv("Deck", logoSize, TEXT, true));
        if (w >= 900) top.addView(tv("  your games, one shelf", 13, MUTED, false));

        // Nav lives in its own horizontal scroller: it can never clip off-screen,
        // on any width. Title stays fixed; nav scrolls/shrinks instead.
        HorizontalScrollView navScroll = new HorizontalScrollView(this);
        navScroll.setHorizontalScrollBarEnabled(false);
        navScroll.setFocusable(false);
        navScroll.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setGravity(Gravity.CENTER_VERTICAL);
        nav.addView(navBtn("Home", v -> showHome()));
        nav.addView(navBtn("Favorites", v -> showFavorites()));
        nav.addView(navBtn("Recent", v -> showGames("Recently Played", filterRecents())));
        nav.addView(navBtn("Android Games", v -> showApps(true)));
        nav.addView(navBtn("Apps", v -> showApps(false)));
        nav.addView(navBtn("Search", v -> showSearch()));
        nav.addView(navBtn("RetroArch", v -> showRetroArch()));
        nav.addView(navBtn("Settings", v -> showSettings()));
        navScroll.addView(nav);
        LinearLayout.LayoutParams navLp = new LinearLayout.LayoutParams(0, -2, 1);
        navLp.leftMargin = dp(10);
        top.addView(navScroll, navLp);
        root.addView(top);

        View stripe = new View(this);
        stripe.setBackgroundColor(RED);
        root.addView(stripe, new LinearLayout.LayoutParams(-1, dp(3)));

        statusLine = tv("", 12, MUTED, false);
        statusLine.setPadding(dp(16), dp(4), dp(16), dp(4));
        statusLine.setSingleLine(true);
        statusLine.setEllipsize(TextUtils.TruncateAt.END);
        root.addView(statusLine);

        ScrollView scroll = new ScrollView(this);
        scroll.setFocusable(false);
        scroll.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        scroll.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(8), dp(16), dp(24));
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        updateStatus();
    }

    Button navBtn(String label, View.OnClickListener l) {
        Button btn = new Button(this);
        btn.setText(label); btn.setTextColor(TEXT);
        btn.setTextSize(widthDp() < 760 ? 13 : 14);
        btn.setAllCaps(false); btn.setFocusable(true); btn.setFocusableInTouchMode(true); btn.setClickable(true);
        btn.setSingleLine(true);
        btn.setOnFocusChangeListener((v, f) -> { if (f) v.requestRectangleOnScreen(
            new Rect(0, 0, v.getWidth(), v.getHeight()), false); });
        btn.setBackground(stateBg(PANEL));
        btn.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.leftMargin = dp(6); btn.setLayoutParams(lp);
        btn.setPadding(dp(widthDp() < 760 ? 10 : 14), dp(8), dp(widthDp() < 760 ? 10 : 14), dp(8));
        return btn;
    }

    StateListDrawable stateBg(int fill) {
        GradientDrawable normal = round(fill, dp(10));
        GradientDrawable focused = round(PANEL2, dp(10));
        focused.setStroke(dp(3), accent);
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, focused);
        s.addState(new int[]{android.R.attr.state_pressed}, focused);
        s.addState(new int[]{}, normal);
        return s;
    }
    GradientDrawable round(int color, int radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(radius);
        return g;
    }
    TextView tv(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }
    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    void updateStatus() {
        String ra = retroArchPackage();
        String raTxt = ra == null ? "RetroArch: not installed" : "RetroArch: ready (" + ra + ")";
        String lib = rootUris.isEmpty() ? "No ROM folder selected" : games.size() + " games • " + bySystem.size() + " systems • " + rootUris.size() + (rootUris.size() == 1 ? " folder" : " folders");
        statusLine.setText(lib + "   •   " + raTxt);
    }

    // ---------- home ----------
    void showHome() {
        currentView = "home";
        content.removeAllViews();
        addUpdateBanner();
        if (rootUris.isEmpty()) {
            content.addView(tv("Welcome to MixxDeck", 24, TEXT, true));
            content.addView(tv("\nPick a folder that holds your ROMs. MixxDeck reads ES-DE style system folders " +
                "(nes, snes, gba, psx, psp, nds, arcade…) and never changes your files. " +
                "You can add more folders later in Settings — internal storage and SD card libraries merge into one shelf.\n", 15, MUTED, false));
            Button pick = bigBtn("Choose ROM folder");
            pick.setOnClickListener(v -> pickFolder());
            content.addView(pick);
            firstFocus = pick; focusFirst();
            content.addView(tv("\nRetroArch is the built-in engine. " +
                (retroArchPackage() == null ? "It isn't installed yet — open the RetroArch tab for one-tap setup."
                                            : "Yours is installed and ready."), 15, MUTED, false));
            return;
        }
        // quick rows (scrollable so chips never clip or get squeezed)
        HorizontalScrollView chipScroll = new HorizontalScrollView(this);
        chipScroll.setHorizontalScrollBarEnabled(false);
        chipScroll.setFocusable(false);
        chipScroll.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button fav = bigBtn("★ Favorites (" + filterFavs().size() + ")");
        fav.setOnClickListener(v -> showFavorites());
        Button rec = bigBtn("◷ Recent (" + filterRecents().size() + ")");
        rec.setOnClickListener(v -> showGames("Recently Played", filterRecents()));
        Button all = bigBtn("All games (" + games.size() + ")");
        all.setOnClickListener(v -> showGames("All Games", games));
        Button addFolder = bigBtn("＋ Add folder");
        addFolder.setOnClickListener(v -> pickFolder());
        row.addView(fav); row.addView(rec); row.addView(all); row.addView(addFolder);
        chipScroll.addView(row);
        content.addView(chipScroll);
        if (!updateAvailable()) firstFocus = fav;
        content.addView(tv("\nSystems", 20, TEXT, true));

        final List<Systems.Sys> sysList = new ArrayList<>();
        for (Systems.Sys sys : Systems.ALL) if (bySystem.containsKey(sys.id)) sysList.add(sys);
        sysList.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
        // Manual tile rows (no GridView nested in a ScrollView: that swallowed
        // item clicks and made tiles unreachable by D-pad focus search).
        int sysCols = effectiveCols(150, cols); // exact: setting = tiles per row everywhere
        LinearLayout sysRow = null;
        for (int i = 0; i < sysList.size(); i++) {
            if (i % sysCols == 0) {
                sysRow = new LinearLayout(this);
                sysRow.setOrientation(LinearLayout.HORIZONTAL);
                content.addView(sysRow);
            }
            final Systems.Sys sys = sysList.get(i);
            LinearLayout tile = tileBase();
            ImageView art = new ImageView(this);
            art.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(78)));
            art.setScaleType(ImageView.ScaleType.FIT_CENTER);
            art.setBackground(round(PANEL2, dp(8)));
            art.setImageDrawable(new ConsoleArt(sys.id));
            tile.addView(art);
            TextView name = tv(sys.name, 16, TEXT, true);
            name.setMaxLines(2); name.setEllipsize(TextUtils.TruncateAt.END);
            tile.addView(name);
            tile.addView(tv(bySystem.get(sys.id).size() + " games", 13, MUTED, false));
            tile.addView(tv("\u25b6 " + emulatorLabel(sys), 12, accent, false));
            tile.setTag(sys);
            tile.setOnClickListener(v -> showGames(sys.name, bySystem.get(sys.id)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            lp.setMargins(dp(5), dp(5), dp(5), dp(5));
            tile.setLayoutParams(lp);
            sysRow.addView(tile);
        }
        if (sysRow != null) while (sysRow.getChildCount() < sysCols) {
            View sp = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 1, 1);
            lp.setMargins(dp(5), dp(5), dp(5), dp(5)); sp.setLayoutParams(lp);
            sysRow.addView(sp);
        }
        if (sysList.isEmpty())
            content.addView(tv("\nNo system folders found in that folder yet. Expected subfolders like nes, snes, gba, psx… " +
                "Check Settings to pick a different folder.", 15, MUTED, false));
        focusFirst();
    }

    LinearLayout tileBase() {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setPadding(dp(12), dp(12), dp(12), dp(12));
        tile.setBackground(stateBg(PANEL));
        tile.setFocusable(true);
        tile.setFocusableInTouchMode(true);
        tile.setClickable(true);
        tile.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        tile.setOnFocusChangeListener((v, f) -> {
            v.setScaleX(f ? 1.03f : 1f); v.setScaleY(f ? 1.03f : 1f);
            if (f) {
                v.requestRectangleOnScreen(
                    new Rect(0, 0, v.getWidth(), v.getHeight()), false);
                Object tag = v.getTag();
                if (tag instanceof Game) { companionGame = (Game) tag; companionSys = null; refreshCompanion(); }
                else if (tag instanceof Systems.Sys) { companionSys = (Systems.Sys) tag; companionGame = null; refreshCompanion(); }
            }
        });
        return tile;
    }
    Button bigBtn(String label) {
        Button b = new Button(this);
        b.setText(label); b.setTextColor(TEXT); b.setTextSize(15); b.setAllCaps(false);
        b.setBackground(stateBg(PANEL)); b.setFocusable(true); b.setFocusableInTouchMode(true); b.setClickable(true);
        b.setSingleLine(true);
        b.setOnFocusChangeListener((v, f) -> { if (f) v.requestRectangleOnScreen(
            new Rect(0, 0, v.getWidth(), v.getHeight()), false); });
        b.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.rightMargin = dp(10); lp.bottomMargin = dp(8);
        b.setLayoutParams(lp);
        return b;
    }

    // ---------- games grid ----------
    void showGames(String title, List<Game> list) { gamesLimit = 240; showGamesPage(title, list); }

    void showGamesPage(String title, List<Game> list) {
        currentView = "games";
        content.removeAllViews();
        content.addView(tv(title + "  (" + list.size() + ")", 22, TEXT, true));
        content.addView(tv("Press A / tap to play with the chosen emulator • X / long-press to favorite", 12, MUTED, false));
        final List<Game> items = new ArrayList<>(list);
        Collections.sort(items, (a, b) -> a.title.compareToIgnoreCase(b.title));
        int shown = Math.min(items.size(), gamesLimit);
        int gameCols = effectiveCols(140, cols);
        LinearLayout row = null;
        firstFocus = null;
        for (int i = 0; i < shown; i++) {
            if (i % gameCols == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                content.addView(row);
            }
            final Game g = items.get(i);
            LinearLayout tile = tileBase();
            ImageView iv = new ImageView(MainActivity.this);
            iv.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(100)));
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackground(round(PANEL2, dp(8)));
            if (g.artUri != null) loadArt(g.artUri, iv);
            else iv.setImageDrawable(placeholder(g));
            tile.addView(iv);
            TextView t = tv((favorites.contains(g.key()) ? "★ " : "") + g.title, 14, TEXT, true);
            t.setMaxLines(2); t.setEllipsize(TextUtils.TruncateAt.END);
            tile.addView(t);
            Systems.Sys sys = Systems.BY_ID.get(g.systemId);
            tile.addView(tv(sys == null ? "" : sys.name, 11, MUTED, false));
            tile.setTag(g);
            tile.setOnClickListener(v -> launchGame(g));
            tile.setOnLongClickListener(v -> {
                if (favorites.contains(g.key())) favorites.remove(g.key()); else favorites.add(g.key());
                prefs.edit().putStringSet("favorites", favorites).apply();
                toast(favorites.contains(g.key()) ? "★ Added to favorites" : "Removed from favorites");
                showGamesPage(title, list);
                return true;
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            lp.setMargins(dp(5), dp(5), dp(5), dp(5));
            tile.setLayoutParams(lp);
            row.addView(tile);
            if (firstFocus == null) firstFocus = tile;
        }
        if (row != null) while (row.getChildCount() < gameCols) {
            View sp = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 1, 1);
            lp.setMargins(dp(5), dp(5), dp(5), dp(5)); sp.setLayoutParams(lp);
            row.addView(sp);
        }
        if (items.isEmpty()) content.addView(tv("\nNothing here yet.", 15, MUTED, false));
        if (shown < items.size()) {
            Button more = bigBtn("Show more (" + shown + " of " + items.size() + ")");
            more.setOnClickListener(v -> { gamesLimit += 240; showGamesPage(title, list); });
            content.addView(more);
        }
        focusFirst();
    }

    Drawable placeholder(Game g) {
        return new Drawable() {
            public void draw(Canvas c) {
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setColor(PANEL2); c.drawRect(getBounds(), p);
                p.setColor(accent);
                c.drawRect(getBounds().left, getBounds().bottom - dp(6), getBounds().right, getBounds().bottom, p);
                p.setColor(TEXT); p.setTextSize(dp(28)); p.setTypeface(Typeface.DEFAULT_BOLD);
                String letter = g.title.isEmpty() ? "?" : g.title.substring(0, 1).toUpperCase(Locale.US);
                float w = p.measureText(letter);
                c.drawText(letter, getBounds().centerX() - w / 2, getBounds().centerY() + dp(10), p);
            }
            public void setAlpha(int a) {}
            public void setColorFilter(ColorFilter f) {}
            public int getOpacity() { return PixelFormat.OPAQUE; }
        };
    }

    void loadArt(Uri uri, ImageView iv) {
        String k = uri.toString();
        Bitmap cached = artCache.get(k);
        if (cached != null) { iv.setImageBitmap(cached); return; }
        iv.setTag(k);
        io.execute(() -> {
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inSampleSize = 2;
                Bitmap bmp = BitmapFactory.decodeStream(in, null, o);
                if (bmp != null) {
                    artCache.put(k, bmp);
                    runOnUiThread(() -> { if (k.equals(iv.getTag())) iv.setImageBitmap(bmp); });
                }
            } catch (Exception ignored) {}
        });
    }

    void showFavorites() {
        currentView = "favorites";
        content.removeAllViews();
        List<Game> favGames = filterFavs();
        content.addView(tv("Favorites", 22, TEXT, true));
        content.addView(tv("\nRetro games (" + favGames.size() + ")", 17, TEXT, true));
        if (favGames.isEmpty()) content.addView(tv("No favorite retro games yet \u2014 X / long-press a game to add it.", 13, MUTED, false));
        else {
            Button b = bigBtn("\u2605 Browse favorite retro games (" + favGames.size() + ")");
            b.setOnClickListener(v -> showGames("Favorite Retro Games", favGames));
            content.addView(b);
        }
        content.addView(tv("\nAndroid Games & Apps", 17, TEXT, true));
        content.addView(tv("Loading\u2026", 13, MUTED, false));
        io.execute(() -> {
            PackageManager pm = getPackageManager();
            Set<String> af = prefs.getStringSet("appFavorites", new HashSet<>());
            List<String[]> rows = new ArrayList<>(); // pkg, label, isGame
            for (String pkg : af) {
                try {
                    ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                    if (pm.getLaunchIntentForPackage(pkg) == null) continue;
                    rows.add(new String[]{pkg, String.valueOf(pm.getApplicationLabel(ai)),
                        ai.category == ApplicationInfo.CATEGORY_GAME ? "game" : "app"});
                } catch (Exception ignored) {}
            }
            Collections.sort(rows, (a, b) -> a[1].compareToIgnoreCase(b[1]));
            runOnUiThread(() -> {
                if (!currentView.equals("favorites")) return;
                // Remove loading line (last child) then add sections
                content.removeViewAt(content.getChildCount() - 1);
                int gameCount = 0, appCount = 0;
                for (String[] r : rows) if (r[2].equals("game")) gameCount++; else appCount++;
                content.addView(tv("Favorite Android Games (" + gameCount + ")", 15, TEXT, true));
                if (gameCount == 0) content.addView(tv("None yet \u2014 X / long-press in Android Games to add.", 13, MUTED, false));
                for (String[] r : rows) if (r[2].equals("game")) {
                    Button b = bigBtn("\u2605 " + r[1]);
                    final String pkg = r[0];
                    b.setOnClickListener(v -> launchPackage(pkg));
                    content.addView(b);
                }
                content.addView(tv("\nFavorite Apps (" + appCount + ")", 15, TEXT, true));
                if (appCount == 0) content.addView(tv("None yet \u2014 X / long-press in Apps to add.", 13, MUTED, false));
                for (String[] r : rows) if (!r[2].equals("game")) {
                    Button b = bigBtn("\u2605 " + r[1]);
                    final String pkg = r[0];
                    b.setOnClickListener(v -> launchPackage(pkg));
                    content.addView(b);
                }
                focusFirst();
            });
        });
        focusFirst();
    }
    void launchPackage(String pkg) {
        Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
        if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try { startActivity(launch); } catch (Exception e) { toast("Could not open " + pkg); }
        } else toast("No launcher entry for " + pkg);
    }

    // ---------- Android games & apps ----------
    void showApps(boolean gamesOnly) {
        currentView = gamesOnly ? "androidgames" : "apps";
        content.removeAllViews();
        content.addView(tv(gamesOnly ? "Android Games" : "Apps", 22, TEXT, true));
        content.addView(tv("Loading\u2026", 13, MUTED, false));
        io.execute(() -> {
            PackageManager pm = getPackageManager();
            Intent main = new Intent(Intent.ACTION_MAIN, null);
            main.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> infos = pm.queryIntentActivities(main, 0);
            // Dedupe by package, skip MixxDeck itself.
            Map<String, ResolveInfo> byPkg = new TreeMap<>();
            for (ResolveInfo ri : infos) {
                String pkg = ri.activityInfo.packageName;
                if (pkg.equals(getPackageName())) continue;
                boolean isGame = ri.activityInfo.applicationInfo.category
                        == ApplicationInfo.CATEGORY_GAME;
                if (gamesOnly != isGame) continue;
                byPkg.put(pkg, ri);
            }
            List<ResolveInfo> apps = new ArrayList<>(byPkg.values());
            Collections.sort(apps, (a, b) -> String.valueOf(a.loadLabel(pm))
                    .compareToIgnoreCase(String.valueOf(b.loadLabel(pm))));
            runOnUiThread(() -> {
                if (!currentView.equals(gamesOnly ? "androidgames" : "apps")) return;
                content.removeAllViews();
                content.addView(tv((gamesOnly ? "Android Games" : "Apps")
                        + "  (" + apps.size() + ")", 22, TEXT, true));
                content.addView(tv(gamesOnly
                    ? "Games installed on this device \u2022 A / tap to play \u2022 X / long-press to favorite"
                    : "Apps installed on this device \u2022 A / tap to open \u2022 X / long-press to favorite", 12, MUTED, false));
                int appCols = effectiveCols(140, cols);
                LinearLayout row = null;
                firstFocus = null;
                for (int i = 0; i < apps.size(); i++) {
                    if (i % appCols == 0) {
                        row = new LinearLayout(this);
                        row.setOrientation(LinearLayout.HORIZONTAL);
                        content.addView(row);
                    }
                    ResolveInfo ri = apps.get(i);
                    String pkg = ri.activityInfo.packageName;
                    LinearLayout tile = tileBase();
                    ImageView iv = new ImageView(this);
                    iv.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(80)));
                    iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
                    iv.setBackground(round(PANEL2, dp(8)));
                    try { iv.setImageDrawable(ri.loadIcon(pm)); } catch (Exception ignored) {}
                    tile.addView(iv);
                    boolean appFav = prefs.getStringSet("appFavorites", new HashSet<>()).contains(pkg);
                    TextView t = tv((appFav ? "\u2605 " : "") + String.valueOf(ri.loadLabel(pm)), 14, TEXT, true);
                    t.setMaxLines(2); t.setEllipsize(TextUtils.TruncateAt.END);
                    tile.addView(t);
                    tile.addView(tv(pkg, 10, MUTED, false));
                    tile.setOnLongClickListener(v -> {
                        Set<String> af = new HashSet<>(prefs.getStringSet("appFavorites", new HashSet<>()));
                        if (af.contains(pkg)) af.remove(pkg); else af.add(pkg);
                        prefs.edit().putStringSet("appFavorites", af).apply();
                        toast(af.contains(pkg) ? "\u2605 Added to favorites" : "Removed from favorites");
                        showApps(gamesOnly);
                        return true;
                    });
                    tile.setOnClickListener(v -> {
                        Intent launch = pm.getLaunchIntentForPackage(pkg);
                        if (launch != null) {
                            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                            try { startActivity(launch); }
                            catch (Exception e) { toast("Could not open " + pkg); }
                        } else toast("No launcher entry for " + pkg);
                    });
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
                    lp.setMargins(dp(5), dp(5), dp(5), dp(5));
                    tile.setLayoutParams(lp);
                    row.addView(tile);
                    if (firstFocus == null) firstFocus = tile;
                }
                if (row != null) while (row.getChildCount() < appCols) {
                    View sp = new View(this);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 1, 1);
                    lp.setMargins(dp(5), dp(5), dp(5), dp(5)); sp.setLayoutParams(lp);
                    row.addView(sp);
                }
                if (apps.isEmpty()) content.addView(tv(gamesOnly
                    ? "\nNo Android games found on this device."
                    : "\nNo apps found on this device.", 15, MUTED, false));
                focusFirst();
            });
        });
    }

    void showSearch() {
        currentView = "search";
        content.removeAllViews();
        content.addView(tv("Search your library", 22, TEXT, true));
        EditText et = new EditText(this);
        et.setHint("Type a game title…");
        et.setTextColor(TEXT); et.setHintTextColor(MUTED);
        et.setBackground(stateBg(PANEL));
        et.setPadding(dp(14), dp(12), dp(14), dp(12));
        content.addView(et);
        LinearLayout results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        content.addView(results);
        et.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                String q = s.toString().trim().toLowerCase(Locale.US);
                results.removeAllViews();
                if (q.length() < 2) return;
                int shown = 0;
                for (Game g : games) {
                    if (!g.title.toLowerCase(Locale.US).contains(q)) continue;
                    Button bb = bigBtn(g.title + "  —  " + Systems.BY_ID.get(g.systemId).name);
                    bb.setOnClickListener(v -> launchGame(g));
                    results.addView(bb);
                    if (++shown >= 40) break;
                }
                if (shown == 0) results.addView(tv("No matches.", 14, MUTED, false));
            }
            public void afterTextChanged(Editable s) {}
        });
        firstFocus = et; et.requestFocus();
    }

    List<Game> filterFavs() {
        List<Game> out = new ArrayList<>();
        for (Game g : games) if (favorites.contains(g.key())) out.add(g);
        return out;
    }
    List<Game> filterRecents() {
        Map<String, Game> map = new HashMap<>();
        for (Game g : games) map.put(g.key(), g);
        List<Game> out = new ArrayList<>();
        for (String k : recents) if (map.containsKey(k)) out.add(map.get(k));
        return out;
    }

    // ---------- folder picking & scanning ----------
    static final int REQ_FOLDER = 42;
    void pickFolder() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(i, REQ_FOLDER);
    }
    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_FOLDER && res == RESULT_OK && data != null && data.getData() != null) {
            Uri picked = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(picked,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {}
            if (!rootUris.contains(picked)) {
                rootUris.add(picked);
                saveRoots();
                toast("Folder added (" + rootUris.size() + " total) — rescanning…");
            } else toast("That folder is already in MixxDeck");
            scan();
        }
        if (res == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            if (req == REQ_ART && pendingArtGame != null) importArt(pendingArtGame, uri);
            else if (req == REQ_BACKUP_SAVE) writeBackup(uri);
            else if (req == REQ_BACKUP_OPEN) readBackup(uri);
            else if (req == REQ_FRONTEND_ART) importFrontendArt(uri);
        }
    }

    void pickArtFor(Game g) {
        pendingArtGame = g;
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.setType("image/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(i, REQ_ART);
    }
    void importArt(Game g, Uri uri) {
        io.execute(() -> {
            try {
                File dest = scrapedArtFile(g);
                if (dest.getParentFile() != null) dest.getParentFile().mkdirs();
                try (InputStream in = getContentResolver().openInputStream(uri);
                     OutputStream out = new FileOutputStream(dest)) {
                    byte[] buf = new byte[16384]; int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
                g.artUri = Uri.fromFile(dest);
                artCache.remove(g.artUri.toString());
                runOnUiThread(() -> { toast("Art saved for " + g.title); showHome(); });
            } catch (Exception e) {
                runOnUiThread(() -> toast("Could not import that image"));
            }
        });
    }
    void scrapeOne(Game g) {
        toast("Scraping " + g.title + "\u2026");
        io.execute(() -> {
            boolean ok = downloadThumb(g);
            runOnUiThread(() -> { toast(ok ? "Cover found for " + g.title : "No libretro cover matched " + g.title); if (ok) showHome(); });
        });
    }
    // ScreenScraper.fr API (user account required; credentials stay on device)
    static final Map<String,Integer> SS_SYSTEM = new HashMap<>();
    static {
        SS_SYSTEM.put("nes",3); SS_SYSTEM.put("snes",4); SS_SYSTEM.put("gb",9); SS_SYSTEM.put("gbc",10);
        SS_SYSTEM.put("gba",12); SS_SYSTEM.put("n64",14); SS_SYSTEM.put("gc",13); SS_SYSTEM.put("wii",16);
        SS_SYSTEM.put("nds",15); SS_SYSTEM.put("3ds",17); SS_SYSTEM.put("genesis",1); SS_SYSTEM.put("segacd",20);
        SS_SYSTEM.put("saturn",22); SS_SYSTEM.put("dreamcast",23); SS_SYSTEM.put("psx",57); SS_SYSTEM.put("ps2",58);
        SS_SYSTEM.put("psp",61); SS_SYSTEM.put("sms",2); SS_SYSTEM.put("gamegear",21); SS_SYSTEM.put("tg16",31);
        SS_SYSTEM.put("atari2600",26); SS_SYSTEM.put("atari7800",41); SS_SYSTEM.put("atari5200",40);
        SS_SYSTEM.put("sega32x",19); SS_SYSTEM.put("sg1000",109); SS_SYSTEM.put("lynx",28); SS_SYSTEM.put("jaguar",27);
        SS_SYSTEM.put("neogeo",142); SS_SYSTEM.put("arcade",75); SS_SYSTEM.put("mame",75); SS_SYSTEM.put("dos",135);
        SS_SYSTEM.put("amiga",64); SS_SYSTEM.put("c64",66); SS_SYSTEM.put("msx",113); SS_SYSTEM.put("zxspectrum",76);
        SS_SYSTEM.put("colecovision",48); SS_SYSTEM.put("intellivision",115); SS_SYSTEM.put("vectrex",102);
        SS_SYSTEM.put("wonderswan",45); SS_SYSTEM.put("ngp",25); SS_SYSTEM.put("vb",11); SS_SYSTEM.put("fds",106);
        SS_SYSTEM.put("pcfx",72); SS_SYSTEM.put("3do",29); SS_SYSTEM.put("xbox",32); SS_SYSTEM.put("xbox360",33);
        SS_SYSTEM.put("ps3",59); SS_SYSTEM.put("switch",225); SS_SYSTEM.put("wiiu",18); SS_SYSTEM.put("naomi",56);
        SS_SYSTEM.put("atomiswave",53); SS_SYSTEM.put("gameandwatch",52); SS_SYSTEM.put("pokemonmini",211);
    }
    void scrapeScreenScraper(Game g) {
        String user = prefs.getString("ssUser", ""), pass = prefs.getString("ssPass", "");
        if (user.isEmpty() || pass.isEmpty()) { toast("Add your ScreenScraper login in Settings first"); showSettings(); return; }
        Integer sysId = SS_SYSTEM.get(g.systemId);
        if (sysId == null) { toast("ScreenScraper has no mapping for this system yet"); return; }
        toast("ScreenScraper: searching " + g.title + "\u2026");
        io.execute(() -> {
            boolean ok = false;
            try {
                String url = "https://www.screenscraper.fr/api2/jeuInfos.php?devid=mixxdeck&devpassword=mixxdeck"
                    + "&softname=MixxDeck&output=json&ssid=" + URLEncoder.encode(user, "UTF-8")
                    + "&sspassword=" + URLEncoder.encode(pass, "UTF-8")
                    + "&systemeid=" + sysId + "&romtype=rom&romnom=" + URLEncoder.encode(g.fileName, "UTF-8");
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(10000); c.setReadTimeout(15000);
                c.setRequestProperty("User-Agent", "MixxDeck/" + ownVersionName());
                StringBuilder sb = new StringBuilder();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
                    String line; while ((line = r.readLine()) != null) sb.append(line);
                }
                JSONObject root = new JSONObject(sb.toString());
                JSONObject jeu = root.getJSONObject("response").getJSONObject("jeu");
                org.json.JSONArray medias = jeu.getJSONArray("medias");
                String mediaUrl = null;
                for (int i = 0; i < medias.length(); i++) {
                    JSONObject m = medias.getJSONObject(i);
                    String type = m.optString("type", "");
                    if (type.equals("box-2D") || type.equals("box-3D") || type.equals("wheel")) {
                        mediaUrl = m.optString("url", "");
                        if (type.equals("box-2D")) break;
                    }
                }
                if (mediaUrl != null && !mediaUrl.isEmpty()) {
                    HttpURLConnection mc = (HttpURLConnection) new URL(mediaUrl).openConnection();
                    mc.setConnectTimeout(10000); mc.setReadTimeout(15000);
                    File dest = scrapedArtFile(g);
                    if (dest.getParentFile() != null) dest.getParentFile().mkdirs();
                    try (InputStream in = mc.getInputStream(); OutputStream out = new FileOutputStream(dest)) {
                        byte[] buf = new byte[16384]; int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    }
                    if (dest.length() > 512) { g.artUri = Uri.fromFile(dest); artCache.remove(g.artUri.toString()); ok = true; }
                }
            } catch (Exception ignored) {}
            final boolean fok = ok;
            runOnUiThread(() -> { toast(fok ? "ScreenScraper cover saved for " + g.title : "ScreenScraper found no cover (check login/quota)"); if (fok) showHome(); });
        });
    }
    // Settings backup/restore (JSON file; save it to Drive/Dropbox/etc. via the picker)
    void backupSettings() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.setType("application/json");
        i.putExtra(Intent.EXTRA_TITLE, "mixxdeck-settings.json");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(i, REQ_BACKUP_SAVE);
    }
    void restoreSettings() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.setType("*/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(i, REQ_BACKUP_OPEN);
    }
    void writeBackup(Uri uri) {
        io.execute(() -> {
            try {
                JSONObject o = new JSONObject();
                for (Map.Entry<String, ?> e : prefs.getAll().entrySet()) {
                    Object v = e.getValue();
                    if (v instanceof Set) o.put(e.getKey(), new org.json.JSONArray((Set) v));
                    else o.put(e.getKey(), v);
                }
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    out.write(o.toString(2).getBytes("UTF-8"));
                }
                runOnUiThread(() -> toast("Settings backup saved"));
            } catch (Exception e) { runOnUiThread(() -> toast("Backup failed")); }
        });
    }
    void readBackup(Uri uri) {
        io.execute(() -> {
            try {
                StringBuilder sb = new StringBuilder();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(getContentResolver().openInputStream(uri), "UTF-8"))) {
                    String line; while ((line = r.readLine()) != null) sb.append(line);
                }
                JSONObject o = new JSONObject(sb.toString());
                SharedPreferences.Editor ed = prefs.edit();
                java.util.Iterator<String> keys = o.keys();
                while (keys.hasNext()) {
                    String k = keys.next(); Object v = o.get(k);
                    if (v instanceof org.json.JSONArray) {
                        Set<String> set = new HashSet<>();
                        org.json.JSONArray a = (org.json.JSONArray) v;
                        for (int i = 0; i < a.length(); i++) set.add(a.optString(i));
                        ed.putStringSet(k, set);
                    } else if (v instanceof Boolean) ed.putBoolean(k, (Boolean) v);
                    else if (v instanceof Integer) ed.putInt(k, (Integer) v);
                    else if (v instanceof Long) ed.putLong(k, (Long) v);
                    else if (v instanceof Double) ed.putFloat(k, ((Double) v).floatValue());
                    else ed.putString(k, String.valueOf(v));
                }
                ed.apply();
                runOnUiThread(() -> { toast("Settings restored — restart MixxDeck to apply everything"); showSettings(); });
            } catch (Exception e) { runOnUiThread(() -> toast("That file is not a MixxDeck backup")); }
        });
    }
    // Import art from another frontend: pick its art folder; images matched by game name
    void importFrontendArtPicker() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivityForResult(i, REQ_FRONTEND_ART);
    }
    void importFrontendArt(Uri tree) {
        toast("Importing frontend art\u2026");
        io.execute(() -> {
            Map<String, Game> byBase = new HashMap<>();
            for (Game g : games) byBase.put(baseOf(g.fileName).toLowerCase(Locale.US), g);
            int[] count = {0};
            try {
                String rootId = DocumentsContract.getTreeDocumentId(tree);
                importArtLevel(tree, rootId, 0, byBase, count);
            } catch (Exception ignored) {}
            runOnUiThread(() -> { toast("Imported art for " + count[0] + " games"); showHome(); });
        });
    }
    void importArtLevel(Uri tree, String dirId, int depth, Map<String, Game> byBase, int[] count) {
        for (Doc d : children(tree, dirId)) {
            if (d.isDir()) { if (depth < 3) importArtLevel(tree, d.id, depth + 1, byBase, count); continue; }
            String lower = d.name.toLowerCase(Locale.US);
            if (!(lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".webp"))) continue;
            Game g = byBase.get(baseOf(d.name).toLowerCase(Locale.US));
            if (g == null) continue;
            try {
                Uri docUri = DocumentsContract.buildDocumentUriUsingTree(tree, d.id);
                File dest = scrapedArtFile(g);
                if (dest.getParentFile() != null) dest.getParentFile().mkdirs();
                try (InputStream in = getContentResolver().openInputStream(docUri);
                     OutputStream out = new FileOutputStream(dest)) {
                    byte[] buf = new byte[16384]; int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
                g.artUri = Uri.fromFile(dest);
                artCache.remove(g.artUri.toString());
                count[0]++;
            } catch (Exception ignored) {}
        }
    }
    // RetroAchievements: account sync status (username + web API key from retroachievements.org)
    void syncRetroAchievements(TextView status) {
        String user = prefs.getString("raUser", ""), key = prefs.getString("raKey", "");
        if (user.isEmpty() || key.isEmpty()) { toast("Add your RetroAchievements username and API key first"); return; }
        status.setText("Syncing with RetroAchievements\u2026");
        io.execute(() -> {
            String msg;
            try {
                String url = "https://retroachievements.org/API/API_GetUserSummary.php?u="
                    + URLEncoder.encode(user, "UTF-8") + "&y=" + URLEncoder.encode(key, "UTF-8") + "&g=5&a=5";
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(10000); c.setReadTimeout(15000);
                StringBuilder sb = new StringBuilder();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
                    String line; while ((line = r.readLine()) != null) sb.append(line);
                }
                JSONObject o = new JSONObject(sb.toString());
                msg = o.optString("User", user) + " \u2022 " + o.optInt("TotalPoints", 0) + " points \u2022 rank "
                    + o.optString("Rank", "?") + " \u2022 " + o.optInt("TotalTruePoints", 0) + " true points. "
                    + "Achievements unlock in RetroArch when signed in there with the same account.";
                prefs.edit().putString("raSummary", msg).apply();
            } catch (Exception e) { msg = "RetroAchievements sync failed — check username/API key"; }
            final String fmsg = msg;
            runOnUiThread(() -> status.setText(fmsg));
        });
    }
    void editTextPref(String title, String prefKey, boolean password, Runnable after) {
        EditText et = new EditText(this);
        et.setText(prefs.getString(prefKey, ""));
        et.setTextColor(TEXT);
        if (password) et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new AlertDialog.Builder(this).setTitle(title).setView(et)
            .setPositiveButton("Save", (d, w) -> { prefs.edit().putString(prefKey, et.getText().toString().trim()).apply(); if (after != null) after.run(); })
            .setNegativeButton("Cancel", null).show();
    }

    static class Doc { String id, name, mime; boolean isDir() {
        return DocumentsContract.Document.MIME_TYPE_DIR.equals(mime); } }

    List<Doc> children(Uri tree, String parentId) {
        List<Doc> out = new ArrayList<>();
        Uri uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId);
        try (Cursor c = getContentResolver().query(uri, new String[]{
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE}, null, null, null)) {
            if (c != null) while (c.moveToNext()) {
                Doc d = new Doc();
                d.id = c.getString(0); d.name = c.getString(1); d.mime = c.getString(2);
                out.add(d);
            }
        } catch (Exception ignored) {}
        return out;
    }

    void saveRoots() {
        List<String> strs = new ArrayList<>();
        for (Uri u : rootUris) strs.add(u.toString());
        prefs.edit().putString("rootUris", TextUtils.join("\n", strs))
                .putString("rootUri", strs.isEmpty() ? "" : strs.get(0)).apply();
    }

    String folderLabel(Uri tree) {
        try {
            String docId = DocumentsContract.getTreeDocumentId(tree);
            return docId.replace(':', '/');
        } catch (Exception e) { return Uri.decode(tree.toString()); }
    }

    void scan() {
        statusLine.setText("Scanning library…");
        io.execute(() -> {
            List<Game> found = new ArrayList<>();
            for (Uri root : new ArrayList<>(rootUris)) {
                try {
                    String rootId = DocumentsContract.getTreeDocumentId(root);
                    // Picked folder may itself be a system folder (e.g. .../3ds
                    // on internal storage): scan it directly, plus children.
                    String leaf = rootId.substring(rootId.lastIndexOf('/') + 1)
                            .substring(rootId.substring(rootId.lastIndexOf('/') + 1).lastIndexOf(':') + 1);
                    Systems.Sys self = Systems.byAlias(leaf);
                    if (self != null) {
                        Doc d = new Doc(); d.id = rootId; d.name = leaf;
                        d.mime = DocumentsContract.Document.MIME_TYPE_DIR;
                        scanSystem(root, d, self, found);
                    }
                    scanLevel(root, rootId, 0, found);
                } catch (Exception ignored) {}
            }
            // Overlapping folders: drop exact duplicates (same system + file).
            Set<String> seen = new HashSet<>();
            List<Game> deduped = new ArrayList<>();
            for (Game g : found) {
                String k = g.systemId + "|" + g.fileName.toLowerCase(Locale.US);
                if (seen.add(k)) deduped.add(g);
            }
            for (Game g : deduped) if (g.artUri == null) {
                File scraped = scrapedArtFile(g);
                if (scraped.exists()) g.artUri = Uri.fromFile(scraped);
            }
            final List<Game> result = deduped;
            runOnUiThread(() -> {
                games.clear(); games.addAll(result);
                bySystem.clear();
                for (Game g : games) bySystem.computeIfAbsent(g.systemId, k -> new ArrayList<>()).add(g);
                updateStatus();
                showHome();
                toast("Library ready: " + games.size() + " games");
            });
        });
    }

    void scanLevel(Uri tree, String dirId, int depth, List<Game> found) {
        for (Doc d : children(tree, dirId)) {
            if (!d.isDir()) continue;
            Systems.Sys sys = Systems.byAlias(d.name);
            if (sys != null) scanSystem(tree, d, sys, found);
            else if (depth < 1) scanLevel(tree, d.id, depth + 1, found); // e.g. roms/ wrapper
        }
    }

    void scanSystem(Uri tree, Doc sysDir, Systems.Sys sys, List<Game> found) {
        Map<String, Uri> art = new HashMap<>();
        List<Doc> files = new ArrayList<>();
        collect(tree, sysDir.id, 0, files, art);
        Set<String> exts = new HashSet<>(Arrays.asList(sys.exts));
        for (Doc f : files) {
            String ext = extOf(f.name);
            if (!exts.contains(ext)) continue;
            if (f.name.toLowerCase(Locale.US).startsWith(".")) continue;
            Game g = new Game();
            g.fileName = f.name;
            g.title = cleanTitle(f.name);
            g.systemId = sys.id;
            g.uri = DocumentsContract.buildDocumentUriUsingTree(tree, f.id);
            String base = baseOf(f.name).toLowerCase(Locale.US);
            g.artUri = art.get(base);
            if (g.artUri == null) g.artUri = art.get(g.title.toLowerCase(Locale.US));
            found.add(g);
        }
    }

    void collect(Uri tree, String dirId, int depth, List<Doc> files, Map<String, Uri> art) {
        for (Doc d : children(tree, dirId)) {
            String lower = d.name.toLowerCase(Locale.US);
            if (d.isDir()) {
                boolean artDir = lower.equals("images") || lower.equals("media") ||
                        lower.equals("covers") || lower.equals("boxart") || lower.equals("screenshots");
                if (artDir || depth < 2) collect(tree, d.id, depth + 1, files, art);
            } else {
                String ext = extOf(d.name);
                if (ext.equals("png") || ext.equals("jpg") || ext.equals("jpeg") || ext.equals("webp")) {
                    art.put(baseOf(d.name).toLowerCase(Locale.US),
                            DocumentsContract.buildDocumentUriUsingTree(tree, d.id));
                } else files.add(d);
            }
        }
    }

    String extOf(String name) {
        int i = name.lastIndexOf('.');
        return i < 0 ? "" : name.substring(i + 1).toLowerCase(Locale.US);
    }
    String baseOf(String name) {
        int i = name.lastIndexOf('.');
        return i < 0 ? name : name.substring(0, i);
    }
    String cleanTitle(String name) {
        String t = baseOf(name);
        t = t.replaceAll("\\s*\\([^)]*\\)", "").replaceAll("\\s*\\[[^]]*\\]", "");
        t = t.replace('_', ' ').trim();
        return t.isEmpty() ? baseOf(name) : t;
    }

    /** Best-effort real filesystem path from a SAF document URI (RetroArch prefers paths). */
    String realPath(Uri uri) {
        try {
            String docId = DocumentsContract.getDocumentId(uri);
            int colon = docId.indexOf(':');
            if (colon < 0) return null;
            String vol = docId.substring(0, colon), path = docId.substring(colon + 1);
            if (vol.equals("primary")) return "/storage/emulated/0/" + path;
            return "/storage/" + vol + "/" + path;
        } catch (Exception e) { return null; }
    }

    // ---------- RetroArch integration ----------
    String retroArchPackage() {
        for (String[] v : Systems.RETROARCH_VARIANTS)
            if (isInstalled(v[0])) return v[0];
        return null;
    }
    boolean isInstalled(String pkg) {
        try { getPackageManager().getPackageInfo(pkg, 0); return true; }
        catch (Exception e) { return false; }
    }
    String appVersion(String pkg) {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(pkg, 0);
            return pi.versionName == null ? "" : pi.versionName;
        } catch (Exception e) { return ""; }
    }
    String coreFor(Systems.Sys s) {
        if (s.cores.length == 0) return "";
        return prefs.getString("core_" + s.id, s.cores[0]);
    }

    void showRetroArch() {
        currentView = "retroarch";
        content.removeAllViews();
        content.addView(tv("RetroArch Engine", 24, TEXT, true));
        String pkg = retroArchPackage();
        if (pkg == null) {
            content.addView(tv("\nRetroArch is not installed yet. It's free and open source — MixxDeck uses it as " +
                "its engine but doesn't bundle it, so you always get official updates.\n", 15, MUTED, false));
            Button play = bigBtn("Get RetroArch on Google Play");
            play.setOnClickListener(v -> openUrl("https://play.google.com/store/apps/details?id=com.retroarch.aarch64"));
            content.addView(play);
            Button web = bigBtn("Get RetroArch from retroarch.com");
            web.setOnClickListener(v -> openUrl("https://www.retroarch.com/?page=platforms"));
            content.addView(web);
            content.addView(tv("\nTip: on your handhelds the 64-bit build (com.retroarch.aarch64) is the right one.", 14, MUTED, false));
        } else {
            content.addView(tv("\nInstalled: " + pkg + "  •  version " + appVersion(pkg) + "\n", 15, TEXT, false));
            Button open = bigBtn("Open RetroArch");
            open.setOnClickListener(v -> {
                Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
                if (i != null) startActivity(i);
            });
            content.addView(open);
        }
        content.addView(tv("\nDownloading cores (one time, inside RetroArch)", 18, TEXT, true));
        content.addView(tv("1. Open RetroArch\n2. Main Menu → Online Updater → Core Downloader\n" +
            "3. Download the cores listed below for the systems you play\n" +
            "4. Also run Online Updater → Update Core Info Files and Update Assets once\n\n" +
            "MixxDeck launches the exact core you pick per system. If a core is missing, RetroArch will say so — " +
            "come back here, check the name, and grab it in the Core Downloader.", 14, MUTED, false));

        content.addView(tv("\nCore checklist — tap a system to change its core", 18, TEXT, true));
        for (Systems.Sys s : Systems.ALL) {
            if (s.cores.length == 0) continue;
            Button b = bigBtn(s.name + "  →  " + coreFor(s) + "_libretro_android.so");
            b.setOnClickListener(v -> pickCore(s, () -> showRetroArch()));
            content.addView(b);
            if (!s.note.isEmpty()) content.addView(tv("   " + s.note, 12, MUTED, false));
        }
    }

    void pickCore(Systems.Sys s, Runnable after) {
        new AlertDialog.Builder(this)
            .setTitle(s.name + " core")
            .setItems(s.cores, (d, which) -> {
                prefs.edit().putString("core_" + s.id, s.cores[which]).apply();
                toast(s.name + " core: " + s.cores[which]);
                if (after != null) after.run();
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    void openUrl(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
        catch (Exception e) { toast("No browser found for " + url); }
    }

    // ---------- emulator choice ----------
    // Per-system choice persisted as emu_<id>: "auto" (default), "ask",
    // "retroarch", or "pkg:<package>". Auto = MixxDeck's default pick.
    static final Set<String> STANDALONE_PREFERRED =
            new HashSet<>(Arrays.asList("gc", "wii", "3ds", "ps2", "psp"));

    String emuChoice(Systems.Sys sys) { return prefs.getString("emu_" + sys.id, "auto"); }

    /** MixxDeck's default pick for a system: {type, label, pkg} or null. */
    String[] autoEmulator(Systems.Sys sys) {
        String ra = retroArchPackage();
        String[] standalone = null;
        for (String entry : sys.standalone) {
            String[] parts = entry.split("\\|");
            if (parts.length == 2 && isInstalled(parts[1])) {
                standalone = new String[]{"standalone", parts[0], parts[1]};
                break;
            }
        }
        if (STANDALONE_PREFERRED.contains(sys.id) && standalone != null) return standalone;
        if (ra != null && sys.cores.length > 0)
            return new String[]{"retroarch", "RetroArch (" + coreFor(sys) + " core)", ra};
        if (standalone != null) return standalone;
        if (sys.cores.length > 0)
            return new String[]{"retroarch", "RetroArch (" + coreFor(sys) + " core)", ra};
        return null;
    }

    /** The emulator a tap will use right now (null = ask / none). */
    String[] resolvedEmulator(Systems.Sys sys) {
        String choice = emuChoice(sys);
        if (choice.equals("ask")) return null;
        if (choice.equals("retroarch")) {
            String ra = retroArchPackage();
            if (ra != null && sys.cores.length > 0)
                return new String[]{"retroarch", "RetroArch (" + coreFor(sys) + " core)", ra};
            return autoEmulator(sys);
        }
        if (choice.startsWith("pkg:")) {
            String pkg = choice.substring(4);
            if (isInstalled(pkg)) {
                for (String entry : sys.standalone) {
                    String[] parts = entry.split("\\|");
                    if (parts.length == 2 && parts[1].equals(pkg))
                        return new String[]{"standalone", parts[0], pkg};
                }
                return new String[]{"standalone", appLabel(pkg), pkg};
            }
            return autoEmulator(sys);
        }
        return autoEmulator(sys);
    }

    String emulatorLabel(Systems.Sys sys) {
        if (emuChoice(sys).equals("ask")) return "Ask every time";
        String[] r = resolvedEmulator(sys);
        return r == null ? "No emulator found" : r[1];
    }


    String appLabel(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Exception e) { return pkg; }
    }

    /** Choose ANY installed launchable app as this system's emulator. */
    void pickInstalledApp(Systems.Sys sys, Runnable after) {
        Intent main = new Intent(Intent.ACTION_MAIN);
        main.addCategory(Intent.CATEGORY_LAUNCHER);
        Map<String, String> byPkg = new TreeMap<>();
        for (ResolveInfo ri : getPackageManager().queryIntentActivities(main, 0)) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(getPackageName())) continue;
            byPkg.put(pkg, ri.loadLabel(getPackageManager()).toString());
        }
        List<String[]> apps = new ArrayList<>();
        for (Map.Entry<String, String> e : byPkg.entrySet())
            apps.add(new String[]{e.getValue(), e.getKey()});
        Collections.sort(apps, (a, b) -> a[0].compareToIgnoreCase(b[0]));

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        EditText search = new EditText(this);
        search.setHint("Type to filter\u2026");
        search.setSingleLine(true);
        box.addView(search);
        ListView list = new ListView(this);
        box.addView(list, new LinearLayout.LayoutParams(-1, dp(420)));
        final List<String[]> shown = new ArrayList<>(apps);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_list_item_1, new ArrayList<>());
        list.setAdapter(adapter);
        Runnable refill = () -> {
            String q = search.getText().toString().toLowerCase();
            shown.clear();
            adapter.clear();
            for (String[] a : apps) {
                if (q.isEmpty() || a[0].toLowerCase().contains(q)
                        || a[1].toLowerCase().contains(q)) {
                    shown.add(a);
                    adapter.add(a[0]);
                }
            }
            adapter.notifyDataSetChanged();
        };
        refill.run();
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
            public void onTextChanged(CharSequence c, int a, int b, int d) { refill.run(); }
            public void afterTextChanged(Editable e) {}
        });
        AlertDialog dlg = new AlertDialog.Builder(this)
            .setTitle(sys.name + " \u2014 pick any installed app")
            .setView(box)
            .setNegativeButton("Cancel", null)
            .create();
        list.setOnItemClickListener((parent, view, pos, id) -> {
            String[] a = shown.get(pos);
            prefs.edit().putString("emu_" + sys.id, "pkg:" + a[1]).apply();
            toast(sys.name + " \u2192 " + a[0]);
            dlg.dismiss();
            if (after != null) after.run();
        });
        dlg.show();
    }

    void pickEmulator(Systems.Sys sys, Runnable after) {
        final List<String> labels = new ArrayList<>();
        final List<String> values = new ArrayList<>();
        String[] auto = autoEmulator(sys);
        labels.add("Auto \u2014 MixxDeck default" + (auto == null ? "" : " (" + auto[1] + ")"));
        values.add("auto");
        labels.add("Ask every time");
        values.add("ask");
        if (sys.cores.length > 0) {
            labels.add("RetroArch \u2014 " + coreFor(sys) + " core"
                    + (retroArchPackage() == null ? " (not installed)" : ""));
            values.add("retroarch");
        }
        for (String entry : sys.standalone) {
            String[] parts = entry.split("\\|");
            if (parts.length != 2) continue;
            labels.add(parts[0] + (isInstalled(parts[1]) ? "" : " (not installed)"));
            values.add("pkg:" + parts[1]);
        }
        String current = emuChoice(sys);
        if (current.startsWith("pkg:") && !values.contains(current)) {
            String pkg = current.substring(4);
            labels.add(appLabel(pkg) + (isInstalled(pkg) ? "" : " (not installed)"));
            values.add(current);
        }
        labels.add("Other installed app\u2026");
        values.add("__other__");
        int checked = values.indexOf(current);
        new AlertDialog.Builder(this)
            .setTitle(sys.name + " opens with\u2026")
            .setSingleChoiceItems(labels.toArray(new String[0]), checked, (d, which) -> {
                if (values.get(which).equals("__other__")) {
                    d.dismiss();
                    pickInstalledApp(sys, after);
                    return;
                }
                prefs.edit().putString("emu_" + sys.id, values.get(which)).apply();
                toast(sys.name + " \u2192 " + labels.get(which));
                d.dismiss();
                if (after != null) after.run();
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    // ---------- launching ----------
    void launchGame(Game g) {
        Systems.Sys sys = Systems.BY_ID.get(g.systemId);
        String[] r = resolvedEmulator(sys);
        if (r == null) { launchDialog(g); return; }
        toast("Launching " + g.title + " in " + r[1] + "\u2026");
        if (r[0].equals("retroarch")) launchRetroArch(g, sys, r[2]);
        else launchStandalone(g, r[2]);
    }

    void launchDialog(Game g) {
        Systems.Sys sys = Systems.BY_ID.get(g.systemId);
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        String ra = retroArchPackage();
        if (ra != null && sys.cores.length > 0) {
            labels.add("\u25b6 RetroArch \u2014 " + coreFor(sys) + " core");
            actions.add(() -> launchRetroArch(g, sys, ra));
        }
        for (String entry : sys.standalone) {
            String[] parts = entry.split("\\|");
            if (parts.length == 2 && isInstalled(parts[1])) {
                labels.add("\u25b6 " + parts[0]);
                final String p = parts[1];
                actions.add(() -> launchStandalone(g, p));
            }
        }
        if (labels.isEmpty()) {
            labels.add("No emulator found \u2014 open RetroArch setup");
            actions.add(() -> showRetroArch());
        }
        labels.add(favorites.contains(g.key()) ? "\u2605 Remove from favorites" : "\u2605 Add to favorites");
        actions.add(() -> {
            if (favorites.contains(g.key())) favorites.remove(g.key()); else favorites.add(g.key());
            prefs.edit().putStringSet("favorites", favorites).apply();
        });
        labels.add("Change " + sys.name + " emulator\u2026 (now: " + emulatorLabel(sys) + ")");
        actions.add(() -> pickEmulator(sys, null));
        if (sys.cores.length > 0) {
            labels.add("Change " + sys.name + " RetroArch core\u2026");
            actions.add(() -> pickCore(sys, null));
        }
        labels.add("Upload art for this game\u2026");
        actions.add(() -> pickArtFor(g));
        labels.add("Scrape art for this game (libretro)");
        actions.add(() -> scrapeOne(g));
        labels.add("Scrape art for this game (ScreenScraper)");
        actions.add(() -> scrapeScreenScraper(g));
        if (!sys.note.isEmpty()) {
            labels.add("\u2139 " + sys.note);
            actions.add(() -> toast(sys.note));
        }
        // NOTE: no setMessage() here \u2014 message + items together collapses the
        // item list off-screen on handheld displays (the 0.1.4 launch bug).
        new AlertDialog.Builder(this)
            .setTitle(g.title + "  \u2022  " + sys.name)
            .setItems(labels.toArray(new String[0]), (d, which) -> actions.get(which).run())
            .setNegativeButton("Close", null)
            .show();
    }

    void markRecent(Game g) {
        recents.remove(g.key());
        recents.add(0, g.key());
        while (recents.size() > 30) recents.remove(recents.size() - 1);
        prefs.edit().putString("recents", TextUtils.join("\n", recents)).apply();
    }

    void launchRetroArch(Game g, Systems.Sys sys, String pkg) {
        String romPath = realPath(g.uri);
        String core = coreFor(sys);
        try { grantUriPermission(pkg, g.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
        catch (Exception ignored) {}
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.setComponent(new ComponentName(pkg, "com.retroarch.browser.retroactivity.RetroActivityFuture"));
        i.putExtra("ROM", romPath != null ? romPath : g.uri.toString());
        i.putExtra("LIBRETRO", "/data/data/" + pkg + "/cores/" + core + "_libretro_android.so");
        i.putExtra("CONFIGFILE", "/storage/emulated/0/Android/data/" + pkg + "/files/retroarch.cfg");
        i.putExtra("IME", "com.android.inputmethod.latin/.LatinIME");
        try {
            ApplicationInfo ai = getPackageManager().getApplicationInfo(pkg, 0);
            i.putExtra("DATADIR", ai.dataDir);
            i.putExtra("APK", ai.sourceDir);
        } catch (Exception ignored) {}
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
            markRecent(g);
        } catch (Exception e) {
            new AlertDialog.Builder(this)
                .setTitle("Couldn't start RetroArch directly")
                .setMessage("RetroArch refused the launch (" + e.getMessage() + ").\n\n" +
                    "Checklist:\n\u2022 Core downloaded? Online Updater \u2192 Core Downloader \u2192 " + core + "\n" +
                    "\u2022 ROM folder readable by RetroArch? Grant it storage access in Android Settings \u2192 Apps \u2192 RetroArch \u2192 Permissions.\n\n" +
                    "Opening RetroArch so you can check.")
                .setPositiveButton("Open RetroArch", (d, w) -> {
                    Intent li = getPackageManager().getLaunchIntentForPackage(pkg);
                    if (li != null) startActivity(li);
                })
                .setNegativeButton("Close", null).show();
        }
    }

    void launchStandalone(Game g, String pkg) {
        try { grantUriPermission(pkg, g.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
        catch (Exception ignored) {}
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setPackage(pkg);
        i.setDataAndType(g.uri, "*/*");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
            markRecent(g);
        } catch (Exception e) {
            String path = realPath(g.uri);
            boolean ok = false;
            if (path != null) {
                try {
                    Intent i2 = new Intent(Intent.ACTION_VIEW);
                    i2.setPackage(pkg);
                    i2.setDataAndType(Uri.fromFile(new File(path)), "*/*");
                    i2.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(i2);
                    markRecent(g);
                    ok = true;
                } catch (Exception ignored) {}
            }
            if (!ok) toast("That emulator couldn't open the file. Long-press the game for other options.");
        }
    }


    // ---------- companion panel (second display) ----------
    class CompanionPanel extends Presentation {
        LinearLayout root;
        CompanionPanel(Context ctx, Display display) {
            super(ctx, display);
            root = new LinearLayout(ctx);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setBackgroundColor(BG);
            root.setPadding(dp(18), dp(14), dp(18), dp(14));
            setContentView(root);
        }
    }

    Display secondDisplay() {
        try {
            DisplayManager dm = (DisplayManager) getSystemService(DISPLAY_SERVICE);
            Display[] pres = dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION);
            for (Display d : pres)
                if (d.getDisplayId() != Display.DEFAULT_DISPLAY) return d;
            for (Display d : dm.getDisplays())
                if (d.getDisplayId() != Display.DEFAULT_DISPLAY
                        && d.getState() == Display.STATE_ON) return d;
        } catch (Exception ignored) {}
        return null;
    }
    boolean hasSecondDisplay() { return secondDisplay() != null; }

    void showCompanion() {
        if (!prefs.getBoolean("companion", true)) return;
        if (companion != null && companion.isShowing()) { refreshCompanion(); return; }
        Display d = secondDisplay();
        if (d == null) return;
        try {
            companion = new CompanionPanel(this, d);
            companion.show();
            refreshCompanion();
        } catch (Exception e) { companion = null; }
    }
    void dismissCompanion() {
        if (companion != null) {
            try { companion.dismiss(); } catch (Exception ignored) {}
            companion = null;
        }
    }

    Button panelBtn(Context ctx, String label, View.OnClickListener l) {
        Button b = new Button(ctx);
        b.setText(label); b.setTextColor(TEXT); b.setTextSize(17); b.setAllCaps(false);
        b.setBackground(stateBg(PANEL2));
        b.setPadding(dp(18), dp(14), dp(18), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.setMargins(dp(5), dp(5), dp(5), dp(5));
        b.setLayoutParams(lp);
        b.setOnClickListener(l);
        return b;
    }
    TextView panelTv(Context ctx, String s, float size, int color, boolean bold) {
        TextView t = new TextView(ctx);
        t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    void refreshCompanion() {
        if (companion == null || !companion.isShowing()) return;
        final Context ctx = companion.getContext();
        LinearLayout root = companion.root;
        root.removeAllViews();
        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.addView(panelTv(ctx, "Mixx", 22, accent, true));
        head.addView(panelTv(ctx, "Deck companion", 22, TEXT, true));
        head.addView(panelTv(ctx, "   " + games.size() + " games \u2022 " + bySystem.size() + " systems", 14, MUTED, false));
        root.addView(head);
        View stripe = new View(ctx);
        stripe.setBackgroundColor(RED);
        root.addView(stripe, new LinearLayout.LayoutParams(-1, dp(3)));

        if (companionGame != null) {
            final Game g = companionGame;
            final Systems.Sys sys = Systems.BY_ID.get(g.systemId);
            LinearLayout mid = new LinearLayout(ctx);
            mid.setOrientation(LinearLayout.HORIZONTAL);
            mid.setPadding(0, dp(12), 0, dp(6));
            ImageView iv = new ImageView(ctx);
            iv.setLayoutParams(new LinearLayout.LayoutParams(dp(220), dp(220)));
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setBackground(round(PANEL2, dp(10)));
            if (g.artUri != null) loadArt(g.artUri, iv); else iv.setImageDrawable(placeholder(g));
            mid.addView(iv);
            LinearLayout info = new LinearLayout(ctx);
            info.setOrientation(LinearLayout.VERTICAL);
            info.setPadding(dp(16), 0, 0, 0);
            info.addView(panelTv(ctx, g.title, 28, TEXT, true));
            info.addView(panelTv(ctx, sys.name, 17, MUTED, false));
            info.addView(panelTv(ctx, "\u25b6 Opens with: " + emulatorLabel(sys), 16, accent, false));
            info.addView(panelTv(ctx, favorites.contains(g.key()) ? "\u2605 In favorites" : "Not a favorite yet", 15, MUTED, false));
            if (!sys.note.isEmpty()) info.addView(panelTv(ctx, sys.note, 13, MUTED, false));
            mid.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
            root.addView(mid);
            LinearLayout btns = new LinearLayout(ctx);
            btns.setOrientation(LinearLayout.HORIZONTAL);
            btns.addView(panelBtn(ctx, "\u25b6 Play", v -> launchGame(g)));
            btns.addView(panelBtn(ctx, favorites.contains(g.key()) ? "\u2605 Unfavorite" : "\u2605 Favorite", v -> {
                if (favorites.contains(g.key())) favorites.remove(g.key()); else favorites.add(g.key());
                prefs.edit().putStringSet("favorites", favorites).apply();
                refreshCompanion();
            }));
            btns.addView(panelBtn(ctx, "Emulator\u2026", v -> pickEmulator(sys, () -> refreshCompanion())));
            btns.addView(panelBtn(ctx, "Search", v -> showSearch()));
            root.addView(btns);
            return;
        }
        if (companionSys != null) {
            final Systems.Sys sys = companionSys;
            LinearLayout mid = new LinearLayout(ctx);
            mid.setOrientation(LinearLayout.HORIZONTAL);
            mid.setPadding(0, dp(12), 0, dp(6));
            ImageView iv = new ImageView(ctx);
            iv.setLayoutParams(new LinearLayout.LayoutParams(dp(260), dp(180)));
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setBackground(round(PANEL2, dp(10)));
            iv.setImageDrawable(new ConsoleArt(sys.id));
            mid.addView(iv);
            LinearLayout info = new LinearLayout(ctx);
            info.setOrientation(LinearLayout.VERTICAL);
            info.setPadding(dp(16), 0, 0, 0);
            info.addView(panelTv(ctx, sys.name, 28, TEXT, true));
            List<Game> list = bySystem.get(sys.id);
            info.addView(panelTv(ctx, (list == null ? 0 : list.size()) + " games", 17, MUTED, false));
            info.addView(panelTv(ctx, "\u25b6 Opens with: " + emulatorLabel(sys), 16, accent, false));
            mid.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
            root.addView(mid);
            LinearLayout btns = new LinearLayout(ctx);
            btns.setOrientation(LinearLayout.HORIZONTAL);
            btns.addView(panelBtn(ctx, "Browse " + sys.name, v -> {
                List<Game> l = bySystem.get(sys.id);
                if (l != null) showGames(sys.name, l);
            }));
            btns.addView(panelBtn(ctx, "Emulator\u2026", v -> pickEmulator(sys, () -> refreshCompanion())));
            btns.addView(panelBtn(ctx, "Search", v -> showSearch()));
            root.addView(btns);
            return;
        }
        // Home mode: favorites + recents quick launch
        ScrollView scroll = new ScrollView(ctx);
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        List<Game> favs = filterFavs();
        col.addView(panelTv(ctx, "\n\u2605 Favorites", 19, TEXT, true));
        if (favs.isEmpty()) col.addView(panelTv(ctx, "Long-press a game (or press X) to favorite it.", 14, MUTED, false));
        for (int i = 0; i < Math.min(6, favs.size()); i++) {
            final Game g = favs.get(i);
            Button b = panelBtn(ctx, "\u25b6 " + g.title + "  \u2014  " + Systems.BY_ID.get(g.systemId).name,
                    v -> launchGame(g));
            b.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
            col.addView(b);
        }
        List<Game> recs = filterRecents();
        col.addView(panelTv(ctx, "\n\u25f7 Recently played", 19, TEXT, true));
        if (recs.isEmpty()) col.addView(panelTv(ctx, "Games you launch will show up here for one-tap resume.", 14, MUTED, false));
        for (int i = 0; i < Math.min(6, recs.size()); i++) {
            final Game g = recs.get(i);
            Button b = panelBtn(ctx, "\u25b6 " + g.title + "  \u2014  " + Systems.BY_ID.get(g.systemId).name,
                    v -> launchGame(g));
            b.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
            col.addView(b);
        }
        scroll.addView(col);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    // ---------- metadata / box-art scraping ----------
    static final Map<String, String> LIBRETRO_THUMB_SYSTEM = new HashMap<>();
    static {
        LIBRETRO_THUMB_SYSTEM.put("nes", "Nintendo - Nintendo Entertainment System");
        LIBRETRO_THUMB_SYSTEM.put("snes", "Nintendo - Super Nintendo Entertainment System");
        LIBRETRO_THUMB_SYSTEM.put("gb", "Nintendo - Game Boy");
        LIBRETRO_THUMB_SYSTEM.put("gbc", "Nintendo - Game Boy Color");
        LIBRETRO_THUMB_SYSTEM.put("gba", "Nintendo - Game Boy Advance");
        LIBRETRO_THUMB_SYSTEM.put("n64", "Nintendo - Nintendo 64");
        LIBRETRO_THUMB_SYSTEM.put("gc", "Nintendo - GameCube");
        LIBRETRO_THUMB_SYSTEM.put("wii", "Nintendo - Wii");
        LIBRETRO_THUMB_SYSTEM.put("nds", "Nintendo - Nintendo DS");
        LIBRETRO_THUMB_SYSTEM.put("3ds", "Nintendo - Nintendo 3DS");
        LIBRETRO_THUMB_SYSTEM.put("genesis", "Sega - Mega Drive - Genesis");
        LIBRETRO_THUMB_SYSTEM.put("segacd", "Sega - Mega-CD - Sega CD");
        LIBRETRO_THUMB_SYSTEM.put("saturn", "Sega - Saturn");
        LIBRETRO_THUMB_SYSTEM.put("dreamcast", "Sega - Dreamcast");
        LIBRETRO_THUMB_SYSTEM.put("psx", "Sony - PlayStation");
        LIBRETRO_THUMB_SYSTEM.put("ps2", "Sony - PlayStation 2");
        LIBRETRO_THUMB_SYSTEM.put("psp", "Sony - PlayStation Portable");
        LIBRETRO_THUMB_SYSTEM.put("arcade", "MAME");
        LIBRETRO_THUMB_SYSTEM.put("tg16", "NEC - PC Engine - TurboGrafx 16");
        LIBRETRO_THUMB_SYSTEM.put("atari2600", "Atari - 2600");
        LIBRETRO_THUMB_SYSTEM.put("atari7800", "Atari - 7800");
        LIBRETRO_THUMB_SYSTEM.put("sms", "Sega - Master System - Mark III");
        LIBRETRO_THUMB_SYSTEM.put("gamegear", "Sega - Game Gear");
        LIBRETRO_THUMB_SYSTEM.put("wonderswan", "Bandai - WonderSwan");
        LIBRETRO_THUMB_SYSTEM.put("ngp", "SNK - Neo Geo Pocket");
        LIBRETRO_THUMB_SYSTEM.put("vb", "Nintendo - Virtual Boy");
        LIBRETRO_THUMB_SYSTEM.put("dos", "DOS");
        LIBRETRO_THUMB_SYSTEM.put("amiga", "Commodore - Amiga");
        LIBRETRO_THUMB_SYSTEM.put("c64", "Commodore - 64");
        LIBRETRO_THUMB_SYSTEM.put("atari5200", "Atari - 5200");
        LIBRETRO_THUMB_SYSTEM.put("sega32x", "Sega - 32X");
        LIBRETRO_THUMB_SYSTEM.put("psvita", "Sony - PlayStation Vita");
        LIBRETRO_THUMB_SYSTEM.put("xbox360", "Microsoft - Xbox 360");
        LIBRETRO_THUMB_SYSTEM.put("xbox", "Microsoft - Xbox");
        LIBRETRO_THUMB_SYSTEM.put("gameandwatch", "Handheld Electronic Game");
        LIBRETRO_THUMB_SYSTEM.put("sg1000", "Sega - SG-1000");
        LIBRETRO_THUMB_SYSTEM.put("atomiswave", "Sega - Naomi");
    }

    File scrapedArtFile(Game g) {
        File dir = new File(getExternalFilesDir(null), "art/" + g.systemId);
        String name = baseOf(g.fileName).replaceAll("[^A-Za-z0-9._-]", "_");
        return new File(dir, name + ".png");
    }

    String thumbName(String raw) {
        // libretro thumbnails replace these characters with underscore.
        return raw.replaceAll("[&*/:<>?\\\\|]", "_");
    }

    void scrapeArt() {
        final List<Game> missing = new ArrayList<>();
        for (Game g : games)
            if (g.artUri == null && LIBRETRO_THUMB_SYSTEM.containsKey(g.systemId)) missing.add(g);
        if (missing.isEmpty()) { toast("Every game already has box art"); return; }
        scraping = true;
        toast("Scraping box art for " + missing.size() + " games\u2026");
        if (currentView.equals("settings")) showSettings();
        io.execute(() -> {
            int found = 0, done = 0;
            for (Game g : missing) {
                if (!scraping) break;
                done++;
                if (downloadThumb(g)) found++;
                final int fDone = done, fFound = found;
                if (done % 10 == 0 || done == missing.size())
                    runOnUiThread(() -> statusLine.setText(
                        "Scraping box art\u2026 " + fDone + "/" + missing.size()
                        + " checked \u2022 " + fFound + " found"));
                try { Thread.sleep(60); } catch (InterruptedException ignored) {}
            }
            final int fFound = found, fDone = done;
            boolean stopped = !scraping;
            scraping = false;
            runOnUiThread(() -> {
                updateStatus();
                toast(stopped ? "Scraping stopped \u2014 " + fFound + " covers added"
                              : "Box art done: " + fFound + " of " + fDone + " games matched");
                if (currentView.equals("settings")) showSettings();
                else if (currentView.equals("home")) showHome();
            });
        });
    }

    boolean downloadThumb(Game g) {
        String system = LIBRETRO_THUMB_SYSTEM.get(g.systemId);
        if (system == null) return false;
        String[] candidates = { thumbName(baseOf(g.fileName)), thumbName(g.title) };
        Set<String> tried = new HashSet<>();
        for (String cand : candidates) {
            if (cand.isEmpty() || !tried.add(cand)) continue;
            HttpURLConnection conn = null;
            try {
                String url = "https://thumbnails.libretro.com/"
                        + URLEncoder.encode(system, "UTF-8").replace("+", "%20")
                        + "/Named_Boxarts/"
                        + URLEncoder.encode(cand, "UTF-8").replace("+", "%20") + ".png";
                conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setConnectTimeout(6000);
                conn.setReadTimeout(6000);
                conn.setRequestProperty("User-Agent", "MixxDeck/" + ownVersionName());
                if (conn.getResponseCode() != 200) continue;
                File dest = scrapedArtFile(g);
                if (dest.getParentFile() != null) dest.getParentFile().mkdirs();
                try (InputStream in = conn.getInputStream();
                     OutputStream out = new FileOutputStream(dest)) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
                if (dest.length() > 512) {
                    g.artUri = Uri.fromFile(dest);
                    return true;
                }
                dest.delete();
            } catch (Exception ignored) {
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
        return false;
    }

    // ---------- settings ----------
    void showSettings() {
        currentView = "settings";
        content.removeAllViews();
        content.addView(tv("Settings", 24, TEXT, true));

        content.addView(tv("\nROM folders", 17, TEXT, true));
        content.addView(tv("Add as many as you like — internal storage, SD card, a single system " +
            "folder like 3ds. All of them merge into one library.", 13, MUTED, false));
        if (rootUris.isEmpty()) content.addView(tv("None selected yet", 13, MUTED, false));
        for (final Uri root : new ArrayList<>(rootUris)) {
            content.addView(tv("• " + folderLabel(root), 13, TEXT, false));
            Button remove = bigBtn("Remove this folder");
            remove.setOnClickListener(v -> {
                rootUris.remove(root);
                try {
                    getContentResolver().releasePersistableUriPermission(root,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (Exception ignored) {}
                saveRoots();
                toast("Folder removed — rescanning…");
                if (rootUris.isEmpty()) { games.clear(); bySystem.clear(); updateStatus(); showSettings(); }
                else scan();
            });
            content.addView(remove);
        }
        Button pick = bigBtn(rootUris.isEmpty() ? "Choose ROM folder" : "＋ Add another folder");
        pick.setOnClickListener(v -> pickFolder());
        content.addView(pick);
        Button rescan = bigBtn("Rescan library");
        rescan.setOnClickListener(v -> { if (!rootUris.isEmpty()) scan(); else toast("Pick a folder first"); });
        content.addView(rescan);

        content.addView(tv("\nAccent color", 17, TEXT, true));
        LinearLayout accents = new LinearLayout(this);
        accents.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < ACCENTS.length; i++) {
            final int c = ACCENTS[i];
            Button b = new Button(this);
            b.setText(ACCENT_NAMES[i]); b.setTextColor(TEXT); b.setTextSize(13); b.setAllCaps(false);
            GradientDrawable bg = round(c, dp(10));
            b.setBackground(bg); b.setFocusable(true); b.setFocusableInTouchMode(true);
            b.setPadding(dp(12), dp(10), dp(12), dp(10));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = dp(8); b.setLayoutParams(lp);
            b.setOnClickListener(v -> {
                accent = c;
                prefs.edit().putInt("accent", c).apply();
                buildShell(); showSettings();
            });
            accents.addView(b);
        }
        content.addView(accents);

        content.addView(tv("\nGrid columns: " + cols, 17, TEXT, true));
        LinearLayout colsRow = new LinearLayout(this);
        colsRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int n = 3; n <= 8; n++) {
            final int v = n;
            Button b = bigBtn(String.valueOf(n));
            b.setOnClickListener(x -> {
                cols = v; prefs.edit().putInt("cols", v).apply(); showSettings();
            });
            colsRow.addView(b);
        }
        content.addView(colsRow);

        content.addView(tv("\nRetroArch", 17, TEXT, true));
        String pkg = retroArchPackage();
        content.addView(tv(pkg == null ? "Not installed" : pkg + " • version " + appVersion(pkg), 14, MUTED, false));
        Button raBtn = bigBtn("RetroArch setup & cores");
        raBtn.setOnClickListener(v -> showRetroArch());
        content.addView(raBtn);

        content.addView(tv("\nDual screen", 17, TEXT, true));
        boolean companionOn = prefs.getBoolean("companion", true);
        Button compBtn = bigBtn("Companion panel (second screen): " + (companionOn ? "On" : "Off"));
        compBtn.setOnClickListener(v -> {
            boolean now = !prefs.getBoolean("companion", true);
            prefs.edit().putBoolean("companion", now).apply();
            if (now) showCompanion(); else dismissCompanion();
            showSettings();
        });
        content.addView(compBtn);
        content.addView(tv(hasSecondDisplay()
            ? "Second display detected — the companion panel shows the focused game, " +
              "big Play/Favorite/Emulator/Search buttons, and your favorites/recents."
            : "No second display detected on this device; the panel appears automatically " +
              "on dual-screen handhelds like the Pocket Duo and RG DS Plus.", 13, MUTED, false));

        content.addView(tv("\nMetadata & box art", 17, TEXT, true));
        int missing = 0;
        for (Game g : games) if (g.artUri == null) missing++;
        content.addView(tv(games.size() + " games • " + missing + " missing box art. " +
            "Scraping downloads cover art from the libretro thumbnails archive (free, no account) " +
            "for games that have none. Your own art always wins.", 13, MUTED, false));
        Button scrapeBtn = bigBtn(scraping ? "Scraping… (tap to stop)" : "Scrape missing box art");
        scrapeBtn.setOnClickListener(v -> { if (scraping) scraping = false; else scrapeArt(); });
        content.addView(scrapeBtn);

        content.addView(tv("\nEmulator per system", 17, TEXT, true));
        content.addView(tv("MixxDeck picks a default for each console/handheld. Tap any system to change " +
            "which emulator opens its games \u2014 RetroArch (with its core), a standalone emulator, " +
            "or Ask every time.", 13, MUTED, false));
        for (Systems.Sys sys : Systems.ALL) {
            if (!bySystem.isEmpty() && !bySystem.containsKey(sys.id)) continue;
            Button b = bigBtn(sys.name + "  \u2192  " + emulatorLabel(sys));
            b.setOnClickListener(v -> pickEmulator(sys, () -> showSettings()));
            content.addView(b);
        }

        content.addView(tv("\nArt & scraping", 17, TEXT, true));
        content.addView(tv("ScreenScraper.fr covers and importing art from another frontend. Per-game upload/scrape is on the Y button.", 13, MUTED, false));
        Button ssBtn = bigBtn("ScreenScraper.fr login" + (prefs.getString("ssUser","").isEmpty() ? "" : " (" + prefs.getString("ssUser","") + ")"));
        ssBtn.setOnClickListener(v -> editTextPref("ScreenScraper username", "ssUser", false,
            () -> editTextPref("ScreenScraper password", "ssPass", true, () -> showSettings())));
        content.addView(ssBtn);
        Button feBtn = bigBtn("Import art from another frontend\u2026");
        feBtn.setOnClickListener(v -> importFrontendArtPicker());
        content.addView(feBtn);
        content.addView(tv("Pick another frontend's art folder (ES-DE, Daijisho, etc.). Images are matched to your games by file name.", 13, MUTED, false));

        content.addView(tv("\nBackup & cloud", 17, TEXT, true));
        content.addView(tv("Save a settings backup file, then keep it in Google Drive, Dropbox or any cloud folder from the picker. Restore it on any device.", 13, MUTED, false));
        Button bkBtn = bigBtn("Back up settings\u2026");
        bkBtn.setOnClickListener(v -> backupSettings());
        content.addView(bkBtn);
        Button rsBtn = bigBtn("Restore settings\u2026");
        rsBtn.setOnClickListener(v -> restoreSettings());
        content.addView(rsBtn);

        content.addView(tv("\nRetroAchievements", 17, TEXT, true));
        final TextView raStatus = tv(prefs.getString("raSummary", "Not synced yet. Add your username and web API key (retroachievements.org \u2192 Settings \u2192 Keys), then sync. Unlocks happen in RetroArch signed in with the same account."), 13, MUTED, false);
        content.addView(raStatus);
        Button raUserBtn = bigBtn("RetroAchievements username" + (prefs.getString("raUser","").isEmpty() ? "" : " (" + prefs.getString("raUser","") + ")"));
        raUserBtn.setOnClickListener(v -> editTextPref("RetroAchievements username", "raUser", false, () -> showSettings()));
        content.addView(raUserBtn);
        Button raKeyBtn = bigBtn("RetroAchievements API key");
        raKeyBtn.setOnClickListener(v -> editTextPref("RetroAchievements web API key", "raKey", true, () -> showSettings()));
        content.addView(raKeyBtn);
        Button raSyncBtn = bigBtn("Sync RetroAchievements");
        raSyncBtn.setOnClickListener(v -> syncRetroAchievements(raStatus));
        content.addView(raSyncBtn);

        content.addView(tv("\nUpdates", 17, TEXT, true));
        final TextView updateStatus = tv(updateStatusText(), 14, MUTED, false);
        content.addView(updateStatus);
        Button checkBtn = bigBtn("Check for updates");
        checkBtn.setOnClickListener(v -> checkForUpdates(true, updateStatus));
        content.addView(checkBtn);
        if (updateAvailable()) {
            Button dlBtn = bigBtn("⬆ Download MixxDeck " + updateVersionName);
            dlBtn.setOnClickListener(v -> confirmDownloadUpdate());
            content.addView(dlBtn);
        }
        content.addView(tv("Update manifest URL (where MixxDeck looks for new versions):", 13, MUTED, false));
        content.addView(tv(updateManifestUrl(), 12, MUTED, false));
        Button editUrl = bigBtn("Edit update URL…");
        editUrl.setOnClickListener(v -> editUpdateUrl());
        content.addView(editUrl);

        content.addView(tv("\nAbout", 17, TEXT, true));
        content.addView(tv("MixxDeck " + ownVersionName() + " — built for Vern's handheld fleet.\n" +
            "No ROMs, BIOS, emulators or cores bundled. No accounts, no tracking, no ads.\n" +
            "Your games and saves stay yours; MixxDeck only reads the folder you pick.", 14, MUTED, false));
        focusFirst();
    }


    // ---------- in-app updates ----------
    int ownVersionCode() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionCode; }
        catch (Exception e) { return 0; }
    }
    String ownVersionName() {
        String v = appVersion(getPackageName());
        return v.isEmpty() ? "?" : v;
    }
    String updateManifestUrl() {
        String u = prefs.getString("updateManifestUrl", "");
        return (u == null || u.trim().isEmpty()) ? DEFAULT_UPDATE_MANIFEST_URL : u.trim();
    }
    boolean updateAvailable() {
        return updateVersionCode > ownVersionCode() && !updateApkUrl.isEmpty();
    }
    String updateStatusText() {
        if (updateAvailable())
            return "MixxDeck " + updateVersionName + " is available (you're on " + ownVersionName() + ")."
                    + (updateNotes.isEmpty() ? "" : "\n" + updateNotes);
        long last = prefs.getLong("lastUpdateCheck", 0);
        if (last > 0)
            return "You're on the latest version (" + ownVersionName() + "). Last checked "
                    + new java.text.SimpleDateFormat("MMM d, h:mm a", Locale.US).format(new Date(last)) + ".";
        return "You're on version " + ownVersionName() + ". Tap below to check for a newer one.";
    }

    /** Home banner: only when a newer version is known. Never a popup. */
    void addUpdateBanner() {
        if (!updateAvailable()) return;
        Button b = new Button(this);
        b.setText("⬆  MixxDeck update available — version " + updateVersionName + "  •  tap to download");
        b.setTextColor(TEXT); b.setTextSize(16); b.setAllCaps(false);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable bg = round(RED, dp(12));
        bg.setStroke(dp(3), TEXT);
        b.setBackground(bg);
        b.setFocusable(true); b.setFocusableInTouchMode(true); b.setClickable(true);
        b.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(10);
        b.setLayoutParams(lp);
        b.setOnFocusChangeListener((v, f) -> {
            v.setScaleX(f ? 1.02f : 1f); v.setScaleY(f ? 1.02f : 1f);
            if (f) v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), v.getHeight()), false);
        });
        b.setOnClickListener(v -> confirmDownloadUpdate());
        content.addView(b);
        if (!updateNotes.isEmpty()) {
            TextView n = tv(updateNotes, 13, MUTED, false);
            n.setPadding(dp(4), 0, dp(4), dp(8));
            content.addView(n);
        }
        firstFocus = b;
    }

    void maybeAutoCheckForUpdates() {
        long last = prefs.getLong("lastUpdateCheck", 0);
        if (System.currentTimeMillis() - last < UPDATE_CHECK_INTERVAL_MS) return;
        checkForUpdates(false, null);
    }

    /**
     * Fetch the JSON manifest over HTTPS and compare versionCode.
     * manual=true: report result with toast/dialog. Auto checks stay silent
     * unless an update is found (then the Home banner appears).
     */
    void checkForUpdates(final boolean manual, final TextView statusView) {
        if (manual) toast("Checking for updates…");
        final String url = updateManifestUrl();
        io.execute(() -> {
            String error = null;
            int vc = 0; String vn = "", apk = "", notes = "";
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setConnectTimeout(8000);
                conn.setReadTimeout(8000);
                conn.setRequestProperty("User-Agent", "MixxDeck/" + ownVersionName());
                int code = conn.getResponseCode();
                if (code != 200) throw new IOException("HTTP " + code);
                StringBuilder sb = new StringBuilder();
                try (BufferedReader r = new BufferedReader(
                        new InputStreamReader(conn.getInputStream(), "UTF-8"))) {
                    String line;
                    while ((line = r.readLine()) != null) sb.append(line);
                }
                JSONObject j = new JSONObject(sb.toString());
                vc = j.optInt("versionCode", 0);
                vn = j.optString("versionName", "");
                apk = j.optString("apkUrl", "");
                notes = j.optString("notes", "");
                if (vc <= 0 || apk.isEmpty()) throw new IOException("manifest missing versionCode/apkUrl");
            } catch (Exception e) {
                error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            } finally {
                if (conn != null) conn.disconnect();
            }
            final String fError = error;
            final int fVc = vc; final String fVn = vn, fApk = apk, fNotes = notes;
            runOnUiThread(() -> {
                if (fError != null) {
                    if (manual) new AlertDialog.Builder(this)
                        .setTitle("Couldn't check for updates")
                        .setMessage("MixxDeck couldn't reach the update list (" + fError + ").\n\n"
                            + "Check the handheld's Wi-Fi, or the update URL in Settings > Updates. "
                            + "You're on version " + ownVersionName() + ".")
                        .setPositiveButton("OK", null).show();
                    return; // auto check: stay silent, retry next launch (throttle not stamped)
                }
                prefs.edit().putLong("lastUpdateCheck", System.currentTimeMillis()).apply();
                boolean newer = fVc > ownVersionCode();
                if (newer) {
                    updateVersionCode = fVc; updateVersionName = fVn;
                    updateApkUrl = fApk; updateNotes = fNotes;
                } else {
                    updateVersionCode = 0; updateVersionName = "";
                    updateApkUrl = ""; updateNotes = "";
                }
                prefs.edit()
                    .putInt("updateVersionCode", updateVersionCode)
                    .putString("updateVersionName", updateVersionName)
                    .putString("updateApkUrl", updateApkUrl)
                    .putString("updateNotes", updateNotes).apply();
                if (statusView != null) statusView.setText(updateStatusText());
                if (newer) {
                    if (prefs.getInt("notifiedVersionCode", 0) != fVc) {
                        prefs.edit().putInt("notifiedVersionCode", fVc).apply();
                        UpdateNotifier.notifyUpdate(this, fVn, fNotes);
                    }
                    if (manual) confirmDownloadUpdate();
                    else if (currentView.equals("home")) showHome(); // banner appears
                } else if (manual) {
                    toast("You're on the latest version (" + ownVersionName() + ")");
                }
            });
        });
    }

    void confirmDownloadUpdate() {
        if (!updateAvailable()) { toast("You're on the latest version (" + ownVersionName() + ")"); return; }
        String msg = "MixxDeck " + updateVersionName + " is ready (you're on " + ownVersionName() + ")."
                + (updateNotes.isEmpty() ? "" : "\n\n" + updateNotes)
                + "\n\nIt downloads in the background, then Android asks you to install it. "
                + "Your library, favorites and settings stay put.";
        new AlertDialog.Builder(this)
            .setTitle("⬆ MixxDeck update available")
            .setMessage(msg)
            .setPositiveButton("Download update", (d, w) -> downloadUpdate())
            .setNeutralButton("Open in browser", (d, w) -> openUrl(updateApkUrl))
            .setNegativeButton("Later", null)
            .show();
    }

    void downloadUpdate() {
        try {
            String fileName = "mixxdeck-" + updateVersionName + ".apk";
            File dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            if (dir != null && !dir.exists()) dir.mkdirs();
            File dest = new File(dir, fileName);
            if (dest.exists()) dest.delete();
            DownloadManager.Request req = new DownloadManager.Request(Uri.parse(updateApkUrl));
            req.setTitle("MixxDeck " + updateVersionName);
            req.setDescription("Downloading MixxDeck update…");
            req.setMimeType("application/vnd.android.package-archive");
            req.setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
            req.setDestinationUri(Uri.fromFile(dest));
            DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
            pendingDownloadId = dm.enqueue(req);
            registerDownloadReceiver(dest);
            toast("Downloading MixxDeck " + updateVersionName + "…");
        } catch (Exception e) {
            new AlertDialog.Builder(this)
                .setTitle("Download couldn't start")
                .setMessage("Something went wrong starting the download (" + e.getMessage()
                        + "). You can grab it in the browser instead.")
                .setPositiveButton("Open in browser", (d, w) -> openUrl(updateApkUrl))
                .setNegativeButton("Close", null).show();
        }
    }

    void registerDownloadReceiver(final File dest) {
        if (downloadReceiver != null) {
            try { unregisterReceiver(downloadReceiver); } catch (Exception ignored) {}
        }
        downloadReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                long id = i.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1);
                if (id != pendingDownloadId) return;
                try { unregisterReceiver(this); } catch (Exception ignored) {}
                downloadReceiver = null;
                DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
                int status = -1;
                try (Cursor cur = dm.query(new DownloadManager.Query().setFilterById(id))) {
                    if (cur != null && cur.moveToFirst())
                        status = cur.getInt(cur.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                } catch (Exception ignored) {}
                if (status == DownloadManager.STATUS_SUCCESSFUL && dest.exists()) {
                    promptInstall(dest);
                } else {
                    new AlertDialog.Builder(MainActivity.this)
                        .setTitle("Update download didn't finish")
                        .setMessage("The download failed or was cancelled. Check Wi-Fi and try again, "
                                + "or open the link in the browser.")
                        .setPositiveButton("Try again", (d, w) -> downloadUpdate())
                        .setNeutralButton("Open in browser", (d, w) -> openUrl(updateApkUrl))
                        .setNegativeButton("Close", null).show();
                }
            }
        };
        IntentFilter filter = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        if (Build.VERSION.SDK_INT >= 33)
            registerReceiver(downloadReceiver, filter, Context.RECEIVER_EXPORTED);
        else
            registerReceiver(downloadReceiver, filter);
    }

    void promptInstall(File apk) {
        Uri uri = Uri.parse("content://com.mixxdeck.app.apkprovider/" + apk.getName());
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(uri, "application/vnd.android.package-archive");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
        } catch (Exception e) {
            toast("Downloaded to " + apk.getAbsolutePath() + " — install it from Files.");
        }
    }

    void editUpdateUrl() {
        final EditText et = new EditText(this);
        et.setText(updateManifestUrl());
        et.setSelection(et.getText().length());
        et.setSingleLine(true);
        int pad = dp(16);
        et.setPadding(pad, pad, pad, pad);
        new AlertDialog.Builder(this)
            .setTitle("Update manifest URL")
            .setMessage("HTTPS address of the small JSON file that lists the latest MixxDeck version.")
            .setView(et)
            .setPositiveButton("Save", (d, w) -> {
                String u = et.getText().toString().trim();
                prefs.edit().putString("updateManifestUrl", u)
                        .putLong("lastUpdateCheck", 0).apply();
                toast(u.isEmpty() ? "Update URL reset to default" : "Update URL saved");
                showSettings();
            })
            .setNeutralButton("Reset default", (d, w) -> {
                prefs.edit().remove("updateManifestUrl")
                        .putLong("lastUpdateCheck", 0).apply();
                toast("Update URL reset to default");
                showSettings();
            })
            .setNegativeButton("Cancel", null)
            .show();
    }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            View f = getCurrentFocus();
            switch (e.getKeyCode()) {
                case KeyEvent.KEYCODE_DPAD_UP:    return moveFocus(View.FOCUS_UP);
                case KeyEvent.KEYCODE_DPAD_DOWN:  return moveFocus(View.FOCUS_DOWN);
                case KeyEvent.KEYCODE_DPAD_LEFT:  return moveFocus(View.FOCUS_LEFT);
                case KeyEvent.KEYCODE_DPAD_RIGHT: return moveFocus(View.FOCUS_RIGHT);
                case KeyEvent.KEYCODE_BUTTON_A:
                case KeyEvent.KEYCODE_BUTTON_START:
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_NUMPAD_ENTER:
                    if (f != null && f.isClickable() && !(f instanceof EditText)) {
                        f.performClick(); return true;
                    }
                    focusFirst(); return true;
                case KeyEvent.KEYCODE_BUTTON_B:
                case KeyEvent.KEYCODE_BACK:
                    onBackPressed(); return true;
                case KeyEvent.KEYCODE_BUTTON_X:
                    if (f != null) { f.performLongClick(); return true; }
                    return true;
                case KeyEvent.KEYCODE_BUTTON_Y:
                    if (f != null && f.getTag() instanceof Game) {
                        launchDialog((Game) f.getTag()); return true;
                    }
                    return true;
            }
        }
        return super.dispatchKeyEvent(e);
    }

    int lastStickDir = 0;
    @Override public boolean dispatchGenericMotionEvent(MotionEvent e) {
        // D-pad-as-hat and left stick -> geometric focus movement.
        if ((e.getSource() & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
                && e.getAction() == MotionEvent.ACTION_MOVE) {
            float x = e.getAxisValue(MotionEvent.AXIS_HAT_X);
            float y = e.getAxisValue(MotionEvent.AXIS_HAT_Y);
            if (Math.abs(x) < 0.5f) x = e.getAxisValue(MotionEvent.AXIS_X);
            if (Math.abs(y) < 0.5f) y = e.getAxisValue(MotionEvent.AXIS_Y);
            if (Math.abs(x) < 0.6f && Math.abs(y) < 0.6f) {
                lastStickDir = 0;
                return super.dispatchGenericMotionEvent(e);
            }
            int dir = Math.abs(x) > Math.abs(y)
                    ? (x > 0 ? View.FOCUS_RIGHT : View.FOCUS_LEFT)
                    : (y > 0 ? View.FOCUS_DOWN : View.FOCUS_UP);
            long now = System.currentTimeMillis();
            if (dir != lastStickDir || now - lastStickMove > 240) {
                lastStickDir = dir;
                lastStickMove = now;
                return moveFocus(dir);
            }
            return true;
        }
        return super.dispatchGenericMotionEvent(e);
    }

    @Override public void onBackPressed() {
        if (!currentView.equals("home")) showHome();
        else super.onBackPressed();
    }
}
