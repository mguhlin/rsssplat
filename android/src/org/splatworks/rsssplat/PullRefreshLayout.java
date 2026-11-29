package org.splatworks.rsssplat;

import android.view.*;
import android.widget.*;
import java.util.function.BooleanSupplier;

/** Owns downward pulls that begin at the top of the entry list. */
final class PullRefreshLayout extends FrameLayout {
    private final MainActivity activity;
    private final ScrollView list;
    private final TextView indicator;
    private final BooleanSupplier allowed;
    private final Runnable refresh;
    private final int slop;
    private float startX, startY, distance;
    private boolean tracking, pulling, refreshing;

    PullRefreshLayout(MainActivity activity, ScrollView list, BooleanSupplier allowed, Runnable refresh) {
        super(activity); this.activity=activity; this.list=list; this.allowed=allowed; this.refresh=refresh;
        slop=ViewConfiguration.get(activity).getScaledTouchSlop();
        setTag("reader:pull-refresh");
        addView(list,new LayoutParams(-1,-1));
        indicator=activity.label("",14); indicator.setGravity(Gravity.CENTER);
        indicator.setTag("reader:pull-status"); indicator.setVisibility(GONE);
        indicator.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        addView(indicator,new LayoutParams(-1,activity.dp(56),Gravity.TOP));
    }
    private boolean atTop() { return !list.canScrollVertically(-1); }
    @Override public void requestDisallowInterceptTouchEvent(boolean disallow) {
        // ScrollView may claim a move at its top before the pull crosses touch slop.
        // Retain interception only for a gesture that started there; ordinary scrolls pass through.
        if(disallow && tracking && atTop())return;
        super.requestDisallowInterceptTouchEvent(disallow);
    }
    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        switch(e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                tracking=!refreshing && allowed.getAsBoolean() && atTop(); pulling=false;
                startX=e.getX();startY=e.getY();distance=0;break;
            case MotionEvent.ACTION_MOVE:
                if(!tracking)return false;
                float dx=Math.abs(e.getX()-startX),dy=e.getY()-startY;
                if(dy < -slop || (dx > slop && dx > Math.abs(dy))) { tracking=false;return false; }
                if(dy > slop && dy > dx*1.5f && atTop()) {
                    pulling=true;getParent().requestDisallowInterceptTouchEvent(true);update(dy);return true;
                }
                break;
            case MotionEvent.ACTION_POINTER_DOWN: case MotionEvent.ACTION_CANCEL: case MotionEvent.ACTION_UP:
                reset();break;
        }
        return pulling;
    }
    private void update(float dy) {
        distance=Math.max(0,dy);
        list.setTranslationY(Math.min(activity.dp(72),distance*.5f));
        indicator.setVisibility(VISIBLE);
        String label=activity.t(distance>=activity.dp(96)?"Release to refresh":"Pull down to refresh");
        if(!label.contentEquals(indicator.getText()))indicator.setText(label);
    }
    private void reset() {
        tracking=pulling=false;distance=0;list.setTranslationY(refreshing?activity.dp(56):0);
        if(!refreshing)indicator.setVisibility(GONE);
    }
    @Override public boolean onTouchEvent(MotionEvent e) {
        if(!pulling)return super.onTouchEvent(e);
        if(e.getActionMasked()==MotionEvent.ACTION_MOVE)update(e.getY()-startY);
        else if(e.getActionMasked()==MotionEvent.ACTION_UP) {
            boolean ready=e.getY()-startY>=activity.dp(96) && allowed.getAsBoolean() && atTop();
            reset();
            if(ready) { refreshing=true;indicator.setText(activity.t("Refreshing…"));indicator.setVisibility(VISIBLE);list.setTranslationY(activity.dp(56));refresh.run(); }
        } else if(e.getActionMasked()==MotionEvent.ACTION_CANCEL || e.getActionMasked()==MotionEvent.ACTION_POINTER_DOWN)reset();
        return true;
    }
}
