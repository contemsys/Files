package com.rakesh.files.activities;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.view.animation.Animation;
import android.view.animation.AnimationUtils;
import android.view.animation.OvershootInterpolator;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.rakesh.files.R;

public class BoardingActivity extends AppCompatActivity {

    private View btnContinue, itmVideo, itmAudio, itmDocument, itmImage, itmCloud;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_boarding);

        initViews();
        setClickListeners();

        // Check if user has already completed onboarding
        checkOnboardingStatus();
    }

    private void initViews() {
        btnContinue = findViewById(R.id.boarding_continue_button);
        itmVideo = findViewById(R.id.boarding_video_icon);
        itmAudio = findViewById(R.id.boarding_music_icon);
        itmDocument = findViewById(R.id.boarding_document_icon);
        itmImage = findViewById(R.id.boarding_picture_icon);
        itmCloud = findViewById(R.id.boarding_center_icon);

        // Start continuous animation immediately
        startContinuousAnimation();
    }

    private void startContinuousAnimation() {
        if (btnContinue != null) {
            // Load and start the loop animation
            Animation animation = AnimationUtils.loadAnimation(this, R.anim.boarding_continue_loop);
            Animation itemanimation = AnimationUtils.loadAnimation(this, R.anim.boarding_items_loop);
            btnContinue.startAnimation(animation);
            itmVideo.startAnimation(itemanimation);
            itmAudio.startAnimation(itemanimation);
            itmDocument.startAnimation(itemanimation);
            itmImage.startAnimation(itemanimation);

            // Optional: Add extra visual effects
            btnContinue.setElevation(8f);
            btnContinue.setTranslationZ(8f);
        }
    }

    private void setClickListeners() {
        btnContinue.setOnClickListener(v -> {
            // When clicked, briefly enhance the animation
            v.clearAnimation();

            // Quick bounce animation on click
            ObjectAnimator scaleX = ObjectAnimator.ofFloat(v, "scaleX", 0.9f, 1f);
            ObjectAnimator scaleY = ObjectAnimator.ofFloat(v, "scaleY", 0.9f, 1f);
            ObjectAnimator alpha = ObjectAnimator.ofFloat(v, "alpha", 0.7f, 1f);

            AnimatorSet clickAnim = new AnimatorSet();
            clickAnim.playTogether(scaleX, scaleY, alpha);
            clickAnim.setDuration(300);
            clickAnim.setInterpolator(new OvershootInterpolator());
            clickAnim.start();

            // After click animation, restart continuous animation
            clickAnim.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    startContinuousAnimation();

                    // Original click logic
                    getSharedPreferences("app_prefs", MODE_PRIVATE)
                            .edit()
                            .putBoolean("onboarding_completed", true)
                            .apply();
                    checkPermissionsAndNavigate();
                }
            });
        });
    }

    private void checkOnboardingStatus() {
        SharedPreferences prefs = getSharedPreferences("app_prefs", MODE_PRIVATE);
        boolean onboardingCompleted = prefs.getBoolean("onboarding_completed", false);

        if (onboardingCompleted) {
            checkPermissionsAndNavigate();
        }
    }

    private void checkPermissionsAndNavigate() {
        SharedPreferences prefs = getSharedPreferences("app_prefs", MODE_PRIVATE);
        boolean permissionsGranted = prefs.getBoolean("permissions_granted", false);

        if (permissionsGranted) {
            startActivity(new Intent(this, FileActivity.class));
        } else {
            startActivity(new Intent(this, PermissionActivity.class));
        }
        finish();
    }
}
//test