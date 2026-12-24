package com.hsm.video;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.Canvas;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.List;
import java.util.Locale;

/**
 * HSM VIDEO — محرر فيديو بواجهة داكنة وشريط أدوات سفلي زي كاب كت.
 * الأساسيات: قص، تقسيم، دمج، نص، موسيقى، سرعة، تصدير MP4.
 */
public class MainActivity extends Activity {

    private static final int PICK_VIDEOS = 1;
    private static final int PICK_MUSIC = 2;
    private static final int PICK_STICKER = 3;

    // ترتيب الأدوات في الشريط السفلي
    private static final int TOOL_EXPORT = 12;
    private static final int REQ_RECORD_AUDIO = 4;

    // فلاتر جاهزة: سطوع، تباين، تشبع، حرارة، رفع أسود، تعتيم حواف
    private static final String[] FILTER_NAMES = {
            "طبيعي", "دافئ", "بارد", "أبيض وأسود", "سينمائي", "زاهي"};
    private static final float[][] FILTER_VALUES = {
            {0f, 1f, 1f, 0f, 0f, 0f},
            {0.03f, 1.05f, 1.15f, 0.6f, 0f, 0.08f},
            {0.02f, 1.05f, 1.05f, -0.6f, 0f, 0.08f},
            {0f, 1.1f, 0f, 0f, 0f, 0.12f},
            {-0.02f, 1.2f, 0.8f, 0.15f, 0.06f, 0.35f},
            {0.04f, 1.12f, 1.6f, 0.1f, 0f, 0.05f},
    };
    private static final String[] POSITION_NAMES = {"أعلى", "وسط", "أسفل"};
    private static final String[] TEXT_COLOR_NAMES = {"أبيض", "أصفر", "أخضر", "أحمر"};
    private static final String[] TEXT_STYLE_NAMES = {"عادي", "خلفية ملونة", "حدود"};
    // أنماط خط من خطوط نظام الجهاز (بدون تنزيل): الشكل الفعلي للعربي
    // حسب خطوط الجهاز، والمزخرف ممكن يرجع للافتراضي في أجهزة كثيرة.
    private static final String[] TEXT_FONT_NAMES = {"عادي", "عريض", "نسخي", "مزخرف"};
    private static final String[] BACKGROUND_NAMES = {
            "أسود", "ضبابي", "أخضر", "أزرق", "ذهبي",
            "بنفسجي", "غروب", "فيروزي"};
    private static final String[] TRANSITION_NAMES = {
            "بدون", "تلاشي", "انزلاق", "تكبير"};
    private static final String[] SOUND_EFFECT_NAMES = {
            "بدون", "تنبيه", "نجاح", "انتقال",
            "تصفيق", "صافرة", "طبول"};
    private static final String[] ASPECT_NAMES = {"أصلي", "9:16", "1:1", "16:9"};
    private static final String[] QUALITY_NAMES = {"720p", "1080p"};
    private static final String[] MOTION_NAMES = {"بدون", "تكبير", "تصغير", "اهتزاز"};
    private static final String[] VOICE_LANG_NAMES = {"عربي", "إنجليزي"};
    private static final String[] EMOJIS = {
            "😀", "😂", "😍", "🔥", "❤️", "👍", "🎉", "⭐",
            "💯", "😎", "🥳", "👏", "🙏", "💪", "🌟", "🎬"};
    private static final int[] TEXT_COLORS = {
            Color.WHITE, 0xFFFFD600, 0xFF00E676, 0xFFFF5252};

    /**
     * قالب جاهز: مجموعة إعدادات تتطبق مرة واحدة زي قوالب كاب كت.
     * aspect: 0 أصلي، 1 ‏9:16، 2 ‏1:1، 3 ‏16:9 — filterIndex حسب FILTER_NAMES
     * motion: 0 بدون، 1 تكبير، 2 تصغير، 3 اهتزاز
     * textPosition/emojiPosition: 0 أعلى، 1 وسط، 2 أسفل
     * textColorIndex حسب TEXT_COLOR_NAMES، textStyle حسب TEXT_STYLE_NAMES
     */
    private static class Template {
        final String icon;
        final String name;
        final String desc;
        final int cardColor;
        final int aspect;
        final int filter;
        final int motion;
        final float speed;
        final String text;
        final int textPosition;
        final int textColor;
        final int textStyle;
        final float textSize;
        final String emoji;
        final int emojiPosition;
        final float emojiSize;

        Template(String icon, String name, String desc, int cardColor,
                 int aspect, int filter, int motion, float speed,
                 String text, int textPosition, int textColor, int textStyle,
                 float textSize, String emoji, int emojiPosition,
                 float emojiSize) {
            this.icon = icon;
            this.name = name;
            this.desc = desc;
            this.cardColor = cardColor;
            this.aspect = aspect;
            this.filter = filter;
            this.motion = motion;
            this.speed = speed;
            this.text = text;
            this.textPosition = textPosition;
            this.textColor = textColor;
            this.textStyle = textStyle;
            this.textSize = textSize;
            this.emoji = emoji;
            this.emojiPosition = emojiPosition;
            this.emojiSize = emojiSize;
        }
    }

    /** آية قصيرة مشهورة جاهزة للتركيب كنص (وصوت نطق آلي اختيارياً). */
    private static class Ayah {
        final String text;
        final String reference;

        Ayah(String text, String reference) {
            this.text = text;
            this.reference = reference;
        }
    }

    // آيات قصيرة مشهورة، منسوخة بحذر مع مرجعها. راجعها من مصحف موثوق قبل النشر.
    private static final Ayah[] AYAHS = {
            new Ayah("أَلَا بِذِكْرِ اللَّهِ تَطْمَئِنُّ الْقُلُوبُ", "الرعد: 28"),
            new Ayah("إِنَّ مَعَ الْعُسْرِ يُسْرًا", "الشرح: 6"),
            new Ayah("وَقُل رَّبِّ زِدْنِي عِلْمًا", "طه: 114"),
            new Ayah("إِنَّ اللَّهَ مَعَ الصَّابِرِينَ", "البقرة: 153"),
            new Ayah("فَإِنِّي قَرِيبٌ", "البقرة: 186"),
            new Ayah("وَمَن يَتَّقِ اللَّهَ يَجْعَل لَّهُ مَخْرَجًا", "الطلاق: 2"),
            new Ayah("رَبِّ اشْرَحْ لِي صَدْرِي", "طه: 25"),
            new Ayah("حَسْبُنَا اللَّهُ وَنِعْمَ الْوَكِيلُ", "آل عمران: 173"),
            new Ayah("فَاذْكُرُونِي أَذْكُرْكُمْ", "البقرة: 152"),
            new Ayah("وَقُلِ الْحَمْدُ لِلَّهِ", "الإسراء: 111"),
            new Ayah("إِنَّ اللَّهَ يُحِبُّ الْمُحْسِنِينَ", "البقرة: 195"),
            new Ayah("وَاللَّهُ يُحِبُّ الصَّابِرِينَ", "آل عمران: 146"),
            new Ayah("فَاصْبِرْ إِنَّ وَعْدَ اللَّهِ حَقٌّ", "الروم: 60"),
            new Ayah("رَبَّنَا آتِنَا فِي الدُّنْيَا حَسَنَةً وَفِي الْآخِرَةِ حَسَنَةً وَقِنَا عَذَابَ النَّارِ", "البقرة: 201"),
            new Ayah("لَا يُكَلِّفُ اللَّهُ نَفْسًا إِلَّا وُسْعَهَا", "البقرة: 286"),
            new Ayah("وَمَا تَوْفِيقِي إِلَّا بِاللَّهِ", "هود: 88"),
    };

    // أول 8 قوالب هي قسم القرآن الكريم، وبعدها القوالب العامة.
    // النصوص إرشادية فقط (اكتب الآية هنا) عشان ما يحصل خطأ في نص قرآني،
    // والسرعة 1.0 دايماً عشان صوت التلاوة ما يتغير.
    private static final int QURAN_TEMPLATE_COUNT = 8;

    private static final Template[] TEMPLATES = {
            new Template("🕌", "آية كريمة", "9:16 • هادئ • نص وسط",
                    0xFF0F3A2E, 1, 2, 1, 1.0f,
                    "اكتب الآية هنا", 1, 0, 0, 1.2f, null, 0, 0.25f),
            new Template("📖", "تلاوة خاشعة", "16:9 • سينمائي خفيف • نص أسفل",
                    0xFF14302B, 3, 4, 1, 1.0f,
                    "اكتب اسم السورة ورقم الآية هنا", 2, 0, 0, 1.0f, null, 0, 0.25f),
            new Template("🤲", "دعاء", "9:16 • دافئ • نص وسط",
                    0xFF2E2A14, 1, 1, 1, 1.0f,
                    "اكتب الدعاء هنا", 1, 1, 0, 1.15f, null, 0, 0.25f),
            new Template("🌅", "أذكار الصباح", "9:16 • صباحي دافئ • نص وسط",
                    0xFF143A33, 1, 1, 1, 1.0f,
                    "اكتب ذكر الصباح هنا", 1, 0, 0, 1.15f, null, 0, 0.25f),
            new Template("🌙", "أذكار المساء", "9:16 • بارد هادئ • نص وسط",
                    0xFF14263A, 1, 2, 1, 1.0f,
                    "اكتب ذكر المساء هنا", 1, 0, 0, 1.15f, null, 0, 0.25f),
            new Template("📿", "سورة قصيرة", "9:16 • طبيعي • نص كبير وسط",
                    0xFF0F3A2E, 1, 0, 1, 1.0f,
                    "اكتب آيات السورة هنا", 1, 0, 0, 1.3f, null, 0, 0.25f),
            new Template("🌿", "جمعة مباركة", "9:16 • دافئ • نص وسط",
                    0xFF123A24, 1, 1, 1, 1.0f,
                    "اكتب آية أو دعاء الجمعة هنا", 1, 2, 0, 1.15f, null, 0, 0.25f),
            new Template("✨", "رمضان كريم", "9:16 • سينمائي هادئ • نص وسط",
                    0xFF1B2A3A, 1, 4, 1, 1.0f,
                    "اكتب آية أو دعاء رمضان هنا", 1, 1, 0, 1.15f, null, 0, 0.25f),
            new Template("🔥", "تيك توك سريع", "9:16 • زاهي • تكبير",
                    0xFF3A1F2E, 1, 5, 1, 1.0f,
                    "شوف للنهاية!", 2, 1, 2, 1.1f, "🔥", 0, 0.30f),
            new Template("🎬", "سينمائي", "16:9 • سينمائي • تكبير هادئ",
                    0xFF1F2A3A, 3, 4, 1, 1.0f,
                    "قصة تُروى...", 2, 0, 0, 1.0f, null, 0, 0.25f),
            new Template("💬", "حالة واتساب", "9:16 • دافئ • نص وسط",
                    0xFF123A2A, 1, 1, 0, 1.0f,
                    "لحظة حلوة", 1, 0, 0, 1.1f, "❤️", 0, 0.28f),
            new Template("🛍️", "إعلان منتج", "1:1 • زاهي • نص بخلفية",
                    0xFF3A2E12, 2, 5, 1, 1.0f,
                    "عرض خاص اليوم", 2, 1, 1, 1.1f, "⭐", 0, 0.28f),
            new Template("🕰️", "ذكرى", "أبيض وأسود • تصغير • بطيء",
                    0xFF2A2A30, 0, 3, 2, 0.75f,
                    "ذكريات ما بتتنسي", 2, 0, 0, 1.0f, null, 0, 0.25f),
            new Template("⚡", "حماسي", "9:16 • سرعة 1.5x • اهتزاز",
                    0xFF3A1F12, 1, 5, 3, 1.5f,
                    "يلا بينا!", 0, 1, 2, 1.2f, "🔥", 2, 0.30f),
            new Template("🌿", "هادئ", "بارد • سرعة 0.75x • تكبير",
                    0xFF12303A, 0, 2, 1, 0.75f,
                    "خد نفس عميق", 1, 0, 0, 1.0f, "🌟", 0, 0.25f),
            new Template("📰", "أخبار", "16:9 • شريط أحمر أسفل",
                    0xFF3A1218, 3, 0, 0, 1.0f,
                    "عاجل: عنوان الخبر هنا", 2, 3, 1, 1.0f, null, 0, 0.25f),
            new Template("🎉", "عيد ميلاد", "9:16 • زاهي • احتفال",
                    0xFF2E1F3A, 1, 5, 1, 1.0f,
                    "كل سنة وانت طيب!", 1, 1, 1, 1.1f, "🎉", 0, 0.32f),
            new Template("💪", "رياضي", "9:16 • سرعة 1.5x • اهتزاز",
                    0xFF123A1F, 1, 5, 3, 1.5f,
                    "ما في مستحيل!", 2, 2, 2, 1.1f, "💪", 0, 0.30f),
    };

    private static final int BG = 0xFF0E0E12;
    private static final int PANEL = 0xFF16161C;
    private static final int CARD = 0xFF1F1F27;
    private static final int ACCENT = 0xFF00D9A6;
    private static final int MUTED = 0xFFB8B8C2;

    private final List<Uri> clips = new ArrayList<Uri>();
    private final List<String> clipNames = new ArrayList<String>();
    private Uri musicUri = null;
    private String musicName = null;
    private float speed = 1.0f;
    private boolean busy = false;

    // فلتر + تعديلات
    private int filterIndex = 0;
    private float brightness = 0f;
    private float contrast = 1f;
    private float saturation = 1f;
    private float temperature = 0f;
    private float fadeLift = 0f;
    private float vignette = 0f;
    // نص متقدم
    private int textPosition = 2;
    private int textColorIndex = 0;
    private float textSizeScale = 1.0f;
    // ملصق
    private Uri stickerUri = null;
    private String stickerName = null;
    private int stickerPosition = 0;
    private float stickerSize = 0.35f;
    // 0 بدون، 1 تلاشي، 2 انزلاق، 3 تكبير
    private int transitionMode = 1;
    // مؤثر صوتي مولّد داخل التطبيق: 0 بدون، 1 تنبيه، 2 نجاح، 3 انتقال
    private int soundEffect = 0;
    private float soundEffectVolume = 0.8f;
    // مرحلة 3: أبعاد، جودة، حركة، إيموجي، نمط نص، مستويات صوت
    private int aspectRatio = 0;
    private int quality = 1080;
    private int motionEffect = 0;
    private String emoji = null;
    private int emojiPosition = 0;
    private float emojiSize = 0.25f;
    private int textStyle = 0;
    private float musicVolume = 1.0f;
    private float originalVolume = 1.0f;
    // توليد الصوت من النص (TTS) + الصوت إلى نص (إملاء)
    private TextToSpeech tts = null;
    private boolean ttsReady = false;
    private boolean ttsFailed = false;
    private int voiceLang = 0;              // 0 عربي، 1 إنجليزي
    private float speechRate = 1.0f;
    private float speechPitch = 1.0f;
    private float voiceVolume = 1.0f;
    private boolean voiceWithMusic = true;
    private volatile CountDownLatch voiceLatch = null;
    private volatile boolean voiceGenOk = false;
    // مرحلة 4: أماكن حرة بالسحب (مركز العنصر كنسبة 0..1 من الإطار)،
    // خط النص، خلفية الأشرطة، قوالب المستخدم الخاصة
    private float textFreeX = 0.5f;
    private float textFreeY = 0.88f;
    private float stickerFreeX = 0.5f;
    private float stickerFreeY = 0.16f;
    private float emojiFreeX = 0.5f;
    private float emojiFreeY = 0.16f;
    // تدوير العناصر بلف إصبعين (درجات، موجب = مع عقارب الساعة)
    private float textRotation = 0f;
    private float stickerRotation = 0f;
    private float emojiRotation = 0f;
    private int textFont = 1;
    private int backgroundMode = 0;
    private String appliedMyTemplate = null;
    private LinearLayout myTemplatesBox;
    private EditText myTemplateNameInput;
    private ImageView blurBgView;
    private View gradientBgView;
    private int appliedTemplate = -1;
    private int appliedAyah = -1;
    private boolean ayahShowReference = true;
    private SpeechRecognizer recognizer = null;
    private boolean listening = false;
    private String captionBase = "";

