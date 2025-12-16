package com.rakesh.files.views;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import java.util.Map;

public class CircularStorageView extends View {

    private Paint backgroundPaint;
    private Paint usedPaint;
    private Paint percentageTextPaint;
    private Paint usedTextPaint;
    private RectF oval;

    private long totalStorage = 1;
    private long usedStorage = 0;
    private long animatedUsedStorage = 0;
    private Map<String, Long> storageByCategory;

    // Animation variables
    private ValueAnimator storageAnimator;
    private ValueAnimator percentageAnimator;
    private float animatedPercentage = 0f;
    private int animatedPercentageInt = 0;

    public CircularStorageView(Context context) {
        super(context);
        init();
    }

    public CircularStorageView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        // Background circle paint
        backgroundPaint = new Paint();
        backgroundPaint.setColor(Color.parseColor("#E0E0E0")); // Light gray background
        backgroundPaint.setStyle(Paint.Style.STROKE);
        backgroundPaint.setStrokeWidth(50f);
        backgroundPaint.setAntiAlias(true);

        // Used storage paint
        usedPaint = new Paint();
        usedPaint.setStyle(Paint.Style.STROKE);
        usedPaint.setStrokeWidth(50f);
        usedPaint.setAntiAlias(true);
        usedPaint.setStrokeCap(Paint.Cap.ROUND);

        // Percentage text paint - Larger and bold
        percentageTextPaint = new Paint();
        percentageTextPaint.setColor(Color.parseColor("#FF707070")); // Dark gray
        percentageTextPaint.setTextSize(80f); // Increased font size
        percentageTextPaint.setTextAlign(Paint.Align.CENTER);
        percentageTextPaint.setAntiAlias(true);
        percentageTextPaint.setTypeface(Typeface.create(Typeface.DEFAULT_BOLD, Typeface.BOLD)); // More bold
        percentageTextPaint.setFakeBoldText(true); // Additional bold effect

        // "Used" text paint - Smaller and lighter
        usedTextPaint = new Paint();
        usedTextPaint.setColor(Color.parseColor("#FF707070")); // Medium gray
        usedTextPaint.setTextSize(40f); // Smaller font size
        usedTextPaint.setTextAlign(Paint.Align.CENTER);
        usedTextPaint.setAntiAlias(true);

        oval = new RectF();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        int width = getWidth();
        int height = getHeight();
        float radius = Math.min(width, height) * 0.35f;

        // Center of the view
        float centerX = width / 2f;
        float centerY = height / 2f;

        // Set up the oval bounds
        oval.set(centerX - radius, centerY - radius, centerX + radius, centerY + radius);

        // Draw background circle
        canvas.drawArc(oval, 0, 360, false, backgroundPaint);

        // Draw used storage arc
        if (totalStorage > 0) {
            float sweepAngle = (animatedUsedStorage * 360f) / totalStorage;

            // Update color based on usage percentage
            updateSolidColorBasedOnPercentage();

            canvas.drawArc(oval, -90, sweepAngle, false, usedPaint);
        }

        // Draw percentage text and "used" text
        if (totalStorage > 0) {
            // Calculate text positions
            float percentageTextY = centerY - (percentageTextPaint.descent() + percentageTextPaint.ascent()) / 2;
            float usedTextY = percentageTextY + percentageTextPaint.getTextSize() + usedTextPaint.getTextSize() / 2;

            // Draw animated percentage text
            canvas.drawText(animatedPercentageInt + "%", centerX, percentageTextY, percentageTextPaint);

            // Draw "used" text below percentage
            canvas.drawText("used", centerX, usedTextY, usedTextPaint);
        }
    }

    private void updateSolidColorBasedOnPercentage() {
        if (totalStorage > 0) {
            float percentage = (animatedUsedStorage * 100f) / totalStorage;
            int color;

            if (percentage < 20) {
                color = Color.parseColor("#4CAF50"); // Green (0-19%)
            } else if (percentage < 40) {
                color = Color.parseColor("#8BC34A"); // Light Green (20-39%)
            } else if (percentage < 60) {
                color = Color.parseColor("#CDDC39"); // Lime/Yellow-Green (40-59%)
            } else if (percentage < 80) {
                color = Color.parseColor("#FF9800"); // Orange (60-79%)
            } else if (percentage < 90) {
                color = Color.parseColor("#FF5722"); // Deep Orange (80-89%)
            } else {
                color = Color.parseColor("#F44336"); // Red (90-100%)
            }

            usedPaint.setColor(color);
            usedPaint.setShader(null); // Remove any existing shader
        }
    }

    public void setStorageData(long total, long used) {
        this.totalStorage = total;

        // Animate from current value to new value
        animateStorageChange(used);
    }

    private void animateStorageChange(long newUsedStorage) {
        // Cancel any existing animation
        if (storageAnimator != null && storageAnimator.isRunning()) {
            storageAnimator.cancel();
        }
        if (percentageAnimator != null && percentageAnimator.isRunning()) {
            percentageAnimator.cancel();
        }

        // Animate the used storage value
        storageAnimator = ValueAnimator.ofFloat(animatedUsedStorage, newUsedStorage);
        storageAnimator.setDuration(1000); // 1 second animation
        storageAnimator.setInterpolator(new DecelerateInterpolator());
        storageAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                animatedUsedStorage = ((Float) animation.getAnimatedValue()).longValue();
                invalidate();
            }
        });

        // Animate the percentage text
        float newPercentage = totalStorage > 0 ? (newUsedStorage * 100f) / totalStorage : 0;
        percentageAnimator = ValueAnimator.ofFloat(animatedPercentage, newPercentage);
        percentageAnimator.setDuration(1000); // 1 second animation
        percentageAnimator.setInterpolator(new DecelerateInterpolator());
        percentageAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                animatedPercentage = (float) animation.getAnimatedValue();
                animatedPercentageInt = Math.round(animatedPercentage);
                invalidate();
            }
        });

        // Start animations
        storageAnimator.start();
        percentageAnimator.start();

        // Update the final value
        this.usedStorage = newUsedStorage;
    }

    public void setStorageByCategory(Map<String, Long> storageByCategory) {
        this.storageByCategory = storageByCategory;
        invalidate();
    }

    // Optional: Methods to customize text appearance
    public void setPercentageTextSize(float size) {
        percentageTextPaint.setTextSize(size);
        invalidate();
    }

    public void setPercentageTextColor(int color) {
        percentageTextPaint.setColor(color);
        invalidate();
    }

    public void setUsedTextSize(float size) {
        usedTextPaint.setTextSize(size);
        invalidate();
    }

    public void setUsedTextColor(int color) {
        usedTextPaint.setColor(color);
        invalidate();
    }

    public void setPercentageBold(boolean bold) {
        percentageTextPaint.setFakeBoldText(bold);
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        // Clean up animations to prevent memory leaks
        if (storageAnimator != null) {
            storageAnimator.cancel();
            storageAnimator.removeAllUpdateListeners();
        }
        if (percentageAnimator != null) {
            percentageAnimator.cancel();
            percentageAnimator.removeAllUpdateListeners();
        }
    }
}