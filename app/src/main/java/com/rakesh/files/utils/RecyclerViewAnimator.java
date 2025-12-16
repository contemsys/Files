package com.rakesh.files.utils;

import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.AlphaAnimation;
import android.view.animation.LayoutAnimationController;
import android.view.animation.OvershootInterpolator;

import androidx.recyclerview.widget.RecyclerView;

public class RecyclerViewAnimator {

    // Use this for initial load only
    public static void animateInitialLoad(RecyclerView recyclerView) {
        if (recyclerView == null || recyclerView.getAdapter() == null) return;

        int itemCount = recyclerView.getAdapter().getItemCount();
        if (itemCount == 0) return;

        // Simple fade in for better performance
        AlphaAnimation alpha = new AlphaAnimation(0f, 1f);
        alpha.setDuration(300);
        alpha.setInterpolator(new AccelerateDecelerateInterpolator());

        LayoutAnimationController controller = new LayoutAnimationController(alpha, 0.1f);
        controller.setOrder(LayoutAnimationController.ORDER_NORMAL);

        recyclerView.setLayoutAnimation(controller);
        recyclerView.scheduleLayoutAnimation();
    }

    // Optimized item animation - no delays for scrolling
    public static void animateItemAppearanceOptimized(RecyclerView.ViewHolder holder, int position) {
        if (holder == null || holder.itemView == null) return;

        View itemView = holder.itemView;

        // Only animate items in first 20 positions (visible range)
        if (position < 20) {
            itemView.setAlpha(0f);
            itemView.setTranslationY(20f);

            itemView.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(200)
                    .setStartDelay(Math.min(position * 20L, 200L)) // Max 200ms delay
                    .setInterpolator(new AccelerateDecelerateInterpolator())
                    .start();
        } else {
            // For items beyond initial view, just fade in quickly
            itemView.setAlpha(0f);
            itemView.animate()
                    .alpha(1f)
                    .setDuration(100)
                    .start();
        }
    }

    // Fast click animation
    public static void animateItemClickFast(View view) {
        if (view == null) return;

        view.animate()
                .scaleX(0.96f)
                .scaleY(0.96f)
                .setDuration(80)
                .withEndAction(() -> view.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(80)
                        .start())
                .start();
    }

    // Add this method for scroll performance
    public static void clearAllAnimations(RecyclerView recyclerView) {
        if (recyclerView == null) return;

        for (int i = 0; i < recyclerView.getChildCount(); i++) {
            View child = recyclerView.getChildAt(i);
            if (child != null) {
                child.clearAnimation();
                child.animate().cancel();
            }
        }
    }

    // Fast reveal animation for new items
    public static void animateFastReveal(View view) {
        if (view == null) return;

        view.setAlpha(0f);
        view.setScaleX(0.9f);
        view.setScaleY(0.9f);

        view.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(150)
                .setInterpolator(new OvershootInterpolator())
                .start();
    }
}