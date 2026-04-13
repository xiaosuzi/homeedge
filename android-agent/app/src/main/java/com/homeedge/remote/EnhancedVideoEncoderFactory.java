package com.homeedge.remote;

import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.os.Build;
import android.util.Log;

import org.webrtc.EglBase;
import org.webrtc.LibaomAv1Encoder;
import org.webrtc.MediaCodecVideoEncoder;
import org.webrtc.SoftwareVideoEncoderFactory;
import org.webrtc.SupportedCameraModel;
import org.webrtc.VideoCodecCapability;
import org.webrtc.VideoCodecInfo;
import org.webrtc.VideoDecoderFactory;
import org.webrtc.VideoEncoderFactory;
import org.webrtc.VideoFrame;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class EnhancedVideoEncoderFactory implements VideoEncoderFactory {
    private static final String TAG = "EnhancedVideoEncoder";

    public enum VideoCodec {
        H264("H264", "video/avc"),
        H265("H265", "video/hevc"),
        AV1("AV1", "video/x-libaom-av1");

        private final String name;
        private final String mimeType;

        VideoCodec(String name, String mimeType) {
            this.name = name;
            this.mimeType = mimeType;
        }

        public String getName() { return name; }
        public String getMimeType() { return mimeType; }
    }

    private final EglBase.Context eglBaseContext;
    private final boolean enableH264HighProfile;
    private final boolean enableH265;
    private final boolean enableAV1;

    private final MediaCodecVideoEncoder hardwareEncoder;
    private final SoftwareVideoEncoderFactory softwareFactory;

    private final Map<String, VideoCodecInfo> supportedCodecs = new HashMap<>();

    public EnhancedVideoEncoderFactory(EglBase.Context eglBaseContext,
                                       boolean enableH264HighProfile,
                                       boolean enableH265,
                                       boolean enableAV1) {
        this.eglBaseContext = eglBaseContext;
        this.enableH264HighProfile = enableH264HighProfile;
        this.enableH265 = enableH265;
        this.enableAV1 = enableAV1;

        this.hardwareEncoder = new MediaCodecVideoEncoder();
        this.softwareFactory = new SoftwareVideoEncoderFactory();

        initializeSupportedCodecs();

        Log.i(TAG, "EnhancedVideoEncoderFactory initialized");
        Log.i(TAG, "  H264 High Profile: " + (enableH264HighProfile ? "enabled" : "disabled"));
        Log.i(TAG, "  H265: " + (enableH265 ? "enabled" : "disabled"));
        Log.i(TAG, "  AV1: " + (enableAV1 ? "enabled" : "disabled"));
    }

    private void initializeSupportedCodecs() {
        if (isH264HwSupported()) {
            supportedCodecs.put("H264", createH264CodecInfo(false));
            supportedCodecs.put("H264 High", createH264CodecInfo(true));
            Log.i(TAG, "H264 hardware encoding supported");
        }

        if (enableH265 && isH265HwSupported()) {
            supportedCodecs.put("H265", createH265CodecInfo());
            Log.i(TAG, "H265 hardware encoding supported");
        }

        if (enableAV1 && isAV1HwSupported()) {
            supportedCodecs.put("AV1", createAV1CodecInfo());
            Log.i(TAG, "AV1 hardware encoding supported");
        }

        if (supportedCodecs.isEmpty()) {
            Log.w(TAG, "No hardware encoders supported, using software fallback");
        }
    }

    public static boolean isH264HwSupported() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return false;
        }

        MediaCodecList list = new MediaCodecList(MediaCodecList.REGULAR_CODECS);

        for (MediaCodecInfo info : list.getCodecInfos()) {
            if (info.isEncoder() && !info.isHardwareAccelerated()) {
                continue;
            }

            String[] types = info.getSupportedTypes();
            for (String type : types) {
                if (type.equalsIgnoreCase("video/avc")) {
                    return true;
                }
            }
        }

        return false;
    }

    public static boolean isH265HwSupported() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            return false;
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            Log.w(TAG, "H265 hardware encoding requires Android 10+");
            return false;
        }

        MediaCodecList list = new MediaCodecList(MediaCodecList.REGULAR_CODECS);

        for (MediaCodecInfo info : list.getCodecInfos()) {
            if (info.isEncoder() && !info.isHardwareAccelerated()) {
                continue;
            }

            String[] types = info.getSupportedTypes();
            for (String type : types) {
                if (type.equalsIgnoreCase("video/hevc")) {
                    MediaCodecInfo.CodecCapabilities caps = info.getCapabilitiesForType("video/hevc");
                    if (caps != null) {
                        MediaCodecInfo.CodecProfileLevel[] levels = caps.profileLevels;
                        for (MediaCodecInfo.CodecProfileLevel level : levels) {
                            if (level.profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain) {
                                Log.i(TAG, "H265 supported: " + info.getName());
                                return true;
                            }
                        }
                    }
                }
            }
        }

        return false;
    }

    public static boolean isAV1HwSupported() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            Log.w(TAG, "AV1 hardware encoding requires Android 11+");
            return false;
        }

        MediaCodecList list = new MediaCodecList(MediaCodecList.REGULAR_CODECS);

        for (MediaCodecInfo info : list.getCodecInfos()) {
            if (info.isEncoder()) {
                String[] types = info.getSupportedTypes();
                for (String type : types) {
                    if (type.equalsIgnoreCase("video/x-libaom-av1")) {
                        return true;
                    }
                }
            }
        }

        return false;
    }

    private VideoCodecInfo createH264CodecInfo(boolean highProfile) {
        Map<String, String> params = new HashMap<>();
        params.put("profile-level-id", highProfile ? "640028" : "42e028");
        params.put("level-asymmetry-allowed", "1");
        params.put("packetization-mode", "1");

        return new VideoCodecInfo(
                highProfile ? "H264 High" : "H264",
                new VideoCodecCapability(
                        highProfile ?
                                new String[]{"video/h264-high", "video/h264", "video/avc"} :
                                new String[]{"video/h264", "video/avc"},
                        params
                )
        );
    }

    private VideoCodecInfo createH265CodecInfo() {
        Map<String, String> params = new HashMap<>();
        params.put("profile-id", "1");
        params.put("level-id", "93");

        return new VideoCodecInfo(
                "H265",
                new VideoCodecCapability(
                        new String[]{"video/hevc", "video/h265", "video/x265"},
                        params
                )
        );
    }

    private VideoCodecInfo createAV1CodecInfo() {
        return new VideoCodecInfo(
                "AV1",
                new VideoCodecCapability(
                        new String[]{"video/x-libaom-av1", "video/av1"},
                        new HashMap<>()
                )
        );
    }

    @Override
    public VideoCodecInfo[] getSupportedCodecs() {
        List<VideoCodecInfo> codecs = new ArrayList<>(supportedCodecs.values());

        VideoCodecInfo[] softwareCodecs = softwareFactory.getSupportedCodecs();
        codecs.addAll(Arrays.asList(softwareCodecs));

        Log.i(TAG, "getSupportedCodecs: " + codecs.size() + " codecs");

        return codecs.toArray(new VideoCodecInfo[0]);
    }

    @Override
    public org.webrtc.VideoEncoder createEncoder(VideoCodecInfo info) {
        if (info == null) {
            Log.w(TAG, "createEncoder called with null info");
            return null;
        }

        String codecName = info.getName();

        Log.i(TAG, "Creating encoder for: " + codecName);

        if (codecName.equalsIgnoreCase("H264") || codecName.equalsIgnoreCase("H264 High")) {
            if (isH264HwSupported()) {
                Log.i(TAG, "Using hardware H264 encoder");
                return createH264HardwareEncoder(info);
            }
        }

        if (codecName.equalsIgnoreCase("H265")) {
            if (isH265HwSupported()) {
                Log.i(TAG, "Using hardware H265 encoder");
                return createH265HardwareEncoder();
            } else {
                Log.w(TAG, "H265 hardware encoder not available");
            }
        }

        if (codecName.equalsIgnoreCase("AV1")) {
            if (isAV1HwSupported()) {
                Log.i(TAG, "Using hardware AV1 encoder");
                return createAV1HardwareEncoder();
            } else {
                Log.i(TAG, "AV1 hardware encoder not available, using software");
                return createAV1SoftwareEncoder();
            }
        }

        Log.i(TAG, "Falling back to software encoder for: " + codecName);
        return softwareFactory.createEncoder(info);
    }

    private org.webrtc.VideoEncoder createH264HardwareEncoder(VideoCodecInfo info) {
        return new MediaCodecVideoEncoder(
                eglBaseContext,
                MediaCodecVideoEncoder.HwCodecMode.HW_JAVA_ENCODER,
                new VideoCodecCapability(info.getCapability().supportedCodecs)
        );
    }

    private org.webrtc.VideoEncoder createH265HardwareEncoder() {
        Log.i(TAG, "Creating H265 hardware encoder");

        return new MediaCodecVideoEncoder(
                eglBaseContext,
                MediaCodecVideoEncoder.HwCodecMode.HW_JAVA_ENCODER,
                VideoCodecCapability.createH265Capability()
        );
    }

    private org.webrtc.VideoEncoder createAV1HardwareEncoder() {
        Log.i(TAG, "Creating AV1 hardware encoder");

        return new MediaCodecVideoEncoder(
                eglBaseContext,
                MediaCodecVideoEncoder.HwCodecMode.HW_JAVA_ENCODER,
                VideoCodecCapability.createAV1Capability()
        );
    }

    private org.webrtc.VideoEncoder createAV1SoftwareEncoder() {
        Log.i(TAG, "Creating AV1 software encoder (libaom)");

        return new LibaomAv1Encoder();
    }

    @Override
    public VideoDecoderFactory getSupportedDecoderFactory() {
        return softwareFactory.getSupportedDecoderFactory();
    }

    public static int[] getEncoderBitrateRange() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return new int[]{64000, 50_000_000};
        } else {
            return new int[]{128000, 10_000_000};
        }
    }

    public static int getMaxEncoderBitrate() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return 50_000_000;
        } else {
            return 10_000_000;
        }
    }

    public static int getRecommendedKeyFrameInterval(VideoCodec codec) {
        switch (codec) {
            case H265:
                return 2000;
            case AV1:
                return 1000;
            case H264:
            default:
                return 1000;
        }
    }

    public static class EncoderProfile {
        public final String name;
        public final VideoCodec codec;
        public final int maxBitrate;
        public final int maxResolution;
        public final boolean hardwareAccelerated;

        public EncoderProfile(String name, VideoCodec codec, int maxBitrate,
                              int maxResolution, boolean hardwareAccelerated) {
            this.name = name;
            this.codec = codec;
            this.maxBitrate = maxBitrate;
            this.maxResolution = maxResolution;
            this.hardwareAccelerated = hardwareAccelerated;
        }
    }

    public List<EncoderProfile> getAvailableProfiles() {
        List<EncoderProfile> profiles = new ArrayList<>();

        if (isH264HwSupported()) {
            profiles.add(new EncoderProfile("H264 HW", VideoCodec.H264, 20_000_000, 3840 * 2160, true));
        }

        if (isH265HwSupported()) {
            profiles.add(new EncoderProfile("H265 HW", VideoCodec.H265, 50_000_000, 3840 * 2160, true));
        }

        if (isAV1HwSupported()) {
            profiles.add(new EncoderProfile("AV1 HW", VideoCodec.AV1, 30_000_000, 3840 * 2160, true));
        }

        return profiles;
    }
}