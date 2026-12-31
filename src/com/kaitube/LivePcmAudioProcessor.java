package com.kaitube;

import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Zero-permission, lossless-passthrough ExoPlayer AudioProcessor that taps
 * real 16-bit PCM audio directly from DefaultAudioSink, runs a fast 128-point
 * Radix-2 FFT with Hann windowing + Adaptive Auto-Gain + Kick/Bass Beat Detection,
 * and powers KaiTube's audio-reactive SeekBars, Heartbeat ECG, and Spectrum Waves.
 *
 * When analysisActive is false (paused / background / screen off), skips FFT
 * completely for 0% extra CPU/battery overhead.
 */
public final class LivePcmAudioProcessor extends BaseAudioProcessor {

    public static final int BAND_COUNT = 26;
    private static final int FFT_SIZE = 128;

    private static final LivePcmAudioProcessor INSTANCE = new LivePcmAudioProcessor();

    public static LivePcmAudioProcessor get() {
        return INSTANCE;
    }

    private volatile boolean analysisActive = false;
    private volatile long lastAudioTimestampMs = 0L;

    private int channelCount = 2;
    private boolean pcm16 = false;

    // Ring buffer for FFT frame accumulation
    private final float[] pcmBuf = new float[FFT_SIZE];
    private int pcmPos = 0;

    // Precomputed Hann window + FFT scratch arrays (zero GC allocations during playback)
    private final float[] hann = new float[FFT_SIZE];
    private final float[] fftRe = new float[FFT_SIZE];
    private final float[] fftIm = new float[FFT_SIZE];

    // Live output metrics
    private final float[] liveBands = new float[BAND_COUNT];
    private volatile float rmsEnergy = 0f;
    private volatile float bassEnergy = 0f;
    private volatile float beatPulse = 0f;
    private volatile float bassRatio = 0.33f;
    private volatile float vocalMidRatio = 0.33f;
    private volatile float spectralBrightness = 0.25f;
    private volatile float beatDensity = 0.15f;

    // Adaptive Auto-Gain & Beat Onset trackers
    private float agcPeak = 0.28f;
    private float bassAvg = 0.12f;

    private LivePcmAudioProcessor() {
        for (int i = 0; i < FFT_SIZE; i++) {
            hann[i] = (float) (0.5 * (1.0 - Math.cos((2.0 * Math.PI * i) / (FFT_SIZE - 1))));
    }
    }

    public void setAnalysisActive(boolean active) {
        this.analysisActive = active;
        if (!active) {
            beatPulse = 0f;
            rmsEnergy = 0f;
            bassEnergy = 0f;
    }
    }

    public boolean hasFreshAudio() {
        return analysisActive && (System.currentTimeMillis() - lastAudioTimestampMs) < 350L;
    }

    public float getBassRatio() { return bassRatio; }
    public float getVocalMidRatio() { return vocalMidRatio; }
    public float getSpectralBrightness() { return spectralBrightness; }
    public float getBeatDensity() { return beatDensity; }

    public float getRmsEnergy() {
        return hasFreshAudio() ? rmsEnergy : 0f;
    }

    public float getBassEnergy() {
        return hasFreshAudio() ? bassEnergy : 0f;
    }

    public float getBeatPulse() {
        if (!hasFreshAudio()) return 0f;
        float v = beatPulse;
        beatPulse = Math.max(0f, beatPulse * 0.86f);
        return v;
    }

    public void copyBands(float[] out) {
        if (out == null || out.length == 0) return;
        int n = Math.min(out.length, BAND_COUNT);
        if (!hasFreshAudio()) {
            for (int i = 0; i < n; i++) out[i] = 0.08f;
            return;
    }
        synchronized (liveBands) {
            System.arraycopy(liveBands, 0, out, 0, n);
    }
    }