    private FrameLayout previewFrame;
    private TextView emojiOverlay;
    private int lastVideoW = 0;
    private int lastVideoH = 0;
    private final android.os.Handler motionHandler = new android.os.Handler();
    private boolean motionLoopRunning = false;
    private TextureView textureView;
    private MediaPlayer player;
    private SurfaceTexture previewSurface;
    private Uri currentPreviewUri;
    private Button playButton;
    private TextView textOverlay;
    private ImageView stickerOverlay;
    private LinearLayout clipsRow;
    private TextView status;
    private ProgressBar progressBar;
    private TextView exportSummary;
    private TextView musicLabel;
    private TextView mergeInfo;
    private TextView stickerLabel;
    private final List<Button> transitionChips = new ArrayList<Button>();
    private final List<Button> soundEffectChips = new ArrayList<Button>();
    private SeekBar brightnessBar;
    private SeekBar contrastBar;
    private SeekBar saturationBar;
    private SeekBar temperatureBar;
    private final List<Button> filterChips = new ArrayList<Button>();
    private final List<Button> textPosChips = new ArrayList<Button>();
    private final List<Button> textColorChips = new ArrayList<Button>();
    private final List<Button> stickerPosChips = new ArrayList<Button>();
    private final List<Button> textStyleChips = new ArrayList<Button>();
    private final List<Button> emojiPosChips = new ArrayList<Button>();
    private final List<Button> aspectChips = new ArrayList<Button>();
    private final List<Button> motionChips = new ArrayList<Button>();
    private final List<Button> templateCards = new ArrayList<Button>();
    private final List<Button> ayahCards = new ArrayList<Button>();
    private final List<Button> voiceLangChips = new ArrayList<Button>();
    private final List<Button> textFontChips = new ArrayList<Button>();
    private final List<Button> backgroundChips = new ArrayList<Button>();
    private final List<Button> qualityChips = new ArrayList<Button>();
    private SeekBar stickerSizeBar;
    private SeekBar textSizeBar;
    private SeekBar emojiSizeBar;
    private SeekBar soundEffectVolumeBar;

    private EditText startInput;
    private EditText endInput;
    private EditText splitInput;
    private EditText textInput;
    private CheckBox keepAudioCheck;
    private EditText voiceInput;
    private TextView voiceStatus;
    private TextView captionStatus;
    private CheckBox voiceWithMusicCheck;

    private final List<LinearLayout> panels = new ArrayList<LinearLayout>();
    private final List<LinearLayout> toolButtons = new ArrayList<LinearLayout>();
    private final List<IconView> toolIcons = new ArrayList<IconView>();
    private final List<TextView> toolLabels = new ArrayList<TextView>();
    private final List<Button> speedChips = new ArrayList<Button>();
    private final float[] speedValues = {0.5f, 0.75f, 1.0f, 1.5f, 2.0f};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        root.addView(buildTopBar());
        root.addView(buildPreview());
        root.addView(buildTimeline());

        FrameLayout panelContainer = new FrameLayout(this);
        panelContainer.setBackgroundColor(PANEL);
        LinearLayout.LayoutParams pcLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        panelContainer.setLayoutParams(pcLp);
        panels.add(buildTemplatesPanel());
        panels.add(buildTrimPanel());
        panels.add(buildMergePanel());
        panels.add(buildTextPanel());
        panels.add(buildStickerPanel());
        panels.add(buildFilterPanel());
        panels.add(buildAdjustPanel());
        panels.add(buildMusicPanel());
        panels.add(buildSpeedPanel());
        panels.add(buildAspectPanel());
        panels.add(buildMotionPanel());
        panels.add(buildVoicePanel());
        panels.add(buildExportPanel());
        for (LinearLayout panel : panels) {
            ScrollView scroll = new ScrollView(this);
            scroll.addView(panel);
            scroll.setVisibility(View.GONE);
            panelContainer.addView(scroll);
        }
        root.addView(panelContainer);

        progressBar = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setProgress(0);
        progressBar.setVisibility(View.GONE);
        root.addView(progressBar);

        status = new TextView(this);
        status.setTextColor(0xFF8FE3A8);
        status.setTextSize(12);
        status.setPadding(dp(14), dp(4), dp(14), dp(4));
        status.setText("اختار فيديو عشان تبدأ");
        root.addView(status);

