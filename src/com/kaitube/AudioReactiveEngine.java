package com.kaitube;

/**
 * High-performance real-time audio reactivity bridge for KaiTube Music.
 * Reads live 128-point FFT bands, RMS energy, and kick/beat onset directly from
 * ExoPlayer's zero-permission LivePcmAudioProcessor.
 * Automatically disables FFT when paused/backgrounded for 0% extra battery drain.
 */
public final class AudioReactiveEngine {

    public static final int BAND_COUNT = LivePcmAudioProcessor.BAND_COUNT;

    private volatile boolean playing = false;
    private volatile boolean foregroundActive = false;
    private final float[] pcmBands = new float[BAND_COUNT];
    private final float[] smoothBands = new float[BAND_COUNT];
    private float lastBeatPulse = 0f;
    private float lastRms = 0f;
    private float fallbackPhase = 0f;

    public void attach(int audioSessionId) {
        foregroundActive = true;
        LivePcmAudioProcessor.get().setAnalysisActive(playing);
    }

    public void setPlaying(boolean isPlaying) {
        this.playing = isPlaying;
        LivePcmAudioProcessor.get().setAnalysisActive(foregroundActive && isPlaying);
    }

    public void pauseAnalysis() {
        foregroundActive = false;
        LivePcmAudioProcessor.get().setAnalysisActive(false);
    }

    public boolean isLiveHardwareAudio() {
        return LivePcmAudioProcessor.get().hasFreshAudio();
    }

    public float getBassRatio() { return LivePcmAudioProcessor.get().getBassRatio(); }
    public float getVocalMidRatio() { return LivePcmAudioProcessor.get().getVocalMidRatio(); }
    public float getSpectralBrightness() { return LivePcmAudioProcessor.get().getSpectralBrightness(); }
    public float getBeatDensity() { return LivePcmAudioProcessor.get().getBeatDensity(); }

    public float getBeatEnergy() {
        if (!playing) return 0f;
        LivePcmAudioProcessor proc = LivePcmAudioProcessor.get();
        if (proc.hasFreshAudio()) {
            float bp = proc.getBeatPulse();
            float rms = proc.getRmsEnergy();
            lastBeatPulse = Math.max(bp, lastBeatPulse * 0.85f);
            lastRms = lastRms * 0.7f + rms * 0.3f;
            return Math.min(1f, Math.max(lastBeatPulse, lastRms * 0.9f));
    }
        return lastBeatPulse;
    }

    public float getKickPulse() {
        if (!playing) return 0f;
        LivePcmAudioProcessor proc = LivePcmAudioProcessor.get();
        if (proc.hasFreshAudio()) {
            float bp = proc.getBeatPulse();
            if (bp > lastBeatPulse) lastBeatPulse = bp;
            else lastBeatPulse *= 0.82f;
        return lastBeatPulse;
    }
        return lastBeatPulse;
    }

    public void getBands(float[] out) {
        if (out == null || out.length == 0) return;
        int n = Math.min(out.length, BAND_COUNT);
        if (!playing) {
            lastBeatPulse *= 0.78f;
            for (int i = 0; i < n; i++) {
                smoothBands[i] += (0.08f - smoothBands[i]) * 0.22f;
                out[i] = smoothBands[i];
    }
            return;
    }

        LivePcmAudioProcessor proc = LivePcmAudioProcessor.get();
        proc.setAnalysisActive(true);
        if (proc.hasFreshAudio()) {
            proc.copyBands(pcmBands);
            float bp = proc.getBeatPulse();
            if (bp > lastBeatPulse) lastBeatPulse = bp;
            else lastBeatPulse *= 0.84f;

            for (int i = 0; i < n; i++) {
                float target = pcmBands[i];
                // Punchy bass boost on kick onset for visceral visual power
                if (i < 6) target = Math.min(1.0f, target + lastBeatPulse * 0.22f);
                float rate = (target > smoothBands[i]) ? 0.65f : 0.24f;
                smoothBands[i] += (target - smoothBands[i]) * rate;
                out[i] = smoothBands[i];
    }
        } else {
            // Brief startup fallback before first PCM buffer arrives
            fallbackPhase += 0.14f;
            float beat = (float) Math.pow(0.5 + 0.5 * Math.sin(fallbackPhase * 2.4), 3.0);
            lastBeatPulse = beat * 0.85f;
            for (int i = 0; i < n; i++) {
                float pos = (float) i / Math.max(1, n - 1);
                float bell = 1f - Math.abs(pos - 0.5f) * 0.65f;
                float w = (float) (0.35 + 0.35 * Math.sin(fallbackPhase * 2.2 + i * 0.55)
                        + 0.25 * Math.cos(fallbackPhase * 3.5 - i * 0.9));
                float target = Math.max(0.10f, Math.min(0.98f, (w + beat * 0.35f) * bell));
                smoothBands[i] += (target - smoothBands[i]) * 0.34f;
                out[i] = smoothBands[i];
    }
    }
    }

    public void release() {
        foregroundActive = false;
        playing = false;
        LivePcmAudioProcessor.get().setAnalysisActive(false);
    }
    }
