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
import android.media.audiofx.LoudnessEnhancer;
import android.os.Build;
import android.os.IBinder;

public class AudioBoosterService extends Service {

    public static boolean isRunning = false;

    private DynamicsProcessing dynamicsProcessing;
    private LoudnessEnhancer fallbackEnhancer;
    private AudioTrack silentTriggerTrack;
    private static final String CHANNEL_ID = "AudioBoosterChannel";

    @Override
    public void onCreate() {
        super.onCreate();
        isRunning = true;
        startForegroundNotification();
        enableGlobalLoudnessBoost();
        triggerVendorMovieGameProfile();
    }

    private void enableGlobalLoudnessBoost() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                DynamicsProcessing.Config.Builder builder = new DynamicsProcessing.Config.Builder(
                        DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                        1,      // 1 channel group (Stereo)
                        false, 0,
                        true, 3, // 3-Band Multi-Band Compressor (Low, Mid, High)
                        false, 0,
                        true     // Brickwall Limiter aktif
                );

                DynamicsProcessing.Config config = builder.build();
                dynamicsProcessing = new DynamicsProcessing(Integer.MAX_VALUE, 0, config);

                // Angkat gain dasar +7.5 dB agar suara anime setara YouTube
                dynamicsProcessing.setInputGainAllChannelsTo(7.5f);

                // Band 0 = Bass, Band 1 = Vokal Dialog, Band 2 = Treble
                float[] thresholds = {-20.0f, -22.0f, -20.0f};
                float[] ratios     = {3.0f,   3.5f,   2.5f};
                float[] postGains  = {4.0f,   4.5f,   3.0f};

                for (int band = 0; band < 3; band++) {
                    DynamicsProcessing.MbcBand mbcBand = config.getMbcBandByChannelIndex(0, band);
                    mbcBand.setEnabled(true);
                    mbcBand.setAttackTime(5.0f);
                    mbcBand.setReleaseTime(80.0f);
                    mbcBand.setThreshold(thresholds[band]);
                    mbcBand.setRatio(ratios[band]);
                    mbcBand.setKneeWidth(6.0f);
                    mbcBand.setPostGain(postGains[band]);
                    dynamicsProcessing.setMbcBandAllChannelsTo(band, mbcBand);
                }

                // Tahan puncak suara di -0.3 dBFS supaya speaker mono gak sember
                DynamicsProcessing.Limiter limiter = config.getLimiterByChannelIndex(0);
                limiter.setEnabled(true);
                limiter.setAttackTime(1.0f);
                limiter.setReleaseTime(40.0f);
                limiter.setRatio(10.0f);
                limiter.setThreshold(-0.3f);
                limiter.setPostGain(0.0f);
                dynamicsProcessing.setLimiterAllChannelsTo(limiter);

                dynamicsProcessing.setEnabled(true);
                return;
            } catch (Exception ignored) {
                // Lanjut ke fallback jika ROM vendor membatasi DynamicsProcessing global
            }
        }

        // Fallback universal: LoudnessEnhancer pada Global Mix (Session 0)
        try {
            fallbackEnhancer = new LoudnessEnhancer(0);
            fallbackEnhancer.setTargetGain(750); // +7.5 dB (750 millibels)
            fallbackEnhancer.setEnabled(true);
        } catch (Exception e) {
            e.printStackTrace();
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
                .setContentTitle("DSP Audio Booster Aktif")
                .setContentText("Suara global dikunci ke mode Movie/YouTube")
                .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
                .build();

        startForeground(101, notification);
    }

    @Override
    public void onDestroy() {
        isRunning = false;
        if (dynamicsProcessing != null) {
            dynamicsProcessing.setEnabled(false);
            dynamicsProcessing.release();
        }
        if (fallbackEnhancer != null) {
            fallbackEnhancer.setEnabled(false);
            fallbackEnhancer.release();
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
