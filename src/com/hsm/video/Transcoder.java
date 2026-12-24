package com.hsm.video;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaMuxer;
import android.net.Uri;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.GLUtils;
import android.opengl.Matrix;
import android.os.ParcelFileDescriptor;
import android.view.Surface;

import java.io.FileDescriptor;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * محرك تصدير HSM VIDEO: يعيد ترميز الفيديو (H.264) والصوت (AAC)
 * باستخدام MediaCodec + OpenGL ES فقط، بدون مكتبات خارجية.
 * يدعم: دمج عدة مقاطع، قص (لمقطع واحد)، نص فوق الفيديو،
 * موسيقى من ملف، وتغيير السرعة.
 */
public class Transcoder {

    public interface Progress {
        void onProgress(int percent);
    }

    public static class Options {
        public List<Uri> clips = new ArrayList<Uri>();
        public double trimStartSec = -1;   // -1 = بدون قص
        public double trimEndSec = -1;
        public String text = null;         // نص فوق الفيديو
        public int textPosition = 2;       // 0 أعلى، 1 وسط، 2 أسفل
        public int textColor = Color.WHITE;
        public float textSizeScale = 1.0f; // 0.7 .. 1.6
        public Uri sticker = null;         // صورة/ملصق فوق الفيديو
        public int stickerPosition = 0;    // 0 أعلى، 1 وسط، 2 أسفل
        public float stickerSize = 0.35f;  // نسبة من عرض الفيديو
        public Uri music = null;           // ملف موسيقى اختياري
        public boolean keepOriginalAudio = true;
        public float speed = 1.0f;
        // فلتر لوني + تعديلات يدوية (تتطبق في shader التصدير)
        public float brightness = 0f;      // -0.5 .. 0.5
        public float contrast = 1.0f;      // 0.5 .. 1.5
        public float saturation = 1.0f;    // 0 .. 2
        public float temperature = 0f;     // -1 بارد .. 1 دافئ
        public float fadeLift = 0f;        // رفع الأسود (سينمائي)
        public float vignette = 0f;        // تعتيم الحواف
        public boolean fadeTransition = true; // توافق قديم: true = تلاشي
        public int transitionMode = 1;     // 0 بدون، 1 تلاشي، 2 انزلاق، 3 تكبير
        public int soundEffect = 0;        // 0 بدون، 1 تنبيه، 2 نجاح، 3 انتقال، 4 تصفيق، 5 صافرة، 6 طبول
        public float soundEffectVolume = 0.8f; // 0 .. 1
        public int aspectRatio = 0;        // 0 أصلي، 1 = 9:16، 2 = 1:1، 3 = 16:9
        public int quality = 1080;         // 720 أو 1080 (الضلع القصير)
        public int motionEffect = 0;       // 0 بدون، 1 تكبير، 2 تصغير، 3 اهتزاز
        public String emoji = null;        // إيموجي فوق الفيديو
        public int emojiPosition = 0;      // 0 أعلى، 1 وسط، 2 أسفل
        public float emojiSize = 0.25f;    // نسبة من عرض الفيديو
        public int textStyle = 0;          // 0 عادي، 1 خلفية ملونة، 2 حدود فقط
        public float musicVolume = 1.0f;   // 0 .. 1
        public float originalVolume = 1.0f; // 0 .. 1
        // أماكن حرة بالسحب: مركز العنصر كنسبة 0..1 من إطار الإخراج
        // (x من اليسار، y من الأعلى). -1 = استخدم مكان الأعلى/وسط/أسفل.
        public float textX = -1f;
        public float textY = -1f;
        public float stickerX = -1f;
        public float stickerY = -1f;
        public float emojiX = -1f;
        public float emojiY = -1f;
        public int textFont = 1;           // 0 عادي، 1 عريض، 2 نسخي، 3 مزخرف
        public int backgroundMode = 0;     // 0 أسود، 1 ضبابي، 2 أخضر، 3 أزرق، 4 ذهبي، 5 بنفسجي، 6 غروب، 7 فيروزي
        public float textRotation = 0f;    // درجات، موجب = مع عقارب الساعة
        public float stickerRotation = 0f;
        public float emojiRotation = 0f;
        public Uri voice = null;           // ملف تعليق صوتي مولّد (TTS)
        public boolean voiceWithMusic = true; // false = التعليق بدون موسيقى
        public float voiceVolume = 1.0f;   // 0 .. 1
    }

    private static final int SAMPLE_RATE = 44100;
    private static final int CHANNELS = 2;

    private final Context context;
    private final Options opt;
    private final Progress progress;

    private int outWidth;
    private int outHeight;
    private long totalDurationUs;
    private final List<Long> clipDurationsUs = new ArrayList<Long>();

    private MuxerWrap muxer;
    private volatile long videoPtsUs = 0;
    private volatile long audioPtsUs = 0;
    private volatile boolean videoDone = false;
    private volatile boolean audioDone = false;
    private volatile Exception audioError = null;
    /** تحذير غير قاتل بعد التصدير (مثلاً فشل الصوت وبقي الفيديو). */
    public String warning = null;

    public Transcoder(Context context, Options opt, Progress progress) {
        this.context = context.getApplicationContext();
        this.opt = opt;
        this.progress = progress;
    }

