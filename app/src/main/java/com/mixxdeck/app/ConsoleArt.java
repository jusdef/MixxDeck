package com.mixxdeck.app;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/**
 * Original stylized console/handheld illustrations, drawn programmatically.
 * Generic silhouettes only — no product photos, logos, or trademarked artwork.
 * Each system gets a recognizable shape family plus a distinct accent color.
 */
public class ConsoleArt extends Drawable {
    private final String id;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    public ConsoleArt(String systemId) { this.id = systemId == null ? "" : systemId; }

    private int accent() {
        switch (id) {
            case "nes": return 0xFFE60012;
            case "snes": return 0xFF7B6FD6;
            case "gb": return 0xFF8BAC0F;
            case "gbc": return 0xFF6A4FD0;
            case "gba": return 0xFF5B5BD6;
            case "n64": return 0xFF3FA34D;
            case "gc": return 0xFF6A5ACD;
            case "wii": return 0xFF54C8E8;
            case "nds": return 0xFF9AA5B1;
            case "3ds": return 0xFFD6455B;
            case "genesis": return 0xFF2B6CB0;
            case "segacd": return 0xFF2C7FB8;
            case "saturn": return 0xFF4A5568;
            case "dreamcast": return 0xFFF07818;
            case "psx": return 0xFF8A8D93;
            case "ps2": return 0xFF2D5DA6;
            case "psp": return 0xFF3E7CB1;
            case "arcade": return 0xFFED174C;
            case "tg16": return 0xFFF5A800;
            case "atari2600": return 0xFFB5651D;
            case "atari7800": return 0xFF8B5A2B;
            case "sms": return 0xFFC0392B;
            case "gamegear": return 0xFF2471A3;
            case "wonderswan": return 0xFF17A589;
            case "ngp": return 0xFFCA6F1E;
            case "vb": return 0xFFC0392B;
            case "dos": return 0xFF5D8AA8;
            case "amiga": return 0xFFD35450;
            case "c64": return 0xFF7D6B91;
            default: return 0xFF006BB6;
        }
    }

    private float u; // unit = 1/100 of width
    private float ox, oy;
    private float X(float v) { return ox + v * u; }
    private float Y(float v) { return oy + v * u; }

    private void rr(float x, float y, float w, float h, float r, int color) {
        p.setStyle(Paint.Style.FILL); p.setColor(color);
        canvas.drawRoundRect(X(x), Y(y), X(x + w), Y(y + h), r * u, r * u, p);
    }
    private void rect(float x, float y, float w, float h, int color) {
        p.setStyle(Paint.Style.FILL); p.setColor(color);
        canvas.drawRect(X(x), Y(y), X(x + w), Y(y + h), p);
    }
    private void circ(float cx, float cy, float r, int color) {
        p.setStyle(Paint.Style.FILL); p.setColor(color);
        canvas.drawCircle(X(cx), Y(cy), r * u, p);
    }
    private void ring(float cx, float cy, float r, float stroke, int color) {
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(stroke * u); p.setColor(color);
        canvas.drawCircle(X(cx), Y(cy), r * u, p);
        p.setStyle(Paint.Style.FILL);
    }
    private void dpad(float cx, float cy, float s, int color) {
        rect(cx - s / 2, cy - s * 1.5f, s, s * 3, color);
        rect(cx - s * 1.5f, cy - s / 2, s * 3, s, color);
    }
    private void buttons(float cx, float cy, int a, int b) {
        circ(cx, cy, 3.2f, a); circ(cx + 9, cy - 4, 3.2f, b);
    }
    private void screen(float x, float y, float w, float h) {
        rr(x, y, w, h, 2, 0xFF101B2E);
        rr(x + 1.5f, y + 1.5f, w - 3, h - 3, 1.5f, accent());
        // simple game scene: sun + ground
        circ(x + w * 0.72f, y + h * 0.3f, Math.min(w, h) * 0.13f, 0xFFFFFFFF);
        rect(x + 1.5f, y + h * 0.72f, w - 3, h * 0.2f, 0xFF0B1220);
    }

    private Canvas canvas;
    static final int BODY = 0xFFD7DEE8, DARK = 0xFF232B3A, MID = 0xFF8A97AB;

