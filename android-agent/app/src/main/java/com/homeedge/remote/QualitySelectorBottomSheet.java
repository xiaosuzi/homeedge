package com.homeedge.remote;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

public class QualitySelectorBottomSheet extends BottomSheetDialogFragment {
    private RadioGroup qualityGroup;
    private RadioButton autoButton;
    private RadioButton lowButton;
    private RadioButton mediumButton;
    private RadioButton highButton;
    private TextView descriptionText;

    private OnQualitySelectedListener listener;
    private PreferencesManager preferencesManager;

    public interface OnQualitySelectedListener {
        void onQualitySelected(int quality);
    }

    public void setOnQualitySelectedListener(OnQualitySelectedListener listener) {
        this.listener = listener;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                            @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.bottom_sheet_quality_selector, container, false);

        preferencesManager = new PreferencesManager(requireContext());

        initViews(view);
        setupQualityOptions();
        loadCurrentSettings();

        return view;
    }

    private void initViews(View view) {
        qualityGroup = view.findViewById(R.id.qualityGroup);
        autoButton = view.findViewById(R.id.qualityAuto);
        lowButton = view.findViewById(R.id.qualityLow);
        mediumButton = view.findViewById(R.id.qualityMedium);
        highButton = view.findViewById(R.id.qualityHigh);
        descriptionText = view.findViewById(R.id.descriptionText);
    }

    private void setupQualityOptions() {
        qualityGroup.setOnCheckedChangeListener((group, checkedId) -> {
            int quality = -1;
            String description = "画质越高，画面越清晰，消耗流量越多";

            if (checkedId == R.id.qualityAuto) {
                quality = -1;
                description = "根据网络状况自动调整画质（推荐）";
            } else if (checkedId == R.id.qualityLow) {
                quality = BandwidthAdaptor.QualityLevel.LOW.ordinal();
                description = "省流量，适合网络不佳的情况";
            } else if (checkedId == R.id.qualityMedium) {
                quality = BandwidthAdaptor.QualityLevel.MEDIUM.ordinal();
                description = "平衡画质和流量消耗";
            } else if (checkedId == R.id.qualityHigh) {
                quality = BandwidthAdaptor.QualityLevel.HIGH.ordinal();
                description = "最佳画质，消耗更多流量";
            }

            descriptionText.setText(description);

            if (listener != null) {
                listener.onQualitySelected(quality);
            }

            preferencesManager.setQualityMode(quality);

            AppLogger.i("QualitySelector", "Quality selected: " + quality);

            dismiss();
        });
    }

    private void loadCurrentSettings() {
        int currentQuality = preferencesManager.getQualityMode();

        switch (currentQuality) {
            case -1:
                qualityGroup.check(R.id.qualityAuto);
                descriptionText.setText("根据网络状况自动调整画质（推荐）");
                break;
            case 0:
                qualityGroup.check(R.id.qualityLow);
                descriptionText.setText("省流量，适合网络不佳的情况");
                break;
            case 1:
                qualityGroup.check(R.id.qualityMedium);
                descriptionText.setText("平衡画质和流量消耗");
                break;
            case 2:
                qualityGroup.check(R.id.qualityHigh);
                descriptionText.setText("最佳画质，消耗更多流量");
                break;
            default:
                qualityGroup.check(R.id.qualityAuto);
                descriptionText.setText("根据网络状况自动调整画质（推荐）");
                break;
        }
    }
}
