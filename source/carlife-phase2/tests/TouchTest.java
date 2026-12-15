package com.carmore.carlife;

import static android.view.MotionEvent.*;

/**
 * Standalone host checks. Compile together with TouchGuard using android.jar and
 * run com.carmore.carlife.TouchTest with that jar and the compiled classes.
 */
public final class TouchTest {
    private static void check(boolean valid, String what) {
        if (!valid) throw new AssertionError(what);
    }

    public static void main(String[] args) {
        // Actual content is 1280 x 720 on a 1280 x 800 display.
        check(!TouchGuard.inside(39.99f, 40, 720, 800), "top bar");
        check(TouchGuard.inside(40f, 40, 720, 800), "top row");
        check(TouchGuard.inside(759.9f, 40, 720, 800), "last row");
        check(!TouchGuard.inside(760f, 40, 720, 800), "bottom bar");
        check(!TouchGuard.inside(Float.NaN, 0, 100, 100), "invalid down");
        check(TouchGuard.pixel(400f, 40, 720, 800, 720) == 360, "center");
        check(TouchGuard.pixel(810f, 40, 720, 800, 720) == 719, "drag below");
        check(TouchGuard.pixel(-1f, 40, 720, 800, 720) == 0, "drag above");
        check(TouchGuard.pixel(1280f, 0, 1280, 1280, 1280) == 1279, "right edge");
        check(TouchGuard.pixel(10f, 0, 0, 0, 1280) == 0, "no screen");
        check(!TouchGuard.inside(0f, 0, 0, 0), "no bounds");
        check(TouchGuard.inside(0f, 30, 0, 1000), "fallback origin");
        check(TouchGuard.pixel(1001f, 30, 0, 1000, 1280) == 1279, "fallback end");
        check(TouchGuard.pixel(-10f, 30, 0, 1000, 1280) == 0, "fallback start");
        check(TouchGuard.pixel(997f, 1, 1000, 1002, 0) == 0, "no encoded width");

        // Left/right bars, non-integer scale, odd widths and a one-pixel dimension.
        for (int span : new int[] {1, 511, 1000, 1280, 1920}) {
            for (int target : new int[] {1, 720, 1280, 1920}) {
                for (int n = -4; n <= span * 4 + 4; n++) {
                    float x = 17f + n / 4f;
                    int actual = TouchGuard.pixel(x, 17, span, span + 34, target);
                    check(actual >= 0 && actual < target, "pixel out of bounds");
                    if (x >= 17 && x < 17 + span)
                        check(actual == (int) ((x - 17) / span * target), "116 mapping changed");
                    check(TouchGuard.inside(x, 17, span, span + 34)
                            == (x >= 17 && x < 17 + span), "side bars");
                }
            }
        }

        TouchGuard guard = new TouchGuard();
        int a = 1 << 7, b = 1 << 31;
        check(guard.select(ACTION_DOWN, 7, false) == 0, "ignore bar down");
        check(guard.select(ACTION_MOVE, 7, true) == 0, "bar to picture");
        check(guard.select(ACTION_POINTER_DOWN, 31, true) == 0, "secondary after blocked start");
        check(guard.select(ACTION_UP, 7, true) == 0, "blocked up");
        check(guard.select(ACTION_DOWN, 7, true) == a, "picture down");
        check(guard.select(ACTION_POINTER_DOWN, 31, true) == (a | b), "pinch");
        check(guard.select(ACTION_MOVE, 7, false) == (a | b), "drag out");
        check(guard.select(ACTION_POINTER_UP, 7, false) == (a | b), "first finger up");
        check(guard.select(ACTION_MOVE, 31, false) == b, "remaining finger");
        check(guard.select(ACTION_UP, 31, false) == b, "release outside");
        check(guard.select(ACTION_MOVE, 31, true) == 0, "no stale drag");

        check(guard.select(ACTION_DOWN, 7, true) == a, "new gesture");
        check(guard.select(ACTION_POINTER_DOWN, 31, false) == 0, "bar secondary");
        check(guard.select(ACTION_MOVE, 31, true) == a, "exclude rejected pointer");
        check(guard.select(ACTION_POINTER_UP, 7, false) == a, "primary release");
        check(TouchGuard.actionForSubset(ACTION_POINTER_UP, 1, 0) == ACTION_UP, "promote last up");
        check(guard.select(ACTION_UP, 31, true) == 0, "ignore orphan up");
        check(guard.select(ACTION_DOWN, 7, true) == a, "restart");
        check(guard.select(ACTION_CANCEL, 7, false) == a, "cancel");
        check(guard.select(ACTION_MOVE, 7, true) == 0, "cancel clears state");
        check(guard.select(ACTION_DOWN, 7, true) == a, "down before disconnect");
        check(guard.select(ACTION_POINTER_DOWN, 9, true) == (a | (1<<9)), "second down");
        guard.reset(null);
        check(guard.select(ACTION_MOVE, 7, true) == 0, "disconnected move");
        check(guard.select(ACTION_POINTER_DOWN, 5, true) == 0, "old stream cannot add finger");
        check(guard.select(ACTION_POINTER_UP, 9, true) == 0, "disconnected pointer up");
        check(guard.select(ACTION_UP, 7, true) == 0, "disconnected up");
        guard.reset(null);
        check(guard.select(ACTION_DOWN, 7, true) == a, "same id reused after reconnect");
        check(guard.select(ACTION_UP, 7, false) == a, "new drag ends outside");
        check(TouchGuard.actionForSubset(ACTION_POINTER_DOWN, 2, 1) == 0x105, "pointer down index");
        check(TouchGuard.actionForSubset(ACTION_POINTER_UP, 2, 1) == 0x106, "pointer up index");
        System.out.println("CarLife touch mapping and gesture state passed");
    }
}