    @Override public void draw(Canvas c) {
        canvas = c;
        Rect b = getBounds();
        u = Math.min(b.width() / 100f, b.height() / 70f);
        ox = b.centerX() - 50 * u;
        oy = b.centerY() - 35 * u;
        int a = accent();
        switch (id) {
            // ---- vertical handhelds ----
            case "gb": case "gbc": case "ngp": case "wonderswan": {
                rr(32, 4, 36, 62, 6, id.equals("gb") ? 0xFFC9CDD2 : a);
                screen(38, 10, 24, 22);
                dpad(42, 48, 3, DARK);
                buttons(56, 50, 0xFFB03060, 0xFFB03060);
                rect(44, 60, 12, 2.5f, MID);
                break;
            }
            // ---- wide handhelds ----
            case "gba": case "gamegear": case "psp": {
                rr(10, 16, 80, 40, 12, id.equals("psp") ? DARK : a);
                screen(32, 21, 36, 30);
                dpad(20, 36, 3, id.equals("psp") ? BODY : DARK);
                buttons(76, 38, 0xFFFFFFFF, 0xFFFFFFFF);
                circ(20, 50, 2, MID);
                break;
            }
            // ---- clamshell dual-screen ----
            case "nds": case "3ds": {
                rr(22, 4, 56, 30, 5, a);
                screen(28, 8, 44, 22);
                rr(22, 36, 56, 30, 5, a);
                screen(32, 40, 36, 18);
                dpad(27, 52, 2.2f, DARK);
                buttons(70, 52, 0xFFFFFFFF, 0xFFFFFFFF);
                break;
            }
            case "vb": { // headset on stand
                rr(18, 14, 64, 26, 10, DARK);
                rr(24, 19, 22, 16, 6, 0xFF7A0E14);
                rr(54, 19, 22, 16, 6, 0xFF7A0E14);
                rect(47, 40, 6, 14, MID);
                rr(32, 54, 36, 6, 3, DARK);
                break;
            }
            case "arcade": {
                // cabinet profile
                Path path = new Path();
                path.moveTo(X(34), Y(66)); path.lineTo(X(34), Y(6));
                path.lineTo(X(58), Y(6)); path.lineTo(X(62), Y(18));
                path.lineTo(X(56), Y(34)); path.lineTo(X(70), Y(40));
                path.lineTo(X(70), Y(48)); path.lineTo(X(60), Y(48));
                path.lineTo(X(60), Y(66)); path.close();
                p.setStyle(Paint.Style.FILL); p.setColor(a);
                c.drawPath(path, p);
                rr(38, 12, 17, 18, 2, 0xFF101B2E);
                rr(40, 14, 13, 14, 1.5f, 0xFF54C8E8);
                circ(60, 38, 3, 0xFFED174C);          // joystick ball
                rect(59.2f, 40, 1.6f, 5, DARK);
                circ(65, 43, 2, 0xFFF5A800); circ(68.5f, 43, 2, 0xFF00A651);
                break;
            }
            case "dos": case "amiga": case "c64": { // home computer + monitor
                rr(28, 4, 44, 32, 4, BODY);
                screen(33, 8, 34, 24);
                rect(46, 36, 8, 6, MID);
                rr(16, 44, 68, 20, 4, id.equals("c64") ? 0xFFC9BFA8 : BODY);
                for (int r = 0; r < 3; r++)
                    for (int col = 0; col < 10; col++)
                        rect(21 + col * 6, 48 + r * 5, 4.5f, 3.2f, DARK);
                circ(79, 50, 2.4f, a);
                break;
            }
            case "gc": { // cube + handle
                ring(50, 12, 9, 3.5f, a);
                rr(28, 16, 44, 44, 6, a);
                circ(50, 36, 11, 0xFF0B1220);
                circ(50, 36, 8, MID);
                circ(50, 36, 2.5f, DARK);
                rect(34, 52, 10, 3, DARK); rect(56, 52, 10, 3, DARK);
                break;
            }
            case "wii": { // slim vertical slab + remote
                rr(36, 6, 24, 58, 4, 0xFFF2F5FA);
                rect(40, 12, 4, 44, MID);
                circ(52, 58, 3, a);
                rr(68, 18, 13, 44, 6, 0xFFF2F5FA);
                dpad(74.5f, 28, 2, DARK);
                circ(74.5f, 40, 3.4f, a);
                break;
            }
            case "ps2": { // stacked black slabs
                rr(18, 22, 64, 12, 2, DARK);
                rr(22, 34, 60, 12, 2, 0xFF151A26);
                rr(18, 46, 64, 12, 2, DARK);
                for (int i = 0; i < 6; i++) rect(24 + i * 9, 24, 5, 8, 0xFF39445A);
                circ(76, 52, 2.6f, a);
                controller(50, 64, DARK);
                break;
            }
            case "dreamcast": { // white box, disc lid circle
                rr(20, 18, 60, 38, 8, 0xFFF2F5FA);
                ring(50, 37, 14, 4, a);
                circ(50, 37, 3, MID);
                circ(28, 50, 3, a); circ(72, 50, 3, MID);
                controller(50, 64, BODY);
                break;
            }
            case "n64": { // console + trident controller hint
                rr(22, 14, 56, 30, 10, DARK);
                rr(34, 8, 32, 14, 3, MID);           // cartridge
                circ(50, 30, 6, a);
                // trident controller
                rr(30, 50, 40, 10, 5, a);
                rect(34, 58, 8, 10, a); rect(46, 58, 8, 10, a); rect(58, 58, 8, 10, a);
                dpad(38, 55, 2, DARK); buttons(58, 56, 0xFFED174C, 0xFFF5A800);
                break;
            }
            case "atari2600": case "atari7800": { // wedge + wood stripe + joystick
                Path wedge = new Path();
                wedge.moveTo(X(14), Y(56)); wedge.lineTo(X(22), Y(30));
                wedge.lineTo(X(78), Y(30)); wedge.lineTo(X(86), Y(56)); wedge.close();
                p.setStyle(Paint.Style.FILL); p.setColor(DARK); c.drawPath(wedge, p);
                rect(18, 44, 64, 7, 0xFFB5651D);
                for (int i = 0; i < 4; i++) rect(28 + i * 12, 34, 7, 4, MID);
                circ(50, 20, 5, 0xFFED174C);
                rect(48.8f, 24, 2.4f, 10, DARK);
                rr(40, 58, 20, 6, 3, DARK);
                break;
            }
            case "tg16": { // small wedge + card slot
                Path wedge = new Path();
                wedge.moveTo(X(20), Y(54)); wedge.lineTo(X(30), Y(26));
                wedge.lineTo(X(70), Y(26)); wedge.lineTo(X(80), Y(54)); wedge.close();
                p.setStyle(Paint.Style.FILL); p.setColor(DARK); c.drawPath(wedge, p);
                rr(40, 14, 20, 16, 2, a);            // game card
                circ(32, 44, 4, a); circ(68, 44, 4, MID);
                controller(50, 63, DARK);
                break;
            }
            default: { // generic home console + controller
                int body = (id.equals("nes") || id.equals("snes") || id.equals("psx")
                        || id.equals("sms")) ? 0xFFC9CDD2 : DARK;
                rr(16, 20, 68, 32, 6, body);
                rect(16, 20, 68, 7, a);               // accent stripe
                rr(38, 32, 24, 12, 3, id.equals("genesis") || id.equals("segacd") ? 0xFF101B2E : MID);
                if (id.equals("genesis") || id.equals("segacd") || id.equals("saturn"))
                    ring(50, 38, 7, 3, a);
                circ(26, 44, 3, a); circ(74, 44, 3, MID);
                controller(50, 63, body);
                break;
            }
        }
    }

    private void controller(float cx, float cy, int body) {
        rr(cx - 20, cy - 7, 40, 14, 7, body);
        dpad(cx - 12, cy, 2.2f, DARK);
        buttons(cx + 8, cy + 2, 0xFFED174C, 0xFF54C8E8);
    }

    @Override public void setAlpha(int alpha) { p.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    @Override public int getIntrinsicWidth() { return 200; }
    @Override public int getIntrinsicHeight() { return 140; }
}
