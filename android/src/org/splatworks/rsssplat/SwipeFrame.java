package org.splatworks.rsssplat;

import android.content.Context;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.widget.FrameLayout;

/** Horizontal gestures leave vertical scrolling and long-press selection to children. */
final class SwipeFrame extends FrameLayout {
    interface Navigation { void move(int direction); }
    private final Navigation navigation;
    private float startX, startY;
    private long started;
    private boolean horizontal, vertical;

    SwipeFrame(Context context, Navigation navigation) {
        super(context);
        this.navigation = navigation;
    }
    private float distance() { return 72 * getResources().getDisplayMetrics().density; }
    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            startX = event.getX(); startY = event.getY(); started = SystemClock.uptimeMillis();
            horizontal = vertical = false;
        } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE && !vertical) {
            float dx = Math.abs(event.getX() - startX), dy = Math.abs(event.getY() - startY);
            if (dy > distance() / 3 && dy > dx) vertical = true;
            if (dx > distance() / 3 && dx > dy * 1.8 && SystemClock.uptimeMillis() - started < 600) {
                horizontal = true;
                return true;
            }
        }
        return horizontal;
    }
    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!horizontal) return super.onTouchEvent(event);
        if (event.getActionMasked() == MotionEvent.ACTION_UP) {
            float dx = event.getX() - startX, dy = event.getY() - startY;
            if (Math.abs(dx) > distance() && Math.abs(dx) > Math.abs(dy) * 1.8) {
                boolean next = getLayoutDirection() == LAYOUT_DIRECTION_RTL ? dx > 0 : dx < 0;
                navigation.move(next ? 1 : -1);
            }
            horizontal = false;
        } else if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) horizontal = false;
        return true;
    }
}
