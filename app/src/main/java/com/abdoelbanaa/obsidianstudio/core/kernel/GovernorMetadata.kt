package com.abdoelbanaa.obsidianstudio.core.kernel

enum class GovernorCategory(val labelEn: String, val labelAr: String) {
    GAMING("Gaming", "ألعاب"),
    CODING("Dev & Compile", "برمجة وبناء"),
    DAILY("Daily & Smooth", "يومي وسلس"),
    BATTERY("Battery Saver", "توفير بطارية"),
    CLASSIC("Manual / System", "كلاسيكي / نظام")
}

enum class ParamKind {
    FREQ_KHZ,
    PERCENT,
    MICROSECONDS,
    BOOLEAN_01,
    INTEGER,
    ACTION_TRIGGER
}

data class GovernorInfo(
    val name: String,
    val titleEn: String,
    val titleAr: String,
    val summaryEn: String,
    val summaryAr: String,
    val category: GovernorCategory,
    val isObsidianCustom: Boolean = false
)

data class GovParamMeta(
    val key: String,
    val titleEn: String,
    val titleAr: String,
    val descEn: String,
    val descAr: String,
    val kind: ParamKind,
    val unit: String = "",
    val minValue: Long = 0L,
    val maxValue: Long = 100000L
)

object GovernorMetadata {