    /** ينفذ التصدير كاملاً. يرمي Exception عند الفشل. */
    public void export(FileDescriptor outFd) throws Exception {
        if (opt.clips.isEmpty()) throw new Exception("ما في فيديو مختار");
        probeClips();

        boolean useMusic = opt.music != null
                && (opt.voice == null || opt.voiceWithMusic);
        boolean expectAudio = useMusic || opt.voice != null
                || opt.soundEffect != 0
                || (opt.keepOriginalAudio && anyClipHasAudio());
        MediaMuxer rawMuxer = new MediaMuxer(outFd, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        muxer = new MuxerWrap(rawMuxer, expectAudio);
        audioDone = !expectAudio;

        Thread audioThread = null;
        if (expectAudio) {
            audioThread = new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        runAudio();
                    } catch (Exception e) {
                        audioError = e;
                    } finally {
                        audioDone = true;
                    }
                }
            }, "hsm-audio");
            audioThread.start();
        }

        Exception videoError = null;
        try {
            runVideo();
        } catch (Exception e) {
            videoError = e;
        } finally {
            videoDone = true;
        }
        if (audioThread != null) audioThread.join();

        if (videoError != null) {
            try { rawMuxer.release(); } catch (Exception ignored) { }
            throw videoError;
        }
        if (audioError != null) {
            warning = "الصوت ما اتضاف (" + audioError.getMessage()
                    + ")، اتصدّر الفيديو بدونو";
        }
        muxer.finish();
        if (progress != null) progress.onProgress(100);
    }

    // ---------------------------------------------------------------- probe

    private void probeClips() throws Exception {
        totalDurationUs = 0;
        clipDurationsUs.clear();
        for (int i = 0; i < opt.clips.size(); i++) {
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            try {
                r.setDataSource(context, opt.clips.get(i));
                long durMs = parseLong(r.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_DURATION));
                long durUs = clipPlayDurationUs(i, durMs * 1000);
                clipDurationsUs.add(durUs);
                totalDurationUs += durUs;
                if (i == 0) {
                    int w = (int) parseLong(r.extractMetadata(
                            MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
                    int h = (int) parseLong(r.extractMetadata(
                            MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
                    int rot = (int) parseLong(r.extractMetadata(
                            MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION));
                    if (rot == 90 || rot == 270) { int t = w; w = h; h = t; }
                    if (w <= 0 || h <= 0) { w = 1280; h = 720; }
                    computeOutputSize(w, h);
                }
            } finally {
                try { r.release(); } catch (Exception ignored) { }
            }
        }
        if (totalDurationUs <= 0) throw new Exception("ما قدرت أقرأ مدة الفيديو");
    }

    /**
     * أبعاد الإخراج حسب نسبة الأبعاد والجودة. النسب الجاهزة أبعادها ثابتة
     * (9:16 عند 1080p = 1080x1920 مثلاً) والفيديو بيتحط كاملاً جواها
     * مع أشرطة سوداء عند اختلاف النسبة، بدون قص. الأصلي بيصغّر بس،
     * ما بيكبّر فوق حجم المصدر.
     */
    private void computeOutputSize(int srcW, int srcH) {
        int q = opt.quality <= 720 ? 720 : 1080;
        if (opt.aspectRatio == 1) {
            outWidth = q;
            outHeight = q * 16 / 9;
        } else if (opt.aspectRatio == 2) {
            outWidth = q;
            outHeight = q;
        } else if (opt.aspectRatio == 3) {
            outWidth = q * 16 / 9;
            outHeight = q;
        } else {
            int longLimit = q * 16 / 9;
            double scale = Math.min(1.0, Math.min(
                    longLimit / (double) Math.max(srcW, srcH),
                    q / (double) Math.min(srcW, srcH)));
            outWidth = Math.max(2, (int) (srcW * scale) & ~1);
            outHeight = Math.max(2, (int) (srcH * scale) & ~1);
            return;
        }
        outWidth = Math.max(2, outWidth & ~1);
        outHeight = Math.max(2, outHeight & ~1);
    }

    /** مدة تشغيل المقطع بعد القص (القص يطبق فقط عند وجود مقطع واحد). */
    private long clipPlayDurationUs(int index, long fullUs) {
        if (opt.clips.size() == 1 && opt.trimStartSec >= 0 && opt.trimEndSec > opt.trimStartSec) {
            long s = (long) (opt.trimStartSec * 1000000);
            long e = Math.min(fullUs, (long) (opt.trimEndSec * 1000000));
            if (e > s) return e - s;
        }
        return fullUs;
    }

    private long clipTrimStartUs(int index) {
        if (opt.clips.size() == 1 && opt.trimStartSec > 0) {
            return (long) (opt.trimStartSec * 1000000);
        }
        return 0;
    }

    private long clipTrimEndUs(int index, long fullUs) {
        if (opt.clips.size() == 1 && opt.trimEndSec > 0) {
            return Math.min(fullUs, (long) (opt.trimEndSec * 1000000));
        }
        return fullUs;
    }

    private boolean anyClipHasAudio() {
        for (Uri uri : opt.clips) {
            ParcelFileDescriptor pfd = null;
            MediaExtractor ex = new MediaExtractor();
            try {
                pfd = context.getContentResolver().openFileDescriptor(uri, "r");
                if (pfd == null) continue;
                ex.setDataSource(pfd.getFileDescriptor());
                for (int i = 0; i < ex.getTrackCount(); i++) {
                    String mime = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                    if (mime != null && mime.startsWith("audio/")) return true;
                }
            } catch (Exception ignored) {
            } finally {
                ex.release();
                if (pfd != null) try { pfd.close(); } catch (Exception ignored) { }
            }
        }
        return false;
    }

    private static long parseLong(String s) {
        try { return Long.parseLong(s); } catch (Exception e) { return 0; }
    }

    // ---------------------------------------------------------------- video

    private void runVideo() throws Exception {
        MediaFormat encFormat = MediaFormat.createVideoFormat(
                MediaFormat.MIMETYPE_VIDEO_AVC, outWidth, outHeight);
        int bitrate = (int) Math.max(2000000, Math.min(16000000,
                (long) outWidth * outHeight * 4));
        encFormat.setInteger(MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        encFormat.setInteger(MediaFormat.KEY_BIT_RATE, bitrate);
        encFormat.setInteger(MediaFormat.KEY_FRAME_RATE, 30);
        encFormat.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2);

        MediaCodec encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
        encoder.configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        Surface encoderSurface = encoder.createInputSurface();
        encoder.start();

        Gl gl = new Gl(encoderSurface, outWidth, outHeight);
        gl.setFilter(opt.brightness, opt.contrast, opt.saturation,
                opt.temperature, opt.fadeLift, opt.vignette);
        gl.setMotion(opt.motionEffect, (long) (totalDurationUs / opt.speed));
        gl.setBackgroundMode(opt.backgroundMode);
        gl.setRotations(opt.textRotation, opt.stickerRotation,
                opt.emojiRotation);
        if (opt.emoji != null && opt.emoji.trim().length() > 0) {
            gl.setEmoji(opt.emoji.trim(), opt.emojiPosition, opt.emojiSize,
                    opt.emojiX, opt.emojiY);
        }
        if (opt.sticker != null) {
            Bitmap stickerBmp = loadStickerBitmap(opt.sticker);
            if (stickerBmp != null) {
                gl.setSticker(stickerBmp, opt.stickerPosition, opt.stickerSize,
                        opt.stickerX, opt.stickerY);
                stickerBmp.recycle();
            } else {
                warning = "الملصق ما اتقرأ، اتصدّر الفيديو بدونو";
            }
        }
        if (opt.text != null && opt.text.trim().length() > 0) {
            gl.setText(opt.text.trim(), opt.textColor,
                    opt.textSizeScale, opt.textPosition, opt.textStyle,
                    opt.textFont, opt.textX, opt.textY);
        }

        long clipOffsetUs = 0;
        long lastPtsUs = -1;
        try {
            for (int c = 0; c < opt.clips.size(); c++) {
                long fullUs = fullDurationUs(c);
                long startUs = clipTrimStartUs(c);
                long endUs = clipTrimEndUs(c, fullUs);
                long nominalOffset = clipOffsetUs;
                if (lastPtsUs >= 0 && nominalOffset <= lastPtsUs) {
                    nominalOffset = lastPtsUs + 33333;
                }
                lastPtsUs = decodeClip(opt.clips.get(c), startUs, endUs,
                        nominalOffset, encoder, gl, lastPtsUs, c);
                clipOffsetUs += (long) (clipDurationsUs.get(c) / opt.speed);
            }
            encoder.signalEndOfInputStream();
            drainEncoder(encoder, true);
        } finally {
            gl.release();
            try { encoder.stop(); } catch (Exception ignored) { }
            encoder.release();
            encoderSurface.release();
        }
    }

    /**
     * حالة الانتقال بين المقاطع المدمجة خلال نصف ثانية عند كل حد:
     * [0] إضاءة الفيديو، [1] إزاحة أفقية NDC، [2] مقياس إضافي،
     * [3] إضاءة النص والملصق والإيموجي.
     * تلاشي عبر الأسود، أو انزلاق للخارج/الداخل، أو تكبير عند الحد.
     * الانتقال متتابع لأن المقاطع تُفك واحداً بعد الآخر، فما في
     * ذوبان مباشر بين صورتين في نفس اللحظة.
     */
    private float[] transitionState(int clipIndex, long localUs,
                                    long clipLenUs) {
        float[] state = {1f, 0f, 1f, 1f};
        int mode = opt.transitionMode;
        if (mode == 0 || opt.clips.size() < 2) return state;
        final long transitionUs = 500000;
        boolean incoming = clipIndex > 0 && localUs < transitionUs;
        long remainUs = clipLenUs - localUs;
        boolean outgoing = clipIndex < opt.clips.size() - 1
                && remainUs < transitionUs;
        if (!incoming && !outgoing) return state;

        // لو المقطع قصير جداً والحدان متداخلان، الأقرب للحد هو الغالب.
        boolean useIncoming = incoming && (!outgoing
                || localUs <= remainUs);
        float p = useIncoming
                ? Math.max(0f, Math.min(1f, localUs / (float) transitionUs))
                : Math.max(0f, Math.min(1f,
                        1f - Math.max(0f, remainUs) / (float) transitionUs));

        if (mode == 1) {
            float fade = useIncoming ? p : 1f - p;
            state[0] = fade;
            state[3] = fade;
        } else if (mode == 2) {
            // الخارج ينزلق لليسار، والداخل يجي من اليمين.
            state[1] = useIncoming ? 2f * (1f - p) : -2f * p;
        } else if (mode == 3) {
            if (useIncoming) {
                state[2] = 1.7f - 0.7f * p;
                state[0] = 0.45f + 0.55f * p;
            } else {
                state[2] = 1f + 0.7f * p;
                state[0] = 1f - 0.55f * p;
            }
        }
        return state;
    }

    /** يقرأ صورة الملصق مصغرة (أقصى بعد 1024) مع تدوير EXIF. */
    private Bitmap loadStickerBitmap(Uri uri) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            InputStream in = context.getContentResolver().openInputStream(uri);
            if (in == null) return null;
            BitmapFactory.decodeStream(in, null, bounds);
            in.close();
            int sample = 1;
            while (Math.max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1024) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            in = context.getContentResolver().openInputStream(uri);
            if (in == null) return null;
            Bitmap bmp = BitmapFactory.decodeStream(in, null, opts);
            in.close();
            if (bmp == null) return null;
            try {
                InputStream exifIn = context.getContentResolver().openInputStream(uri);
                if (exifIn != null) {
                    android.media.ExifInterface exif =
                            new android.media.ExifInterface(exifIn);
                    int orient = exif.getAttributeInt(
                            android.media.ExifInterface.TAG_ORIENTATION,
                            android.media.ExifInterface.ORIENTATION_NORMAL);
                    exifIn.close();
                    int degrees = orient == android.media.ExifInterface.ORIENTATION_ROTATE_90 ? 90
                            : orient == android.media.ExifInterface.ORIENTATION_ROTATE_180 ? 180
                            : orient == android.media.ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
                    if (degrees != 0) {
                        android.graphics.Matrix m = new android.graphics.Matrix();
                        m.postRotate(degrees);
                        Bitmap rotated = Bitmap.createBitmap(bmp, 0, 0,
                                bmp.getWidth(), bmp.getHeight(), m, true);
                        if (rotated != bmp) bmp.recycle();
                        bmp = rotated;
                    }
                }
            } catch (Exception ignored) { }
            return bmp;
        } catch (Exception e) {
            return null;
        }
    }

    private long fullDurationUs(int index) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(context, opt.clips.get(index));
            return parseLong(r.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_DURATION)) * 1000;
        } catch (Exception e) {
            return clipDurationsUs.get(index);
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
    }

    /** يفك مقطعاً واحداً ويرسمه في سطح المشفر. يرجع آخر PTS مكتوب. */
    private long decodeClip(Uri uri, long startUs, long endUs, long offsetUs,
                            MediaCodec encoder, Gl gl, long lastPtsUs,
                            int clipIndex) throws Exception {
        ParcelFileDescriptor pfd = context.getContentResolver().openFileDescriptor(uri, "r");
        if (pfd == null) throw new Exception("ما قدرت أفتح الفيديو");
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec decoder = null;
        SurfaceTexture st = null;
        Surface decoderSurface = null;
        try {
            extractor.setDataSource(pfd.getFileDescriptor());
            int track = -1;
            MediaFormat format = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat f = extractor.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("video/")) {
                    track = i;
                    format = f;
                    break;
                }
            }
            if (track < 0) throw new Exception("المقطع ما فيه مسار فيديو");
            extractor.selectTrack(track);
            int rotation = format.containsKey("rotation-degrees")
                    ? format.getInteger("rotation-degrees") : 0;
            int srcW = format.getInteger(MediaFormat.KEY_WIDTH);
            int srcH = format.getInteger(MediaFormat.KEY_HEIGHT);

            st = gl.newSurfaceTexture();
            decoderSurface = new Surface(st);
            decoder = MediaCodec.createDecoderByType(
                    format.getString(MediaFormat.KEY_MIME));
            decoder.configure(format, decoderSurface, null, 0);
            decoder.start();

            if (startUs > 0) {
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            }

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputEos = false;
            boolean outputEos = false;
            while (!outputEos) {
                if (!inputEos) {
                    int inIdx = decoder.dequeueInputBuffer(0);
                    if (inIdx >= 0) {
                        ByteBuffer inBuf = decoder.getInputBuffer(inIdx);
                        long sampleTime = extractor.getSampleTime();
                        if (sampleTime < 0 || sampleTime > endUs) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputEos = true;
                        } else {
                            int size = extractor.readSampleData(inBuf, 0);
                            if (size < 0) {
                                decoder.queueInputBuffer(inIdx, 0, 0, 0,
                                        MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                                inputEos = true;
                            } else {
                                decoder.queueInputBuffer(inIdx, 0, size, sampleTime, 0);
                                extractor.advance();
                            }
                        }
                    }
                }

                int outIdx = decoder.dequeueOutputBuffer(info, 10000);
                if (outIdx >= 0) {
                    boolean eos = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    if (info.size > 0 && info.presentationTimeUs >= startUs
                            && info.presentationTimeUs <= endUs) {
                        long ptsUs = offsetUs
                                + (long) ((info.presentationTimeUs - startUs) / opt.speed);
                        if (ptsUs <= lastPtsUs) ptsUs = lastPtsUs + 1000;
                        throttleVideo(ptsUs);
                        decoder.releaseOutputBuffer(outIdx, true);
                        if (gl.awaitFrame(st)) {
                            float[] transition = transitionState(clipIndex,
                                    info.presentationTimeUs - startUs,
                                    endUs - startUs);
                            gl.drawFrame(st, srcW, srcH, rotation, ptsUs,
                                    transition[0], transition[1],
                                    transition[2], transition[3]);
                        }
                        lastPtsUs = ptsUs;
                        videoPtsUs = ptsUs;
                        reportProgress(ptsUs);
                    } else {
                        decoder.releaseOutputBuffer(outIdx, false);
                    }
                    if (eos) outputEos = true;
                    drainEncoder(encoder, false);
                } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    // لا شيء
                }
            }
            drainEncoder(encoder, false);
            return lastPtsUs;
        } finally {
            if (decoder != null) {
                try { decoder.stop(); } catch (Exception ignored) { }
                decoder.release();
            }
            if (decoderSurface != null) decoderSurface.release();
            if (st != null) st.release();
            extractor.release();
            try { pfd.close(); } catch (Exception ignored) { }
        }
    }

    private void throttleVideo(long ptsUs) throws Exception {
        while (!audioDone && ptsUs - audioPtsUs > 3000000) {
            Thread.sleep(10);
        }
    }

    private void reportProgress(long ptsUs) {
        if (progress == null || totalDurationUs <= 0) return;
        double frac = (double) ptsUs * opt.speed / totalDurationUs;
        int pct = (int) Math.max(0, Math.min(99, frac * 100));
        progress.onProgress(pct);
    }

    private void drainEncoder(MediaCodec encoder, boolean endOfStream) throws Exception {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (true) {
            int idx = encoder.dequeueOutputBuffer(info, endOfStream ? 10000 : 0);
            if (idx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (!endOfStream) return;
                continue;
            } else if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                muxer.setFormat(true, encoder.getOutputFormat());
            } else if (idx >= 0) {
                ByteBuffer buf = encoder.getOutputBuffer(idx);
                if (buf != null && info.size > 0
                        && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                    buf.position(info.offset);
                    buf.limit(info.offset + info.size);
                    muxer.write(true, buf, info);
                }
                boolean eos = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                encoder.releaseOutputBuffer(idx, false);
                if (eos) return;
                if (!endOfStream) {
                    // واصل التفريغ حتى يفرغ
                    continue;
                }
            }
        }
    }

    // ---------------------------------------------------------------- audio

    private void runAudio() throws Exception {
        long totalOutFrames = (long) (totalDurationUs / opt.speed * SAMPLE_RATE / 1000000.0);

        PcmSource original = null;
        if (opt.keepOriginalAudio) {
            original = new OriginalAudioSource();
        }
        PcmSource music = null;
        if (opt.music != null && (opt.voice == null || opt.voiceWithMusic)) {
            music = new MusicSource(opt.music, true);
        }
        PcmSource voice = null;
        if (opt.voice != null) {
            // التعليق يبدأ من بداية الفيديو وما بيتعاد
            voice = new MusicSource(opt.voice, false);
        }
        PcmSource effect = null;
        if (opt.soundEffect != 0) {
            effect = new GeneratedEffectSource(opt.soundEffect);
        }
        if (original == null && music == null && voice == null
                && effect == null) return;

        // مستويات من منزلقات المستخدم، مع هامش أمان عند خلط مصادر
        // عشان المجموع ما يخبط في السقف ويشوّه.
        int sources = (original != null ? 1 : 0) + (music != null ? 1 : 0)
                + (voice != null ? 1 : 0) + (effect != null ? 1 : 0);
        float headroom = sources >= 4 ? 0.45f
                : sources == 3 ? 0.55f : (sources == 2 ? 0.7f : 1.0f);
        float origVol = Math.max(0f, Math.min(1f, opt.originalVolume)) * headroom;
        float musicVol = Math.max(0f, Math.min(1f, opt.musicVolume)) * headroom;
        float voiceVol = Math.max(0f, Math.min(1f, opt.voiceVolume)) * headroom;
        float effectVol = Math.max(0f,
                Math.min(1f, opt.soundEffectVolume)) * headroom;

        MediaFormat encFormat = MediaFormat.createAudioFormat(
                MediaFormat.MIMETYPE_AUDIO_AAC, SAMPLE_RATE, CHANNELS);
        encFormat.setInteger(MediaFormat.KEY_BIT_RATE, 128000);
        encFormat.setInteger(MediaFormat.KEY_AAC_PROFILE,
                MediaCodecInfo.CodecProfileLevel.AACObjectLC);
        encFormat.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);

        MediaCodec encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
        encoder.configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
        encoder.start();
        try {
            short[] origBuf = new short[1024 * CHANNELS];
            short[] musicBuf = new short[1024 * CHANNELS];
            short[] voiceBuf = new short[1024 * CHANNELS];
            short[] effectBuf = new short[1024 * CHANNELS];
            long framesDone = 0;
            boolean inputEos = false;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();

            while (true) {
                if (!inputEos) {
                    int inIdx = encoder.dequeueInputBuffer(10000);
                    if (inIdx >= 0) {
                        if (framesDone >= totalOutFrames) {
                            encoder.queueInputBuffer(inIdx, 0, 0,
                                    framesDone * 1000000L / SAMPLE_RATE,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputEos = true;
                        } else {
                            int want = (int) Math.min(1024, totalOutFrames - framesDone);
                            int gotOrig = 0, gotMusic = 0, gotVoice = 0;
                            int gotEffect = 0;
                            if (original != null) gotOrig = original.read(origBuf, want);
                            if (music != null) gotMusic = music.read(musicBuf, want);
                            if (voice != null) gotVoice = voice.read(voiceBuf, want);
                            if (effect != null) gotEffect = effect.read(effectBuf, want);
                            ByteBuffer inBuf = encoder.getInputBuffer(inIdx);
                            inBuf.clear();
                            inBuf.order(ByteOrder.nativeOrder());
                            for (int f = 0; f < want; f++) {
                                for (int ch = 0; ch < CHANNELS; ch++) {
                                    float v = 0;
                                    if (f < gotOrig) v += origBuf[f * CHANNELS + ch] * origVol;
                                    if (f < gotMusic) v += musicBuf[f * CHANNELS + ch] * musicVol;
                                    if (f < gotVoice) v += voiceBuf[f * CHANNELS + ch] * voiceVol;
                                    if (f < gotEffect) v += effectBuf[f * CHANNELS + ch] * effectVol;
                                    if (v > 32767) v = 32767;
                                    if (v < -32768) v = -32768;
                                    inBuf.putShort((short) v);
                                }
                            }
                            long ptsUs = framesDone * 1000000L / SAMPLE_RATE;
                            encoder.queueInputBuffer(inIdx, 0,
                                    want * CHANNELS * 2, ptsUs, 0);
                            framesDone += want;
                            audioPtsUs = ptsUs;
                            while (!videoDone && audioPtsUs - videoPtsUs > 3000000) {
                                Thread.sleep(10);
                            }
                        }
                    }
                }
                int outIdx = encoder.dequeueOutputBuffer(info, 0);
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    muxer.setFormat(false, encoder.getOutputFormat());
                } else if (outIdx >= 0) {
                    ByteBuffer buf = encoder.getOutputBuffer(outIdx);
                    if (buf != null && info.size > 0
                            && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        buf.position(info.offset);
                        buf.limit(info.offset + info.size);
                        muxer.write(false, buf, info);
                    }
                    boolean eos = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    encoder.releaseOutputBuffer(outIdx, false);
                    if (eos) break;
                } else {
                    // لا مدخل ولا مخرج الآن: انتظر قليلاً بدل الدوران
                    Thread.sleep(2);
                }
            }
        } finally {
            try { encoder.stop(); } catch (Exception ignored) { }
            encoder.release();
            if (original != null) original.close();
            if (music != null) music.close();
            if (voice != null) voice.close();
            if (effect != null) effect.close();
        }
    }

    /** مصدر PCM ستيريو 44100Hz: يقرأ حتى frames إطاراً، يرجع العدد الفعلي. */
    private interface PcmSource {
        int read(short[] dst, int frames) throws Exception;
        void close();
    }

    /**
     * مؤثر صوتي مولّد برمجياً داخل التطبيق، بدون أي ملف خارجي:
     * التنبيه والنجاح في البداية، والانتقال متمركز حول حدود المقاطع
     * المدمجة (أو في البداية لو مقطع واحد).
     */
    private class GeneratedEffectSource implements PcmSource {
        private final short[] pcm;
        private final List<Long> starts = new ArrayList<Long>();
        private long pos = 0;

        GeneratedEffectSource(int type) {
            pcm = generateEffectPcm(type);
            long effectFrames = pcm.length / CHANNELS;
            if (type == 3 && opt.clips.size() > 1) {
                long cumulativeUs = 0;
                for (int i = 0; i < opt.clips.size() - 1; i++) {
                    cumulativeUs += clipDurationsUs.get(i);
                    long boundaryFrame = (long) (cumulativeUs / opt.speed
                            * SAMPLE_RATE / 1000000.0);
                    starts.add(Math.max(0L,
                            boundaryFrame - effectFrames / 2));
                }
            } else {
                starts.add(0L);
            }
        }

        @Override public int read(short[] dst, int frames) {
            for (int i = 0; i < frames * CHANNELS; i++) dst[i] = 0;
            long end = pos + frames;
            for (Long startBoxed : starts) {
                long start = startBoxed;
                long effectEnd = start + pcm.length / CHANNELS;
                long copyStart = Math.max(pos, start);
                long copyEnd = Math.min(end, effectEnd);
                for (long frame = copyStart; frame < copyEnd; frame++) {
                    int src = (int) ((frame - start) * CHANNELS);
                    int dstPos = (int) ((frame - pos) * CHANNELS);
                    for (int ch = 0; ch < CHANNELS; ch++) {
                        int mixed = dst[dstPos + ch] + pcm[src + ch];
                        dst[dstPos + ch] = (short) Math.max(-32768,
                                Math.min(32767, mixed));
                    }
                }
            }
            pos += frames;
            return frames;
        }

        @Override public void close() { }
    }

    /**
     * يولّد مؤثراً واحداً PCM ستيريو 44100Hz:
     * 1 تنبيه، 2 نجاح، 3 انتقال (هفيف). كلها نغمات/ضوضاء مصنوعة
     * بالحساب هنا، فما فيها موسيقى محمية ولا ملفات خارجية.
     */
    public static short[] generateEffectPcm(int type) {
        double seconds = type == 1 ? 0.38 : type == 2 ? 0.82
                : type == 4 ? 0.9 : type == 5 ? 0.55 : type == 6 ? 0.8 : 0.62;
        int frames = (int) (SAMPLE_RATE * seconds);
        short[] pcm = new short[frames * CHANNELS];
        double[] successNotes = {523.25, 659.25, 783.99, 1046.50};
        long noiseState = 0x2545F4914F6CDD1DL;
        double lowPass = 0.0;
        for (int f = 0; f < frames; f++) {
            double t = f / (double) SAMPLE_RATE;
            double frac = f / (double) Math.max(1, frames - 1);
            double sample = 0.0;
            if (type == 1) {
                double envelope = Math.min(1.0, t / 0.015)
                        * Math.pow(1.0 - frac, 1.6);
                sample = Math.sin(2.0 * Math.PI * 880.0 * t) * envelope * 0.55;
            } else if (type == 2) {
                for (int n = 0; n < successNotes.length; n++) {
                    double noteStart = n * 0.16;
                    double noteT = t - noteStart;
                    if (noteT >= 0 && noteT < 0.34) {
                        double envelope = Math.min(1.0, noteT / 0.012)
                                * Math.exp(-noteT * 7.0);
                        sample += (Math.sin(2.0 * Math.PI
                                * successNotes[n] * noteT)
                                + 0.25 * Math.sin(4.0 * Math.PI
                                * successNotes[n] * noteT))
                                * envelope * 0.34;
                    }
                }
            } else if (type == 4) {
                // تصفيق: دفعات ضوضاء قصيرة متكررة.
                noiseState ^= noiseState << 13;
                noiseState ^= noiseState >>> 7;
                noiseState ^= noiseState << 17;
                double noise = ((noiseState >>> 11) & 0xFFFF) / 32768.0 - 1.0;
                double burst = (t * 9.0) % 1.0;
                double envelope = Math.exp(-burst * 14.0)
                        * Math.min(1.0, t / 0.03) * (1.0 - frac * 0.55);
                sample = noise * envelope * 0.62;
            } else if (type == 5) {
                // صافرة: نغمة طالعة مع اهتزاز خفيف.
                double freq = 1400.0 + 1100.0 * frac
                        + 60.0 * Math.sin(2.0 * Math.PI * 28.0 * t);
                double envelope = Math.min(1.0, t / 0.02)
                        * Math.pow(1.0 - frac, 0.7);
                sample = Math.sin(2.0 * Math.PI * freq * t)
                        * envelope * 0.42;
            } else if (type == 6) {
                // طبول: أربع ضربات منخفضة.
                for (int n = 0; n < 4; n++) {
                    double noteT = t - n * 0.19;
                    if (noteT >= 0 && noteT < 0.22) {
                        double envelope = Math.exp(-noteT * 22.0);
                        sample += Math.sin(2.0 * Math.PI
                                * (95.0 - 35.0 * noteT) * noteT)
                                * envelope * 0.75;
                    }
                }
            } else {
                // ضوضاء حتمية مموّهة بمرشح بسيط تتسع ثم تضيق: هفيف انتقال.
                noiseState ^= noiseState << 13;
                noiseState ^= noiseState >>> 7;
                noiseState ^= noiseState << 17;
                double noise = ((noiseState >>> 11) & 0xFFFF) / 32768.0 - 1.0;
                double alpha = 0.03 + 0.42 * Math.sin(Math.PI * frac);
                lowPass += alpha * (noise - lowPass);
                double envelope = Math.pow(Math.sin(Math.PI * frac), 1.5);
                double sweep = Math.sin(2.0 * Math.PI
                        * (280.0 + 900.0 * frac) * t) * 0.08;
                sample = (lowPass * 1.15 + sweep) * envelope * 0.62;
            }
            short value = (short) Math.max(-32768,
                    Math.min(32767, sample * 32767.0));
            pcm[f * CHANNELS] = value;
            pcm[f * CHANNELS + 1] = value;
        }
        return pcm;
    }

    /** صوت المقاطع الأصلي بالترتيب، مع القص والسرعة، وصمت عند غياب الصوت. */
    private class OriginalAudioSource implements PcmSource {
        private int clipIndex = 0;
        private PcmSource current = null;
        private long silenceLeft = 0;
        private long clipOutFrames = 0;  // مدة المقطع الحالي بإطارات الإخراج
        private long clipOutPos = 0;     // موقعنا داخل المقطع الحالي

        OriginalAudioSource() throws Exception {
            openNext();
        }

        private void openNext() throws Exception {
            current = null;
            silenceLeft = 0;
            clipOutPos = 0;
            clipOutFrames = clipIndex < clipDurationsUs.size()
                    ? (long) (clipDurationsUs.get(clipIndex) / opt.speed
                            * SAMPLE_RATE / 1000000.0)
                    : 0;
            if (clipIndex >= opt.clips.size()) return;
            long fullUs = fullDurationUs(clipIndex);
            long startUs = clipTrimStartUs(clipIndex);
            long endUs = clipTrimEndUs(clipIndex, fullUs);
            DecoderRaw raw = DecoderRaw.open(context, opt.clips.get(clipIndex),
                    true, startUs, endUs);
            if (raw == null) {
                long durUs = clipDurationsUs.get(clipIndex);
                silenceLeft = (long) (durUs / opt.speed * SAMPLE_RATE / 1000000.0);
            } else {
                double step = opt.speed * raw.sampleRate / (double) SAMPLE_RATE;
                current = new Resampler(raw, step);
            }
        }

        @Override public int read(short[] dst, int frames) throws Exception {
            int filled = 0;
            while (filled < frames) {
                if (clipIndex >= opt.clips.size()) break;
                if (silenceLeft > 0) {
                    int n = (int) Math.min(frames - filled, silenceLeft);
                    for (int i = 0; i < n * CHANNELS; i++) {
                        dst[filled * CHANNELS + i] = 0;
                    }
                    filled += n;
                    silenceLeft -= n;
                    clipOutPos += n;
                    if (silenceLeft == 0) {
                        clipIndex++;
                        openNext();
                    }
                } else if (current != null) {
                    short[] tmp = new short[(frames - filled) * CHANNELS];
                    int got = current.read(tmp, frames - filled);
                    if (got > 0) {
                        applyAudioFade(tmp, got);
                        System.arraycopy(tmp, 0, dst, filled * CHANNELS, got * CHANNELS);
                        filled += got;
                        clipOutPos += got;
                    }
                    if (got < frames - filled) {
                        current.close();
                        current = null;
                        clipIndex++;
                        openNext();
                    }
                } else {
                    break;
                }
            }
            return filled;
        }

        /** تلاشي صوت المقطع عند حدود الانتقال، زي تلاشي الصورة. */
        private void applyAudioFade(short[] buf, int frames) {
            if (opt.transitionMode == 0 || opt.clips.size() < 2) return;
            final long fadeFrames = SAMPLE_RATE / 2;
            for (int f = 0; f < frames; f++) {
                long pos = clipOutPos + f;
                float gain = 1f;
                if (clipIndex > 0 && pos < fadeFrames) {
                    gain = Math.min(gain, pos / (float) fadeFrames);
                }
                long remain = clipOutFrames - pos;
                if (clipIndex < opt.clips.size() - 1 && remain < fadeFrames) {
                    gain = Math.min(gain,
                            Math.max(0f, remain / (float) fadeFrames));
                }
                if (gain < 1f) {
                    for (int ch = 0; ch < CHANNELS; ch++) {
                        buf[f * CHANNELS + ch] =
                                (short) (buf[f * CHANNELS + ch] * gain);
                    }
                }
            }
        }

        @Override public void close() {
            if (current != null) current.close();
        }
    }

    /** صوت من ملف؛ الموسيقى تُعاد (loop)، والتعليق الصوتي مرة واحدة من البداية. */
    private class MusicSource implements PcmSource {
        private final Uri uri;
        private final boolean loop;
        private PcmSource current;
        private boolean failed = false;

        MusicSource(Uri uri, boolean loop) throws Exception {
            this.uri = uri;
            this.loop = loop;
            open();
        }

        private void open() throws Exception {
            DecoderRaw raw = DecoderRaw.open(context, uri, false, 0, Long.MAX_VALUE);
            if (raw == null) {
                failed = true;
                current = null;
            } else {
                double step = raw.sampleRate / (double) SAMPLE_RATE;
                current = new Resampler(raw, step);
            }
        }

        @Override public int read(short[] dst, int frames) throws Exception {
            if (failed) return 0;
            int filled = 0;
            int guard = 0;
            while (filled < frames && guard++ < 4) {
                short[] tmp = new short[(frames - filled) * CHANNELS];
                int got = current.read(tmp, frames - filled);
                if (got > 0) {
                    System.arraycopy(tmp, 0, dst, filled * CHANNELS, got * CHANNELS);
                    filled += got;
                }
                if (got < frames - filled) {
                    if (!loop) break;
                    current.close();
                    open(); // loop
                    if (failed) break;
                }
            }
            return filled;
        }

        @Override public void close() {
            if (current != null) current.close();
        }
    }

    /** إعادة أخذ عينات خطية: step = إطارات الإدخال لكل إطار إخراج. */
    private static class Resampler implements PcmSource {
        private final DecoderRaw raw;
        private final double step;
        private short[] buf = new short[8192 * CHANNELS];
        private long baseFrame = 0;   // أول إطار في buf
        private int bufFrames = 0;
        private boolean eos = false;
        private double phase = 0;

        Resampler(DecoderRaw raw, double step) {
            this.raw = raw;
            this.step = step;
        }

        private boolean ensure(long frameIdx) throws Exception {
            while (!eos && baseFrame + bufFrames <= frameIdx) {
                short[] chunk = new short[4096 * CHANNELS];
                int got = raw.readStereo(chunk, 4096);
                if (got <= 0) {
                    eos = true;
                    break;
                }
                int need = (bufFrames + got) * CHANNELS;
                if (need > buf.length) {
                    short[] bigger = new short[Math.max(need, buf.length * 2)];
                    System.arraycopy(buf, 0, bigger, 0, bufFrames * CHANNELS);
                    buf = bigger;
                }
                System.arraycopy(chunk, 0, buf, bufFrames * CHANNELS, got * CHANNELS);
                bufFrames += got;
            }
            return frameIdx < baseFrame + bufFrames;
        }

        private void dropBefore(long frameIdx) {
            long drop = frameIdx - baseFrame;
            if (drop > 8192) {
                int d = (int) Math.min(drop, bufFrames);
                System.arraycopy(buf, d * CHANNELS, buf, 0, (bufFrames - d) * CHANNELS);
                bufFrames -= d;
                baseFrame += d;
            }
        }

        @Override public int read(short[] dst, int frames) throws Exception {
            int out = 0;
            while (out < frames) {
                long i = (long) Math.floor(phase);
                if (!ensure(i)) break;
                double frac = phase - i;
                boolean hasNext = ensure(i + 1);
                int idx0 = (int) (i - baseFrame) * CHANNELS;
                for (int ch = 0; ch < CHANNELS; ch++) {
                    int s0 = buf[idx0 + ch];
                    int s1 = hasNext ? buf[idx0 + CHANNELS + ch] : s0;
                    dst[out * CHANNELS + ch] = (short) (s0 + (s1 - s0) * frac);
                }
                out++;
                phase += step;
                dropBefore(i);
            }
            return out;
        }

        @Override public void close() {
            raw.close();
        }
    }

    /** فك ترميز مسار صوتي إلى PCM ستيريو بمعدل العينة الأصلي. */
    private static class DecoderRaw {
        final int sampleRate;
        private final ParcelFileDescriptor pfd;
        private final MediaExtractor extractor;
        private final MediaCodec decoder;
        private final long startUs;
        private final long endUs;
        private int channels;
        private boolean inputEos = false;
        private boolean outputEos = false;
        private short[] pending = null;
        private int pendingFrames = 0;
        private int pendingPos = 0;

        private DecoderRaw(ParcelFileDescriptor pfd, MediaExtractor extractor,
                           MediaCodec decoder, int sampleRate, int channels,
                           long startUs, long endUs) {
            this.pfd = pfd;
            this.extractor = extractor;
            this.decoder = decoder;
            this.sampleRate = sampleRate;
            this.channels = channels;
            this.startUs = startUs;
            this.endUs = endUs;
        }

        static DecoderRaw open(Context ctx, Uri uri, boolean audioTrack,
                               long startUs, long endUs) throws Exception {
            ParcelFileDescriptor pfd = ctx.getContentResolver()
                    .openFileDescriptor(uri, "r");
            if (pfd == null) return null;
            MediaExtractor extractor = new MediaExtractor();
            try {
                extractor.setDataSource(pfd.getFileDescriptor());
                int track = -1;
                MediaFormat format = null;
                for (int i = 0; i < extractor.getTrackCount(); i++) {
                    MediaFormat f = extractor.getTrackFormat(i);
                    String mime = f.getString(MediaFormat.KEY_MIME);
                    if (mime != null && mime.startsWith("audio/")) {
                        track = i;
                        format = f;
                        break;
                    }
                }
                if (track < 0) {
                    extractor.release();
                    pfd.close();
                    return null;
                }
                extractor.selectTrack(track);
                if (startUs > 0) {
                    extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
                }
                MediaCodec decoder = MediaCodec.createDecoderByType(
                        format.getString(MediaFormat.KEY_MIME));
                decoder.configure(format, null, null, 0);
                decoder.start();
                int rate = format.containsKey(MediaFormat.KEY_SAMPLE_RATE)
                        ? format.getInteger(MediaFormat.KEY_SAMPLE_RATE) : SAMPLE_RATE;
                int ch = format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)
                        ? format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 2;
                return new DecoderRaw(pfd, extractor, decoder, rate, ch, startUs, endUs);
            } catch (Exception e) {
                extractor.release();
                try { pfd.close(); } catch (Exception ignored) { }
                throw e;
            }
        }

        /** يقرأ إطارات ستيريو؛ يرجع 0 عند النهاية. */
        int readStereo(short[] dst, int frames) throws Exception {
            int filled = 0;
            while (filled < frames) {
                if (pending != null && pendingPos < pendingFrames) {
                    int n = Math.min(frames - filled, pendingFrames - pendingPos);
                    System.arraycopy(pending, pendingPos * CHANNELS,
                            dst, filled * CHANNELS, n * CHANNELS);
                    pendingPos += n;
                    filled += n;
                    continue;
                }
                if (outputEos) break;
                if (!decodeOneChunk()) {
                    if (outputEos) break;
                }
            }
            return filled;
        }

        /** يفك دفعة واحدة إلى pending. يرجع false لو لا بيانات بعد. */
        private boolean decodeOneChunk() throws Exception {
            if (!inputEos) {
                int inIdx = decoder.dequeueInputBuffer(0);
                if (inIdx >= 0) {
                    ByteBuffer inBuf = decoder.getInputBuffer(inIdx);
                    long sampleTime = extractor.getSampleTime();
                    if (sampleTime < 0 || sampleTime > endUs) {
                        decoder.queueInputBuffer(inIdx, 0, 0, 0,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        inputEos = true;
                    } else {
                        int size = extractor.readSampleData(inBuf, 0);
                        if (size < 0) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputEos = true;
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, size, sampleTime, 0);
                            extractor.advance();
                        }
                    }
                }
            }
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int outIdx = decoder.dequeueOutputBuffer(info, 10000);
            if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                MediaFormat f = decoder.getOutputFormat();
                if (f.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                    channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                }
                return false;
            }
            if (outIdx < 0) return false;
            boolean eos = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
            if (info.size > 0 && info.presentationTimeUs >= startUs - 100000) {
                ByteBuffer buf = decoder.getOutputBuffer(outIdx);
                buf.position(info.offset);
                buf.limit(info.offset + info.size);
                buf.order(ByteOrder.nativeOrder());
                int inFrames = info.size / (2 * Math.max(1, channels));
                pending = new short[inFrames * CHANNELS];
                for (int f = 0; f < inFrames; f++) {
                    short left = buf.getShort();
                    short right = left;
                    if (channels >= 2) {
                        right = buf.getShort();
                        for (int extra = 2; extra < channels; extra++) buf.getShort();
                    }
                    pending[f * CHANNELS] = left;
                    pending[f * CHANNELS + 1] = right;
                }
                pendingFrames = inFrames;
                pendingPos = 0;
            }
            decoder.releaseOutputBuffer(outIdx, false);
            if (eos) outputEos = true;
            return pending != null && pendingFrames > 0;
        }

        void close() {
            try { decoder.stop(); } catch (Exception ignored) { }
            decoder.release();
            extractor.release();
            try { pfd.close(); } catch (Exception ignored) { }
        }
    }

    // ---------------------------------------------------------------- muxer

    private static class MuxerWrap {
        private final MediaMuxer muxer;
        private final boolean expectAudio;
        private int videoTrack = -1;
        private int audioTrack = -1;
        private boolean started = false;
        private final ArrayDeque<Object[]> queue = new ArrayDeque<Object[]>();

        MuxerWrap(MediaMuxer muxer, boolean expectAudio) {
            this.muxer = muxer;
            this.expectAudio = expectAudio;
        }

        synchronized void setFormat(boolean isVideo, MediaFormat format) {
            if (isVideo && videoTrack < 0) videoTrack = muxer.addTrack(format);
            if (!isVideo && audioTrack < 0) audioTrack = muxer.addTrack(format);
            maybeStart();
        }

        private void maybeStart() {
            if (started) return;
            if (videoTrack >= 0 && (!expectAudio || audioTrack >= 0)) {
                muxer.start();
                started = true;
                Object[] item;
                while ((item = queue.poll()) != null) {
                    writeNow((Boolean) item[0], (ByteBuffer) item[1],
                            (MediaCodec.BufferInfo) item[2]);
                }
            }
        }

        synchronized void write(boolean isVideo, ByteBuffer buf,
                                MediaCodec.BufferInfo info) {
            if (!started) {
                ByteBuffer copy = ByteBuffer.allocate(info.size);
                copy.put(buf);
                copy.flip();
                MediaCodec.BufferInfo copyInfo = new MediaCodec.BufferInfo();
                copyInfo.offset = 0;
                copyInfo.size = info.size;
                copyInfo.presentationTimeUs = info.presentationTimeUs;
                copyInfo.flags = info.flags;
                queue.add(new Object[]{isVideo, copy, copyInfo});
                return;
            }
            writeNow(isVideo, buf, info);
        }

        private void writeNow(boolean isVideo, ByteBuffer buf,
                              MediaCodec.BufferInfo info) {
            int track = isVideo ? videoTrack : audioTrack;
            if (track < 0) return;
            muxer.writeSampleData(track, buf, info);
        }

        synchronized void finish() throws Exception {
            if (!started) {
                // صوت متوقع لكنه لم يصل: ابدأ بالفيديو فقط إن أمكن
                if (videoTrack >= 0) {
                    muxer.start();
                    started = true;
                    Object[] item;
                    while ((item = queue.poll()) != null) {
                        if ((Boolean) item[0]) {
                            writeNow(true, (ByteBuffer) item[1],
                                    (MediaCodec.BufferInfo) item[2]);
                        }
                    }
                } else {
                    muxer.release();
                    throw new Exception("التصدير ما أنتج أي بيانات");
                }
            }
            muxer.stop();
            muxer.release();
        }
    }

    // ---------------------------------------------------------------- GL

    private static class Gl {
        private final EGLDisplay display;
        private final EGLContext eglContext;
        private final EGLSurface eglSurface;
        private final int width;
        private final int height;
        private final int videoProgram;
        private final int textProgram;
        private final int gradientProgram;
        private int textTexture = -1;
        private int textPosition = 2;
        private float textSizeScale = 1.0f;
        private int textLineCount = 1;
        private int stickerTexture = -1;
        private float stickerAspect = 1f;
        private int stickerPosition = 0;
        private float stickerSize = 0.35f;
        private int emojiTexture = -1;
        private int emojiPosition = 0;
        private float emojiSize = 0.25f;
        private int motionEffect = 0;
        private long motionTotalUs = 0;
        private float textFreeX = -1f;
        private float textFreeY = -1f;
        private float stickerFreeX = -1f;
        private float stickerFreeY = -1f;
        private float emojiFreeX = -1f;
        private float emojiFreeY = -1f;
        private int backgroundMode = 0;
        private float textRotation = 0f;
        private float stickerRotation = 0f;
        private float emojiRotation = 0f;
        // قيم الفلتر المرسلة للـ shader
        private float fBrightness = 0f;
        private float fContrast = 1f;
        private float fSaturation = 1f;
        private float fTemperature = 0f;
        private float fFadeLift = 0f;
        private float fVignette = 0f;

        private final Object frameLock = new Object();
        private boolean frameAvailable = false;

        private static final float[] QUAD = {
                -1f, -1f, 0f, 0f,
                1f, -1f, 1f, 0f,
                -1f, 1f, 0f, 1f,
                1f, 1f, 1f, 1f,
        };
        private final FloatBuffer quadBuf;

        Gl(Surface encoderSurface, int width, int height) throws Exception {
            this.width = width;
            this.height = height;
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            int[] version = new int[2];
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) {
                throw new Exception("EGL initialize failed");
            }
            int[] configAttribs = {
                    EGL14.EGL_RED_SIZE, 8,
                    EGL14.EGL_GREEN_SIZE, 8,
                    EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_ALPHA_SIZE, 8,
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                    EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                    EGL14.EGL_NONE
            };
            EGLConfig[] configs = new EGLConfig[1];
            int[] numConfigs = new int[1];
            EGL14.eglChooseConfig(display, configAttribs, 0, configs, 0, 1, numConfigs, 0);
            int[] contextAttribs = {EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE};
            eglContext = EGL14.eglCreateContext(display, configs[0],
                    EGL14.EGL_NO_CONTEXT, contextAttribs, 0);
            int[] surfaceAttribs = {EGL14.EGL_NONE};
            eglSurface = EGL14.eglCreateWindowSurface(display, configs[0],
                    encoderSurface, surfaceAttribs, 0);
            if (!EGL14.eglMakeCurrent(display, eglSurface, eglSurface, eglContext)) {
                throw new Exception("EGL makeCurrent failed");
            }

            videoProgram = buildProgram(true);
            textProgram = buildProgram(false);
            gradientProgram = buildGradientProgram();

            quadBuf = ByteBuffer.allocateDirect(QUAD.length * 4)
                    .order(ByteOrder.nativeOrder()).asFloatBuffer();
            quadBuf.put(QUAD).position(0);
        }

        SurfaceTexture newSurfaceTexture() {
            int[] textures = new int[1];
            GLES20.glGenTextures(1, textures, 0);
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textures[0]);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
                    GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
                    GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
                    GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,
                    GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
            SurfaceTexture st = new SurfaceTexture(textures[0]);
            st.setOnFrameAvailableListener(new SurfaceTexture.OnFrameAvailableListener() {
                @Override public void onFrameAvailable(SurfaceTexture surfaceTexture) {
                    synchronized (frameLock) {
                        frameAvailable = true;
                        frameLock.notifyAll();
                    }
                }
            });
            synchronized (frameLock) { frameAvailable = false; }
            return st;
        }

        boolean awaitFrame(SurfaceTexture st) throws Exception {
            synchronized (frameLock) {
                long deadline = System.currentTimeMillis() + 2000;
                while (!frameAvailable) {
                    long wait = deadline - System.currentTimeMillis();
                    if (wait <= 0) return false;
                    frameLock.wait(wait);
                }
                frameAvailable = false;
            }
            st.updateTexImage();
            return true;
        }

        void setFilter(float brightness, float contrast, float saturation,
                       float temperature, float fadeLift, float vignette) {
            fBrightness = brightness;
            fContrast = contrast;
            fSaturation = saturation;
            fTemperature = temperature;
            fFadeLift = fadeLift;
            fVignette = vignette;
        }

        void setBackgroundMode(int mode) {
            backgroundMode = Math.max(0, Math.min(7, mode));
        }

        void setRotations(float text, float sticker, float emoji) {
            textRotation = text;
            stickerRotation = sticker;
            emojiRotation = emoji;
        }

        void setSticker(Bitmap bmp, int position, float size,
                        float freeX, float freeY) {
            stickerPosition = position;
            stickerFreeX = freeX;
            stickerFreeY = freeY;
            stickerSize = Math.max(0.08f, Math.min(0.95f, size));
            stickerAspect = bmp.getHeight() > 0
                    ? bmp.getWidth() / (float) bmp.getHeight() : 1f;
            stickerTexture = uploadTexture(bmp);
        }

        void setMotion(int effect, long totalOutUs) {
            motionEffect = effect;
            motionTotalUs = totalOutUs;
        }

        /** يرسم الإيموجي على Bitmap شفاف ويرفعه كنسيج. */
        void setEmoji(String emoji, int position, float size,
                      float freeX, float freeY) {
            emojiPosition = position;
            emojiFreeX = freeX;
            emojiFreeY = freeY;
            emojiSize = Math.max(0.05f, Math.min(0.85f, size));
            int dim = 512;
            Bitmap bmp = Bitmap.createBitmap(dim, dim, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bmp);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(dim * 0.78f);
            Paint.FontMetrics fm = paint.getFontMetrics();
            float baseline = dim / 2f - (fm.ascent + fm.descent) / 2;
            canvas.drawText(emoji, dim / 2f, baseline, paint);
            emojiTexture = uploadTexture(bmp);
            bmp.recycle();
        }

        private int uploadTexture(Bitmap bmp) {
            int[] textures = new int[1];
            GLES20.glGenTextures(1, textures, 0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textures[0]);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,
                    GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,
                    GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,
                    GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,
                    GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0);
            return textures[0];
        }

        void setText(String text, int color, float sizeScale, int position,
                     int style, int font, float freeX, float freeY) {
            textPosition = position;
            textFreeX = freeX;
            textFreeY = freeY;
            textSizeScale = Math.max(0.5f, Math.min(2.2f, sizeScale));
            // نص متعدد الأسطر (مثلاً آية ومرجعها): السطر الأول أكبر والباقي أصغر
            String[] lines = text.split("\\n");
            java.util.List<String> kept = new java.util.ArrayList<String>();
            for (String line : lines) {
                if (line.trim().length() > 0) kept.add(line.trim());
            }
            if (kept.isEmpty()) kept.add(text);
            textLineCount = kept.size();
            int bmpW = Math.min(width, 1280);
            int bmpH = Math.max(90, (int) (height / 5 * textSizeScale
                    * (1f + 0.45f * (textLineCount - 1))));
            Bitmap bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bmp);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setColor(Color.WHITE);
            paint.setTypeface(fontFor(font));
            paint.setTextAlign(Paint.Align.CENTER);
            float baseH = Math.max(90, (int) (height / 5 * textSizeScale));
            float textSize = baseH * 0.42f;
            float maxW = bmpW * 0.9f;
            // صغّر الحجم لحدي ما أطول سطر يدخل في العرض
            for (int i = 0; i < kept.size(); i++) {
                float size = i == 0 ? textSize : textSize * 0.55f;
                paint.setTextSize(size);
                float m = paint.measureText(kept.get(i));
                if (m > maxW) textSize = textSize * maxW / m;
            }
            float[] lineSizes = new float[kept.size()];
            float measured = 0f;
            float totalTextH = 0f;
            for (int i = 0; i < kept.size(); i++) {
                lineSizes[i] = i == 0 ? textSize : textSize * 0.55f;
                paint.setTextSize(lineSizes[i]);
                measured = Math.max(measured, paint.measureText(kept.get(i)));
                totalTextH += lineSizes[i] * 1.25f;
            }
            float padX = textSize * 0.5f;
            float padY = textSize * 0.35f;
            float cx = bmpW / 2f;
            float cy = bmpH / 2f;
            float blockTop = cy - totalTextH / 2f;
            if (style == 1) {
                // خلفية ملونة بلون النص، والكتابة بلون متباين
                Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
                bg.setColor(color);
                RectF rect = new RectF(cx - measured / 2 - padX,
                        blockTop - padY,
                        cx + measured / 2 + padX, blockTop + totalTextH + padY);
                canvas.drawRoundRect(rect, textSize * 0.4f, textSize * 0.4f, bg);
                double lum = 0.299 * Color.red(color)
                        + 0.587 * Color.green(color) + 0.114 * Color.blue(color);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(lum > 140 ? Color.BLACK : Color.WHITE);
                drawTextLines(canvas, paint, kept, lineSizes, cx, blockTop);
            } else if (style == 2) {
                // حدود سميكة فقط، بدون خلفية
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(Color.BLACK);
                drawTextLines(canvas, paint, kept, lineSizes, cx, blockTop);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(color);
                drawTextLines(canvas, paint, kept, lineSizes, cx, blockTop);
            } else {
                // عادي: خلفية داكنة شفافة + حدود رفيعة
                Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
                bg.setColor(Color.argb(140, 0, 0, 0));
                RectF rect = new RectF(cx - measured / 2 - padX,
                        blockTop - padY,
                        cx + measured / 2 + padX, blockTop + totalTextH + padY);
                canvas.drawRoundRect(rect, textSize * 0.4f, textSize * 0.4f, bg);
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(Color.BLACK);
                drawTextLines(canvas, paint, kept, lineSizes, cx, blockTop);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(color);
                drawTextLines(canvas, paint, kept, lineSizes, cx, blockTop);
            }

            textTexture = uploadTexture(bmp);
            bmp.recycle();
        }

        /**
         * أنماط خط النص من خطوط نظام الجهاز (بدون تنزيل):
         * 0 عادي، 1 عريض، 2 نسخي (serif)، 3 مزخرف (cursive).
         * الشكل الفعلي للعربي حسب خطوط الجهاز، والمزخرف ممكن يرجع
         * للخط الافتراضي في أجهزة ما فيها خط مزخرف عربي.
         */
        static android.graphics.Typeface fontFor(int font) {
            switch (font) {
                case 0:
                    return android.graphics.Typeface.DEFAULT;
                case 2:
                    return android.graphics.Typeface.create(
                            "serif", android.graphics.Typeface.BOLD);
                case 3:
                    return android.graphics.Typeface.create(
                            "cursive", android.graphics.Typeface.BOLD_ITALIC);
                case 1:
                default:
                    return android.graphics.Typeface.DEFAULT_BOLD;
            }
        }

        private void drawTextLines(Canvas canvas, Paint paint,
                                   java.util.List<String> lines,
                                   float[] lineSizes, float cx, float top) {
            float y = top;
            for (int i = 0; i < lines.size(); i++) {
                paint.setTextSize(lineSizes[i]);
                if (paint.getStyle() == Paint.Style.STROKE) {
                    paint.setStrokeWidth(Math.max(2f, lineSizes[i] / 10f));
                }
                Paint.FontMetrics fm = paint.getFontMetrics();
                float baseline = y + lineSizes[i] * 0.625f
                        - (fm.ascent + fm.descent) / 2;
                canvas.drawText(lines.get(i), cx, baseline, paint);
                y += lineSizes[i] * 1.25f;
            }
        }

        void drawFrame(SurfaceTexture st, int srcW, int srcH, int rotation,
                       long ptsUs, float fade, float transitionOffsetX,
                       float transitionScale, float overlayFade) {
            GLES20.glViewport(0, 0, width, height);
            GLES20.glClearColor(0f, 0f, 0f, 1f);
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
            GLES20.glDisable(GLES20.GL_BLEND);

            float[] texMatrix = new float[16];
            st.getTransformMatrix(texMatrix);

            int dispW = (rotation == 90 || rotation == 270) ? srcH : srcW;
            int dispH = (rotation == 90 || rotation == 270) ? srcW : srcH;
            float scale = Math.min((float) width / dispW, (float) height / dispH);
            float halfW = dispW * scale / width;   // NDC نصف العرض
            float halfH = dispH * scale / height;  // NDC نصف الارتفاع
            float a = (rotation == 90 || rotation == 270) ? halfH : halfW;
            float b = (rotation == 90 || rotation == 270) ? halfW : halfH;

            // تأثير حركي على مدة الإخراج كلها: تكبير/تصغير تدريجي أو اهتزاز
            float zoom = 1f;
            float dx = 0f;
            float dy = 0f;
            if (motionEffect != 0 && motionTotalUs > 0) {
                float frac = Math.max(0f, Math.min(1f,
                        ptsUs / (float) motionTotalUs));
                if (motionEffect == 1) {
                    zoom = 1f + 0.25f * frac;
                } else if (motionEffect == 2) {
                    zoom = 1.25f - 0.25f * frac;
                } else if (motionEffect == 3) {
                    zoom = 1.06f;
                    double t = ptsUs / 1000000.0;
                    dx = (float) (0.018 * Math.sin(t * 13.0));
                    dy = (float) (0.014 * Math.cos(t * 17.0));
                }
            }
            a *= zoom;
            b *= zoom;

            boolean transitionActive = transitionOffsetX != 0f
                    || transitionScale != 1f;
            boolean hasLetterbox = halfW < 0.999f || halfH < 0.999f;

            // خلفية متدرجة جاهزة مولّدة في shader، بدون صور منزلة.
            // بتترسم كمان أثناء الانزلاق/التكبير عشان تظهر ورا المقطع.
            if (backgroundMode >= 2 && (hasLetterbox || transitionActive)) {
                drawGradient(fade);
            }

            // خلفية ضبابية: نفس الإطار مكبّر ليغطي الشاشة ومموّه،
            // بدل الأشرطة السوداء عند اختلاف نسبة الأبعاد.
            if (backgroundMode == 1
                    && (hasLetterbox || transitionActive)) {
                float cover = Math.max((float) width / dispW,
                        (float) height / dispH);
                float cHalfW = dispW * cover / width;
                float cHalfH = dispH * cover / height;
                float ca = (rotation == 90 || rotation == 270)
                        ? cHalfH : cHalfW;
                float cb = (rotation == 90 || rotation == 270)
                        ? cHalfW : cHalfH;
                float[] bgMvp = new float[16];
                Matrix.setIdentityM(bgMvp, 0);
                Matrix.rotateM(bgMvp, 0, -rotation, 0, 0, 1);
                Matrix.scaleM(bgMvp, 0, ca, cb, 1f);
                drawQuad(videoProgram, true, -1, bgMvp, texMatrix, fade, true);
            }

            float[] mvp = new float[16];
            Matrix.setIdentityM(mvp, 0);
            if (dx != 0f || dy != 0f || transitionOffsetX != 0f) {
                Matrix.translateM(mvp, 0, dx + transitionOffsetX, dy, 0f);
            }
            Matrix.rotateM(mvp, 0, -rotation, 0, 0, 1);
            Matrix.scaleM(mvp, 0, a * transitionScale,
                    b * transitionScale, 1f);

            drawQuad(videoProgram, true, -1, mvp, texMatrix, fade, false);

            if (stickerTexture >= 0 || textTexture >= 0 || emojiTexture >= 0) {
                GLES20.glEnable(GLES20.GL_BLEND);
                GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
                float[] flipV = new float[16];
                Matrix.setIdentityM(flipV, 0);
                // قلب V لأن بيانات الـ Bitmap تبدأ من الأعلى
                flipV[5] = -1f;
                flipV[13] = 1f;

                if (stickerTexture >= 0) {
                    float sHalfW = stickerSize;
                    float sHalfH = stickerSize * width
                            / (Math.max(0.05f, stickerAspect) * height);
                    if (sHalfH > 0.92f) {
                        float k = 0.92f / sHalfH;
                        sHalfH *= k;
                        sHalfW *= k;
                    }
                    float cy = stickerPosition == 0 ? 1f - sHalfH - 0.05f
                            : stickerPosition == 1 ? 0f
                            : -1f + sHalfH + 0.05f;
                    float cx = 0f;
                    if (stickerFreeX >= 0f && stickerFreeY >= 0f) {
                        cx = clampNdc(stickerFreeX * 2f - 1f);
                        cy = clampNdc(1f - stickerFreeY * 2f);
                    }
                    float[] stickerMvp = overlayMvp(cx, cy,
                            sHalfW, sHalfH, stickerRotation);
                    drawQuad(textProgram, false, stickerTexture,
                            stickerMvp, flipV, overlayFade, false);
                }

                if (emojiTexture >= 0) {
                    float eHalfW = emojiSize;
                    float eHalfH = emojiSize * width / (float) height;
                    if (eHalfH > 0.92f) {
                        float k = 0.92f / eHalfH;
                        eHalfH *= k;
                        eHalfW *= k;
                    }
                    float ecy = emojiPosition == 0 ? 1f - eHalfH - 0.04f
                            : emojiPosition == 1 ? 0f
                            : -1f + eHalfH + 0.04f;
                    float ecx = 0f;
                    if (emojiFreeX >= 0f && emojiFreeY >= 0f) {
                        ecx = clampNdc(emojiFreeX * 2f - 1f);
                        ecy = clampNdc(1f - emojiFreeY * 2f);
                    }
                    float[] emojiMvp = overlayMvp(ecx, ecy,
                            eHalfW, eHalfH, emojiRotation);
                    drawQuad(textProgram, false, emojiTexture,
                            emojiMvp, flipV, overlayFade, false);
                }

                if (textTexture >= 0) {
                    float tHalfH = Math.min(0.45f, 0.19f * textSizeScale
                            * (1f + 0.45f * (textLineCount - 1)));
                    float cy = textPosition == 0 ? 1f - tHalfH - 0.04f
                            : textPosition == 1 ? 0f
                            : -1f + tHalfH + 0.04f;
                    float cx = 0f;
                    if (textFreeX >= 0f && textFreeY >= 0f) {
                        cx = clampNdc(textFreeX * 2f - 1f);
                        cy = clampNdc(1f - textFreeY * 2f);
                    }
                    float[] textMvp = overlayMvp(cx, cy,
                            0.96f, tHalfH, textRotation);
                    drawQuad(textProgram, false, textTexture,
                            textMvp, flipV, overlayFade, false);
                }
                GLES20.glDisable(GLES20.GL_BLEND);
            }

            EGLExt.eglPresentationTimeANDROID(display, eglSurface, ptsUs * 1000);
            EGL14.eglSwapBuffers(display, eglSurface);
        }

        /** مصفوفة عنصر فوق الفيديو مع دوران بلا تشويه لنسبة الأبعاد. */
        private float[] overlayMvp(float cx, float cy,
                                   float halfW, float halfH, float deg) {
            float[] mvp = new float[16];
            Matrix.setIdentityM(mvp, 0);
            Matrix.translateM(mvp, 0, cx, cy, 0f);
            if (deg != 0f) {
                float aspect = width / (float) Math.max(1, height);
                Matrix.scaleM(mvp, 0, 1f / aspect, 1f, 1f);
                Matrix.rotateM(mvp, 0, -deg, 0, 0, 1);
                Matrix.scaleM(mvp, 0, aspect, 1f, 1f);
            }
            Matrix.scaleM(mvp, 0, halfW, halfH, 1f);
            return mvp;
        }

        private static float clampNdc(float v) {
            return Math.max(-0.97f, Math.min(0.97f, v));
        }

        /** يرسم خلفية متدرجة كاملة الشاشة حسب وضع الخلفية. */
        private void drawGradient(float fade) {
            float[] top;
            float[] bottom;
            if (backgroundMode == 2) {          // أخضر HSM
                top = new float[]{0f, 0.78f, 0.33f};
                bottom = new float[]{0.02f, 0.17f, 0.11f};
            } else if (backgroundMode == 3) {   // أزرق
                top = new float[]{0.10f, 0.46f, 0.82f};
                bottom = new float[]{0.03f, 0.10f, 0.20f};
            } else if (backgroundMode == 4) {   // ذهبي
                top = new float[]{1f, 0.70f, 0f};
                bottom = new float[]{0.17f, 0.11f, 0.02f};
            } else if (backgroundMode == 5) {   // بنفسجي
                top = new float[]{0.56f, 0.14f, 0.67f};
                bottom = new float[]{0.10f, 0.02f, 0.15f};
            } else if (backgroundMode == 6) {   // غروب
                top = new float[]{1f, 0.44f, 0.26f};
                bottom = new float[]{0.29f, 0.06f, 0.26f};
            } else {                            // فيروزي
                top = new float[]{0f, 0.67f, 0.76f};
                bottom = new float[]{0.02f, 0.13f, 0.17f};
            }
            GLES20.glUseProgram(gradientProgram);
            int aPos = GLES20.glGetAttribLocation(gradientProgram, "aPos");
            int aTex = GLES20.glGetAttribLocation(gradientProgram, "aTex");
            int uTop = GLES20.glGetUniformLocation(gradientProgram, "uTop");
            int uBottom = GLES20.glGetUniformLocation(
                    gradientProgram, "uBottom");
            if (uTop >= 0) GLES20.glUniform3f(uTop, top[0], top[1], top[2]);
            if (uBottom >= 0) {
                GLES20.glUniform3f(uBottom, bottom[0], bottom[1], bottom[2]);
            }
            setUniform1f(gradientProgram, "uFade", fade);
            quadBuf.position(0);
            GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT,
                    false, 16, quadBuf);
            GLES20.glEnableVertexAttribArray(aPos);
            quadBuf.position(2);
            GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT,
                    false, 16, quadBuf);
            GLES20.glEnableVertexAttribArray(aTex);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            GLES20.glDisableVertexAttribArray(aPos);
            GLES20.glDisableVertexAttribArray(aTex);
        }

        private int buildGradientProgram() throws Exception {
            String vertex =
                    "attribute vec4 aPos;\n"
                    + "attribute vec2 aTex;\n"
                    + "varying vec2 vTex;\n"
                    + "void main() {\n"
                    + "  gl_Position = aPos;\n"
                    + "  vTex = aTex;\n"
                    + "}\n";
            String fragment =
                    "precision mediump float;\n"
                    + "varying vec2 vTex;\n"
                    + "uniform vec3 uTop;\n"
                    + "uniform vec3 uBottom;\n"
                    + "uniform float uFade;\n"
                    + "void main() {\n"
                    + "  vec3 c = mix(uBottom, uTop, clamp(vTex.y, 0.0, 1.0));\n"
                    + "  gl_FragColor = vec4(c * uFade, 1.0);\n"
                    + "}\n";
            int vs = compile(GLES20.GL_VERTEX_SHADER, vertex);
            int fs = compile(GLES20.GL_FRAGMENT_SHADER, fragment);
            int program = GLES20.glCreateProgram();
            GLES20.glAttachShader(program, vs);
            GLES20.glAttachShader(program, fs);
            GLES20.glLinkProgram(program);
            int[] status = new int[1];
            GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0);
            if (status[0] == 0) {
                throw new Exception("GL gradient program link failed: "
                        + GLES20.glGetProgramInfoLog(program));
            }
            return program;
        }

        private void drawQuad(int program, boolean external, int textureId,
                              float[] mvp, float[] texMatrix, float fade,
                              boolean blur) {
            GLES20.glUseProgram(program);
            int aPos = GLES20.glGetAttribLocation(program, "aPos");
            int aTex = GLES20.glGetAttribLocation(program, "aTex");
            int uMvp = GLES20.glGetUniformLocation(program, "uMVP");
            int uTexMatrix = GLES20.glGetUniformLocation(program, "uTexMatrix");
            int uTex = GLES20.glGetUniformLocation(program, "uTex");
            GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0);
            GLES20.glUniformMatrix4fv(uTexMatrix, 1, false, texMatrix, 0);
            setUniform1f(program, "uFade", fade);
            if (external) {
                setUniform1f(program, "uBrightness", fBrightness);
                setUniform1f(program, "uContrast", fContrast);
                setUniform1f(program, "uSaturation", fSaturation);
                setUniform1f(program, "uTemperature", fTemperature);
                setUniform1f(program, "uFadeLift", fFadeLift);
                setUniform1f(program, "uVignette", fVignette);
                setUniform1f(program, "uBlur", blur ? 1f : 0f);
                int uRes = GLES20.glGetUniformLocation(program, "uResolution");
                if (uRes >= 0) GLES20.glUniform2f(uRes, width, height);
            }
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            if (!external) {
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, textureId);
            }
            // نسيج الفيديو الخارجي مربوط أصلاً عبر SurfaceTexture
            GLES20.glUniform1i(uTex, 0);
            quadBuf.position(0);
            GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 16, quadBuf);
            GLES20.glEnableVertexAttribArray(aPos);
            quadBuf.position(2);
            GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT, false, 16, quadBuf);
            GLES20.glEnableVertexAttribArray(aTex);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
            GLES20.glDisableVertexAttribArray(aPos);
            GLES20.glDisableVertexAttribArray(aTex);
        }

        private void setUniform1f(int program, String name, float value) {
            int loc = GLES20.glGetUniformLocation(program, name);
            if (loc >= 0) GLES20.glUniform1f(loc, value);
        }

        private int buildProgram(boolean external) throws Exception {
            String vertex =
                    "attribute vec4 aPos;\n"
                    + "attribute vec2 aTex;\n"
                    + "uniform mat4 uMVP;\n"
                    + "uniform mat4 uTexMatrix;\n"
                    + "varying vec2 vTex;\n"
                    + "void main() {\n"
                    + "  gl_Position = uMVP * aPos;\n"
                    + "  vTex = (uTexMatrix * vec4(aTex, 0.0, 1.0)).xy;\n"
                    + "}\n";
            String fragment = external
                    ? "#extension GL_OES_EGL_image_external : require\n"
                    + "precision mediump float;\n"
                    + "varying vec2 vTex;\n"
                    + "uniform samplerExternalOES uTex;\n"
                    + "uniform float uBrightness;\n"
                    + "uniform float uContrast;\n"
                    + "uniform float uSaturation;\n"
                    + "uniform float uTemperature;\n"
                    + "uniform float uFadeLift;\n"
                    + "uniform float uVignette;\n"
                    + "uniform float uFade;\n"
                    + "uniform float uBlur;\n"
                    + "uniform vec2 uResolution;\n"
                    + "void main() {\n"
                    + "  vec3 c;\n"
                    + "  if (uBlur > 0.5) {\n"
                    + "    vec3 sum = vec3(0.0);\n"
                    + "    for (int i = -2; i <= 2; i++) {\n"
                    + "      for (int j = -2; j <= 2; j++) {\n"
                    + "        sum += texture2D(uTex, vTex + vec2(float(i), float(j)) * 0.012).rgb;\n"
                    + "      }\n"
                    + "    }\n"
                    + "    c = sum / 25.0 * 0.72;\n"
                    + "  } else {\n"
                    + "    c = texture2D(uTex, vTex).rgb;\n"
                    + "  }\n"
                    + "  c = (c - 0.5) * uContrast + 0.5 + uBrightness;\n"
                    + "  float gray = dot(c, vec3(0.299, 0.587, 0.114));\n"
                    + "  c = mix(vec3(gray), c, uSaturation);\n"
                    + "  c.r += uTemperature * 0.08;\n"
                    + "  c.g += uTemperature * 0.02;\n"
                    + "  c.b -= uTemperature * 0.08;\n"
                    + "  c = c * (1.0 - uFadeLift) + uFadeLift;\n"
                    + "  vec2 p = gl_FragCoord.xy / uResolution - 0.5;\n"
                    + "  float vig = 1.0 - uVignette * smoothstep(0.35, 0.95,"
                    + " length(p * vec2(1.5, 1.0)));\n"
                    + "  c *= vig;\n"
                    + "  gl_FragColor = vec4(clamp(c, 0.0, 1.0) * uFade, 1.0);\n"
                    + "}\n"
                    : "precision mediump float;\n"
                    + "varying vec2 vTex;\n"
                    + "uniform sampler2D uTex;\n"
                    + "uniform float uFade;\n"
                    + "void main() {\n"
                    + "  vec4 c = texture2D(uTex, vTex);\n"
                    + "  gl_FragColor = vec4(c.rgb * uFade, c.a);\n"
                    + "}\n";
            int vs = compile(GLES20.GL_VERTEX_SHADER, vertex);
            int fs = compile(GLES20.GL_FRAGMENT_SHADER, fragment);
            int program = GLES20.glCreateProgram();
            GLES20.glAttachShader(program, vs);
            GLES20.glAttachShader(program, fs);
            GLES20.glLinkProgram(program);
            int[] status = new int[1];
            GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, status, 0);
            if (status[0] == 0) {
                throw new Exception("GL program link failed: "
                        + GLES20.glGetProgramInfoLog(program));
            }
            return program;
        }

        private int compile(int type, String source) throws Exception {
            int shader = GLES20.glCreateShader(type);
            GLES20.glShaderSource(shader, source);
            GLES20.glCompileShader(shader);
            int[] status = new int[1];
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0);
            if (status[0] == 0) {
                throw new Exception("GL shader compile failed: "
                        + GLES20.glGetShaderInfoLog(shader));
            }
            return shader;
        }

        void release() {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            EGL14.eglDestroySurface(display, eglSurface);
            EGL14.eglDestroyContext(display, eglContext);
            EGL14.eglTerminate(display);
        }
    }
}
