package com.ishaq.audiobooster;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.audiofx.DynamicsProcessing;
import android.media.audiofx.Equalizer;
import android.media.audiofx.LoudnessEnhancer;
import android.os.Build;
import android.os.IBinder;

public class AudioBoosterService extends Service {

    public static boolean isRunning = false;
    public static String activeEngine = "OFF";

    private DynamicsProcessing dynamicsProcessing;
    private LoudnessEnhancer fallbackEnhancer;
    private Equalizer fallbackEqualizer;
    private AudioTrack silentTriggerTrack;
    private static final String CHANNEL_ID = "AudioBoosterChannel";

    @Override
    public void onCreate() {
        super.onCreate();
        isRunning = true;
        triggerVendorMovieGameProfile();
        enableGlobalLoudnessBoost();
        startForegroundNotification();
    }

    private void enableGlobalLoudnessBoost() {
        // 1. Coba mesin utama: DynamicsProcessing (Kompresor Dialog Anime + Limiter)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                DynamicsProcessing.Config.Builder builder = new DynamicsProcessing.Config.Builder(
                        DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                        1,
                        false, 0,
                        true, 3,
                        false, 0,
                        true
                );

                DynamicsProcessing.Config config = builder.build();
                dynamicsProcessing = new DynamicsProcessing(Integer.MAX_VALUE, 0, config);

                // Angkat input gain ke +12 dB agar anime setara YouTube
                dynamicsProcessing.setInputGainAllChannelsTo(12.0f);

                // Threshold diturunkan ke -30 dB agar dialog pelan anime ikut terangkat
                float[] thresholds = {-26.0f, -30.0f, -26.0f};
                float[] ratios     = {3.5f,   4.0f,   3.0f};
                float[] postGains  = {5.0f,   6.5f,   4.5f};

                for (int band = 0; band < 3; band++) {
                    DynamicsProcessing.MbcBand mbcBand = config.getMbcBandByChannelIndex(0, band);
                    mbcBand.setEnabled(true);
                    mbcBand.setAttackTime(3.0f);
                    mbcBand.setReleaseTime(70.0f);
                    mbcBand.setThreshold(thresholds[band]);
                    mbcBand.setRatio(ratios[band]);
                    mbcBand.setKneeWidth(6.0f);
                    mbcBand.setPostGain(postGains[band]);
                    dynamicsProcessing.setMbcBandAllChannelsTo(band, mbcBand);
                }

                // Brickwall Limiter di -0.2 dBFS (mentok keras tapi aman dari pecah)
                DynamicsProcessing.Limiter limiter = config.getLimiterByChannelIndex(0);
                limiter.setEnabled(true);
                limiter.setAttackTime(1.0f);
                limiter.setReleaseTime(35.0f);
                limiter.setRatio(12.0f);
                limiter.setThreshold(-0.2f);
                limiter.setPostGain(0.0f);
                dynamicsProcessing.setLimiterAllChannelsTo(limiter);

                dynamicsProcessing.setEnabled(true);
                if (dynamicsProcessing.getEnabled()) {
                    activeEngine = "DP Ultra (+12dB + Limiter)";
                    return;
                }
            } catch (Exception ignored) {
                if (dynamicsProcessing != null) {
                    dynamicsProcessing.release();
                    dynamicsProcessing = null;
                }
            }
        }

        // 2. Fallback: LoudnessEnhancer + Equalizer Vocal Boost pada Session 0
        boolean fallbackOk = false;
        try {
            fallbackEnhancer = new LoudnessEnhancer(0);
            fallbackEnhancer.setTargetGain(1200); // +12 dB
            fallbackEnhancer.setEnabled(true);
            if (fallbackEnhancer.getEnabled()) fallbackOk = true;
        } catch (Exception ignored) {}

        try {
            fallbackEqualizer = new Equalizer(Integer.MAX_VALUE, 0);
            short bands = fallbackEqualizer.getNumberOfBands();
            short maxLevel = fallbackEqualizer.getBandLevelRange()[1];
            // Angkat semua band sekitar 65% dari batas maksimal EQ (+6 sampai +9 dB)
            short boost = (short) (maxLevel * 0.65);
            for (short i = 0; i < bands; i++) {
                fallbackEqualizer.setBandLevel(i, boost);
            }
            fallbackEqualizer.setEnabled(true);
            if (fallbackEqualizer.getEnabled()) fallbackOk = true;
        } catch (Exception ignored) {}

        if (fallbackOk) {
            activeEngine = "Loudness + EQ Boost";
        } else {
            activeEngine = "Game DSP Profile Only";
        }
    }

    private void triggerVendorMovieGameProfile() {
        int sampleRate = 48000;
        int minBuffer = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
        );

        AudioAttributes attributes = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                .build();

        AudioFormat format = new AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                .build();

        silentTriggerTrack = new AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(format)
                .setBufferSizeInBytes(minBuffer)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build();

        byte[] silence = new byte[minBuffer];
        silentTriggerTrack.write(silence, 0, silence.length);
        silentTriggerTrack.setLoopPoints(0, minBuffer / 4, -1);
        silentTriggerTrack.play();
    }

    private void startForegroundNotification() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "DSP Audio Booster",
                    NotificationManager.IMPORTANCE_LOW
            );
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) manager.createNotificationChannel(channel);
        }

        Notification notification = new Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("DSP Booster: " + activeEngine)
                .setContentText("Audio anime dikunci setara YouTube")
                .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
                .build();

        startForeground(101, notification);
    }

    @Override
    public void onDestroy() {
        isRunning = false;
        activeEngine = "OFF";
        if (dynamicsProcessing != null) {
            dynamicsProcessing.setEnabled(false);
            dynamicsProcessing.release();
        }
        if (fallbackEnhancer != null) {
            fallbackEnhancer.setEnabled(false);
            fallbackEnhancer.release();
        }
        if (fallbackEqualizer != null) {
            fallbackEqualizer.setEnabled(false);
            fallbackEqualizer.release();
        }
        if (silentTriggerTrack != null) {
            silentTriggerTrack.stop();
            silentTriggerTrack.release();
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