    val governors: Map<String, GovernorInfo> = listOf(
        GovernorInfo(
            name = "gaming",
            titleEn = "Gaming (Obsidian)",
            titleAr = "Gaming — الألعاب الاحترافية",
            summaryEn = "Ultra-low latency scheduler governor with hispeed jump, floor frequency lock, frame-hold timer, and instant boost trigger.",
            summaryAr = "حاكم ألعاب فائق الاستجابة مع قفزة تردد فورية وحد أدنى ثابت ومؤقت تثبيت الإطارات وزر تعزيز فوري.",
            category = GovernorCategory.GAMING,
            isObsidianCustom = true
        ),
        GovernorInfo(
            name = "devkit",
            titleEn = "DevKit (Obsidian)",
            titleAr = "DevKit — البرمجة والبناء المستمر",
            summaryEn = "Sustained compile & coding governor with EMA load smoothing, sustained/turbo tiers, and thermal throttling resistance.",
            summaryAr = "مصمم للبرمجة والـ Build المستمر بتنعيم EMA للحمل ومستوى مستدام وتيربو لمنع الخنق الحراري المفاجئ.",
            category = GovernorCategory.CODING,
            isObsidianCustom = true
        ),
        GovernorInfo(
            name = "schedhorizon",
            titleEn = "SchedHorizon (Obsidian)",
            titleAr = "SchedHorizon — التوازن الذكي",
            summaryEn = "Two-tier scheduler governor holding near efficient_freq before crossing into high frequencies after up_delay.",
            summaryAr = "حاكم يومي بنطاقين يحافظ على التردد الاقتصادي ثم يعبر بسلاسة للترددات العالية عند استمرار الحمل.",
            category = GovernorCategory.DAILY,
            isObsidianCustom = true
        ),
        GovernorInfo(
            name = "pixutil",
            titleEn = "PixUtil (Obsidian)",
            titleAr = "PixUtil — سلاسة Pixel",
            summaryEn = "Pixel-style responsive schedutil with RT thread boost and snappy hispeed ramp for buttery UI animations.",
            summaryAr = "استجابة واجهة فائقة بأسلوب Pixel مع تعزيز لمهام الوقت الحقيقي وقفزات سريعة لتجربة 60/90fps ناعمة.",
            category = GovernorCategory.DAILY,
            isObsidianCustom = true
        ),
        GovernorInfo(
            name = "schedsave",
            titleEn = "SchedSave (Obsidian)",
            titleAr = "SchedSave — توفير البطارية الذكي",
            summaryEn = "Battery-focused schedutil enforcing soft_max_freq with automatic overload escape so UI never lags.",
            summaryAr = "توفير عميق للبطارية عبر سقف تردد مرن مع مخرج طوارئ تلقائي عند الحمل الثقيل لمنع أي تهنيج.",
            category = GovernorCategory.BATTERY,
            isObsidianCustom = true
        ),
        GovernorInfo(
            name = "elementalx",
            titleEn = "ElementalX (Obsidian)",
            titleAr = "ElementalX — توازن كلاسيكي",
            summaryEn = "Classic polling governor featuring gboost, active floor frequency, down differential, and powersave toggle.",
            summaryAr = "حاكم كلاسيكي غني بالضبط مع دعم gboost وتردد أرضي نشط ومفتاح توفير الطاقة.",
            category = GovernorCategory.DAILY,
            isObsidianCustom = true
        ),
        GovernorInfo(
            name = "alucard",
            titleEn = "Alucard (Obsidian)",
            titleAr = "Alucard — تدرج OPP دقيق",
            summaryEn = "Two-regime OPP step-pumping governor with independent thresholds and step counts below/above responsiveness freq.",
            summaryAr = "يتحكم بدقة في خطوات صعود وهبوط الترددات بنطاقين مستقلين لتحكم هندسي دقيق في الطاقة والأداء.",
            category = GovernorCategory.DAILY,
            isObsidianCustom = true
        ),
        GovernorInfo(
            name = "schedutil",
            titleEn = "Schedutil (BatteryPro Default)",
            titleAr = "Schedutil — افتراضي BatteryPro (EAS)",
            summaryEn = "EAS-coupled scheduler governor with asymmetric screen-aware headroom (+25% LITTLE, +18.75% BIG, +12.5% Screen-Off) and per-cluster rate limits.",
            summaryAr = "الحاكم الافتراضي المدمج مع EAS بهامش غير متماثل متفاعل مع الشاشة (+25% صغير، +18.75% كبير، +12.5% عند إطفاء الشاشة) وضبط تردد لكل عنقود.",
            category = GovernorCategory.DAILY
        ),
        GovernorInfo(
            name = "interactive",
            titleEn = "Interactive",
            titleAr = "Interactive — تفاعلي كلاسيكي",
            summaryEn = "Android classic responsive governor with target_loads, above_hispeed_delay, and timer slack controls.",
            summaryAr = "الحاكم التفاعلي الكلاسيكي الشهير مع ضبط target_loads وزمن البقاء على التردد العالي.",
            category = GovernorCategory.DAILY
        ),
        GovernorInfo(
            name = "ondemand",
            titleEn = "OnDemand",
            titleAr = "OnDemand — حسب الطلب",
            summaryEn = "Jumps quickly to max frequency on load spikes above up_threshold and steps down gradually.",
            summaryAr = "يقفز سريعاً لأعلى تردد عند تجاوز حد الحمل ثم ينخفض تدريجياً.",
            category = GovernorCategory.CLASSIC
        ),
        GovernorInfo(
            name = "conservative",
            titleEn = "Conservative",
            titleAr = "Conservative — هادئ موفّر",
            summaryEn = "Gradually steps frequency up and down in small increments to minimize power draw.",
            summaryAr = "يرفع ويخفض التردد بخطوات تدريجية هادئة لتقليل استهلاك الطاقة.",
            category = GovernorCategory.BATTERY
        ),
        GovernorInfo(
            name = "performance",
            titleEn = "Performance",
            titleAr = "Performance — أقصى أداء ثابت",
            summaryEn = "Locks the CPU cluster permanently at maximum scaling frequency (benchmarks / short bursts).",
            summaryAr = "يثبّت العنقود دائماً على أقصى تردد متاح (للاختبارات والضغط القصير).",
            category = GovernorCategory.GAMING
        ),
        GovernorInfo(
            name = "powersave",
            titleEn = "PowerSave",
            titleAr = "PowerSave — أدنى تردد ثابت",
            summaryEn = "Locks the CPU cluster permanently at minimum scaling frequency.",
            summaryAr = "يثبّت العنقود دائماً على أدنى تردد لتوفير أقصى طاقة ممكنة.",
            category = GovernorCategory.BATTERY
        ),
        GovernorInfo(
            name = "userspace",
            titleEn = "Userspace",
            titleAr = "Userspace — تردد يدوي",
            summaryEn = "Allows setting an exact manual scaling frequency via scaling_setspeed.",
            summaryAr = "يتيح تثبيت تردد يدوي محدد مباشرة عبر المستخدم.",
            category = GovernorCategory.CLASSIC
        )
    ).associateBy { it.name }

