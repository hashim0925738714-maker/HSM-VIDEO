package com.hsm.video;

import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileDescriptor;
import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;

/**
 * قص وتقسيم سريع بنسخ المسارات بدون إعادة ترميز (بدون فقد جودة)،
 * وحفظ النتائج في Movies/HSM VIDEO.
 */
public class Remux {

    /** ملف إخراج جاهز للكتابة عبر MediaMuxer. */
    public static class Output {
        public FileDescriptor fd;
        public String displayPath;
        private ParcelFileDescriptor pfd;
        private Uri mediaUri;
        private File file;
        private final Context context;

        private Output(Context context) {
            this.context = context;
        }

        public void commit() {
            closePfd();
            if (mediaUri != null && Build.VERSION.SDK_INT >= 29) {
                ContentValues values = new ContentValues();
                values.put(MediaStore.Video.Media.IS_PENDING, 0);
                context.getContentResolver().update(mediaUri, values, null, null);
            } else if (file != null) {
                MediaScannerConnection.scanFile(context,
                        new String[]{file.getAbsolutePath()},
                        new String[]{"video/mp4"}, null);
            }
        }

        public void cancel() {
            closePfd();
            if (mediaUri != null) {
                try { context.getContentResolver().delete(mediaUri, null, null); }
                catch (Exception ignored) { }
            } else if (file != null) {
                file.delete();
            }
        }

        private void closePfd() {
            if (pfd != null) {
                try { pfd.close(); } catch (Exception ignored) { }
                pfd = null;
            }
        }
    }

    public static Output createOutput(Context context, String name) throws Exception {
        Output out = new Output(context);
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Video.Media.DISPLAY_NAME, name);
            values.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
            values.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/HSM VIDEO");
            values.put(MediaStore.Video.Media.IS_PENDING, 1);
            Uri uri = context.getContentResolver().insert(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values);
            if (uri == null) throw new Exception("ما قدرت أنشئ ملف الحفظ");
            out.mediaUri = uri;
            out.pfd = context.getContentResolver().openFileDescriptor(uri, "w");
            if (out.pfd == null) throw new Exception("ما قدرت أفتح ملف الحفظ");
            out.fd = out.pfd.getFileDescriptor();
            out.displayPath = "Movies/HSM VIDEO/" + name;
        } else {
            File dir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES);
            if (dir == null) dir = context.getFilesDir();
            if (!dir.exists()) dir.mkdirs();
            out.file = new File(dir, name);
            out.pfd = ParcelFileDescriptor.open(out.file,
                    ParcelFileDescriptor.MODE_CREATE
                            | ParcelFileDescriptor.MODE_TRUNCATE
                            | ParcelFileDescriptor.MODE_WRITE_ONLY);
            out.fd = out.pfd.getFileDescriptor();
            out.displayPath = out.file.getAbsolutePath();
        }
        return out;
    }

    /**
     * ينسخ جزءاً من فيديو (من startUs إلى endUs) إلى الإخراج.
     * البداية الفعلية عند أقرب إطار مفتاحي قبل نقطة البداية.
     */
    public static void copyRange(Context context, Uri uri, long startUs, long endUs,
                                 Output out) throws Exception {
        ParcelFileDescriptor pfd = context.getContentResolver()
                .openFileDescriptor(uri, "r");
        if (pfd == null) throw new Exception("ما قدرت أفتح الفيديو");
        MediaExtractor extractor = new MediaExtractor();
        MediaMuxer muxer = null;
        try {
            extractor.setDataSource(pfd.getFileDescriptor());
            muxer = new MediaMuxer(out.fd, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);

            Map<Integer, Integer> trackMap = new HashMap<Integer, Integer>();
            int maxBuffer = 1024 * 1024;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat format = extractor.getTrackFormat(i);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime != null && (mime.startsWith("video/")
                        || mime.startsWith("audio/"))) {
                    extractor.selectTrack(i);
                    trackMap.put(i, muxer.addTrack(format));
                    if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                        int s = format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE);
                        if (s > maxBuffer) maxBuffer = s;
                    }
                }
            }
            if (trackMap.isEmpty()) throw new Exception("الفيديو ما فيه مسار صالح");

            if (startUs > 0) {
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            }
            long offsetUs = Math.max(0, extractor.getSampleTime());

            muxer.start();
            ByteBuffer buffer = ByteBuffer.allocate(maxBuffer);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            Map<Integer, Long> lastPts = new HashMap<Integer, Long>();
            while (true) {
                int track = extractor.getSampleTrackIndex();
                if (track < 0) break;
                long sampleTime = extractor.getSampleTime();
                if (sampleTime > endUs) break;
                Integer muxIndex = trackMap.get(track);
                if (muxIndex != null && sampleTime >= 0) {
                    buffer.clear();
                    int size = extractor.readSampleData(buffer, 0);
                    if (size < 0) break;
                    long pts = Math.max(0, sampleTime - offsetUs);
                    Long prev = lastPts.get(muxIndex);
                    if (prev != null && pts <= prev) pts = prev + 1000;
                    lastPts.put(muxIndex, pts);
                    info.offset = 0;
                    info.size = size;
                    info.presentationTimeUs = pts;
                    int flags = extractor.getSampleFlags();
                    info.flags = (flags & MediaExtractor.SAMPLE_FLAG_SYNC) != 0
                            ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
                    muxer.writeSampleData(muxIndex, buffer, info);
                }
                if (!extractor.advance()) break;
            }
            muxer.stop();
        } finally {
            if (muxer != null) muxer.release();
            extractor.release();
            try { pfd.close(); } catch (Exception ignored) { }
        }
    }

    /** يأخذ إذن قراءة دائم للملف المختار إن أمكن. */
    public static void takePermission(Context context, Uri uri) {
        try {
            context.getContentResolver().takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) { }
    }
}