    @Override
    protected AudioFormat onConfigure(AudioFormat inputAudioFormat) throws UnhandledAudioFormatException {
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) {
            this.channelCount = Math.max(1, inputAudioFormat.channelCount);
            this.pcm16 = true;
            return inputAudioFormat;
    }
        // Pass through non-PCM-16 formats untouched without throwing
        this.pcm16 = false;
        return AudioFormat.NOT_SET;
    }

    @Override
    public void queueInput(ByteBuffer inputBuffer) {
        int remaining = inputBuffer.remaining();
        if (remaining == 0) return;

        if (pcm16 && analysisActive) {
            analyzePcm16(inputBuffer.duplicate());
    }

        ByteBuffer out = replaceOutputBuffer(remaining);
        out.put(inputBuffer);
        out.flip();
    }

    private void analyzePcm16(ByteBuffer dup) {
        dup.order(ByteOrder.LITTLE_ENDIAN);
        int ch = channelCount;
        int frameBytes = ch * 2;
        if (frameBytes <= 0) return;

        // Stride by 2 frames (~22kHz effective) to keep FFT super fast & cover 0..11kHz music band
        int strideFrames = 2;
        int strideBytes = frameBytes * strideFrames;
        int pos = dup.position();
        int limit = dup.limit();

        while (pos + frameBytes <= limit) {
            float sample;
            if (ch >= 2) {
                short l = dup.getShort(pos);
                short r = dup.getShort(pos + 2);
                sample = (l + r) * (0.5f / 32768f);
            } else {
                sample = dup.getShort(pos) / 32768f;
    }
            pcmBuf[pcmPos++] = sample;
            if (pcmPos >= FFT_SIZE) {
                pcmPos = 0;
                computeFftFrame();
    }
            pos += strideBytes;
    }
    }

    private void computeFftFrame() {
        float sumSq = 0f;
        for (int i = 0; i < FFT_SIZE; i++) {
            float s = pcmBuf[i];
            sumSq += s * s;
            fftRe[i] = s * hann[i];
            fftIm[i] = 0f;
    }
        float rms = (float) Math.sqrt(sumSq / FFT_SIZE);

        // Adaptive Auto-Gain Control so quiet & loud songs both look vivid and powerful
        agcPeak = Math.max(rms, agcPeak * 0.992f);
        float normGain = 1.0f / Math.max(0.06f, agcPeak);
        rmsEnergy = Math.min(1.0f, rms * normGain * 1.15f);

        // In-place 128-point Radix-2 Cooley-Tukey FFT
        radix2Fft(fftRe, fftIm, FFT_SIZE);

        int half = FFT_SIZE / 2; // 64 bins
        float bassSum = 0f;
        int bassCnt = 0;

        synchronized (liveBands) {
            for (int b = 0; b < BAND_COUNT; b++) {
                float t0 = (float) b / BAND_COUNT;
                float t1 = (float) (b + 1) / BAND_COUNT;
                int sBin = Math.max(1, (int) Math.floor(Math.pow(half - 1, t0)));
                int eBin = Math.max(sBin + 1, Math.min(half - 1, (int) Math.ceil(Math.pow(half - 1, t1))));
                float peak = 0f;
                for (int k = sBin; k < eBin; k++) {
                    float mag = (float) Math.hypot(fftRe[k], fftIm[k]);
                    if (mag > peak) peak = mag;
    }
                // Perceptual weighting: boost upper-mid/treble slightly so highs dance too
                float tilt = 1.0f + (b / (float) BAND_COUNT) * 0.65f;
                float val = (float) (Math.log1p(peak * normGain * 0.42f * tilt) / 2.35);
                val = Math.max(0.06f, Math.min(1.0f, val));

                if (b < 5) {
                    bassSum += val;
                    bassCnt++;
    }

                // Fast punchy attack, snappy musical decay
                float prev = liveBands[b];
                liveBands[b] = (val > prev) ? (prev + (val - prev) * 0.68f) : (prev + (val - prev) * 0.24f);
    }
    }

        float curBass = bassCnt > 0 ? (bassSum / bassCnt) : 0f;
        bassEnergy = curBass;
        bassAvg = bassAvg * 0.90f + curBass * 0.10f;
        // Kick/Beat onset detection: spike beatPulse whenever bass punches above rolling average
        boolean beatHit = false;
        if (curBass > bassAvg * 1.24f && curBass > 0.26f) {
            float punch = Math.min(1.0f, (curBass - bassAvg) * 3.4f + 0.45f);
            if (punch > beatPulse) beatPulse = punch;
            beatHit = true;
    }
        // Real-time acoustic feature telemetry for Mood-Adaptive UI V2
        float bE = 0f, mE = 0f, tE = 0f;
            for (int b = 0; b < BAND_COUNT; b++) {
            float v = liveBands[b];
            if (b < 5) bE += v;
            else if (b < 15) mE += v;
            else tE += v;
    }
        float tot = Math.max(0.001f, bE + mE + tE);
        bassRatio = bassRatio * 0.92f + (bE / tot) * 0.08f;
        vocalMidRatio = vocalMidRatio * 0.92f + (mE / tot) * 0.08f;
        spectralBrightness = spectralBrightness * 0.92f + (tE / tot) * 0.08f;
        beatDensity = beatDensity * 0.96f + (beatHit ? 0.09f : 0f);
        if (beatDensity > 1f) beatDensity = 1f;
        lastAudioTimestampMs = System.currentTimeMillis();
    }

    private static void radix2Fft(float[] re, float[] im, int n) {
        int j = 0;
        for (int i = 1; i < n; i++) {
            int bit = n >> 1;
            while ((j & bit) != 0) {
                j ^= bit;
                bit >>= 1;
    }
                j ^= bit;
            if (i < j) {
                float tr = re[i]; re[i] = re[j]; re[j] = tr;
                float ti = im[i]; im[i] = im[j]; im[j] = ti;
    }
    }
        for (int len = 2; len <= n; len <<= 1) {
            double ang = -2.0 * Math.PI / len;
            float wLenRe = (float) Math.cos(ang);
            float wLenIm = (float) Math.sin(ang);
            int half = len >> 1;
            for (int i = 0; i < n; i += len) {
                float wRe = 1f;
                float wIm = 0f;
                for (int k = 0; k < half; k++) {
                    int u = i + k;
                    int v = u + half;
                    float vr = re[v] * wRe - im[v] * wIm;
                    float vi = re[v] * wIm + im[v] * wRe;
                    re[v] = re[u] - vr;
                    im[v] = im[u] - vi;
                    re[u] += vr;
                    im[u] += vi;
                    float nwRe = wRe * wLenRe - wIm * wLenIm;
                    wIm = wRe * wLenIm + wIm * wLenRe;
                    wRe = nwRe;
    }
    }
    }
    }
    }
