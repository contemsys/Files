package com.rakesh.files.activities;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.view.animation.Animation;
import android.view.animation.AnimationUtils;
import android.widget.ImageView;
import android.window.SplashScreen;

import androidx.appcompat.app.AppCompatActivity;

import com.rakesh.files.R;

public class SplashActivity extends AppCompatActivity {

    private static final long SPLASH_DURATION = 1000; // 1 seconds

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        setTheme(R.style.Theme_Files);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);

        ImageView splashLogo = findViewById(R.id.splash_logo);

        // Start logo animation
        Animation anim = AnimationUtils.loadAnimation(this, R.anim.splash_logo_anim);
        splashLogo.startAnimation(anim);

        // Go to main screen after delay
        new Handler().postDelayed(() -> {
            // TODO: replace MainActivity with your real home activity (e.g. Home, Boarding)
            Intent intent = new Intent(SplashActivity.this, BoardingActivity.class);
            startActivity(intent);
            finish(); // so user can't go back to splash
        }, SPLASH_DURATION);
    }
}