    val params: Map<String, GovParamMeta> = listOf(
        // Shared Scheduler-Driven Parameters
        GovParamMeta(
            "up_rate_limit_us", "Up Rate Limit", "زمن الانتظار للصعود",
            "Minimum interval before scaling frequency up (BatteryPro defaults: LITTLE 500µs, BIG 1000µs; kernel enforces >=500µs guard).",
            "أقل فاصل زمني قبل رفع التردد (افتراضي BatteryPro: الصغير 500µs والكبير 1000µs مع حماية ضد القيمة 0).",
            ParamKind.MICROSECONDS, "µs", 500, 100000
        ),
        GovParamMeta(
            "down_rate_limit_us", "Down Rate Limit", "زمن الانتظار للهبوط",
            "Minimum interval before scaling frequency down (BatteryPro defaults: LITTLE 4000µs, BIG 2000µs; kernel enforces >=2000µs guard).",
            "أقل فاصل زمني قبل خفض التردد (افتراضي BatteryPro: الصغير 4000µs والكبير 2000µs لتقليل الهدر).",
            ParamKind.MICROSECONDS, "µs", 2000, 200000
        ),
        GovParamMeta(
            "rate_limit_us", "Rate Limit", "معدل التحديث",
            "Unified minimum interval between frequency transitions.",
            "الفاصل الزمني الأدنى بين تغييرات التردد.",
            ParamKind.MICROSECONDS, "µs", 0, 100000
        ),
        GovParamMeta(
            "hispeed_freq", "Hispeed Frequency", "تردد القفزة السريعة",
            "Target frequency jumped to immediately when CPU load crosses hispeed_load.",
            "التردد الذي يقفز إليه المعالج فوراً عند تجاوز الحمل لـ hispeed_load.",
            ParamKind.FREQ_KHZ, "kHz"
        ),
        GovParamMeta(
            "hispeed_load", "Hispeed Load Threshold", "عتبة القفزة السريعة",
            "CPU utilization percentage that triggers an instant jump to hispeed_freq.",
            "نسبة الحمل المئوية التي تُفعّل القفز الفوري إلى تردد hispeed_freq.",
            ParamKind.PERCENT, "%", 10, 100
        ),
        GovParamMeta(
            "util_margin", "Utilization Margin", "هامش تعزيز الحمل",
            "Capacity utilization multiplier percentage (100 = 1.0x, 135 = +35% headroom; 80–160 in SchedSave).",
            "معامل تعزيز الحمل المئوي (100 = بدون زيادة، 135 = +35% هامش أداء؛ المدى 80–160 في SchedSave).",
            ParamKind.PERCENT, "%", 80, 200
        ),
        GovParamMeta(
            "iowait_boost_enable", "I/O Wait Boost", "تعزيز انتظار التخزين",
            "Boost frequency temporarily when tasks wait on storage I/O.",
            "رفع التردد مؤقتاً عند انتظار العمليات للقراءة/الكتابة على الذاكرة.",
            ParamKind.BOOLEAN_01
        ),
        // Gaming Governor
        GovParamMeta(
            "floor_freq", "Floor Frequency", "الحد الأرضي للتردد",
            "Active minimum floor frequency held while cores are busy during gameplay.",
            "أدنى تردد نشط يتم الحفاظ عليه أثناء اللعب لمنع هبوط الإطارات المفاجئ.",
            ParamKind.FREQ_KHZ, "kHz"
        ),
        GovParamMeta(
            "frame_hold_us", "Frame Hold Duration", "مدة تثبيت الإطار",
            "Hold peak gaming frequency for this duration to eliminate frame-time dips.",
            "مدة الإبقاء على تردد اللعب العالي لمنع تقطيع الإطارات (Micro-stutters).",
            ParamKind.MICROSECONDS, "µs", 0, 250000
        ),
        GovParamMeta(
            "boost", "Instant Gaming Boost", "تعزيز فوري للألعاب",
            "Write 1 to trigger a one-shot immediate boost to maximum cluster frequency.",
            "تفعيل نبضة تعزيز فورية لأقصى تردد للعنقود بضغطة واحدة.",
            ParamKind.ACTION_TRIGGER
        ),
        // DevKit Governor
        GovParamMeta(
            "sustained_freq", "Sustained Frequency", "التردد المستدام للبناء",
            "Thermally efficient sweet-spot frequency held during long compilation tasks.",
            "التردد المستدام المتوازن حرارياً أثناء جلسات البرمجة والـ Build الطويلة.",
            ParamKind.FREQ_KHZ, "kHz"
        ),
        GovParamMeta(
            "sustained_load", "Sustained Load Threshold", "عتبة الحمل المستدام",
            "Utilization % to enter sustained compile frequency tier.",
            "نسبة الحمل المئوية للدخول إلى نطاق التردد المستدام.",
            ParamKind.PERCENT, "%", 10, 100
        ),
        GovParamMeta(
            "turbo_load", "Turbo Load Threshold", "عتبة وضع التيربو",
            "Utilization % required to engage peak turbo frequency above sustained_freq.",
            "نسبة الحمل اللازمة لتفعيل التردد الأقصى (التيربو) فوق التردد المستدام.",
            ParamKind.PERCENT, "%", 20, 100
        ),
        GovParamMeta(
            "turbo_hold_us", "Turbo Hold Time", "مدة تثبيت التيربو",
            "Time window holding turbo frequency before smoothly relaxing back.",
            "مدة الإبقاء على وضع التيربو قبل العودة التدريجية السلسة.",
            ParamKind.MICROSECONDS, "µs", 0, 500000
        ),
        GovParamMeta(
            "ema_alpha", "EMA Smoothing Alpha", "معامل تنعيم EMA",
            "Exponential moving average responsiveness (1–100; lower = smoother, higher = faster).",
            "معامل تنعيم قراءة الحمل (1–100؛ الأقل أكثر ثباتاً حرارياً، الأعلى أسرع استجابة).",
            ParamKind.INTEGER, "%", 1, 100
        ),
        // SchedHorizon Governor
        GovParamMeta(
            "efficient_freq", "Efficient Frequency", "التردد الاقتصادي",
            "Power-efficient ceiling where frequency pauses briefly before ramping higher.",
            "التردد ذو الكفاءة العالية الذي يتوقف عنده المعالج مؤقتاً قبل الصعود لأعلى.",
            ParamKind.FREQ_KHZ, "kHz"
        ),
        GovParamMeta(
            "up_delay", "Horizon Up Delay", "تأخير عبور التردد الاقتصادي",
            "Time (ms) load must remain sustained before crossing above efficient_freq.",
            "المدة (بالمللي ثانية) التي يجب استمرار الحمل فيها قبل تجاوز التردد الاقتصادي.",
            ParamKind.INTEGER, "ms", 0, 500
        ),
        // PixUtil Governor
        GovParamMeta(
            "rt_freq_boost", "RT Thread Boost", "تعزيز مهام الوقت الحقيقي",
            "Boost real-time UI/audio/composer threads to high frequency for zero jank.",
            "رفع التردد تلقائياً لمهام الواجهة والصوت الحرجة لمنع أي تقطيع.",
            ParamKind.BOOLEAN_01
        ),
        // SchedSave Governor
        GovParamMeta(
            "soft_max_freq", "Soft Max Ceiling", "السقف المرن للتردد",
            "Preferred battery-saving max frequency under normal workloads.",
            "السقف الأعلى المفضل لتوفير البطارية أثناء الاستخدام العادي.",
            ParamKind.FREQ_KHZ, "kHz"
        ),
        GovParamMeta(
            "overload_threshold", "Overload Escape Threshold", "عتبة الهروب من الحمل الثقيل",
            "Utilization % that unlocks full hardware max frequency to prevent lag.",
            "نسبة الحمل التي تسمح بتجاوز السقف المرن مؤقتاً لأقصى تردد لمنع التهنيج.",
            ParamKind.PERCENT, "%", 50, 100
        ),
        // ElementalX Governor
        GovParamMeta(
            "sampling_rate", "Sampling Rate", "معدل فحص الحمل",
            "Polling interval in microseconds (lower = faster scaling, slightly more overhead).",
            "الفاصل الزمني لفحص حمل المعالج بالميكروثانية (الأقل أسرع استجابة).",
            ParamKind.MICROSECONDS, "µs", 10000, 200000
        ),
        GovParamMeta(
            "up_threshold", "Up Threshold", "عتبة رفع التردد",
            "CPU load percentage required to scale frequency upward.",
            "نسبة حمل المعالج المطلوبة لرفع التردد للأعلى.",
            ParamKind.PERCENT, "%", 20, 100
        ),
        GovParamMeta(
            "down_differential", "Down Differential", "فارق الهبوط",
            "Hysteresis margin below up_threshold before stepping down.",
            "هامش الفصل أسفل عتبة الصعود قبل البدء بخفض التردد.",
            ParamKind.PERCENT, "%", 1, 50
        ),
        GovParamMeta(
            "active_floor_freq", "Active Floor Frequency", "التردد الأرضي النشط",
            "Minimum frequency maintained while active load is detected.",
            "أدنى تردد يُحافظ عليه أثناء وجود حمل نشط.",
            ParamKind.FREQ_KHZ, "kHz"
        ),
        GovParamMeta(
            "sampling_down_factor", "Sampling Down Factor", "معامل تثبيت القمة",
            "Multiplier for holding max frequency before checking to scale down.",
            "مضاعف مدة البقاء على أقصى تردد قبل فحص الهبوط.",
            ParamKind.INTEGER, "x", 1, 20
        ),
        GovParamMeta(
            "gboost", "Graphics/Load Boost", "تعزيز الرسوميات والحمل",
            "Enable aggressive acceleration during heavy interactive/graphics bursts.",
            "تفعيل تسريع فوري للتردد أثناء ضغط الرسوميات أو التفاعل الكثيف.",
            ParamKind.BOOLEAN_01
        ),
        GovParamMeta(
            "powersave", "Powersave Mode", "وضع التوفير",
            "Bias ElementalX toward lower OPPs and quicker frequency drop.",
            "توجيه الحاكم لتفضيل الترددات المنخفضة والهبوط السريع لتوفير البطارية.",
            ParamKind.BOOLEAN_01
        ),
        GovParamMeta(
            "ignore_nice_load", "Ignore Nice Load", "تجاهل المهام منخفضة الأولوية",
            "Do not count low-priority background tasks toward CPU load scaling.",
            "تجاهل مهام الخلفية منخفضة الأولوية عند حساب حمل رفع التردد.",
            ParamKind.BOOLEAN_01
        ),
        GovParamMeta(
            "io_is_busy", "Count I/O as Busy", "احتساب I/O كحمل نشط",
            "Treat storage I/O wait time as active CPU load.",
            "احتساب وقت انتظار التخزين ضمن الحمل النشط للمعالج.",
            ParamKind.BOOLEAN_01
        ),
        // Alucard Governor
        GovParamMeta(
            "freq_responsiveness", "Responsiveness Frequency", "تردد حد الاستجابة",
            "Split frequency separating low-regime and high-regime pump rules.",
            "التردد الفاصل بين نطاق الصعود السريع ونطاق التدرج العالي.",
            ParamKind.FREQ_KHZ, "kHz"
        ),
        GovParamMeta(
            "inc_cpu_load_at_min_freq", "Inc Load (Low Regime)", "عتبة الصعود (النطاق المنخفض)",
            "Load % to pump frequency up while below freq_responsiveness.",
            "نسبة الحمل لرفع التردد عند العمل أسفل تردد الاستجابة.",
            ParamKind.PERCENT, "%", 10, 100
        ),
        GovParamMeta(
            "inc_cpu_load", "Inc Load (High Regime)", "عتبة الصعود (النطاق العالي)",
            "Load % to pump frequency up while at/above freq_responsiveness.",
            "نسبة الحمل لرفع التردد عند العمل أعلى من تردد الاستجابة.",
            ParamKind.PERCENT, "%", 10, 100
        ),
        GovParamMeta(
            "dec_cpu_load_at_min_freq", "Dec Load (Low Regime)", "عتبة الهبوط (النطاق المنخفض)",
            "Load % below which frequency drops in low regime.",
            "نسبة الحمل التي ينخفض التردد دونها في النطاق المنخفض.",
            ParamKind.PERCENT, "%", 5, 95
        ),
        GovParamMeta(
            "dec_cpu_load", "Dec Load (High Regime)", "عتبة الهبوط (النطاق العالي)",
            "Load % below which frequency drops in high regime.",
            "نسبة الحمل التي ينخفض التردد دونها في النطاق العالي.",
            ParamKind.PERCENT, "%", 5, 95
        ),
        GovParamMeta(
            "pump_inc_step_at_min_freq", "Pump Up Steps (Low)", "خطوات الصعود (منخفض)",
            "Number of OPP steps jumped upward per tick below responsiveness freq.",
            "عدد درجات التردد عند الصعود في النطاق المنخفض.",
            ParamKind.INTEGER, "OPP", 1, 6
        ),
        GovParamMeta(
            "pump_inc_step", "Pump Up Steps (High)", "خطوات الصعود (عالي)",
            "Number of OPP steps jumped upward per tick above responsiveness freq.",
            "عدد درجات التردد عند الصعود في النطاق العالي.",
            ParamKind.INTEGER, "OPP", 1, 6
        ),
        GovParamMeta(
            "pump_dec_step_at_min_freq", "Pump Down Steps (Low)", "خطوات الهبوط (منخفض)",
            "Number of OPP steps dropped downward per tick in low regime.",
            "عدد درجات التردد عند الهبوط في النطاق المنخفض.",
            ParamKind.INTEGER, "OPP", 1, 6
        ),
        GovParamMeta(
            "pump_dec_step", "Pump Down Steps (High)", "خطوات الهبوط (عالي)",
            "Number of OPP steps dropped downward per tick in high regime.",
            "عدد درجات التردد عند الهبوط في النطاق العالي.",
            ParamKind.INTEGER, "OPP", 1, 6
        ),
        // Interactive / OnDemand / Conservative common extras
        GovParamMeta(
            "go_hispeed_load", "Go Hispeed Load", "عتبة الانتقال للتردد العالي",
            "CPU load % triggering immediate jump to hispeed_freq (interactive).",
            "نسبة الحمل المطلوبة للقفز الفوري للتردد العالي.",
            ParamKind.PERCENT, "%", 10, 100
        ),
        GovParamMeta(
            "min_sample_time", "Min Sample Time", "أقل زمن قبل الهبوط",
            "Minimum microseconds spent at current frequency before dropping.",
            "أقل مدة بالميكروثانية يقضيها المعالج على التردد الحالي قبل الهبوط.",
            ParamKind.MICROSECONDS, "µs", 0, 200000
        ),
        GovParamMeta(
            "timer_rate", "Timer Rate", "معدل مؤقت التحديث",
            "Sampling period of interactive governor in microseconds.",
            "الفترة الزمنية لفحص الحمل في الحاكم التفاعلي بالميكروثانية.",
            ParamKind.MICROSECONDS, "µs", 5000, 100000
        ),
        GovParamMeta(
            "freq_step", "Frequency Step %", "نسبة خطوة التردد",
            "Percentage of max frequency changed per step (conservative).",
            "النسبة المئوية للتغيير في كل خطوة تردد.",
            ParamKind.PERCENT, "%", 1, 100
        )
    ).associateBy { it.key }

    fun infoFor(name: String): GovernorInfo =
        governors[name] ?: GovernorInfo(
            name = name,
            titleEn = name.replaceFirstChar { it.uppercase() },
            titleAr = name,
            summaryEn = "CPU frequency governor exposed by the running kernel.",
            summaryAr = "حاكم تردد معالج مفعّل في الكيرنل الحالية.",
            category = GovernorCategory.CLASSIC
        )

    fun paramMetaFor(key: String): GovParamMeta =
        params[key] ?: GovParamMeta(
            key = key,
            titleEn = key.replace('_', ' ').replaceFirstChar { it.uppercase() },
            titleAr = key,
            descEn = "Kernel tunable parameter for this governor.",
            descAr = "معامل ضبط مباشر لهذا الـ Governor في الكيرنل.",
            kind = if (key.contains("freq")) ParamKind.FREQ_KHZ else ParamKind.INTEGER
        )
}
