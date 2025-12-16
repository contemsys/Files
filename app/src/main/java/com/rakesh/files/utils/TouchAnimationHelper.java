package com.rakesh.files.utils;

import android.view.MotionEvent;
import android.view.View;
import android.view.animation.Animation;

public class TouchAnimationHelper {

    public interface OnTouchAnimationListener {
        void onTouchDown(View view);
        void onTouchUp(View view);
        void onClick(View view);
    }

    private static boolean isTouchWithinBounds(View view, MotionEvent event) {
        float x = event.getRawX();
        float y = event.getRawY();

        int[] location = new int[2];
        view.getLocationOnScreen(location);

        int viewX = location[0];
        int viewY = location[1];
        int viewWidth = view.getWidth();
        int viewHeight = view.getHeight();

        return (x >= viewX && x <= (viewX + viewWidth) &&
                y >= viewY && y <= (viewY + viewHeight));
    }

    public static void setupButtonTouchAnimation(View view,
                                                 Animation pressAnimation,
                                                 Animation releaseAnimation,
                                                 final OnTouchAnimationListener listener) {

        if (view == null) return;

        view.setOnTouchListener(new View.OnTouchListener() {
            private boolean isTouchStarted = false;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        isTouchStarted = true;
                        v.startAnimation(pressAnimation);
                        if (listener != null) listener.onTouchDown(v);
                        return true;

                    case MotionEvent.ACTION_MOVE:
                        // If user moves finger outside view, cancel the touch
                        if (!isTouchWithinBounds(v, event)) {
                            isTouchStarted = false;
                            v.startAnimation(releaseAnimation);
                            if (listener != null) listener.onTouchUp(v);
                        }
                        return true;

                    case MotionEvent.ACTION_UP:
                        v.startAnimation(releaseAnimation);
                        if (listener != null) listener.onTouchUp(v);

                        // Only perform click if touch started and ended within bounds
                        if (isTouchStarted && isTouchWithinBounds(v, event)) {
                            v.performClick();
                            if (listener != null) listener.onClick(v);
                        }
                        isTouchStarted = false;
                        return true;

                    case MotionEvent.ACTION_CANCEL:
                        v.startAnimation(releaseAnimation);
                        if (listener != null) listener.onTouchUp(v);
                        isTouchStarted = false;
                        return true;
                }
                return false;
            }
        });
    }
}