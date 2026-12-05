package br.os308.shell.player;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * MediaExtractor -> MediaCodec (decodificador de áudio do sistema, modo síncrono) -> PCM 16 bits intercalado.
 * Formato vem da SAÍDA do codec (INFO_OUTPUT_FORMAT_CHANGED), não do extractor: HE-AAC/SBR dobra a taxa e mono pode virar
 * estéreo. Sem alocação no {@link #read}: um BufferInfo reutilizado e leitura por getShort(índice) absoluto (nada de
 * asShortBuffer()). Seek: extractor.seekTo(PREVIOUS_SYNC) + codec.flush() e descarte dos quadros entre o ponto de sync e o
 * alvo (limitado a 3 s para um pts/sync estranho não engolir a faixa).
 * NÃO verificado na central: quais decodificadores (R40) existem para cada formato; falha aqui = fallback MediaPlayer.
 */
final class CodecPcmSource implements PcmIo.Source {
    static final class Factory implements PcmIo.SourceFactory {
        @Override public PcmIo.Source open(String path) throws Exception { return new CodecPcmSource(path); }
    }

    private static final long WAIT_US = 10000;
    private static final long FORMAT_TIMEOUT_MS = 5000;
    private static final long MAX_SKIP_US = 3000000L;

    private final MediaExtractor ex = new MediaExtractor();
    private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
    private MediaCodec codec;
    private volatile PcmFormat fmt;
    private int durationMs = -1;
    private boolean inputEos, outputEos;
    private int outIndex = -1, outPos, outEnd;
    private ByteBuffer outBuf;
    private long skipFrames;

    CodecPcmSource(String path) throws Exception {
        try {
            ex.setDataSource(path);
            int track = -1;
            String mime = null;
            for (int i = 0; i < ex.getTrackCount() && track < 0; i++) {
                String m = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (m != null && m.startsWith("audio/")) { track = i; mime = m; }
            }
            if (track < 0) throw new IOException("sem faixa de áudio");
            ex.selectTrack(track);
            MediaFormat in = ex.getTrackFormat(track);
            if (in.containsKey(MediaFormat.KEY_DURATION)) durationMs = (int) (in.getLong(MediaFormat.KEY_DURATION) / 1000);
            codec = MediaCodec.createDecoderByType(mime);
            codec.configure(in, null, null, 0);
            codec.start();
            long end = System.nanoTime() + FORMAT_TIMEOUT_MS * 1000000L;
            while (fmt == null) {
                if (System.nanoTime() > end) throw new IOException("codec sem formato de saída em " + FORMAT_TIMEOUT_MS + " ms");
                feedInput();
                if (pull(20000) == EOS) throw new IOException("fim da faixa antes de qualquer áudio");
            }
        } catch (Exception | Error e) {
            release();
            throw e;
        }
    }

    @Override public PcmFormat format() { return fmt; }

    @Override public int durationMs() { return durationMs; }

    @Override public int read(short[] dst) {
        final int ch = fmt.channels;
        for (;;) {
            if (outIndex >= 0) {
                int n = Math.min((outEnd - outPos) >> 1, dst.length);
                n -= n % ch;
                if (n <= 0) { releaseOut(); continue; }
                final ByteBuffer bb = outBuf;
                int p = outPos;
                for (int i = 0; i < n; i++, p += 2) dst[i] = bb.getShort(p);
                outPos = p;
                if (outEnd - outPos < ch * 2) releaseOut();
                return n;
            }
            if (outputEos) return EOS;
            feedInput();
            int r = pull(WAIT_US);
            if (r == 0) return 0;
            if (r != 1) return r;            // EOS ou FORMAT_CHANGED
        }
    }

    @Override public void seekToMs(long ms) {
        long us = Math.max(0, ms) * 1000L;
        ex.seekTo(us, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
        long landed = ex.getSampleTime();
        codec.flush();
        outIndex = -1;
        outBuf = null;
        inputEos = false;
        outputEos = false;
        long gap = landed < 0 ? 0 : us - landed;
        skipFrames = gap > 0 && gap <= MAX_SKIP_US ? PcmFormat.skipFrames(us, landed, fmt.sampleRate) : 0;
    }

    @Override public void release() {
        MediaCodec c = codec;
        codec = null;
        if (c != null) {
            try { c.stop(); } catch (RuntimeException ignored) { /* estado inválido */ }
            try { c.release(); } catch (RuntimeException ignored) { /* já liberado */ }
        }
        try { ex.release(); } catch (RuntimeException ignored) { /* já liberado */ }
    }

    private void feedInput() {
        for (int k = 0; k < 4 && !inputEos; k++) {
            int ii = codec.dequeueInputBuffer(0);
            if (ii < 0) return;
            ByteBuffer ib = codec.getInputBuffer(ii);
            int sz = ex.readSampleData(ib, 0);
            if (sz < 0) {
                codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                inputEos = true;
            } else {
                codec.queueInputBuffer(ii, 0, sz, ex.getSampleTime(), 0);
                ex.advance();
            }
        }
    }

    /** 1 = buffer de saída pronto em outIndex; 0 = nada ainda; EOS; FORMAT_CHANGED. */
    private int pull(long timeoutUs) {
        for (;;) {
            int oi = codec.dequeueOutputBuffer(info, timeoutUs);
            if (oi == MediaCodec.INFO_TRY_AGAIN_LATER) return 0;
            if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                PcmFormat nf = readFormat(codec.getOutputFormat());
                if (fmt == null) { fmt = nf; continue; }
                if (!nf.equals(fmt)) { fmt = nf; return FORMAT_CHANGED; }
                continue;
            }
            if (oi < 0) continue;            // INFO_OUTPUT_BUFFERS_CHANGED etc.
            if (fmt == null) fmt = readFormat(codec.getOutputFormat());
            if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputEos = true;
            int off = info.offset, size = info.size;
            if (size > 0 && skipFrames > 0) {
                long dropBytes = skipFrames * fmt.frameBytes();
                if (dropBytes >= size) { skipFrames -= size / fmt.frameBytes(); size = 0; }
                else { off += (int) dropBytes; size -= (int) dropBytes; skipFrames = 0; }
            }
            if (size <= 0) {
                codec.releaseOutputBuffer(oi, false);
                if (outputEos) return EOS;
                continue;
            }
            ByteBuffer b = codec.getOutputBuffer(oi);
            b.order(ByteOrder.nativeOrder());
            outBuf = b;
            outIndex = oi;
            outPos = off;
            outEnd = off + size;
            return 1;
        }
    }

    private void releaseOut() {
        if (outIndex >= 0) {
            try { codec.releaseOutputBuffer(outIndex, false); } catch (RuntimeException ignored) { /* codec liberado */ }
        }
        outIndex = -1;
        outBuf = null;
    }

    private static PcmFormat readFormat(MediaFormat f) {
        int rate = f.containsKey(MediaFormat.KEY_SAMPLE_RATE) ? f.getInteger(MediaFormat.KEY_SAMPLE_RATE) : 0;
        int ch = f.containsKey(MediaFormat.KEY_CHANNEL_COUNT) ? f.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 0;
        int enc = f.containsKey(MediaFormat.KEY_PCM_ENCODING) ? f.getInteger(MediaFormat.KEY_PCM_ENCODING) : PcmFormat.ENC_16BIT;
        return new PcmFormat(rate, ch, enc);
    }
}