        root.addView(buildToolbar());
        setContentView(root);
        selectTool(0);
        refreshTimeline();
        refreshSummary();
        initTts();
    }

    // ------------------------------------------------------------ UI pieces

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private View buildTopBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(14), dp(8), dp(14), dp(8));
        bar.setBackgroundColor(BG);

        TextView title = new TextView(this);
        title.setText("HSM VIDEO");
        title.setTextColor(Color.WHITE);
        title.setTextSize(18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        bar.addView(title);

        TextView sub = new TextView(this);
        sub.setText("  محرر");
        sub.setTextColor(MUTED);
        sub.setTextSize(13);
        bar.addView(sub);

        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
        bar.addView(spacer);

        Button export = new Button(this);
        export.setText("تصدير");
        export.setTextColor(Color.BLACK);
        export.setTypeface(Typeface.DEFAULT_BOLD);
        export.setBackground(rounded(ACCENT, 20));
        export.setPadding(dp(20), dp(4), dp(20), dp(4));
        export.setAllCaps(false);
        export.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { selectTool(TOOL_EXPORT); }
        });
        bar.addView(export);
        return bar;
    }

    private View buildPreview() {
        FrameLayout frame = new FrameLayout(this);
        previewFrame = frame;
        // عشان الإصبع الثاني في القرص يوصل لنفس العنصر حتى لو برا حدوده.
        frame.setMotionEventSplittingEnabled(false);
        frame.setBackgroundColor(Color.BLACK);
        frame.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(340)));

        // خلفية ضبابية للمعاينة: صورة مصغرة جداً من الفيديو ممدودة
        // (التصغير الشديد + التمديد = تمويه)، ورا الفيديو نفسه.
        blurBgView = new ImageView(this);
        blurBgView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        blurBgView.setColorFilter(0x55000000,
                android.graphics.PorterDuff.Mode.SRC_OVER);
        blurBgView.setVisibility(View.GONE);
        blurBgView.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        frame.addView(blurBgView);

        // خلفيات متدرجة مولّدة داخل التطبيق، بدون تنزيل صور.
        gradientBgView = new View(this);
        gradientBgView.setVisibility(View.GONE);
        gradientBgView.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));
        frame.addView(gradientBgView);

        textureView = new TextureView(this);
        FrameLayout.LayoutParams vp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT);
        vp.gravity = Gravity.CENTER;
        textureView.setLayoutParams(vp);
        textureView.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override public void onSurfaceTextureAvailable(
                    SurfaceTexture surface, int width, int height) {
                previewSurface = surface;
                if (currentPreviewUri != null) startPlayer(currentPreviewUri);
            }
            @Override public void onSurfaceTextureSizeChanged(
                    SurfaceTexture surface, int width, int height) { }
            @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) {
                previewSurface = null;
                releasePlayer();
                return true;
            }
            @Override public void onSurfaceTextureUpdated(SurfaceTexture surface) { }
        });
        frame.addView(textureView);

        stickerOverlay = new ImageView(this);
        stickerOverlay.setScaleType(ImageView.ScaleType.FIT_CENTER);
        stickerOverlay.setVisibility(View.GONE);
        frame.addView(stickerOverlay);

        emojiOverlay = new TextView(this);
        emojiOverlay.setGravity(Gravity.CENTER);
        emojiOverlay.setVisibility(View.GONE);
        frame.addView(emojiOverlay);

        textOverlay = new TextView(this);
        textOverlay.setTextColor(Color.WHITE);
        textOverlay.setTypeface(Typeface.DEFAULT_BOLD);
        textOverlay.setTextSize(18);
        textOverlay.setGravity(Gravity.CENTER);
        textOverlay.setBackground(rounded(0x8C000000, 12));
        textOverlay.setPadding(dp(14), dp(6), dp(14), dp(6));
        textOverlay.setVisibility(View.GONE);
        frame.addView(textOverlay);
        refreshTextOverlay();
        refreshStickerOverlay();
        refreshEmojiOverlay();

        playButton = new Button(this);
        playButton.setText("▶");
        playButton.setTextColor(Color.WHITE);
        playButton.setTextSize(17);
        playButton.setAllCaps(false);
        playButton.setBackground(rounded(0x66000000, 28));
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(dp(48), dp(48));
        pp.gravity = Gravity.BOTTOM | Gravity.START;
        pp.setMargins(dp(12), 0, 0, dp(12));
        playButton.setLayoutParams(pp);
        playButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (clips.isEmpty()) { toast("اختار فيديو أول"); return; }
                if (player == null) {
                    previewClip(0);
                } else if (player.isPlaying()) {
                    player.pause();
                    playButton.setText("▶");
                } else {
                    player.start();
                    playButton.setText("⏸");
                }
            }
        });
        frame.addView(playButton);
        makeDraggable(textOverlay, 0);
        makeDraggable(stickerOverlay, 1);
        makeDraggable(emojiOverlay, 2);
        return frame;
    }

    private void releasePlayer() {
        if (player != null) {
            try { player.stop(); } catch (Exception ignored) { }
            player.release();
            player = null;
        }
    }

    private void startPlayer(Uri uri) {
        if (previewSurface == null) return;
        releasePlayer();
        try {
            player = new MediaPlayer();
            player.setSurface(new Surface(previewSurface));
            player.setDataSource(this, uri);
            player.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override public void onPrepared(MediaPlayer mp) {
                    lastVideoW = mp.getVideoWidth();
                    lastVideoH = mp.getVideoHeight();
                    fitPreview(lastVideoW, lastVideoH);
                    mp.start();
                    startMotionPreview();
                    playButton.setText("⏸");
                }
            });
            player.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer mp) {
                    playButton.setText("▶");
                }
            });
            player.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override public boolean onError(MediaPlayer mp, int what, int extra) {
                    playButton.setText("▶");
                    return true;
                }
            });
            player.prepareAsync();
        } catch (Exception e) {
            releasePlayer();
            toast("ما قدرت أعاين الفيديو");
        }
    }

    /** يحفظ نسبة عرض الفيديو في المعاينة بدل تمديده على الإطار. */
    private void fitPreview(int videoW, int videoH) {
        if (textureView == null || videoW <= 0 || videoH <= 0) return;
        int viewW = textureView.getWidth();
        int viewH = textureView.getHeight();
        if (viewW <= 0 || viewH <= 0) return;
        float viewAspect = viewW / (float) viewH;
        float videoAspect = videoW / (float) videoH;
        float scaleX = 1f;
        float scaleY = 1f;
        if (videoAspect > viewAspect) {
            scaleY = viewAspect / videoAspect;
        } else {
            scaleX = videoAspect / viewAspect;
        }
        android.graphics.Matrix matrix = new android.graphics.Matrix();
        matrix.setScale(scaleX, scaleY, viewW / 2f, viewH / 2f);
        textureView.setTransform(matrix);
    }

    /** مكان وحجم ولون النص في المعاينة، زي التصدير تقريباً. */
    private void refreshTextOverlay() {
        if (textOverlay == null) return;
        if (textStyle == 1) {
            int bgColor = TEXT_COLORS[textColorIndex];
            textOverlay.setBackground(rounded(bgColor, 12));
            double lum = 0.299 * Color.red(bgColor)
                    + 0.587 * Color.green(bgColor) + 0.114 * Color.blue(bgColor);
            textOverlay.setTextColor(lum > 140 ? Color.BLACK : Color.WHITE);
            textOverlay.setShadowLayer(0, 0, 0, Color.TRANSPARENT);
        } else if (textStyle == 2) {
            textOverlay.setBackgroundColor(Color.TRANSPARENT);
            textOverlay.setTextColor(TEXT_COLORS[textColorIndex]);
            textOverlay.setShadowLayer(7, 0, 0, Color.BLACK);
        } else {
            textOverlay.setBackground(rounded(0x8C000000, 12));
            textOverlay.setTextColor(TEXT_COLORS[textColorIndex]);
            textOverlay.setShadowLayer(0, 0, 0, Color.TRANSPARENT);
        }
        textOverlay.setTextSize(18 * textSizeScale);
        textOverlay.setTypeface(fontFor(textFont));
        FrameLayout.LayoutParams op = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT);
        op.gravity = Gravity.TOP | Gravity.LEFT;
        textOverlay.setLayoutParams(op);
        textOverlay.setRotation(textRotation);
        positionOverlay(textOverlay, textFreeX, textFreeY);
    }

    /** نفس أنماط خط التصدير، من خطوط نظام الجهاز. */
    static Typeface fontFor(int font) {
        switch (font) {
            case 0:
                return Typeface.DEFAULT;
            case 2:
                return Typeface.create("serif", Typeface.BOLD);
            case 3:
                return Typeface.create("cursive", Typeface.BOLD_ITALIC);
            case 1:
            default:
                return Typeface.DEFAULT_BOLD;
        }
    }

    /** مكان افتراضي (نسبة من الإطار) لأزرار أعلى/وسط/أسفل. */
    private static float presetY(int position, boolean isText) {
        if (position == 0) return isText ? 0.12f : 0.16f;
        if (position == 1) return 0.5f;
        return isText ? 0.88f : 0.84f;
    }

    /**
     * مستطيل المعاينة الذي تُحسب منه نسب الأماكن الحرة:
     * مع نسبة أبعاد جاهزة الإطار كله هو إطار الإخراج، ومع «أصلي»
     * المستطيل هو منطقة الفيديو الفعلية داخل الإطار.
     */
    private android.graphics.RectF previewRect() {
        int fw = previewFrame == null ? 0 : previewFrame.getWidth();
        int fh = previewFrame == null ? 0 : previewFrame.getHeight();
        if (fw <= 0 || fh <= 0) return new android.graphics.RectF(0, 0, 1, 1);
        if (aspectRatio != 0 || lastVideoW <= 0 || lastVideoH <= 0) {
            return new android.graphics.RectF(0, 0, fw, fh);
        }
        float scale = Math.min(fw / (float) lastVideoW, fh / (float) lastVideoH);
        float w = lastVideoW * scale;
        float h = lastVideoH * scale;
        return new android.graphics.RectF((fw - w) / 2f, (fh - h) / 2f,
                (fw + w) / 2f, (fh + h) / 2f);
    }

    /** يحط مركز العنصر عند النسبة (fx, fy) من مستطيل المعاينة. */
    private void positionOverlay(final View view, final float fx, final float fy) {
        if (view == null) return;
        view.post(new Runnable() {
            @Override public void run() {
                android.graphics.RectF r = previewRect();
                float cx = r.left + fx * r.width();
                float cy = r.top + fy * r.height();
                FrameLayout.LayoutParams lp =
                        (FrameLayout.LayoutParams) view.getLayoutParams();
                if (lp == null) return;
                lp.gravity = Gravity.TOP | Gravity.LEFT;
                lp.leftMargin = (int) (cx - view.getWidth() / 2f);
                lp.topMargin = (int) (cy - view.getHeight() / 2f);
                view.setLayoutParams(lp);
            }
        });
    }

    private void refreshAllOverlays() {
        refreshTextOverlay();
        refreshStickerOverlay();
        refreshEmojiOverlay();
    }

    /**
     * سحب حر بإصبع واحد + تكبير/تصغير بالقرص بإصبعين:
     * kind ‏0 نص، 1 ملصق، 2 إيموجي. المكان والحجم بيتحفظوا
     * وبيتطبقوا في التصدير، ومنزلقات الحجم بتتزامن مع القرص.
     */
    private void makeDraggable(final View view, final int kind) {
        view.setOnTouchListener(new View.OnTouchListener() {
            private int activePointerId = MotionEvent.INVALID_POINTER_ID;
            private float grabDx;
            private float grabDy;
            private boolean pinching = false;
            private float pinchStartSpan = 1f;
            private float pinchStartSize = 1f;
            private float pinchStartMidX;
            private float pinchStartMidY;
            private float pinchStartFx;
            private float pinchStartFy;
            private float pinchStartAngle;
            private float pinchStartRotation;

            private float frameX(View v, MotionEvent e, int index) {
                return v.getLeft() + e.getX(index);
            }

            private float frameY(View v, MotionEvent e, int index) {
                return v.getTop() + e.getY(index);
            }

            private float span(View v, MotionEvent e) {
                float dx = frameX(v, e, 0) - frameX(v, e, 1);
                float dy = frameY(v, e, 0) - frameY(v, e, 1);
                return (float) Math.sqrt(dx * dx + dy * dy);
            }

            private float angle(View v, MotionEvent e) {
                float dx = frameX(v, e, 1) - frameX(v, e, 0);
                float dy = frameY(v, e, 1) - frameY(v, e, 0);
                return (float) Math.toDegrees(Math.atan2(dy, dx));
            }

            private void beginDrag(View v, MotionEvent e, int index) {
                android.graphics.RectF r = previewRect();
                float[] cur = freePos(kind);
                activePointerId = e.getPointerId(index);
                grabDx = frameX(v, e, index)
                        - (r.left + cur[0] * r.width());
                grabDy = frameY(v, e, index)
                        - (r.top + cur[1] * r.height());
            }

            private void finishGesture(boolean announce) {
                activePointerId = MotionEvent.INVALID_POINTER_ID;
                pinching = false;
                if (view.getParent() != null) {
                    view.getParent().requestDisallowInterceptTouchEvent(false);
                }
                if (announce) {
                    setStatus("اتظبط العنصر: مكانه وحجمه ودورانه حيطلعوا كدا في التصدير");
                    refreshSummary();
                }
            }

            @Override public boolean onTouch(View v, MotionEvent e) {
                if (previewFrame == null) return false;
                android.graphics.RectF r = previewRect();
                int action = e.getActionMasked();
                int actionIndex = e.getActionIndex();

                if (action == MotionEvent.ACTION_DOWN) {
                    if (v.getParent() != null) {
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    pinching = false;
                    beginDrag(v, e, 0);
                    return true;
                }

                if (action == MotionEvent.ACTION_POINTER_DOWN
                        && e.getPointerCount() >= 2) {
                    pinching = true;
                    pinchStartSpan = Math.max(1f, span(v, e));
                    pinchStartSize = overlaySize(kind);
                    pinchStartMidX = (frameX(v, e, 0) + frameX(v, e, 1)) / 2f;
                    pinchStartMidY = (frameY(v, e, 0) + frameY(v, e, 1)) / 2f;
                    float[] cur = freePos(kind);
                    pinchStartFx = cur[0];
                    pinchStartFy = cur[1];
                    pinchStartAngle = angle(v, e);
                    pinchStartRotation = overlayRotation(kind);
                    return true;
                }

                if (action == MotionEvent.ACTION_MOVE) {
                    if (pinching && e.getPointerCount() >= 2) {
                        float ratio = span(v, e) / pinchStartSpan;
                        setOverlaySize(kind, pinchStartSize * ratio);
                        float delta = angle(v, e) - pinchStartAngle;
                        while (delta > 180f) delta -= 360f;
                        while (delta < -180f) delta += 360f;
                        setOverlayRotation(kind,
                                pinchStartRotation + delta);
                        float midX = (frameX(v, e, 0) + frameX(v, e, 1)) / 2f;
                        float midY = (frameY(v, e, 0) + frameY(v, e, 1)) / 2f;
                        float fx = pinchStartFx
                                + (midX - pinchStartMidX) / r.width();
                        float fy = pinchStartFy
                                + (midY - pinchStartMidY) / r.height();
                        fx = Math.max(0.03f, Math.min(0.97f, fx));
                        fy = Math.max(0.03f, Math.min(0.97f, fy));
                        setFreePos(kind, fx, fy);
                        refreshOverlay(kind);
                        return true;
                    }
                    int index = e.findPointerIndex(activePointerId);
                    if (index < 0) index = 0;
                    float fx = (frameX(v, e, index) - grabDx - r.left)
                            / r.width();
                    float fy = (frameY(v, e, index) - grabDy - r.top)
                            / r.height();
                    fx = Math.max(0.03f, Math.min(0.97f, fx));
                    fy = Math.max(0.03f, Math.min(0.97f, fy));
                    setFreePos(kind, fx, fy);
                    positionOverlay(v, fx, fy);
                    return true;
                }

                if (action == MotionEvent.ACTION_POINTER_UP) {
                    if (pinching && e.getPointerCount() == 2) {
                        // كمّل سحب بالإصبع الباقي بدون قفزة في المكان.
                        pinching = false;
                        int remaining = actionIndex == 0 ? 1 : 0;
                        beginDrag(v, e, remaining);
                    }
                    return true;
                }

                if (action == MotionEvent.ACTION_UP) {
                    finishGesture(true);
                    return true;
                }
                if (action == MotionEvent.ACTION_CANCEL) {
                    finishGesture(false);
                    return true;
                }
                return false;
            }
        });
    }

    private float overlaySize(int kind) {
        if (kind == 0) return textSizeScale;
        if (kind == 1) return stickerSize;
        return emojiSize;
    }

    /** يظبط حجم العنصر بعد القرص ويزامن منزلقه والمعاينة. */
    private void setOverlaySize(int kind, float size) {
        if (kind == 0) {
            textSizeScale = Math.max(0.5f, Math.min(2.2f, size));
            if (textSizeBar != null) {
                textSizeBar.setProgress(Math.max(0, Math.min(150,
                        (int) ((textSizeScale - 0.7f) * 100))));
            }
        } else if (kind == 1) {
            stickerSize = Math.max(0.08f, Math.min(0.95f, size));
            if (stickerSizeBar != null) {
                stickerSizeBar.setProgress(Math.max(0, Math.min(80,
                        (int) ((stickerSize - 0.15f) * 100))));
            }
        } else {
            emojiSize = Math.max(0.05f, Math.min(0.85f, size));
            if (emojiSizeBar != null) {
                emojiSizeBar.setProgress(Math.max(0, Math.min(77,
                        (int) ((emojiSize - 0.08f) * 100))));
            }
        }
    }

    private void refreshOverlay(int kind) {
        if (kind == 0) refreshTextOverlay();
        else if (kind == 1) refreshStickerOverlay();
        else refreshEmojiOverlay();
    }

    private float[] freePos(int kind) {
        if (kind == 0) return new float[]{textFreeX, textFreeY};
        if (kind == 1) return new float[]{stickerFreeX, stickerFreeY};
        return new float[]{emojiFreeX, emojiFreeY};
    }

    private void setFreePos(int kind, float fx, float fy) {
        if (kind == 0) { textFreeX = fx; textFreeY = fy; }
        else if (kind == 1) { stickerFreeX = fx; stickerFreeY = fy; }
        else { emojiFreeX = fx; emojiFreeY = fy; }
    }

    private float overlayRotation(int kind) {
        if (kind == 0) return textRotation;
        if (kind == 1) return stickerRotation;
        return emojiRotation;
    }

    /** يظبط دوران العنصر، وبيلصق في الزوايا المستقيمة لو قرب منها. */
    private void setOverlayRotation(int kind, float deg) {
        while (deg > 180f) deg -= 360f;
        while (deg < -180f) deg += 360f;
        float[] snaps = {0f, 90f, -90f, 180f, -180f};
        for (float s : snaps) {
            if (Math.abs(deg - s) < 5f) { deg = s == -180f ? 180f : s; break; }
        }
        if (kind == 0) textRotation = deg;
        else if (kind == 1) stickerRotation = deg;
        else emojiRotation = deg;
    }

    /** مكان وحجم الملصق في المعاينة. */
    private void refreshStickerOverlay() {
        if (stickerOverlay == null) return;
        int widthPx = (int) (getResources().getDisplayMetrics().widthPixels
                * stickerSize);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                widthPx, FrameLayout.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        stickerOverlay.setLayoutParams(lp);
        stickerOverlay.setAdjustViewBounds(true);
        stickerOverlay.setRotation(stickerRotation);
        positionOverlay(stickerOverlay, stickerFreeX, stickerFreeY);
    }

    /** مكان وحجم الإيموجي في المعاينة. */
    private void refreshEmojiOverlay() {
        if (emojiOverlay == null) return;
        emojiOverlay.setTextSize(30 + emojiSize * 160);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        emojiOverlay.setLayoutParams(lp);
        emojiOverlay.setRotation(emojiRotation);
        positionOverlay(emojiOverlay, emojiFreeX, emojiFreeY);
    }

    /** شكل إطار المعاينة حسب نسبة الأبعاد المختارة للتصدير. */
    private void refreshPreviewAspect() {
        if (previewFrame == null) return;
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int w;
        int h;
        if (aspectRatio == 1) {
            h = dp(430);
            w = h * 9 / 16;
        } else if (aspectRatio == 2) {
            w = Math.min(screenW - dp(32), dp(340));
            h = w;
        } else if (aspectRatio == 3) {
            w = screenW;
            h = w * 9 / 16;
        } else {
            w = screenW;
            h = dp(340);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        previewFrame.setLayoutParams(lp);
        previewFrame.post(new Runnable() {
            @Override public void run() { refreshAllOverlays(); }
        });
        refreshBlurPreview();
        if (lastVideoW > 0 && textureView != null) {
            textureView.post(new Runnable() {
                @Override public void run() {
                    fitPreview(lastVideoW, lastVideoH);
                }
            });
        }
    }

    private final Runnable motionRunnable = new Runnable() {
        @Override public void run() {
            updateMotionPreview();
            if (motionEffect != 0) {
                motionHandler.postDelayed(this, 50);
            } else {
                motionLoopRunning = false;
            }
        }
    };

    private void startMotionPreview() {
        if (motionEffect == 0 || motionLoopRunning) return;
        motionLoopRunning = true;
        motionHandler.post(motionRunnable);
    }

    /** معاينة تقريبية للتأثير الحركي على TextureView. */
    private void updateMotionPreview() {
        if (textureView == null) return;
        if (motionEffect == 0) {
            textureView.setScaleX(1f);
            textureView.setScaleY(1f);
            textureView.setTranslationX(0f);
            textureView.setTranslationY(0f);
            return;
        }
        float frac = 0f;
        double posSec = 0;
        try {
            if (player != null && player.getDuration() > 0) {
                frac = player.getCurrentPosition()
                        / (float) player.getDuration();
                posSec = player.getCurrentPosition() / 1000.0;
            }
        } catch (Exception ignored) { }
        float zoom = 1f;
        float tx = 0f;
        float ty = 0f;
        if (motionEffect == 1) {
            zoom = 1f + 0.25f * frac;
        } else if (motionEffect == 2) {
            zoom = 1.25f - 0.25f * frac;
        } else if (motionEffect == 3) {
            zoom = 1.06f;
            tx = (float) (Math.sin(posSec * 13.0) * dp(6));
            ty = (float) (Math.cos(posSec * 17.0) * dp(5));
        }
        textureView.setScaleX(zoom);
        textureView.setScaleY(zoom);
        textureView.setTranslationX(tx);
        textureView.setTranslationY(ty);
    }

    /** معاينة الفلتر على TextureView بمصفوفة ألوان تقارب shader التصدير. */
    private void applyFilterPreview() {
        if (textureView == null) return;
        ColorMatrix sat = new ColorMatrix();
        sat.setSaturation(saturation);
        float rScale = 1f + temperature * 0.12f;
        float gScale = 1f + temperature * 0.03f;
        float bScale = 1f - temperature * 0.12f;
        ColorMatrix temp = new ColorMatrix(new float[]{
                rScale, 0, 0, 0, temperature * 10f,
                0, gScale, 0, 0, temperature * 3f,
                0, 0, bScale, 0, -temperature * 10f,
                0, 0, 0, 1, 0});
        float offset = brightness * 255f + (1f - contrast) * 127.5f
                + fadeLift * 255f * 0.5f;
        float scale = contrast * (1f - fadeLift * 0.5f);
        ColorMatrix cb = new ColorMatrix(new float[]{
                scale, 0, 0, 0, offset,
                0, scale, 0, 0, offset,
                0, 0, scale, 0, offset,
                0, 0, 0, 1, 0});
        ColorMatrix m = new ColorMatrix();
        m.postConcat(temp);
        m.postConcat(sat);
        m.postConcat(cb);
        Paint paint = new Paint();
        paint.setColorFilter(new ColorMatrixColorFilter(m));
        textureView.setLayerType(View.LAYER_TYPE_HARDWARE, paint);
    }

    private View buildTimeline() {
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setBackgroundColor(0xFF121218);
        scroll.setHorizontalScrollBarEnabled(false);
        clipsRow = new LinearLayout(this);
        clipsRow.setOrientation(LinearLayout.HORIZONTAL);
        clipsRow.setPadding(dp(10), dp(8), dp(10), dp(8));
        scroll.addView(clipsRow);
        return scroll;
    }

    private void refreshTimeline() {
        clipsRow.removeAllViews();

        LinearLayout addTile = new LinearLayout(this);
        addTile.setOrientation(LinearLayout.VERTICAL);
        addTile.setGravity(Gravity.CENTER);
        addTile.setBackground(rounded(CARD, 10));
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(dp(58), dp(76));
        addLp.setMargins(0, 0, dp(8), 0);
        addTile.setLayoutParams(addLp);
        TextView plus = new TextView(this);
        plus.setText("+");
        plus.setTextColor(ACCENT);
        plus.setTextSize(30);
        plus.setTypeface(Typeface.DEFAULT);
        plus.setGravity(Gravity.CENTER);
        addTile.addView(plus);
        TextView addLabel = new TextView(this);
        addLabel.setText("إضافة");
        addLabel.setTextColor(MUTED);
        addLabel.setTextSize(11);
        addLabel.setGravity(Gravity.CENTER);
        addTile.addView(addLabel);
        addTile.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickVideos(); }
        });
        clipsRow.addView(addTile);

        for (int i = 0; i < clips.size(); i++) {
            final int index = i;
            LinearLayout tile = new LinearLayout(this);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER);
            tile.setBackground(rounded(CARD, 10));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(58), dp(76));
            lp.setMargins(0, 0, dp(8), 0);
            tile.setLayoutParams(lp);

            final ImageView thumb = new ImageView(this);
            thumb.setLayoutParams(new LinearLayout.LayoutParams(dp(50), dp(50)));
            thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.setBackgroundColor(Color.BLACK);
            tile.addView(thumb);

            final TextView dur = new TextView(this);
            dur.setTextColor(MUTED);
            dur.setTextSize(11);
            dur.setGravity(Gravity.CENTER);
            dur.setText((i + 1) + "");
            tile.addView(dur);

            tile.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    previewClip(index);
                }
            });
            clipsRow.addView(tile);
            loadThumbnail(clips.get(i), thumb, dur, i + 1);
        }
        if (mergeInfo != null) {
            mergeInfo.setText(clips.isEmpty()
                    ? "أضف فيديو واحد أو أكثر."
                    : "المقاطع: " + clips.size() + " — حتندمج بالترتيب الظاهر في الخط الزمني عند التصدير.");
        }
    }

    private void loadThumbnail(final Uri uri, final ImageView thumb,
                               final TextView dur, final int number) {
        new Thread(new Runnable() {
            @Override public void run() {
                MediaMetadataRetriever r = new MediaMetadataRetriever();
                try {
                    r.setDataSource(MainActivity.this, uri);
                    final Bitmap bmp = r.getFrameAtTime(1000000,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                    String durStr = r.extractMetadata(
                            MediaMetadataRetriever.METADATA_KEY_DURATION);
                    long ms = 0;
                    try { ms = Long.parseLong(durStr); } catch (Exception ignored) { }
                    final String label = number + " • " + formatDuration(ms);
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (bmp != null) thumb.setImageBitmap(bmp);
                            dur.setText(label);
                        }
                    });
                } catch (Exception ignored) {
                } finally {
                    try { r.release(); } catch (Exception ignored) { }
                }
            }
        }).start();
    }

    private String formatDuration(long ms) {
        long sec = ms / 1000;
        return String.format(Locale.US, "%d:%02d", sec / 60, sec % 60);
    }


    /**
     * أيقونة أداة مرسومة بالـ Canvas بخط أبيض بسيط زي كاب كت،
     * بدون إيموجي ملون. kind هو ترتيب الأداة في الشريط السفلي.
     */
    private static class IconView extends View {
        private final int kind;
        private int color = 0xFFB8B8C2;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        IconView(android.content.Context context, int kind) {
            super(context);
            this.kind = kind;
        }

        void setIconColor(int c) {
            color = c;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float w = getWidth();
            float h = getHeight();
            float u = Math.min(w, h) / 24f;   // شبكة 24x24
            float ox = (w - 24f * u) / 2f;
            float oy = (h - 24f * u) / 2f;
            paint.setColor(color);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.8f * u);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            canvas.save();
            canvas.translate(ox, oy);
            canvas.scale(u, u);
            switch (kind) {
                case 0: // قوالب: شبكة مربعات
                    roundRect(canvas, 3.5f, 3.5f, 10.5f, 10.5f);
                    roundRect(canvas, 13.5f, 3.5f, 20.5f, 10.5f);
                    roundRect(canvas, 3.5f, 13.5f, 10.5f, 20.5f);
                    roundRect(canvas, 13.5f, 13.5f, 20.5f, 20.5f);
                    break;
                case 1: // قص: مقص
                    canvas.drawCircle(6f, 6f, 2.6f, paint);
                    canvas.drawCircle(6f, 18f, 2.6f, paint);
                    line(canvas, 8.2f, 7.6f, 20f, 19f);
                    line(canvas, 8.2f, 16.4f, 20f, 5f);
                    break;
                case 2: // دمج: إطاران متداخلان
                    roundRect(canvas, 3.5f, 7f, 15.5f, 20.5f);
                    Path p2 = new Path();
                    p2.moveTo(8.5f, 7f);
                    p2.lineTo(8.5f, 5.5f);
                    p2.quadTo(8.5f, 3.5f, 10.5f, 3.5f);
                    p2.lineTo(18.5f, 3.5f);
                    p2.quadTo(20.5f, 3.5f, 20.5f, 5.5f);
                    p2.lineTo(20.5f, 15.5f);
                    p2.quadTo(20.5f, 17.5f, 18.5f, 17.5f);
                    p2.lineTo(15.5f, 17.5f);
                    canvas.drawPath(p2, paint);
                    break;
                case 3: // نص: حرف T
                    line(canvas, 4f, 5f, 20f, 5f);
                    line(canvas, 12f, 5f, 12f, 20f);
                    break;
                case 4: // ملصق: وجه مبتسم
                    canvas.drawCircle(12f, 12f, 8.5f, paint);
                    dot(canvas, 8.8f, 10f);
                    dot(canvas, 15.2f, 10f);
                    canvas.drawArc(new RectF(7.5f, 10.5f, 16.5f, 17.5f),
                            20f, 140f, false, paint);
                    break;
                case 5: // فلتر: دائرتان متداخلتان
                    canvas.drawCircle(9.5f, 12f, 6f, paint);
                    canvas.drawCircle(15.5f, 12f, 6f, paint);
                    break;
                case 6: // تعديل: منزلقات
                    line(canvas, 4f, 7f, 20f, 7f);
                    line(canvas, 4f, 12f, 20f, 12f);
                    line(canvas, 4f, 17f, 20f, 17f);
                    knob(canvas, 15f, 7f);
                    knob(canvas, 8f, 12f);
                    knob(canvas, 17f, 17f);
                    break;
                case 7: // موسيقى: نوتة
                    line(canvas, 9f, 18f, 9f, 5f);
                    line(canvas, 18f, 16f, 18f, 3.5f);
                    line(canvas, 9f, 5f, 18f, 3.5f);
                    canvas.drawCircle(6.6f, 18f, 2.4f, paint);
                    canvas.drawCircle(15.6f, 16f, 2.4f, paint);
                    break;
                case 8: // سرعة: عداد
                    canvas.drawArc(new RectF(3.5f, 5f, 20.5f, 22f),
                            180f, 180f, false, paint);
                    line(canvas, 12f, 13.5f, 16.5f, 8.5f);
                    dot(canvas, 12f, 13.5f);
                    line(canvas, 4f, 19f, 20f, 19f);
                    break;
                case 9: // أبعاد: إطار قص
                    line(canvas, 7f, 3.5f, 7f, 17f);
                    line(canvas, 7f, 17f, 20.5f, 17f);
                    line(canvas, 17f, 7f, 17f, 20.5f);
                    line(canvas, 3.5f, 7f, 17f, 7f);
                    break;
                case 10: // حركة: نجمة رباعية
                    Path star = new Path();
                    star.moveTo(12f, 3f);
                    star.quadTo(13.2f, 10.8f, 21f, 12f);
                    star.quadTo(13.2f, 13.2f, 12f, 21f);
                    star.quadTo(10.8f, 13.2f, 3f, 12f);
                    star.quadTo(10.8f, 10.8f, 12f, 3f);
                    star.close();
                    canvas.drawPath(star, paint);
                    break;
                case 11: // صوت: ميكروفون
                    roundRect(canvas, 9f, 3f, 15f, 14f);
                    canvas.drawArc(new RectF(5.5f, 8f, 18.5f, 19f),
                            0f, 180f, false, paint);
                    line(canvas, 12f, 19f, 12f, 21.5f);
                    break;
                default: // تصدير: سهم طالع من صينية
                    line(canvas, 12f, 15f, 12f, 4f);
                    Path arrow = new Path();
                    arrow.moveTo(6.5f, 9f);
                    arrow.lineTo(12f, 3.5f);
                    arrow.lineTo(17.5f, 9f);
                    canvas.drawPath(arrow, paint);
                    Path tray = new Path();
                    tray.moveTo(4f, 15f);
                    tray.lineTo(4f, 19f);
                    tray.quadTo(4f, 20.5f, 5.5f, 20.5f);
                    tray.lineTo(18.5f, 20.5f);
                    tray.quadTo(20f, 20.5f, 20f, 19f);
                    tray.lineTo(20f, 15f);
                    canvas.drawPath(tray, paint);
                    break;
            }
            canvas.restore();
        }

        private void line(Canvas c, float x1, float y1, float x2, float y2) {
            c.drawLine(x1, y1, x2, y2, paint);
        }

        private void roundRect(Canvas c, float l, float t, float r, float b) {
            c.drawRoundRect(new RectF(l, t, r, b), 2f, 2f, paint);
        }

        private void dot(Canvas c, float x, float y) {
            Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
            fill.setColor(color);
            fill.setStyle(Paint.Style.FILL);
            c.drawCircle(x, y, 1.15f, fill);
        }

        private void knob(Canvas c, float x, float y) {
            Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
            fill.setColor(0xFF101016);
            fill.setStyle(Paint.Style.FILL);
            c.drawCircle(x, y, 2.3f, fill);
            c.drawCircle(x, y, 2.3f, paint);
        }
    }

    private View buildToolbar() {
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setBackgroundColor(0xFF101016);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(4), dp(6), dp(4), dp(8));
        String[] tools = {"قوالب", "قص", "دمج", "نص", "ملصق", "فلتر",
                "تعديل", "موسيقى", "سرعة", "أبعاد", "حركة", "صوت", "تصدير"};
        for (int i = 0; i < tools.length; i++) {
            final int index = i;
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER);
            cell.setClickable(true);
            cell.setFocusable(true);
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(dp(62), dp(66));
            lp.setMargins(dp(1), 0, dp(1), 0);
            cell.setLayoutParams(lp);

            IconView icon = new IconView(this, i);
            icon.setLayoutParams(new LinearLayout.LayoutParams(dp(30), dp(30)));
            cell.addView(icon);

            TextView label = new TextView(this);
            label.setText(tools[i]);
            label.setTextSize(11);
            label.setGravity(Gravity.CENTER);
            label.setPadding(0, dp(3), 0, 0);
            cell.addView(label);

            cell.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { selectTool(index); }
            });
            toolButtons.add(cell);
            toolIcons.add(icon);
            toolLabels.add(label);
            row.addView(cell);
        }
        scroll.addView(row);
        return scroll;
    }

    private void selectTool(int index) {
        for (int i = 0; i < panels.size(); i++) {
            View scroll = (View) panels.get(i).getParent();
            if (scroll != null) {
                scroll.setVisibility(i == index ? View.VISIBLE : View.GONE);
            }
        }
        for (int i = 0; i < toolButtons.size(); i++) {
            boolean selected = i == index;
            toolButtons.get(i).setBackground(
                    rounded(selected ? CARD : 0xFF101016, 14));
            toolIcons.get(i).setIconColor(selected ? Color.WHITE : MUTED);
            toolLabels.get(i).setTextColor(selected ? ACCENT : MUTED);
            toolLabels.get(i).setTypeface(selected
                    ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
        if (index == TOOL_EXPORT) refreshSummary();
    }

    // ------------------------------------------------------------ panels

    private LinearLayout panelBase(String title) {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(14), dp(10), dp(14), dp(12));
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(Color.WHITE);
        t.setTextSize(16);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        panel.addView(t);
        return panel;
    }

    private TextView note(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(MUTED);
        t.setTextSize(12);
        t.setPadding(0, dp(6), 0, dp(2));
        return t;
    }

    private TextView sectionHeader(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(ACCENT);
        t.setTextSize(15);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(14), 0, dp(2));
        return t;
    }

    private EditText input(String hint, boolean numeric) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(MUTED);
        e.setTextColor(Color.WHITE);
        e.setBackground(rounded(CARD, 10));
        e.setPadding(dp(14), dp(12), dp(14), dp(12));
        if (numeric) {
            e.setInputType(InputType.TYPE_CLASS_NUMBER
                    | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(10), 0, 0);
        e.setLayoutParams(lp);
        return e;
    }

    private Button actionButton(String text, boolean primary) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(15);
        b.setAllCaps(false);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        if (primary) {
            b.setTextColor(Color.BLACK);
            b.setBackground(rounded(ACCENT, 14));
        } else {
            b.setTextColor(Color.WHITE);
            b.setBackground(rounded(CARD, 14));
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(50));
        lp.setMargins(0, dp(12), 0, 0);
        b.setLayoutParams(lp);
        return b;
    }

    /** صف أزرار اختيار واحد (chips) يرجع قائمة الأزرار للتظليل. */
    private List<Button> chipRow(LinearLayout panel, String[] labels,
                                 final int[] selectedHolder,
                                 final Runnable onChange) {
        final List<Button> chips = new ArrayList<Button>();
        LinearLayout row = null;
        int perRow = labels.length > 5 ? 4 : labels.length;
        for (int i = 0; i < labels.length; i++) {
            if (i % perRow == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setPadding(0, dp(10), 0, 0);
                panel.addView(row);
            }
            final int index = i;
            Button chip = new Button(this);
            chip.setText(labels[i]);
            chip.setTextSize(14);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, dp(42), 1f);
            lp.setMargins(dp(3), 0, dp(3), 0);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    selectedHolder[0] = index;
                    refreshChips(chips, index);
                    if (onChange != null) onChange.run();
                    refreshSummary();
                }
            });
            chips.add(chip);
            row.addView(chip);
        }
        refreshChips(chips, selectedHolder[0]);
        return chips;
    }

    private void refreshChips(List<Button> chips, int selected) {
        for (int i = 0; i < chips.size(); i++) {
            Button chip = chips.get(i);
            if (i == selected) {
                chip.setTextColor(Color.BLACK);
                chip.setTypeface(Typeface.DEFAULT_BOLD);
                chip.setBackground(rounded(ACCENT, 12));
            } else {
                chip.setTextColor(Color.WHITE);
                chip.setTypeface(Typeface.DEFAULT);
                chip.setBackground(rounded(CARD, 12));
            }
        }
    }

    private interface IntCallback {
        void accept(int value);
    }

    /** منزلق مع عنوان وقيمة. onChange يستلم القيمة الحالية. */
    private SeekBar sliderRow(LinearLayout panel, String label,
                              int max, int progress,
                              final IntCallback onChange) {
        final TextView title = note(label);
        panel.addView(title);
        SeekBar bar = new SeekBar(this);
        bar.setMax(max);
        bar.setProgress(progress);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(2), 0, dp(6));
        bar.setLayoutParams(lp);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(
                    SeekBar seekBar, int value, boolean fromUser) {
                if (fromUser && onChange != null) onChange.accept(value);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                refreshSummary();
            }
        });
        panel.addView(bar);
        return bar;
    }


    private LinearLayout buildTemplatesPanel() {
        LinearLayout panel = panelBase("قوالب جاهزة");
        panel.addView(note("ضغطة واحدة تطبق الشكل كله. عدّل بعدها من الأدوات."));
        panel.addView(sectionHeader("قوالبك"));
        panel.addView(note("احفظ إعداداتك الحالية كقالب خاص بيك."));
        myTemplateNameInput = input("اسم قالبك (مثال: ستايل قناتي)", false);
        panel.addView(myTemplateNameInput);
        Button saveMine = actionButton("احفظ الإعدادات الحالية كقالب", true);
        saveMine.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { saveMyTemplate(); }
        });
        panel.addView(saveMine);
        myTemplatesBox = new LinearLayout(this);
        myTemplatesBox.setOrientation(LinearLayout.VERTICAL);
        panel.addView(myTemplatesBox);
        rebuildMyTemplates();

        for (int rowStart = 0; rowStart < TEMPLATES.length; rowStart += 2) {
            if (rowStart == 0) {
                panel.addView(sectionHeader("قوالب القرآن الكريم"));
                panel.addView(note("راجع الآية من مصحف موثوق قبل النشر."));
            } else if (rowStart == QURAN_TEMPLATE_COUNT) {
                addAyahSection(panel);
                panel.addView(sectionHeader("قوالب عامة"));
            }
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, dp(10), 0, 0);
            for (int i = rowStart; i < Math.min(rowStart + 2, TEMPLATES.length); i++) {
                final int index = i;
                Template t = TEMPLATES[i];
                Button card = new Button(this);
                card.setText(t.name + "\n" + t.desc);
                card.setTextSize(15);
                card.setTextColor(Color.WHITE);
                card.setTypeface(Typeface.DEFAULT_BOLD);
                card.setGravity(Gravity.CENTER);
                card.setAllCaps(false);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, dp(78), 1f);
                lp.setMargins(dp(4), 0, dp(4), 0);
                card.setLayoutParams(lp);
                card.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        applyTemplate(index);
                    }
                });
                templateCards.add(card);
                row.addView(card);
            }
            panel.addView(row);
        }
        refreshTemplateCards();
        panel.addView(note("القوالب بتظبط الشكل بس، ما بتمس مقاطعك."));
        return panel;
    }

    private void refreshTemplateCards() {
        for (int i = 0; i < templateCards.size(); i++) {
            GradientDrawable bg = rounded(TEMPLATES[i].cardColor, 16);
            if (i == appliedTemplate) {
                bg.setStroke(dp(3), ACCENT);
            } else {
                bg.setStroke(dp(1), 0xFF3A3A44);
            }
            templateCards.get(i).setBackground(bg);
        }
    }

    /** قسم الآيات الجاهزة: اختيار آية يركّبها نصاً على الفيديو. */
    private void addAyahSection(LinearLayout panel) {
        panel.addView(sectionHeader("آيات جاهزة"));
        panel.addView(note("اختار آية تتركب على الفيديو."));
        CheckBox refCheck = new CheckBox(this);
        refCheck.setText("إظهار المرجع تحت الآية");
        refCheck.setTextColor(Color.WHITE);
        refCheck.setChecked(true);
        refCheck.setPadding(0, dp(8), 0, 0);
        refCheck.setOnCheckedChangeListener(
                new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(
                    android.widget.CompoundButton b, boolean checked) {
                ayahShowReference = checked;
                if (appliedAyah >= 0) applyAyah(appliedAyah, false);
            }
        });
        panel.addView(refCheck);
        for (int rowStart = 0; rowStart < AYAHS.length; rowStart += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, dp(10), 0, 0);
            for (int i = rowStart; i < Math.min(rowStart + 2, AYAHS.length); i++) {
                final int index = i;
                Ayah a = AYAHS[i];
                Button card = new Button(this);
                card.setText(a.text + "\n[" + a.reference + "]");
                card.setTextSize(14);
                card.setTextColor(Color.WHITE);
                card.setGravity(Gravity.CENTER);
                card.setAllCaps(false);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, dp(78), 1f);
                lp.setMargins(dp(4), 0, dp(4), 0);
                card.setLayoutParams(lp);
                card.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        applyAyah(index, true);
                    }
                });
                ayahCards.add(card);
                row.addView(card);
            }
            panel.addView(row);
        }
        LinearLayout audioRow = new LinearLayout(this);
        audioRow.setOrientation(LinearLayout.HORIZONTAL);
        audioRow.setPadding(0, dp(12), 0, 0);
        Button listen = new Button(this);
        listen.setText("اسمع الآية");
        listen.setTextSize(15);
        listen.setTypeface(Typeface.DEFAULT_BOLD);
        listen.setTextColor(Color.BLACK);
        listen.setBackground(rounded(ACCENT, 14));
        listen.setAllCaps(false);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(
                0, dp(52), 1f);
        lp1.setMargins(dp(4), 0, dp(4), 0);
        listen.setLayoutParams(lp1);
        listen.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { listenAyah(); }
        });
        audioRow.addView(listen);
        Button mount = new Button(this);
        mount.setText("ركّب صوتها في التصدير");
        mount.setTextSize(15);
        mount.setTypeface(Typeface.DEFAULT_BOLD);
        mount.setTextColor(Color.WHITE);
        mount.setBackground(rounded(CARD, 14));
        mount.setAllCaps(false);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(
                0, dp(52), 1f);
        lp2.setMargins(dp(4), 0, dp(4), 0);
        mount.setLayoutParams(lp2);
        mount.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { mountAyahVoice(); }
        });
        audioRow.addView(mount);
        panel.addView(audioRow);
        panel.addView(note("الصوت نطق آلي من جهازك، ما تلاوة قارئ."));
        refreshAyahCards();
    }

    private void refreshAyahCards() {
        for (int i = 0; i < ayahCards.size(); i++) {
            GradientDrawable bg = rounded(0xFF0F3A2E, 16);
            if (i == appliedAyah) {
                bg.setStroke(dp(3), ACCENT);
            } else {
                bg.setStroke(dp(1), 0xFF3A3A44);
            }
            ayahCards.get(i).setBackground(bg);
        }
    }

    /** يحط الآية نصاً على الفيديو، مع المرجع في سطر ثانٍ لو مختار. */
    private void applyAyah(int index, boolean announce) {
        appliedAyah = index;
        Ayah a = AYAHS[index];
        String full = ayahShowReference
                ? a.text + "\n[" + a.reference + "]" : a.text;
        if (textInput != null) {
            textInput.setText(full);
            textInput.setSelection(full.length());
        }
        refreshTextOverlay();
        refreshAyahCards();
        refreshSummary();
        if (announce) {
            String msg = "اتركبت الآية [" + a.reference
                    + "] عدّل مكانها ولونها من أداة «نص»";
            setStatus(msg);
            toast(msg);
        }
    }

    /** يسمع الآية المختارة بنطق آلي عربي من الجهاز (ما تلاوة قارئ). */
    private void listenAyah() {
        if (appliedAyah < 0) {
            toast("اختار آية أول");
            return;
        }
        if (busy) {
            toast("استنى العملية الحالية تخلص");
            return;
        }
        voiceLang = 0;
        refreshChips(voiceLangChips, voiceLang);
        if (!prepareTts()) return;
        int r = tts.speak(AYAHS[appliedAyah].text,
                TextToSpeech.QUEUE_FLUSH, null, "hsm-ayah-preview");
        if (r == TextToSpeech.ERROR) {
            toast("ما قدرنا نشغّل الصوت، جرّب تاني");
        } else {
            setStatus("نطق آلي للآية من جهازك (ما تلاوة قارئ)");
        }
    }

    /** يحط الآية في التعليق الصوتي عشان تتركب صوتاً عند التصدير. */
    private void mountAyahVoice() {
        if (appliedAyah < 0) {
            toast("اختار آية أول");
            return;
        }
        voiceLang = 0;
        refreshChips(voiceLangChips, voiceLang);
        updateVoiceStatus();
        if (voiceInput != null) {
            voiceInput.setText(AYAHS[appliedAyah].text);
            voiceInput.setSelection(AYAHS[appliedAyah].text.length());
        }
        refreshSummary();
        String msg = "اتركب صوت الآية في التصدير نطق آلي من جهازك، ما تلاوة قارئ";
        setStatus(msg);
        toast(msg);
    }

    // ------------------------------------------------------------ قوالبك

    private android.content.SharedPreferences templatePrefs() {
        return getSharedPreferences("hsm_my_templates", MODE_PRIVATE);
    }

    private org.json.JSONArray loadMyTemplates() {
        try {
            String raw = templatePrefs().getString("templates", "[]");
            return new org.json.JSONArray(raw);
        } catch (Exception e) {
            return new org.json.JSONArray();
        }
    }

    private void storeMyTemplates(org.json.JSONArray arr) {
        templatePrefs().edit().putString("templates", arr.toString()).apply();
    }

    /** يحفظ الإعدادات الحالية كقالب خاص باسم يختاره المستخدم. */
    private void saveMyTemplate() {
        String name = myTemplateNameInput == null ? ""
                : myTemplateNameInput.getText().toString().trim();
        if (name.length() == 0) {
            toast("اكتب اسم للقالب أول");
            return;
        }
        try {
            org.json.JSONArray arr = loadMyTemplates();
            // نفس الاسم بيبدل القالب القديم بدل ما يتكرر
            org.json.JSONArray kept = new org.json.JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                if (!name.equals(arr.getJSONObject(i).optString("name"))) {
                    kept.put(arr.get(i));
                }
            }
            org.json.JSONObject o = new org.json.JSONObject();
            o.put("name", name);
            o.put("aspect", aspectRatio);
            o.put("quality", quality);
            o.put("background", backgroundMode);
            o.put("textRotation", textRotation);
            o.put("stickerRotation", stickerRotation);
            o.put("emojiRotation", emojiRotation);
            o.put("transition", transitionMode);
            o.put("soundEffect", soundEffect);
            o.put("soundEffectVolume", soundEffectVolume);
            o.put("filter", filterIndex);
            o.put("brightness", brightness);
            o.put("contrast", contrast);
            o.put("saturation", saturation);
            o.put("temperature", temperature);
            o.put("fadeLift", fadeLift);
            o.put("vignette", vignette);
            o.put("motion", motionEffect);
            o.put("speed", speed);
            o.put("text", textInput == null ? ""
                    : textInput.getText().toString());
            o.put("textPosition", textPosition);
            o.put("textColor", textColorIndex);
            o.put("textStyle", textStyle);
            o.put("textFont", textFont);
            o.put("textSize", textSizeScale);
            o.put("textX", textFreeX);
            o.put("textY", textFreeY);
            o.put("emoji", emoji == null ? "" : emoji);
            o.put("emojiPosition", emojiPosition);
            o.put("emojiSize", emojiSize);
            o.put("emojiX", emojiFreeX);
            o.put("emojiY", emojiFreeY);
            o.put("stickerPosition", stickerPosition);
            o.put("stickerSize", stickerSize);
            o.put("stickerX", stickerFreeX);
            o.put("stickerY", stickerFreeY);
            kept.put(o);
            storeMyTemplates(kept);
            myTemplateNameInput.setText("");
            rebuildMyTemplates();
            String msg = "اتحفظ قالبك «" + name + "»";
            setStatus(msg);
            toast(msg);
        } catch (Exception e) {
            toast("ما قدرنا نحفظ القالب: " + e.getMessage());
        }
    }

    /** يعيد بناء قائمة قوالب المستخدم في لوحة القوالب. */
    private void rebuildMyTemplates() {
        if (myTemplatesBox == null) return;
        myTemplatesBox.removeAllViews();
        org.json.JSONArray arr = loadMyTemplates();
        if (arr.length() == 0) {
            myTemplatesBox.addView(note("ما عندك قوالب خاصة لسه."));
            return;
        }
        for (int i = 0; i < arr.length(); i++) {
            final int index = i;
            String name = arr.optJSONObject(i) == null ? "قالب"
                    : arr.optJSONObject(i).optString("name", "قالب");
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, dp(10), 0, 0);
            Button card = new Button(this);
            card.setText("" + name);
            card.setTextSize(15);
            card.setTextColor(Color.WHITE);
            card.setTypeface(Typeface.DEFAULT_BOLD);
            card.setAllCaps(false);
            GradientDrawable bg = rounded(0xFF2A2412, 16);
            if (name.equals(appliedMyTemplate)) {
                bg.setStroke(dp(3), ACCENT);
            } else {
                bg.setStroke(dp(1), 0xFF3A3A44);
            }
            card.setBackground(bg);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, dp(64), 1f);
            lp.setMargins(dp(4), 0, dp(4), 0);
            card.setLayoutParams(lp);
            card.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    applyMyTemplate(index);
                }
            });
            row.addView(card);
            Button del = new Button(this);
            del.setText("🗑️");
            del.setTextSize(18);
            del.setBackground(rounded(CARD, 16));
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    dp(64), dp(64));
            dlp.setMargins(dp(4), 0, dp(4), 0);
            del.setLayoutParams(dlp);
            del.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    deleteMyTemplate(index);
                }
            });
            row.addView(del);
            myTemplatesBox.addView(row);
        }
    }

    private void deleteMyTemplate(int index) {
        try {
            org.json.JSONArray arr = loadMyTemplates();
            if (index < 0 || index >= arr.length()) return;
            String name = arr.getJSONObject(index).optString("name");
            org.json.JSONArray kept = new org.json.JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                if (i != index) kept.put(arr.get(i));
            }
            storeMyTemplates(kept);
            if (name.equals(appliedMyTemplate)) appliedMyTemplate = null;
            rebuildMyTemplates();
            toast("اتحذف قالب «" + name + "»");
        } catch (Exception e) {
            toast("ما قدرنا نحذف القالب");
        }
    }

    /** يطبق قالباً خاصاً محفوظاً ويزامن المعاينة وكل الأدوات. */
    private void applyMyTemplate(int index) {
        try {
            org.json.JSONArray arr = loadMyTemplates();
            if (index < 0 || index >= arr.length()) return;
            org.json.JSONObject o = arr.getJSONObject(index);
            appliedMyTemplate = o.optString("name");
            appliedTemplate = -1;
            appliedAyah = -1;
            refreshTemplateCards();
            refreshAyahCards();

            aspectRatio = o.optInt("aspect", 0);
            quality = o.optInt("quality", 1080);
            backgroundMode = Math.max(0, Math.min(7, o.optInt("background", 0)));
            refreshPreviewAspect();
            refreshChips(aspectChips, aspectRatio);
            refreshChips(qualityChips, quality <= 720 ? 0 : 1);
            refreshChips(backgroundChips, backgroundMode);
            refreshBlurPreview();
            transitionMode = Math.max(0, Math.min(3,
                    o.optInt("transition", 1)));
            refreshChips(transitionChips, transitionMode);
            soundEffect = Math.max(0, Math.min(6,
                    o.optInt("soundEffect", 0)));
            soundEffectVolume = (float) Math.max(0.0, Math.min(1.0,
                    o.optDouble("soundEffectVolume", 0.8)));
            refreshChips(soundEffectChips, soundEffect);
            if (soundEffectVolumeBar != null) {
                soundEffectVolumeBar.setProgress(
                        (int) (soundEffectVolume * 100));
            }

            filterIndex = o.optInt("filter", 0);
            brightness = (float) o.optDouble("brightness", 0);
            contrast = (float) o.optDouble("contrast", 1);
            saturation = (float) o.optDouble("saturation", 1);
            temperature = (float) o.optDouble("temperature", 0);
            fadeLift = (float) o.optDouble("fadeLift", 0);
            vignette = (float) o.optDouble("vignette", 0);
            syncAdjustSliders();
            applyFilterPreview();
            refreshChips(filterChips, filterIndex);

            motionEffect = o.optInt("motion", 0);
            refreshChips(motionChips, motionEffect);
            updateMotionPreview();
            startMotionPreview();

            speed = (float) o.optDouble("speed", 1.0);
            refreshSpeedChips();

            textPosition = o.optInt("textPosition", 2);
            textColorIndex = o.optInt("textColor", 0);
            textStyle = o.optInt("textStyle", 0);
            textFont = o.optInt("textFont", 1);
            textSizeScale = (float) o.optDouble("textSize", 1.0);
            textFreeX = (float) o.optDouble("textX", 0.5);
            textFreeY = (float) o.optDouble("textY",
                    presetY(textPosition, true));
            refreshChips(textPosChips, textPosition);
            refreshChips(textColorChips, textColorIndex);
            refreshChips(textStyleChips, textStyle);
            refreshChips(textFontChips, textFont);
            if (textSizeBar != null) {
                textSizeBar.setProgress((int) ((textSizeScale - 0.7f) * 100));
            }
            if (textInput != null) {
                String t = o.optString("text", "");
                textInput.setText(t);
                textInput.setSelection(t.length());
            }
            refreshTextOverlay();

            String savedEmoji = o.optString("emoji", "");
            emoji = savedEmoji.length() == 0 ? null : savedEmoji;
            emojiPosition = o.optInt("emojiPosition", 0);
            emojiSize = (float) o.optDouble("emojiSize", 0.25);
            emojiFreeX = (float) o.optDouble("emojiX", 0.5);
            emojiFreeY = (float) o.optDouble("emojiY",
                    presetY(emojiPosition, false));
            refreshChips(emojiPosChips, emojiPosition);
            if (emojiSizeBar != null) {
                emojiSizeBar.setProgress((int) ((emojiSize - 0.08f) * 100));
            }
            if (emoji == null) {
                emojiOverlay.setVisibility(View.GONE);
            } else {
                emojiOverlay.setText(emoji);
                emojiOverlay.setVisibility(View.VISIBLE);
            }
            refreshEmojiOverlay();

            stickerPosition = o.optInt("stickerPosition", 0);
            stickerSize = (float) o.optDouble("stickerSize", 0.35);
            stickerFreeX = (float) o.optDouble("stickerX", 0.5);
            stickerFreeY = (float) o.optDouble("stickerY",
                    presetY(stickerPosition, false));
            textRotation = (float) o.optDouble("textRotation", 0);
            stickerRotation = (float) o.optDouble("stickerRotation", 0);
            emojiRotation = (float) o.optDouble("emojiRotation", 0);
            refreshChips(stickerPosChips, stickerPosition);
            if (stickerSizeBar != null) {
                stickerSizeBar.setProgress((int) ((stickerSize - 0.15f) * 100));
            }
            refreshStickerOverlay();

            rebuildMyTemplates();
            refreshSummary();
            String msg = "اتطبق قالبك «" + appliedMyTemplate + "»";
            setStatus(msg);
            toast(msg);
        } catch (Exception e) {
            toast("ما قدرنا نطبق القالب: " + e.getMessage());
        }
    }

    /** يطبق إعدادات القالب كلها مرة واحدة ويزامن المعاينة والأدوات. */
    private void applyTemplate(int index) {
        Template t = TEMPLATES[index];
        appliedTemplate = index;
        appliedMyTemplate = null;
        rebuildMyTemplates();
        appliedAyah = -1;
        refreshAyahCards();

        aspectRatio = t.aspect;
        refreshPreviewAspect();
        refreshChips(aspectChips, aspectRatio);

        applyFilter(t.filter);
        refreshChips(filterChips, filterIndex);

        motionEffect = t.motion;
        refreshChips(motionChips, motionEffect);
        updateMotionPreview();
        startMotionPreview();

        speed = t.speed;
        refreshSpeedChips();

        textPosition = t.textPosition;
        textRotation = 0f;
        textFreeX = 0.5f;
        textFreeY = presetY(textPosition, true);
        textColorIndex = t.textColor;
        textStyle = t.textStyle;
        textSizeScale = t.textSize;
        refreshChips(textPosChips, textPosition);
        refreshChips(textColorChips, textColorIndex);
        refreshChips(textStyleChips, textStyle);
        if (textSizeBar != null) {
            textSizeBar.setProgress((int) ((textSizeScale - 0.7f) * 100));
        }
        if (textInput != null) {
            // setText بيشغّل TextWatcher فبيظهر النص في المعاينة
            textInput.setText(t.text);
            textInput.setSelection(t.text.length());
        }
        refreshTextOverlay();

        emoji = t.emoji;
        emojiPosition = t.emojiPosition;
        emojiRotation = 0f;
        emojiFreeX = 0.5f;
        emojiFreeY = presetY(emojiPosition, false);
        emojiSize = t.emojiSize;
        refreshChips(emojiPosChips, emojiPosition);
        if (emojiSizeBar != null) {
            emojiSizeBar.setProgress((int) ((emojiSize - 0.08f) * 100));
        }
        if (emoji == null) {
            emojiOverlay.setVisibility(View.GONE);
        } else {
            emojiOverlay.setText(emoji);
            emojiOverlay.setVisibility(View.VISIBLE);
        }
        refreshEmojiOverlay();

        refreshTemplateCards();
        refreshSummary();
        String msg = "اتطبق قالب «" + t.name + "» عدّل براحتك من الأدوات";
        setStatus(msg);
        toast(msg);
    }

    private LinearLayout buildTrimPanel() {
        LinearLayout panel = panelBase("قص وتقسيم");
        panel.addView(note("حدد البداية والنهاية بالثواني."));
        startInput = input("البداية بالثواني (مثال: 5)", true);
        endInput = input("النهاية بالثواني (مثال: 20)", true);
        panel.addView(startInput);
        panel.addView(endInput);
        Button quickTrim = actionButton("قص سريع وحفظ", true);
        quickTrim.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { quickTrim(); }
        });
        panel.addView(quickTrim);

        splitInput = input("نقطة التقسيم بالثواني (مثال: 30)", true);
        panel.addView(splitInput);
        Button split = actionButton("تقسيم لجزئين وحفظ", false);
        split.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { splitVideo(); }
        });
        panel.addView(split);
        return panel;
    }

    private LinearLayout buildMergePanel() {
        LinearLayout panel = panelBase("دمج مقاطع");
        mergeInfo = note("");
        panel.addView(mergeInfo);
        Button add = actionButton("＋ إضافة فيديوهات", true);
        add.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickVideos(); }
        });
        panel.addView(add);
        Button clear = actionButton("مسح كل المقاطع", false);
        clear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                clips.clear();
                clipNames.clear();
                currentPreviewUri = null;
                releasePlayer();
                playButton.setText("▶");
                refreshTimeline();
                refreshSummary();
                setStatus("اتمسحت المقاطع");
            }
        });
        panel.addView(clear);
        panel.addView(note("الانتقال بين المقاطع عند التصدير"));
        final int[] transitionHolder = {transitionMode};
        transitionChips.addAll(chipRow(panel, TRANSITION_NAMES,
                transitionHolder, new Runnable() {
                    @Override public void run() {
                        transitionMode = transitionHolder[0];
                    }
                }));
        panel.addView(note("الانتقال نصف ثانية بين كل مقطع والبعده."));
        Button previewTransition = actionButton("معاينة الانتقال", false);
        previewTransition.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { previewTransition(); }
        });
        panel.addView(previewTransition);
        panel.addView(note("المعاينة تقريبية، والتصدير هو الأصل."));
        return panel;
    }

    /** معاينة تقريبية لشكل الانتقال على إطار المعاينة الحالي. */
    private void previewTransition() {
        if (textureView == null || clips.isEmpty()) {
            toast("اختار فيديو أول");
            return;
        }
        if (transitionMode == 0) {
            toast("اختار نوع انتقال أول");
            return;
        }
        textureView.animate().cancel();
        textureView.setAlpha(1f);
        textureView.setTranslationX(0f);
        textureView.setScaleX(1f);
        textureView.setScaleY(1f);
        if (transitionMode == 1) {           // تلاشي
            textureView.animate().alpha(0f).setDuration(500)
                    .withEndAction(new Runnable() {
                        @Override public void run() {
                            textureView.animate().alpha(1f)
                                    .setDuration(500).start();
                        }
                    }).start();
        } else if (transitionMode == 2) {    // انزلاق
            float w = previewFrame == null ? 300f : previewFrame.getWidth();
            textureView.animate().translationX(-w).setDuration(500)
                    .withEndAction(new Runnable() {
                        @Override public void run() {
                            textureView.setTranslationX(w);
                            textureView.animate().translationX(0f)
                                    .setDuration(500).start();
                        }
                    }).start();
        } else {                             // تكبير
            textureView.animate().scaleX(0.6f).scaleY(0.6f)
                    .alpha(0.3f).setDuration(500)
                    .withEndAction(new Runnable() {
                        @Override public void run() {
                            textureView.setScaleX(1.35f);
                            textureView.setScaleY(1.35f);
                            textureView.animate().scaleX(1f).scaleY(1f)
                                    .alpha(1f).setDuration(500).start();
                        }
                    }).start();
        }
        setStatus("دي معاينة تقريبية للانتقال: "
                + TRANSITION_NAMES[transitionMode]);
    }

    private LinearLayout buildTextPanel() {
        LinearLayout panel = panelBase("نص على الفيديو");
        panel.addView(note("اسحب النص، كبّره بالقرص، ولفّه بإصبعين."));
        textInput = input("اكتب النص هنا...", false);
        textInput.setSingleLine(false);
        textInput.setMinLines(2);
        textInput.setGravity(Gravity.TOP);
        textInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                String t = s.toString().trim();
                if (t.length() == 0) {
                    textOverlay.setVisibility(View.GONE);
                } else {
                    textOverlay.setText(t);
                    textOverlay.setVisibility(View.VISIBLE);
                }
                refreshSummary();
            }
            @Override public void afterTextChanged(Editable s) { }
        });
        panel.addView(textInput);

        panel.addView(note("مكان النص"));
        final int[] posHolder = {textPosition};
        textPosChips.addAll(chipRow(panel, POSITION_NAMES, posHolder,
                new Runnable() {
                    @Override public void run() {
                        textPosition = posHolder[0];
                        textRotation = 0f;
                        textFreeX = 0.5f;
                        textFreeY = presetY(textPosition, true);
                        refreshTextOverlay();
                    }
                }));

        panel.addView(note("لون النص"));
        final int[] colorHolder = {textColorIndex};
        textColorChips.addAll(chipRow(panel, TEXT_COLOR_NAMES, colorHolder,
                new Runnable() {
                    @Override public void run() {
                        textColorIndex = colorHolder[0];
                        refreshTextOverlay();
                    }
                }));

        panel.addView(note("نمط النص"));
        final int[] styleHolder = {textStyle};
        textStyleChips.addAll(chipRow(panel, TEXT_STYLE_NAMES, styleHolder,
                new Runnable() {
                    @Override public void run() {
                        textStyle = styleHolder[0];
                        refreshTextOverlay();
                    }
                }));

        panel.addView(note("خط النص"));
        final int[] fontHolder = {textFont};
        textFontChips.addAll(chipRow(panel, TEXT_FONT_NAMES, fontHolder,
                new Runnable() {
                    @Override public void run() {
                        textFont = fontHolder[0];
                        refreshTextOverlay();
                    }
                }));
        panel.addView(note("شكل الخط حسب خطوط تلفونك."));

        textSizeBar = sliderRow(panel, "حجم النص", 150, 30, new IntCallback() {
            @Override public void accept(int value) {
                textSizeScale = 0.7f + value / 100f;
                refreshTextOverlay();
            }
        });
        return panel;
    }

    private LinearLayout buildStickerPanel() {
        LinearLayout panel = panelBase("ملصق / صورة فوق الفيديو");
        stickerLabel = note("ما في ملصق مختار");
        panel.addView(stickerLabel);
        Button pick = actionButton("اختيار صورة", true);
        pick.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickSticker(); }
        });
        panel.addView(pick);

        panel.addView(note("مكان الملصق"));
        final int[] posHolder = {stickerPosition};
        stickerPosChips.addAll(chipRow(panel, POSITION_NAMES, posHolder,
                new Runnable() {
                    @Override public void run() {
                        stickerPosition = posHolder[0];
                        stickerRotation = 0f;
                        stickerFreeX = 0.5f;
                        stickerFreeY = presetY(stickerPosition, false);
                        refreshStickerOverlay();
                    }
                }));

        stickerSizeBar = sliderRow(panel, "حجم الملصق", 80, 20, new IntCallback() {
            @Override public void accept(int value) {
                stickerSize = 0.15f + value / 100f;
                refreshStickerOverlay();
            }
        });

        Button clear = actionButton("إزالة الملصق", false);
        clear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                stickerUri = null;
                stickerName = null;
                stickerLabel.setText("ما في ملصق مختار");
                stickerOverlay.setVisibility(View.GONE);
                refreshSummary();
            }
        });
        panel.addView(clear);
        panel.addView(note("أو إيموجي جاهز فوق الفيديو:"));
        for (int rowStart = 0; rowStart < EMOJIS.length; rowStart += 8) {
            LinearLayout emojiRow = new LinearLayout(this);
            emojiRow.setOrientation(LinearLayout.HORIZONTAL);
            emojiRow.setPadding(0, dp(8), 0, 0);
            for (int i = rowStart; i < Math.min(rowStart + 8, EMOJIS.length); i++) {
                final String picked = EMOJIS[i];
                Button b = new Button(this);
                b.setText(picked);
                b.setTextSize(24);
                b.setBackground(rounded(CARD, 12));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, dp(54), 1f);
                lp.setMargins(dp(3), 0, dp(3), 0);
                b.setLayoutParams(lp);
                b.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        emoji = picked;
                        emojiOverlay.setText(picked);
                        emojiOverlay.setVisibility(View.VISIBLE);
                        refreshEmojiOverlay();
                        refreshSummary();
                        setStatus("اتختار الإيموجي " + picked + "");
                    }
                });
                emojiRow.addView(b);
            }
            panel.addView(emojiRow);
        }
        panel.addView(note("مكان الإيموجي"));
        final int[] emojiPosHolder = {emojiPosition};
        emojiPosChips.addAll(chipRow(panel, POSITION_NAMES, emojiPosHolder,
                new Runnable() {
                    @Override public void run() {
                        emojiPosition = emojiPosHolder[0];
                        emojiRotation = 0f;
                        emojiFreeX = 0.5f;
                        emojiFreeY = presetY(emojiPosition, false);
                        refreshEmojiOverlay();
                    }
                }));
        emojiSizeBar = sliderRow(panel, "حجم الإيموجي", 77, 17, new IntCallback() {
            @Override public void accept(int value) {
                emojiSize = 0.08f + value / 100f;
                refreshEmojiOverlay();
            }
        });
        Button clearEmoji = actionButton("إزالة الإيموجي", false);
        clearEmoji.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                emoji = null;
                emojiOverlay.setVisibility(View.GONE);
                refreshSummary();
            }
        });
        panel.addView(clearEmoji);
        panel.addView(note("اسحب الملصق على المعاينة، وكبّره بالقرص."));
        return panel;
    }

    private LinearLayout buildFilterPanel() {
        LinearLayout panel = panelBase("فلاتر لونية");
        panel.addView(note("بيظهر في المعاينة ويتطبق عند التصدير."));
        final int[] holder = {filterIndex};
        String[] firstRow = {FILTER_NAMES[0], FILTER_NAMES[1], FILTER_NAMES[2]};
        String[] secondRow = {FILTER_NAMES[3], FILTER_NAMES[4], FILTER_NAMES[5]};
        // صفان، والاختيار في أي صف بيحدّث الفلتر كله
        final List<Button> all = new ArrayList<Button>();
        // الصف الأول مؤشراته 0..2، الثاني 3..5 عبر حامل منفصل
        final int[] firstHolder = {0};
        List<Button> first = chipRow(panel, firstRow, firstHolder, new Runnable() {
            @Override public void run() {
                holder[0] = firstHolder[0];
                applyFilter(holder[0]);
                refreshChips(all, holder[0]);
            }
        });
        final int[] secondHolder = {-1};
        List<Button> second = chipRow(panel, secondRow, secondHolder, new Runnable() {
            @Override public void run() {
                holder[0] = 3 + secondHolder[0];
                applyFilter(holder[0]);
                refreshChips(all, holder[0]);
            }
        });
        all.addAll(first);
        all.addAll(second);
        filterChips.addAll(all);
        refreshChips(filterChips, filterIndex);
        return panel;
    }

    private void applyFilter(int index) {
        filterIndex = index;
        float[] v = FILTER_VALUES[index];
        brightness = v[0];
        contrast = v[1];
        saturation = v[2];
        temperature = v[3];
        fadeLift = v[4];
        vignette = v[5];
        syncAdjustSliders();
        applyFilterPreview();
        refreshSummary();
    }

    private void syncAdjustSliders() {
        if (brightnessBar != null) {
            brightnessBar.setProgress((int) ((brightness + 0.5f) * 100));
        }
        if (contrastBar != null) {
            contrastBar.setProgress((int) ((contrast - 0.5f) * 100));
        }
        if (saturationBar != null) {
            saturationBar.setProgress((int) (saturation * 100));
        }
        if (temperatureBar != null) {
            temperatureBar.setProgress((int) ((temperature + 1f) * 100));
        }
    }

    private LinearLayout buildAdjustPanel() {
        LinearLayout panel = panelBase("تعديل يدوي");
        panel.addView(note("التغيير بيظهر في المعاينة طوالي."));
        brightnessBar = sliderRow(panel, "السطوع", 100, 50, new IntCallback() {
            @Override public void accept(int value) {
                brightness = value / 100f - 0.5f;
                markCustomFilter();
            }
        });
        contrastBar = sliderRow(panel, "التباين", 100, 50, new IntCallback() {
            @Override public void accept(int value) {
                contrast = 0.5f + value / 100f;
                markCustomFilter();
            }
        });
        saturationBar = sliderRow(panel, "التشبع", 200, 100, new IntCallback() {
            @Override public void accept(int value) {
                saturation = value / 100f;
                markCustomFilter();
            }
        });
        temperatureBar = sliderRow(panel, "حرارة اللون (بارد ← → دافئ)",
                200, 100, new IntCallback() {
            @Override public void accept(int value) {
                temperature = value / 100f - 1f;
                markCustomFilter();
            }
        });
        Button reset = actionButton("رجوع للطبيعي", false);
        reset.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                applyFilter(0);
                refreshChips(filterChips, 0);
            }
        });
        panel.addView(reset);
        return panel;
    }

    private void markCustomFilter() {
        filterIndex = -1;
        refreshChips(filterChips, -1);
        applyFilterPreview();
    }

    private LinearLayout buildMusicPanel() {
        LinearLayout panel = panelBase("موسيقى");
        musicLabel = note("ما في موسيقى مختارة");
        panel.addView(musicLabel);
        Button pick = actionButton("اختيار ملف صوت", true);
        pick.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickMusic(); }
        });
        panel.addView(pick);
        keepAudioCheck = new CheckBox(this);
        keepAudioCheck.setText("خلي صوت الفيديو الأصلي مع الموسيقى");
        keepAudioCheck.setTextColor(Color.WHITE);
        keepAudioCheck.setChecked(true);
        keepAudioCheck.setPadding(0, dp(10), 0, 0);
        panel.addView(keepAudioCheck);
        Button clear = actionButton("إزالة الموسيقى", false);
        clear.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                musicUri = null;
                musicName = null;
                musicLabel.setText("ما في موسيقى مختارة");
                refreshSummary();
            }
        });
        panel.addView(clear);
        sliderRow(panel, "حجم صوت الموسيقى", 100, 100, new IntCallback() {
            @Override public void accept(int value) {
                musicVolume = value / 100f;
            }
        });
        sliderRow(panel, "حجم صوت الفيديو الأصلي", 100, 100, new IntCallback() {
            @Override public void accept(int value) {
                originalVolume = value / 100f;
            }
        });
        panel.addView(note("الموسيقى القصيرة بتتعاد من الأول."));

        panel.addView(sectionHeader("مؤثر صوتي جاهز"));
        panel.addView(note("نغمات جاهزة من داخل التطبيق."));
        final int[] effectHolder = {soundEffect};
        soundEffectChips.addAll(chipRow(panel, SOUND_EFFECT_NAMES,
                effectHolder, new Runnable() {
                    @Override public void run() {
                        soundEffect = effectHolder[0];
                    }
                }));
        soundEffectVolumeBar = sliderRow(panel, "حجم المؤثر الصوتي",
                100, 80, new IntCallback() {
                    @Override public void accept(int value) {
                        soundEffectVolume = value / 100f;
                    }
                });
        Button previewEffect = actionButton("اسمع المؤثر", false);
        previewEffect.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { previewSoundEffect(); }
        });
        panel.addView(previewEffect);
        return panel;
    }

    /** يسمع المؤثر المختار فوراً بنفس الصوت المولّد للتصدير. */
    private void previewSoundEffect() {
        if (soundEffect == 0) {
            toast("اختار مؤثر صوتي أول");
            return;
        }
        final int type = soundEffect;
        final float volume = soundEffectVolume;
        new Thread(new Runnable() {
            @Override public void run() {
                AudioTrack track = null;
                try {
                    short[] pcm = Transcoder.generateEffectPcm(type);
                    for (int i = 0; i < pcm.length; i++) {
                        pcm[i] = (short) Math.max(-32768,
                                Math.min(32767, pcm[i] * volume));
                    }
                    int minBuffer = AudioTrack.getMinBufferSize(44100,
                            AudioFormat.CHANNEL_OUT_STEREO,
                            AudioFormat.ENCODING_PCM_16BIT);
                    track = new AudioTrack.Builder()
                            .setAudioAttributes(new AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_MEDIA)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                    .build())
                            .setAudioFormat(new AudioFormat.Builder()
                                    .setSampleRate(44100)
                                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                                    .build())
                            .setBufferSizeInBytes(Math.max(minBuffer,
                                    pcm.length * 2))
                            .setTransferMode(AudioTrack.MODE_STATIC)
                            .build();
                    track.write(pcm, 0, pcm.length);
                    track.play();
                    Thread.sleep(pcm.length * 1000L / (44100L * 2L) + 150L);
                } catch (Exception e) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            toast("ما قدرنا نسمع المؤثر في الجهاز دا");
                        }
                    });
                } finally {
                    if (track != null) {
                        try { track.stop(); } catch (Exception ignored) { }
                        track.release();
                    }
                }
            }
        }).start();
    }

    private LinearLayout buildSpeedPanel() {
        LinearLayout panel = panelBase("سرعة التشغيل");
        panel.addView(note("بتتطبق على الفيديو والصوت."));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(12), 0, 0);
        String[] labels = {"0.5x", "0.75x", "1x", "1.5x", "2x"};
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            Button chip = new Button(this);
            chip.setText(labels[i]);
            chip.setTextSize(15);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, dp(48), 1f);
            lp.setMargins(dp(3), 0, dp(3), 0);
            chip.setLayoutParams(lp);
            chip.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    speed = speedValues[index];
                    refreshSpeedChips();
                    refreshSummary();
                }
            });
            speedChips.add(chip);
            row.addView(chip);
        }
        panel.addView(row);
        refreshSpeedChips();
        return panel;
    }

    private void refreshSpeedChips() {
        for (int i = 0; i < speedChips.size(); i++) {
            Button chip = speedChips.get(i);
            if (speedValues[i] == speed) {
                chip.setTextColor(Color.BLACK);
                chip.setTypeface(Typeface.DEFAULT_BOLD);
                chip.setBackground(rounded(ACCENT, 12));
            } else {
                chip.setTextColor(Color.WHITE);
                chip.setTypeface(Typeface.DEFAULT);
                chip.setBackground(rounded(CARD, 12));
            }
        }
    }

    private LinearLayout buildAspectPanel() {
        LinearLayout panel = panelBase("أبعاد وجودة التصدير");
        panel.addView(note("9:16 لتيك توك، 16:9 ليوتيوب."));
        final int[] aspectHolder = {aspectRatio};
        aspectChips.addAll(chipRow(panel, ASPECT_NAMES, aspectHolder,
                new Runnable() {
                    @Override public void run() {
                        aspectRatio = aspectHolder[0];
                        refreshPreviewAspect();
                    }
                }));
        panel.addView(note("جودة التصدير"));
        final int[] qualityHolder = {quality <= 720 ? 0 : 1};
        qualityChips.addAll(chipRow(panel, QUALITY_NAMES, qualityHolder,
                new Runnable() {
            @Override public void run() {
                quality = qualityHolder[0] == 0 ? 720 : 1080;
            }
        }));
        panel.addView(note("خلفية الفراغ"));
        final int[] bgHolder = {backgroundMode};
        backgroundChips.addAll(chipRow(panel, BACKGROUND_NAMES, bgHolder,
                new Runnable() {
                    @Override public void run() {
                        backgroundMode = bgHolder[0];
                        refreshBlurPreview();
                    }
                }));
        panel.addView(note("720p أسرع، 1080p أوضح."));
        return panel;
    }

    private LinearLayout buildMotionPanel() {
        LinearLayout panel = panelBase("تأثير حركي");
        panel.addView(note("على مدة الفيديو كلها."));
        final int[] motionHolder = {motionEffect};
        motionChips.addAll(chipRow(panel, MOTION_NAMES, motionHolder,
                new Runnable() {
                    @Override public void run() {
                        motionEffect = motionHolder[0];
                        updateMotionPreview();
                        startMotionPreview();
                    }
                }));
        panel.addView(note("معاينة الحركة تقريبية."));
        return panel;
    }


    private LinearLayout buildVoicePanel() {
        LinearLayout panel = panelBase("توليد الصوت من النص");
        panel.addView(note("اكتب الكلام ويتركب صوت فوق الفيديو."));
        voiceInput = input("اكتب نص التعليق الصوتي هنا...", false);
        voiceInput.setMinLines(3);
        voiceInput.setGravity(Gravity.TOP);
        voiceInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                refreshSummary();
            }
            @Override public void afterTextChanged(Editable s) { }
        });
        panel.addView(voiceInput);
        panel.addView(note("لغة الصوت"));
        final int[] langHolder = {voiceLang};
        voiceLangChips.addAll(chipRow(panel, VOICE_LANG_NAMES, langHolder, new Runnable() {
            @Override public void run() {
                voiceLang = langHolder[0];
                updateVoiceStatus();
            }
        }));
        sliderRow(panel, "سرعة الكلام", 150, 50, new IntCallback() {
            @Override public void accept(int value) {
                speechRate = 0.5f + value / 100f;
            }
        });
        sliderRow(panel, "طبقة الصوت", 150, 50, new IntCallback() {
            @Override public void accept(int value) {
                speechPitch = 0.5f + value / 100f;
            }
        });
        sliderRow(panel, "حجم صوت التعليق", 100, 100, new IntCallback() {
            @Override public void accept(int value) {
                voiceVolume = value / 100f;
            }
        });
        voiceWithMusicCheck = new CheckBox(this);
        voiceWithMusicCheck.setText("خلي الموسيقى مع التعليق الصوتي");
        voiceWithMusicCheck.setTextColor(Color.WHITE);
        voiceWithMusicCheck.setChecked(true);
        voiceWithMusicCheck.setPadding(0, dp(10), 0, 0);
        voiceWithMusicCheck.setOnCheckedChangeListener(
                new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(
                    android.widget.CompoundButton b, boolean checked) {
                voiceWithMusic = checked;
                refreshSummary();
            }
        });
        panel.addView(voiceWithMusicCheck);
        Button listen = actionButton("اسمع", true);
        listen.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { previewVoice(); }
        });
        panel.addView(listen);
        Button stop = actionButton("إيقاف الصوت", false);
        stop.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (tts != null) tts.stop();
            }
        });
        panel.addView(stop);
        voiceStatus = note("جاري تجهيز محرك الصوت في الجهاز... ⏳");
        panel.addView(voiceStatus);
        panel.addView(note("الصوت من تلفونك، بدون إنترنت."));

        panel.addView(note("الصوت إلى نص — ترجمة/تعليق تلقائي"));
        panel.addView(note("اتكلم، وكلامك يبقى نص على الفيديو."));
        Button dictate = actionButton("ابدأ الإملاء", true);
        dictate.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startDictation(); }
        });
        panel.addView(dictate);
        Button stopDictate = actionButton("إيقاف الإملاء", false);
        stopDictate.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { stopDictation(); }
        });
        panel.addView(stopDictate);
        captionStatus = note("");
        panel.addView(captionStatus);
        return panel;
    }

    // ------------------------------------------------------------ TTS

    private void initTts() {
        try {
            tts = new TextToSpeech(this, new TextToSpeech.OnInitListener() {
                @Override public void onInit(final int status) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (status == TextToSpeech.SUCCESS) {
                                ttsReady = true;
                                ttsFailed = false;
                            } else {
                                ttsReady = false;
                                ttsFailed = true;
                            }
                            updateVoiceStatus();
                        }
                    });
                }
            });
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String utteranceId) { }
                @Override public void onDone(String utteranceId) {
                    finishVoiceGen(utteranceId, true);
                }
                @Override public void onError(String utteranceId) {
                    finishVoiceGen(utteranceId, false);
                }
                @Override public void onError(String utteranceId, int errorCode) {
                    finishVoiceGen(utteranceId, false);
                }
            });
        } catch (Exception e) {
            ttsFailed = true;
            updateVoiceStatus();
        }
    }

    private void finishVoiceGen(String utteranceId, boolean ok) {
        if (utteranceId != null && utteranceId.startsWith("hsm-export-voice")) {
            voiceGenOk = ok;
            CountDownLatch latch = voiceLatch;
            if (latch != null) latch.countDown();
        }
    }

    private Locale voiceLocale() {
        return voiceLang == 0 ? new Locale("ar") : Locale.US;
    }

    /** هل اللغة المختارة مدعومة في محرك صوت الجهاز؟ */
    private boolean voiceLangSupported() {
        if (!ttsReady || tts == null) return false;
        int r = tts.isLanguageAvailable(voiceLocale());
        return r >= TextToSpeech.LANG_AVAILABLE;
    }

    private void updateVoiceStatus() {
        if (voiceStatus == null) return;
        if (ttsFailed) {
            voiceStatus.setText("⚠️ محرك الصوت ما اشتغل في جهازك. جرّب تثبيت/تفعيل محرك نطق من إعدادات الجهاز (إمكانية الوصول ← إخراج تحويل النص إلى كلام).");
        } else if (!ttsReady) {
            voiceStatus.setText("جاري تجهيز محرك الصوت في الجهاز... ⏳");
        } else if (voiceLangSupported()) {
            voiceStatus.setText("محرك الصوت جاهز اللغة: "
                    + VOICE_LANG_NAMES[voiceLang]);
        } else if (voiceLang == 0) {
            voiceStatus.setText("⚠️ الصوت العربي ما مدعوم في جهازك حالياً. ثبّت صوت عربي من إعدادات الجهاز (إمكانية الوصول ← إخراج تحويل النص إلى كلام ← تثبيت بيانات الصوت)، أو اختار الإنجليزي فوق.");
        } else {
            voiceStatus.setText("⚠️ الصوت الإنجليزي ما مدعوم في جهازك حالياً. جرّب العربي أو ثبّت بيانات الصوت من إعدادات الجهاز.");
        }
    }

    /** يظبط اللغة والسرعة والطبقة. يرجع false مع رسالة واضحة لو اللغة غير مدعومة. */
    private boolean prepareTts() {
        if (ttsFailed || tts == null) {
            updateVoiceStatus();
            toast("محرك الصوت ما اشتغل في جهازك");
            return false;
        }
        if (!ttsReady) {
            toast("استنى محرك الصوت يجهز لحظة");
            updateVoiceStatus();
            return false;
        }
        int r = tts.setLanguage(voiceLocale());
        if (r == TextToSpeech.LANG_MISSING_DATA
                || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            updateVoiceStatus();
            toast(voiceLang == 0
                    ? "الصوت العربي ما مدعوم في جهازك، شوف الرسالة في أداة صوت"
                    : "الصوت الإنجليزي ما مدعوم في جهازك");
            return false;
        }
        tts.setSpeechRate(speechRate);
        tts.setPitch(speechPitch);
        updateVoiceStatus();
        return true;
    }

    private void previewVoice() {
        if (busy) {
            toast("استنى العملية الحالية تخلص");
            return;
        }
        String text = voiceInput.getText().toString().trim();
        if (text.length() == 0) {
            toast("اكتب نص التعليق أول");
            return;
        }
        if (!prepareTts()) return;
        int r = tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "hsm-preview");
        if (r == TextToSpeech.ERROR) {
            toast("ما قدرنا نشغّل الصوت، جرّب تاني");
        }
    }

    /** يولّد ملف صوت من النص وينتظر اكتماله. يُستدعى من خيط التصدير. */
    private File generateVoiceFile(String text) throws Exception {
        File file = new File(getCacheDir(),
                "hsm-voice-" + System.currentTimeMillis() + ".wav");
        voiceGenOk = false;
        voiceLatch = new CountDownLatch(1);
        if (tts != null) tts.stop();
        int r = tts.synthesizeToFile(text, null, file, "hsm-export-voice");
        if (r == TextToSpeech.ERROR) {
            throw new Exception("محرك الصوت رفض توليد التعليق");
        }
        boolean done = voiceLatch.await(180, TimeUnit.SECONDS);
        voiceLatch = null;
        if (!done) throw new Exception("توليد الصوت أخد وقت طويل");
        if (!voiceGenOk || !file.exists() || file.length() == 0) {
            throw new Exception("ما اتولّد ملف الصوت، جرّب نص أقصر أو لغة تانية");
        }
        return file;
    }

    // ------------------------------------------------------------ STT (إملاء)

    private void startDictation() {
        if (listening) {
            toast("الإملاء شغال، اتكلم...");
            return;
        }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(
                    new String[]{android.Manifest.permission.RECORD_AUDIO},
                    REQ_RECORD_AUDIO);
            return;
        }
        beginDictation();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode,
            String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_RECORD_AUDIO) {
            if (grantResults.length > 0
                    && grantResults[0]
                    == android.content.pm.PackageManager.PERMISSION_GRANTED) {
                beginDictation();
            } else if (captionStatus != null) {
                captionStatus.setText("⚠️ لازم تسمح بالميكروفون عشان الإملاء يشتغل.");
            }
        }
    }

    private void beginDictation() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            if (captionStatus != null) {
                captionStatus.setText("⚠️ التعرف على الكلام ما متاح في جهازك. فعّل/ثبّت خدمة تعرف على الكلام (زي تطبيق Google) وجرّب تاني.");
            }
            return;
        }
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this);
            recognizer.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle params) {
                    if (captionStatus != null) {
                        captionStatus.setText("سامعك... اتكلم هسة");
                    }
                }
                @Override public void onBeginningOfSpeech() { }
                @Override public void onRmsChanged(float rmsdB) { }
                @Override public void onBufferReceived(byte[] buffer) { }
                @Override public void onEndOfSpeech() {
                    if (captionStatus != null) {
                        captionStatus.setText("جاري تحويل الكلام لنص... ⏳");
                    }
                }
                @Override public void onError(int error) {
                    listening = false;
                    if (captionStatus != null) {
                        captionStatus.setText(dictationError(error));
                    }
                }
                @Override public void onResults(Bundle results) {
                    listening = false;
                    java.util.ArrayList<String> list = results
                            .getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (list != null && !list.isEmpty()
                            && list.get(0).trim().length() > 0) {
                        applyCaption(list.get(0).trim());
                        if (captionStatus != null) {
                            captionStatus.setText("اتكتب التعليق على الفيديو تقدر تعدّله من أداة «نص» أو تملي تاني عشان يزيد.");
                        }
                    } else if (captionStatus != null) {
                        captionStatus.setText("ما سمعت كلام واضح، جرّب تاني وقرّب من الميكروفون.");
                    }
                }
                @Override public void onPartialResults(Bundle partial) {
                    java.util.ArrayList<String> list = partial
                            .getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (list != null && !list.isEmpty()
                            && captionStatus != null) {
                        captionStatus.setText("" + list.get(0));
                    }
                }
                @Override public void onEvent(int eventType, Bundle params) { }
            });
        }
        captionBase = textInput.getText().toString().trim();
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE,
                voiceLang == 0 ? "ar" : "en-US");
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        intent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
        listening = true;
        if (captionStatus != null) {
            captionStatus.setText("جاري فتح الميكروفون... ⏳");
        }
        try {
            recognizer.startListening(intent);
        } catch (Exception e) {
            listening = false;
            if (captionStatus != null) {
                captionStatus.setText("⚠️ ما قدرنا نفتح الميكروفون: " + e.getMessage());
            }
        }
    }

    private String dictationError(int error) {
        switch (error) {
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                return "⚠️ لازم تسمح بالميكروفون عشان الإملاء يشتغل.";
            case SpeechRecognizer.ERROR_NO_MATCH:
                return "ما سمعت كلام واضح، جرّب تاني وقرّب من الميكروفون.";
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                return "ما سمعت صوت، اضغط «ابدأ الإملاء» واتكلم طوالي.";
            case SpeechRecognizer.ERROR_NETWORK:
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT:
                return "⚠️ التعرف على الكلام محتاج إنترنت في جهازك، اتأكد من الاتصال وجرّب تاني.";
            case SpeechRecognizer.ERROR_AUDIO:
                return "⚠️ مشكلة في الميكروفون، اتأكد إنو ما في تطبيق تاني بيستخدمه.";
            case 12: // ERROR_LANGUAGE_NOT_SUPPORTED
            case 13: // ERROR_LANGUAGE_UNAVAILABLE
                return voiceLang == 0
                        ? "⚠️ التعرف على الكلام بالعربي ما مدعوم في جهازك حالياً. جرّب الإنجليزي أو ثبّت بيانات اللغة من إعدادات الجهاز."
                        : "⚠️ التعرف على الكلام بالإنجليزي ما مدعوم في جهازك حالياً. جرّب العربي.";
            default:
                return "⚠️ الإملاء وقف (خطأ " + error + ")، جرّب تاني.";
        }
    }

    private void applyCaption(String spoken) {
        String full = captionBase.length() == 0
                ? spoken : captionBase + " " + spoken;
        // setText بيشغّل TextWatcher وبيظهر التعليق فوق المعاينة
        textInput.setText(full);
        refreshSummary();
    }

    private void stopDictation() {
        if (recognizer != null && listening) {
            recognizer.stopListening();
            listening = false;
            if (captionStatus != null) {
                captionStatus.setText("وقف الإملاء.");
            }
        }
    }

    private LinearLayout buildExportPanel() {
        LinearLayout panel = panelBase("تصدير");
        exportSummary = note("");
        panel.addView(exportSummary);
        Button export = actionButton("تصدير وحفظ MP4", true);
        export.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { exportVideo(); }
        });
        panel.addView(export);
        panel.addView(note("بيتحفظ في Movies/HSM VIDEO"));
        return panel;
    }

    private void refreshSummary() {
        if (exportSummary == null) return;
        StringBuilder sb = new StringBuilder();
        sb.append("المقاطع: ").append(clips.size());
        if (appliedTemplate >= 0) {
            sb.append("\nآخر قالب: ").append(TEMPLATES[appliedTemplate].name);
        }
        if (appliedMyTemplate != null) {
            sb.append("\nقالبك: ").append(appliedMyTemplate);
        }
        if (appliedAyah >= 0) {
            sb.append("\nالآية: [").append(AYAHS[appliedAyah].reference)
                    .append("]");
        }
        Double start = startInput == null ? null : parseSeconds(startInput);
        Double end = endInput == null ? null : parseSeconds(endInput);
        if (start != null && end != null && end > start) {
            sb.append("\nالقص: من ").append(start).append(" إلى ").append(end)
                    .append(clips.size() == 1 ? " ثانية" : " ثانية (يُطبق لفيديو واحد فقط، حيُتجاهل مع الدمج)");
        }
        String text = textInput == null ? "" : textInput.getText().toString().trim();
        sb.append("\nالنص: ").append(text.length() == 0 ? "بدون"
                : text + " (" + POSITION_NAMES[textPosition] + "، "
                + TEXT_COLOR_NAMES[textColorIndex] + "، "
                + TEXT_STYLE_NAMES[textStyle] + "، خط "
                + TEXT_FONT_NAMES[textFont] + ")");
        sb.append("\nالملصق: ").append(stickerName == null ? "بدون"
                : stickerName + " (" + POSITION_NAMES[stickerPosition] + ")");
        sb.append("\nالفلتر: ").append(filterIndex >= 0
                ? FILTER_NAMES[filterIndex] : "مخصص");
        sb.append("\nالانتقال بين المقاطع: ").append(
                clips.size() > 1 ? TRANSITION_NAMES[transitionMode]
                        : TRANSITION_NAMES[transitionMode] + " (يحتاج مقطعين)");
        sb.append("\nالمؤثر الصوتي: ").append(soundEffect == 0 ? "بدون"
                : SOUND_EFFECT_NAMES[soundEffect] + "، حجم "
                + (int) (soundEffectVolume * 100) + "%");
        sb.append("\nالموسيقى: ").append(musicName == null ? "بدون" : musicName);
        sb.append("\nالسرعة: ").append(speed).append("x");
        sb.append("\nالأبعاد: ").append(ASPECT_NAMES[aspectRatio])
                .append(" — الجودة: ").append(quality).append("p")
                .append(" — الخلفية: ").append(BACKGROUND_NAMES[backgroundMode]);
        sb.append("\nالتأثير الحركي: ").append(MOTION_NAMES[motionEffect]);
        sb.append("\nالإيموجي: ").append(emoji == null ? "بدون"
                : emoji + " (" + POSITION_NAMES[emojiPosition] + ")");
        String voiceText = voiceInput == null ? ""
                : voiceInput.getText().toString().trim();
        sb.append("\nالتعليق الصوتي: ").append(voiceText.length() == 0
                ? "بدون"
                : VOICE_LANG_NAMES[voiceLang] + "، حجم "
                + (int) (voiceVolume * 100) + "%، "
                + (voiceWithMusic ? "مع الموسيقى" : "بدون موسيقى"));
        sb.append("\nالصوت: أصلي ").append((int) (originalVolume * 100))
                .append("%، موسيقى ").append((int) (musicVolume * 100))
                .append("%");
        exportSummary.setText(sb.toString());
    }

    // ------------------------------------------------------------ picking

    private void pickVideos() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.setType("video/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(i, PICK_VIDEOS);
    }

    private void pickSticker() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.setType("image/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(i, PICK_STICKER);
    }

    private void pickMusic() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.setType("audio/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(i, PICK_MUSIC);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null) return;
        if (requestCode == PICK_VIDEOS) {
            List<Uri> picked = new ArrayList<Uri>();
            ClipData clipData = data.getClipData();
            if (clipData != null) {
                for (int i = 0; i < clipData.getItemCount(); i++) {
                    picked.add(clipData.getItemAt(i).getUri());
                }
            } else if (data.getData() != null) {
                picked.add(data.getData());
            }
            for (Uri uri : picked) {
                Remux.takePermission(this, uri);
                clips.add(uri);
                clipNames.add(queryName(uri));
            }
            if (!picked.isEmpty()) {
                previewClip(clips.size() - picked.size());
                setStatus("اتضاف " + picked.size() + " فيديو المجموع: " + clips.size());
            }
            refreshTimeline();
            refreshSummary();
        } else if (requestCode == PICK_STICKER && data.getData() != null) {
            stickerUri = data.getData();
            Remux.takePermission(this, stickerUri);
            stickerName = queryName(stickerUri);
            stickerLabel.setText("الملصق: " + stickerName);
            stickerOverlay.setImageURI(stickerUri);
            stickerOverlay.setVisibility(View.VISIBLE);
            refreshStickerOverlay();
            refreshSummary();
            setStatus("اتختار الملصق");
        } else if (requestCode == PICK_MUSIC && data.getData() != null) {
            musicUri = data.getData();
            Remux.takePermission(this, musicUri);
            musicName = queryName(musicUri);
            musicLabel.setText("الموسيقى: " + musicName);
            refreshSummary();
            setStatus("اتختارت الموسيقى");
        }
    }

    private String queryName(Uri uri) {
        Cursor cursor = null;
        try {
            cursor = getContentResolver().query(uri, null, null, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                int idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) return cursor.getString(idx);
            }
        } catch (Exception ignored) {
        } finally {
            if (cursor != null) cursor.close();
        }
        return "ملف";
    }

    private void previewClip(int index) {
        if (index < 0 || index >= clips.size()) return;
        currentPreviewUri = clips.get(index);
        applyFilterPreview();
        startPlayer(currentPreviewUri);
        loadBlurPreview(currentPreviewUri);
    }

    /** يجهز صورة الخلفية الضبابية للمعاينة من إطار في الفيديو. */
    private void loadBlurPreview(final Uri uri) {
        new Thread(new Runnable() {
            @Override public void run() {
                MediaMetadataRetriever r = new MediaMetadataRetriever();
                try {
                    r.setDataSource(MainActivity.this, uri);
                    Bitmap frame = r.getFrameAtTime(1000000,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                    if (frame == null) return;
                    // تصغير شديد: لما تتمدد على الإطار بتطلع ضبابية
                    final Bitmap tiny = Bitmap.createScaledBitmap(
                            frame, 24, 24, true);
                    if (tiny != frame) frame.recycle();
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (blurBgView != null) {
                                blurBgView.setImageBitmap(tiny);
                                refreshBlurPreview();
                            }
                        }
                    });
                } catch (Exception ignored) {
                } finally {
                    try { r.release(); } catch (Exception ignored) { }
                }
            }
        }).start();
    }

    /** يحدّث خلفية المعاينة: ضبابية من الفيديو أو تدرج لوني جاهز. */
    private void refreshBlurPreview() {
        if (blurBgView != null) {
            boolean showBlur = backgroundMode == 1 && !clips.isEmpty()
                    && blurBgView.getDrawable() != null;
            blurBgView.setVisibility(showBlur ? View.VISIBLE : View.GONE);
        }
        if (gradientBgView != null) {
            if (backgroundMode >= 2) {
                int[] colors;
                if (backgroundMode == 2) {
                    colors = new int[]{0xFF00C853, 0xFF062B1D};
                } else if (backgroundMode == 3) {
                    colors = new int[]{0xFF1976D2, 0xFF071A33};
                } else if (backgroundMode == 4) {
                    colors = new int[]{0xFFFFB300, 0xFF2B1D05};
                } else if (backgroundMode == 5) {
                    colors = new int[]{0xFF8E24AA, 0xFF1A0525};
                } else if (backgroundMode == 6) {
                    colors = new int[]{0xFFFF7043, 0xFF4A1042};
                } else {
                    colors = new int[]{0xFF00ACC1, 0xFF04222B};
                }
                gradientBgView.setBackground(new GradientDrawable(
                        GradientDrawable.Orientation.TOP_BOTTOM, colors));
                gradientBgView.setVisibility(View.VISIBLE);
            } else {
                gradientBgView.setVisibility(View.GONE);
            }
        }
    }

    @Override
    protected void onDestroy() {
        motionHandler.removeCallbacks(motionRunnable);
        if (recognizer != null) {
            try { recognizer.destroy(); } catch (Exception ignored) { }
            recognizer = null;
        }
        if (tts != null) {
            try { tts.stop(); tts.shutdown(); } catch (Exception ignored) { }
            tts = null;
        }
        releasePlayer();
        super.onDestroy();
    }

    // ------------------------------------------------------------ actions

    private void setStatus(String text) {
        status.setText(text);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private Double parseSeconds(EditText input) {
        String t = input.getText().toString().trim();
        if (t.length() == 0) return null;
        try {
            return Double.parseDouble(t);
        } catch (Exception e) {
            return null;
        }
    }

    private boolean beginWork(String message) {
        if (busy) {
            toast("استنى العملية الحالية تخلص");
            return false;
        }
        if (clips.isEmpty()) {
            toast("اختار فيديو أول");
            return false;
        }
        busy = true;
        progressBar.setVisibility(View.VISIBLE);
        progressBar.setProgress(0);
        setStatus(message);
        return true;
    }

    private void endWork(final String message) {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                busy = false;
                progressBar.setVisibility(View.GONE);
                setStatus(message);
            }
        });
    }

    private void quickTrim() {
        final Double start = parseSeconds(startInput);
        final Double end = parseSeconds(endInput);
        if (start == null || end == null || end <= start) {
            toast("اكتب بداية ونهاية صحيحة بالأرقام");
            return;
        }
        if (!beginWork("جاري القص السريع... ⏳")) return;
        final Uri uri = clips.get(0);
        new Thread(new Runnable() {
            @Override public void run() {
                Remux.Output out = null;
                try {
                    out = Remux.createOutput(MainActivity.this,
                            "HSM-VIDEO-trim-" + System.currentTimeMillis() + ".mp4");
                    Remux.copyRange(MainActivity.this, uri,
                            (long) (start * 1000000), (long) (end * 1000000), out);
                    out.commit();
                    endWork("تم القص والحفظ\n" + out.displayPath);
                } catch (Exception e) {
                    if (out != null) out.cancel();
                    endWork("حصل خطأ: " + e.getMessage());
                }
            }
        }).start();
    }

    private void splitVideo() {
        final Double point = parseSeconds(splitInput);
        if (point == null || point <= 0) {
            toast("اكتب نقطة التقسيم بالثواني");
            return;
        }
        if (!beginWork("جاري التقسيم... ⏳")) return;
        final Uri uri = clips.get(0);
        new Thread(new Runnable() {
            @Override public void run() {
                Remux.Output out1 = null;
                Remux.Output out2 = null;
                try {
                    long durationUs = durationUs(uri);
                    long pointUs = (long) (point * 1000000);
                    if (pointUs >= durationUs) {
                        throw new Exception("نقطة التقسيم أكبر من مدة الفيديو");
                    }
                    long stamp = System.currentTimeMillis();
                    out1 = Remux.createOutput(MainActivity.this,
                            "HSM-VIDEO-part1-" + stamp + ".mp4");
                    Remux.copyRange(MainActivity.this, uri, 0, pointUs, out1);
                    out1.commit();
                    out2 = Remux.createOutput(MainActivity.this,
                            "HSM-VIDEO-part2-" + stamp + ".mp4");
                    Remux.copyRange(MainActivity.this, uri, pointUs, durationUs, out2);
                    out2.commit();
                    endWork("تم التقسيم\n" + out1.displayPath
                            + "\n" + out2.displayPath);
                } catch (Exception e) {
                    if (out1 != null) out1.cancel();
                    if (out2 != null) out2.cancel();
                    endWork("حصل خطأ: " + e.getMessage());
                }
            }
        }).start();
    }

    private long durationUs(Uri uri) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(this, uri);
            String d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            return Long.parseLong(d) * 1000;
        } catch (Exception e) {
            return 0;
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
    }

    private void exportVideo() {
        final String voiceText = voiceInput == null ? ""
                : voiceInput.getText().toString().trim();
        if (voiceText.length() > 0 && !prepareTts()) {
            selectTool(TOOL_EXPORT - 1);
            return;
        }
        if (!beginWork("جاري التصدير... ⏳")) return;
        final Transcoder.Options opt = new Transcoder.Options();
        opt.clips.addAll(clips);
        Double start = parseSeconds(startInput);
        Double end = parseSeconds(endInput);
        if (clips.size() == 1 && start != null && end != null && end > start) {
            opt.trimStartSec = start;
            opt.trimEndSec = end;
        }
        String text = textInput.getText().toString().trim();
        opt.text = text.length() == 0 ? null : text;
        opt.textPosition = textPosition;
        opt.textColor = TEXT_COLORS[textColorIndex];
        opt.textSizeScale = textSizeScale;
        opt.sticker = stickerUri;
        opt.stickerPosition = stickerPosition;
        opt.stickerSize = stickerSize;
        opt.brightness = brightness;
        opt.contrast = contrast;
        opt.saturation = saturation;
        opt.temperature = temperature;
        opt.fadeLift = fadeLift;
        opt.vignette = vignette;
        opt.transitionMode = transitionMode;
        opt.fadeTransition = transitionMode == 1;
        opt.soundEffect = soundEffect;
        opt.soundEffectVolume = soundEffectVolume;
        opt.music = musicUri;
        opt.keepOriginalAudio = keepAudioCheck.isChecked();
        opt.speed = speed;
        opt.aspectRatio = aspectRatio;
        opt.quality = quality;
        opt.motionEffect = motionEffect;
        opt.emoji = emoji;
        opt.emojiPosition = emojiPosition;
        opt.emojiSize = emojiSize;
        opt.textStyle = textStyle;
        opt.musicVolume = musicVolume;
        opt.originalVolume = originalVolume;
        opt.voiceWithMusic = voiceWithMusic;
        opt.voiceVolume = voiceVolume;
        opt.textX = textFreeX;
        opt.textY = textFreeY;
        opt.stickerX = stickerFreeX;
        opt.stickerY = stickerFreeY;
        opt.emojiX = emojiFreeX;
        opt.emojiY = emojiFreeY;
        opt.textFont = textFont;
        opt.backgroundMode = backgroundMode;
        opt.textRotation = textRotation;
        opt.stickerRotation = stickerRotation;
        opt.emojiRotation = emojiRotation;

        new Thread(new Runnable() {
            @Override public void run() {
                Remux.Output out = null;
                File voiceFile = null;
                try {
                    if (voiceText.length() > 0) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                setStatus("جاري توليد التعليق الصوتي...");
                            }
                        });
                        voiceFile = generateVoiceFile(voiceText);
                        opt.voice = Uri.fromFile(voiceFile);
                    }
                    out = Remux.createOutput(MainActivity.this,
                            "HSM-VIDEO-" + System.currentTimeMillis() + ".mp4");
                    Transcoder transcoder = new Transcoder(
                            MainActivity.this, opt, new Transcoder.Progress() {
                        @Override public void onProgress(final int percent) {
                            runOnUiThread(new Runnable() {
                                @Override public void run() {
                                    progressBar.setProgress(percent);
                                    setStatus("جاري التصدير... " + percent + "% ⏳");
                                }
                            });
                        }
                    });
                    transcoder.export(out.fd);
                    out.commit();
                    String msg = "تم التصدير والحفظ\n" + out.displayPath;
                    if (transcoder.warning != null) {
                        msg += "\n⚠️ " + transcoder.warning;
                    }
                    endWork(msg);
                } catch (Exception e) {
                    if (out != null) out.cancel();
                    endWork("حصل خطأ في التصدير: " + e.getMessage());
                } finally {
                    if (voiceFile != null) {
                        try { voiceFile.delete(); } catch (Exception ignored) { }
                    }
                }
            }
        }).start();
    }
}
