package com.homeedge.remote;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.cardview.widget.CardView;

public class ConnectionStatusView extends LinearLayout {
    private static final String TAG = "ConnectionStatusView";

    private ImageView statusIcon;
    private TextView statusText;
    private TextView qualityText;
    private CardView statusCard;
    private View progressIndicator;

    private ObjectAnimator rotationAnimator;
    private ObjectAnimator pulseAnimator;
    private ObjectAnimator shakeAnimator;

    public enum ConnectionState {
        DISCONNECTED("未连接", R.color.md_theme_light_error),
        CONNECTING("连接中...", R.color.md_theme_light_primary),
        CONNECTED("已连接", R.color.success),
        RECONNECTING("重连中...", R.color.warning),
        ERROR("连接错误", R.color.md_theme_light_error);

        public final String text;
        public final int colorRes;

        ConnectionState(String text, int colorRes) {
            this.text = text;
            this.colorRes = colorRes;
        }
    }

    public ConnectionStatusView(Context context) {
        super(context);
        init(context);
    }

    public ConnectionStatusView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public ConnectionStatusView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        LayoutInflater.from(context).inflate(R.layout.view_connection_status, this, true);

        statusIcon = findViewById(R.id.statusIcon);
        statusText = findViewById(R.id.statusText);
        qualityText = findViewById(R.id.qualityText);
        statusCard = findViewById(R.id.statusCard);
        progressIndicator = findViewById(R.id.progressIndicator);
    }

    public void setConnectionState(ConnectionState state) {
        stopAllAnimations();

        switch (state) {
            case DISCONNECTED:
                statusIcon.setImageResource(R.drawable.ic_cloud_off);
                statusIcon.setColorFilter(getContext().getColor(state.colorRes));
                statusText.setText(state.text);
                statusText.setTextColor(getContext().getColor(state.colorRes));
                statusCard.setStrokeColor(getContext().getColor(state.colorRes));
                progressIndicator.setVisibility(View.GONE);
                break;

            case CONNECTING:
                statusIcon.setImageResource(R.drawable.ic_cloud_sync);
                statusIcon.setColorFilter(getContext().getColor(state.colorRes));
                statusText.setText(state.text);
                statusText.setTextColor(getContext().getColor(state.colorRes));
                statusCard.setStrokeColor(getContext().getColor(state.colorRes));
                progressIndicator.setVisibility(View.VISIBLE);
                startRotationAnimation();
                break;

            case CONNECTED:
                statusIcon.setImageResource(R.drawable.ic_cloud_done);
                statusIcon.setColorFilter(getContext().getColor(state.colorRes));
                statusText.setText(state.text);
                statusText.setTextColor(getContext().getColor(state.colorRes));
                statusCard.setStrokeColor(getContext().getColor(state.colorRes));
                progressIndicator.setVisibility(View.GONE);
                break;

            case RECONNECTING:
                statusIcon.setImageResource(R.drawable.ic_cloud_sync);
                statusIcon.setColorFilter(getContext().getColor(state.colorRes));
                statusText.setText(state.text);
                statusText.setTextColor(getContext().getColor(state.colorRes));
                statusCard.setStrokeColor(getContext().getColor(state.colorRes));
                progressIndicator.setVisibility(View.VISIBLE);
                startPulseAnimation();
                break;

            case ERROR:
                statusIcon.setImageResource(R.drawable.ic_error);
                statusIcon.setColorFilter(getContext().getColor(state.colorRes));
                statusText.setText(state.text);
                statusText.setTextColor(getContext().getColor(state.colorRes));
                statusCard.setStrokeColor(getContext().getColor(state.colorRes));
                progressIndicator.setVisibility(View.GONE);
                startShakeAnimation();
                break;
        }

        AppLogger.d(TAG, "Connection state changed to: " + state.text);
    }

    public void setNetworkQuality(String quality, int rtt) {
        qualityText.setVisibility(View.VISIBLE);
        qualityText.setText(String.format("%s | %dms", quality, rtt));
    }

    public void setNetworkQuality(String quality, int rtt, float lossRate) {
        qualityText.setVisibility(View.VISIBLE);
        qualityText.setText(String.format("%s | %dms | %.1f%%", quality, rtt, lossRate * 100));
    }

    public void hideNetworkQuality() {
        qualityText.setVisibility(View.GONE);
    }

    private void startRotationAnimation() {
        rotationAnimator = ObjectAnimator.ofFloat(statusIcon, View.ROTATION, 0f, 360f);
        rotationAnimator.setDuration(1500);
        rotationAnimator.setRepeatCount(ValueAnimator.INFINITE);
        rotationAnimator.setInterpolator(new LinearInterpolator());
        rotationAnimator.start();
    }

    private void startPulseAnimation() {
        pulseAnimator = ObjectAnimator.ofFloat(statusIcon, View.ALPHA, 1f, 0.3f, 1f);
        pulseAnimator.setDuration(1000);
        pulseAnimator.setRepeatCount(ValueAnimator.INFINITE);
        pulseAnimator.start();
    }

    private void startShakeAnimation() {
        shakeAnimator = ObjectAnimator.ofFloat(statusIcon, View.TRANSLATION_X, 0f, 10f, -10f, 10f, -10f, 0f);
        shakeAnimator.setDuration(500);
        shakeAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                super.onAnimationEnd(animation);
                // 重播动画
                animation.start();
            }
        });
        shakeAnimator.start();
    }

    private void stopAllAnimations() {
        if (rotationAnimator != null && rotationAnimator.isRunning()) {
            rotationAnimator.cancel();
            rotationAnimator = null;
        }

        if (pulseAnimator != null && pulseAnimator.isRunning()) {
            pulseAnimator.cancel();
            pulseAnimator = null;
        }

        if (shakeAnimator != null && shakeAnimator.isRunning()) {
            shakeAnimator.cancel();
            shakeAnimator = null;
        }

        statusIcon.setAlpha(1f);
        statusIcon.setTranslationX(0f);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        stopAllAnimations();
    }
}
