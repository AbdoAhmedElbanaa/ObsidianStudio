package com.abdoelbanaa.obsidianstudio.core.kernel

import com.abdoelbanaa.obsidianstudio.core.model.WakelockCategory
import com.abdoelbanaa.obsidianstudio.core.model.WakelockRisk

data class WakelockMeta(
    val category: WakelockCategory,
    val risk: WakelockRisk,
    val descAr: String,
    val descEn: String,
    val recommendationAr: String = "",
    val recommendationEn: String = ""
)

/**
 * Bilingual SM6250 / Qualcomm / Android Wakeup Source Knowledge Base.
 *
 * `isKernelProtectedCritical()` mirrors `obsidian_wl_is_critical_name()` in
 * `drivers/base/power/boeffla_wl_blocker.c` so the UI and kernel share an
 * identical safety boundary, protecting display, power keys, timers, USB-PD,
 * and Obsidian FastChargePro (`obsidian_chg`) thermal & True-Charge guards.
 */
object WakelockCatalog {

    val CRITICAL_EXACT_NAMES: Set<String> = setOf(
        "PowerManagerService.Display",
        "PowerManagerService.Broadcasts",
        "PowerManagerService.WakeLocks",
        "KeyEvents",
        "gpio-keys",
        "qpnp_pon",
        "power_key",
        "autosleep",
        "eventpoll",
        "alarmtimer",
        "alarm",
        "rtc0",
        "qcom-step-chg",
        "qcom-battery",
        "qcom-chargepump",
        "charge_pump_master",
        "CHG_PLCY_CP_WL",
        "CHG_PLCY_STD_PD_WL",
        "battery",
        "usb",
        "qpnp_fg",
        "bms",
        "chg_wake_lock",
        "deleted"
    )

    val CRITICAL_SUBSTRINGS: List<String> = listOf(
        "qpnp-smb5",
        "qpnp-qg",
        "qpnp-fg",
        "smb1398",
        "smb1396",
        "smb1390",
        "div2_cp",
        "pm6150_charger",
        "obsidian_chg",
        "qpnp_pon",
        "gpio-keys"
    )

    val CRITICAL_SYSTEM_PACKAGES: Set<String> = setOf(
        "android",
        "com.android.systemui",
        "com.android.phone",
        "com.android.providers.telephony",
        "com.android.server.telecom",
        "com.android.bluetooth",
        "com.android.deskclock",
        "com.google.android.deskclock",
        "com.abdoelbanaa.obsidianstudio",
        "com.kazesu.manager",
        "me.weishu.kernelsu"
    )

    /**
     * Wi-Fi / Netlink / IPA active data-path wakeup sources.
     * Blocking these on Qualcomm SM6250 (qcacld-3.0) can stall TCP keepalives / FCM push
     * delivery and cause apps like WhatsApp to take several seconds to regain internet on resume.
     */
    val WIFI_DATA_PATH_LOCKS: Set<String> = setOf(
        "qcom_rx_wakelock",
        "wlan_ipa",
        "wlan_wow_wl",
        "pmo_wow_wl",
        "wlan_rx_wake",
        "wlan_ctrl_wake",
        "wlan_wake",
        "wlan",
        "NETLINK",
        "netlink",
        "IPA_WS",
        "IPA_RM12",
        "netmgr_wl",
        "rmnet_ipa"
    )

    val INSTANT_MESSAGING_PACKAGES: List<String> = listOf(
        "com.whatsapp",
        "com.whatsapp.w4b",
        "org.telegram.messenger",
        "org.telegram.messenger.web",
        "com.facebook.orca",
        "com.viber.voip",
        "org.thoughtcrime.securesms"
    )

    fun isWifiDataPathLock(name: String): Boolean {
        val clean = name.trim()
        if (clean.isEmpty()) return false
        if (clean in WIFI_DATA_PATH_LOCKS) return true
        return clean.endsWith("*") && WIFI_DATA_PATH_LOCKS.any {
            it.startsWith(clean.removeSuffix("*"))
        }
    }

    fun isKernelProtectedCritical(name: String): Boolean {
        val clean = name.trim()
        if (clean.isEmpty()) return true
        if (clean in CRITICAL_EXACT_NAMES) return true
        if (clean.startsWith("usbpd") || clean.startsWith("CHG_PLCY_")) return true
        return CRITICAL_SUBSTRINGS.any { clean.contains(it) }
    }

    fun isCriticalSystemPackage(pkg: String): Boolean = pkg in CRITICAL_SYSTEM_PACKAGES

    private val exactEntries: Map<String, WakelockMeta> = mapOf(
        // --- Wi-Fi (qcacld-3.0 / WCN3990 SM6250) ---
        "qcom_rx_wakelock" to WakelockMeta(
            WakelockCategory.WIFI, WakelockRisk.MODERATE,
            "مسار استقبال حزم Wi-Fi الواردة (qcacld-3.0) — حجبه قد يؤخر وصول الإنترنت لتطبيقات مثل واتساب عند الرجوع إليها.",
            "qcacld-3.0 Wi-Fi RX packet delivery lock — blocking can delay WhatsApp / TCP reconnects on app resume.",
            "اتركه غير محجوب لإنترنت فوري ومستقر لواتساب وWi-Fi.",
            "Keep unblocked for instant WhatsApp & Wi-Fi responsiveness."
        ),
        "wlan_extscan_wl" to WakelockMeta(
            WakelockCategory.WIFI, WakelockRisk.SAFE,
            "فحص شبكات Wi-Fi الموسّع في الخلفية لخدمات الموقع.",
            "Wi-Fi background extended scan wakelock used for passive location scanning.",
            "آمن جداً للحجب — يوفر استيقاظات غير ضرورية دون أي تأثير على الإنترنت.",
            "Very safe to block — eliminates redundant scan wakeups with zero internet impact."
        ),
        "wlan_pno_wl" to WakelockMeta(
            WakelockCategory.WIFI, WakelockRisk.SAFE,
            "البحث المفضّل التلقائي عن الشبكات المحفوظة أثناء إغلاق الشاشة.",
            "Preferred Network Offload (PNO) scan while screen is off.",
            "آمن للحجب ولا يؤثر على سرعة اتصال Wi-Fi النشط.",
            "Safe to block without affecting active Wi-Fi speed."
        ),
        "wlan_wow_wl" to WakelockMeta(
            WakelockCategory.WIFI, WakelockRisk.MODERATE,
            "إيقاظ Wake-on-WLAN لاستقبال إشعارات الدفع وحزم TCP أثناء الخمول.",
            "Wake-on-WLAN (WoW) trigger for push notifications and TCP keepalives.",
            "اتركه مفتوحاً لضمان وصول رسائل واتساب ومكالمات VoIP فوراً.",
            "Keep unblocked for instant WhatsApp messages & VoIP calls."
        ),
        "pmo_wow_wl" to WakelockMeta(
            WakelockCategory.WIFI, WakelockRisk.MODERATE,
            "قفل وحدة PMO Power Management Offload لإيقاظ Wi-Fi عند وصول حزم الشبكة.",
            "qcacld-3.0 Power Management Offload (PMO) WoW wakelock for incoming packets.",
            "اتركه مفتوحاً للاستجابة الفورية لـ Wi-Fi والواتساب.",
            "Keep unblocked for instant Wi-Fi & WhatsApp push delivery."
        ),
        "wlan_ipa" to WakelockMeta(
            WakelockCategory.WIFI, WakelockRisk.MODERATE,
            "مسرّع الحزم العتادي IPA الخاص بـ Wi-Fi — حجبه قد يسبب بطئاً مؤقتاً في استئناف اتصال التطبيقات.",
            "WLAN hardware IPA packet offload wakelock — blocking may stall app socket resume on Wi-Fi.",
            "اتركه غير محجوب لثبات واستجابة Wi-Fi الفورية.",
            "Keep unblocked for instant Wi-Fi packet resumption."
        ),
        "wlan_tdls" to WakelockMeta(
            WakelockCategory.WIFI, WakelockRisk.SAFE,
            "رابط TDLS المباشر بين أجهزة Wi-Fi المحلية.",
            "Wi-Fi Tunneled Direct Link Setup (TDLS) peer wakelock.",
            "آمن للحجب لمعظم المستخدمين.",
            "Safe to block for most users."
        ),
        "wlan_rx_wake" to WakelockMeta(
            WakelockCategory.WIFI, WakelockRisk.MODERATE,
            "استقبال إطارات Wi-Fi الواردة وإبقاء السكون معلقاً لحظياً.",
            "Incoming Wi-Fi RX frame processing wakeup source.",
            "حجب متوسط — ممتاز لتوفير البطارية؛ قد يؤخر إشعارات الدفع بضع ثوانٍ على بعض الراوترات.",
            "Moderate — strong battery saver; may slightly delay push notifications on noisy routers."
        ),
        "wlan_ctrl_wake" to WakelockMeta(
            WakelockCategory.WIFI, WakelockRisk.MODERATE,
            "إطارات التحكم الإدارية بين الهاتف والراوتر (beacon/key renewal).",
            "Wi-Fi control/management packet wakeups from router.",
            "متوسط — آمن غالباً لكن راقب استقرار اتصال Wi-Fi عند إيقاظ الشاشة.",
            "Moderate — usually safe; verify instant Wi-Fi resume after long sleep."
        ),
        "wlan_wake" to WakelockMeta(
            WakelockCategory.WIFI, WakelockRisk.MODERATE,
            "موقظ Wi-Fi العام لـ qcacld-3.0 أثناء انتقالات الشبكة.",
            "General qcacld-3.0 driver wakeup source.",
            "متوسط — يُفضّل اختباره في بروفايل Standby Pro.",
            "Moderate — suitable for Standby Pro setups."
        ),
        "wlan" to WakelockMeta(
            WakelockCategory.WIFI, WakelockRisk.CAUTION,
            "القفل الرئيسي لتشغيل وتهيئة تعريف Wi-Fi.",
            "Primary qcacld-3.0 driver initialization and active state wakelock.",
            "حذر — قد يبطئ إعادة الاتصال أو يقطع التحميلات في الخلفية.",
            "Caution — may slow Wi-Fi reconnects or interrupt background downloads."
        ),
        "qcom_sap_wakelock" to WakelockMeta(
            WakelockCategory.WIFI, WakelockRisk.CAUTION,
            "قفل نقطة الاتصال الشخصية (Wi-Fi Hotspot / SoftAP).",
            "SoftAP / Wi-Fi Hotspot wakelock keeping tethering alive.",
            "لا تحجبه إذا كنت تستخدم نقطة الاتصال Hotspot.",
            "Do not block if you use Wi-Fi Hotspot tethering."
        ),
        "sap_dfs_wakelock" to WakelockMeta(
            WakelockCategory.WIFI, WakelockRisk.CAUTION,
            "فحص قنوات 5GHz DFS لنقطة الاتصال.",
            "SoftAP 5GHz DFS radar scanning wakelock.",
            "حذر عند استخدام Hotspot على 5GHz.",
            "Caution when using 5GHz Hotspot."
        ),
        "vdev_set_key" to WakelockMeta(
            WakelockCategory.WIFI, WakelockRisk.CAUTION,
            "تحديث مفاتيح تشفير WPA2/WPA3 مع الراوتر.",
            "WPA2/WPA3 encryption key negotiation wakelock.",
            "لا يُنصح بحجبه لتفادي انقطاع Wi-Fi عند تجديد المفتاح.",
            "Avoid blocking to prevent Wi-Fi drops during key re-negotiation."
        ),
        "wcnss" to WakelockMeta(
            WakelockCategory.WIFI, WakelockRisk.CAUTION,
            "نظام الاتصال اللاسلكي الفرعي Qualcomm WCNSS.",
            "Qualcomm wireless subsystem core wakelock.",
            "حذر — اتركه مفتوحاً للاستقرار العام.",
            "Caution — leave unblocked for general wireless stability."
        ),

        // --- Cellular / IPA / Network ---
        "NETLINK" to WakelockMeta(
            WakelockCategory.CELLULAR_IPA, WakelockRisk.MODERATE,
            "إشعارات مقبس Netlink بين الكيرنل وnetd — حجبه قد يؤخر استعادة اتصال التطبيقات بالإنترنت عند التنقل بينها.",
            "Kernel-to-netd Netlink network state socket — blocking can delay app internet reconnection.",
            "اتركه غير محجوب إذا لاحظت تأخر اتصال واتساب أو التطبيقات بالإنترنت.",
            "Keep unblocked for instant app network state & WhatsApp reconnection."
        ),
        "netlink" to WakelockMeta(
            WakelockCategory.CELLULAR_IPA, WakelockRisk.MODERATE,
            "إشعارات مقبس Netlink الداخلية للشبكة.",
            "Kernel Netlink network event wakeup source.",
            "اتركه غير محجوب لضمان سرعة استجابة الشبكة للتطبيقات.",
            "Keep unblocked for instant app network responsiveness."
        ),
        "IPA_WS" to WakelockMeta(
            WakelockCategory.CELLULAR_IPA, WakelockRisk.MODERATE,
            "مسرّع حزم الإنترنت Qualcomm IPA (بيانات الهاتف وWi-Fi offload).",
            "Qualcomm Internet Packet Accelerator (IPA) main wakeup source.",
            "متوسط — يقلل استنزاف بيانات 4G/LTE في السكون؛ اختبره مع المكالمات والبيانات.",
            "Moderate — cuts 4G/LTE standby drain; verify mobile data wake responsiveness."
        ),
        "IPA_RM12" to WakelockMeta(
            WakelockCategory.CELLULAR_IPA, WakelockRisk.MODERATE,
            "مدير موارد IPA للانتقال بين الخمول وتدفق البيانات الخلوية.",
            "IPA Resource Manager #12 wakeup lock for modem data paths.",
            "متوسط — شائع حجبه في أوضاع التوفير الليلي.",
            "Moderate — commonly blocked in deep standby profiles."
        ),
        "netmgr_wl" to WakelockMeta(
            WakelockCategory.CELLULAR_IPA, WakelockRisk.MODERATE,
            "مدير شبكة المودم Qualcomm NetMgr لتتبع واجهات rmnet.",
            "Qualcomm modem network manager wakelock.",
            "متوسط — يساعد في تقليل استيقاظ 4G في مناطق ضعف التغطية.",
            "Moderate — reduces 4G wakeups in weak-signal areas."
        ),
        "DIAG_WS" to WakelockMeta(
            WakelockCategory.CELLULAR_IPA, WakelockRisk.SAFE,
            "قناة تشخيص المودم Qualcomm DIAG غير المستخدمة للمستهلك العادي.",
            "Qualcomm modem diagnostic (DIAG) logging wakeup source.",
            "آمن جداً للحجب.",
            "Very safe to block."
        ),
        "bam_dmux_wakelock" to WakelockMeta(
            WakelockCategory.CELLULAR_IPA, WakelockRisk.CAUTION,
            "ناقل بيانات المودم BAM-DMUX.",
            "Modem BAM-DMUX data transport wakelock.",
            "حذر — قد يؤثر على استقرار بيانات الجوال.",
            "Caution — may impact cellular data stability."
        ),
        "qcril" to WakelockMeta(
            WakelockCategory.CELLULAR_IPA, WakelockRisk.CAUTION,
            "طبقة واجهة الراديو للمكالمات والرسائل SMS.",
            "Qualcomm Radio Interface Layer (calls/SMS/signal) wakelock.",
            "لا يُنصح بحجبه حتى لا تفوتك المكالمات أو SMS.",
            "Avoid blocking to prevent missed calls or SMS."
        ),
        "rmnet_ipa" to WakelockMeta(
            WakelockCategory.CELLULAR_IPA, WakelockRisk.MODERATE,
            "واجهة بيانات الجوال عبر IPA.",
            "Cellular rmnet IPA interface wakeup source.",
            "متوسط — اختبر استقرار الإشعارات على بيانات الجوال.",
            "Moderate — verify mobile data push reliability."
        ),

        // --- Bluetooth ---
        "hal_bluetooth_lock" to WakelockMeta(
            WakelockCategory.BLUETOOTH, WakelockRisk.SAFE,
            "طبقة HAL للبلوتوث — أحياناً تبقى عالقة بعد فصل السماعة أو المسح.",
            "Bluetooth HAL wakelock — notorious for lingering after BLE scans or disconnects.",
            "آمن للحجب في السكون اليومي؛ فك حجبه إذا تقطع صوت البلوتوث عند قفل الشاشة.",
            "Safe for daily standby; unblock if Bluetooth audio stutters with screen off."
        ),
        "bluesleep" to WakelockMeta(
            WakelockCategory.BLUETOOTH, WakelockRisk.MODERATE,
            "موقظ UART للنوم/الاستيقاظ في شريحة البلوتوث.",
            "Bluetooth UART sleep/wake handshake driver lock.",
            "متوسط — مناسب لتوفير البطارية عند عدم استخدام سماعة/ساعة ذكية باستمرار.",
            "Moderate — saves power when not streaming BT audio with screen off."
        ),
        "bluedroid_timer" to WakelockMeta(
            WakelockCategory.BLUETOOTH, WakelockRisk.MODERATE,
            "مؤقت مكدس البلوتوث للتحقق من الأجهزة والأحداث المجدولة.",
            "Bluetooth stack timer wakeup source.",
            "متوسط — فعّال ضد استنزاف BLE في الخلفية؛ راقب اتصال الساعة الذكية.",
            "Moderate — curbs BLE drain; watch smartwatch sync if enabled."
        ),

        // --- Timers & Android PowerManager ---
        "timerfd" to WakelockMeta(
            WakelockCategory.TIMERS, WakelockRisk.MODERATE,
            "مؤقتات Linux timerfd من عمليات الخلفية والخدمات.",
            "Linux timerfd wakeup events scheduled by userspace daemons/services.",
            "متوسط — يقلل تقطيع السبات العميق؛ تحقق من دقة المنبهات وتطبيقات المراسلة.",
            "Moderate — reduces fragmented sleep; verify alarms & messaging timing."
        ),
        "alarmtimer" to WakelockMeta(
            WakelockCategory.TIMERS, WakelockRisk.CRITICAL,
            "مؤقت منبهات RTC الحرج للنظام (المنبه، Doze، المهام المجدولة).",
            "Kernel RTC alarmtimer core wakeup source (alarms, Doze maintenance).",
            "حرج ومحمي بـ strict_safety — حجبه يعطّل المنبهات وتوقيت النظام.",
            "Critical & protected by strict_safety — blocking breaks alarms."
        ),
        "PowerManagerService.WakeLocks" to WakelockMeta(
            WakelockCategory.TIMERS, WakelockRisk.CRITICAL,
            "الوعاء الرئيسي لكل Android Partial Wakelocks الخاصة بالتطبيقات (افحص تبويب أندرويد لمعرفة التطبيق المسبب!).",
            "Master container for all Android app Partial Wakelocks (inspect Android tab to find culprit apps!).",
            "حرج ومحمي — لا تحجبه على مستوى الكيرنل، بل قيّد التطبيق المسبب عبر AppOps!",
            "Critical & protected — never block globally; restrict the offending app via AppOps instead!"
        ),

        // --- Power & Charging (Protected for Obsidian FastChargePro / obsidian_chg!) ---
        "qcom-step-chg" to WakelockMeta(
            WakelockCategory.POWER_CHARGING, WakelockRisk.CRITICAL,
            "محرك Step Charging وJEITA الحراري — يعتمد عليه Obsidian FastChargePro للحماية الحرارية (48°C/49°C) والتشبّع الحقيقي True-Charge.",
            "Step-Charging & JEITA thermal engine — required by Obsidian FastChargePro (48°C/49°C guards & True-Charge CV).",
            "حرج ومحمي تلقائياً لتوافق FastChargePro الكامل — صفر استيقاظ عند فصل الشاحن.",
            "Critical & auto-protected for FastChargePro safety — zero wakeups when unplugged."
        ),
        "qcom-battery" to WakelockMeta(
            WakelockCategory.POWER_CHARGING, WakelockRisk.CRITICAL,
            "طبقة إدارة البطارية والشحن المتوازي في Qualcomm PM6150 / obsidian_chg.",
            "Qualcomm PM6150 battery & parallel charging coordinator (obsidian_chg).",
            "حرج ومحمي تلقائياً — يمنع مشاكل القراءة والحماية الحرارية.",
            "Critical & auto-protected for accurate gauge & thermal safety."
        ),
        "qcom-chargepump" to WakelockMeta(
            WakelockCategory.POWER_CHARGING, WakelockRisk.CRITICAL,
            "مضخة الشحن المباشر 2:1 (Charge Pump) للشحن السريع 22W–33W.",
            "Direct 2:1 Charge Pump wakeup source for Fast/Turbo charging.",
            "حرج ومحمي تلقائياً لسلامة الشحن السريع.",
            "Critical & auto-protected for fast-charge safety."
        ),
        "battery" to WakelockMeta(
            WakelockCategory.POWER_CHARGING, WakelockRisk.CRITICAL,
            "قفل تحديث حالة البطارية ونسبة الشحن والحرارة.",
            "Battery health, level, and temperature notification wakeup source.",
            "حرج ومحمي بـ strict_safety.",
            "Critical & protected by strict_safety."
        ),
        "usb" to WakelockMeta(
            WakelockCategory.POWER_CHARGING, WakelockRisk.CRITICAL,
            "اكتشاف توصيل كابل USB ونوع الشاحن ونقل البيانات (AICL/SDP/DCP).",
            "USB cable plug/unplug, charger detection (AICL/SDP/DCP) and data enumeration.",
            "حرج ومحمي بـ strict_safety.",
            "Critical & protected by strict_safety."
        ),
        "qpnp_fg" to WakelockMeta(
            WakelockCategory.POWER_CHARGING, WakelockRisk.CRITICAL,
            "رقاقة قياس سعة البطارية (Fuel Gauge) لمنع النسب الوهمية.",
            "Qualcomm PMIC Fuel Gauge wakelock preventing phantom SOC.",
            "حرج ومحمي بـ strict_safety.",
            "Critical & protected by strict_safety."
        ),
        "bms" to WakelockMeta(
            WakelockCategory.POWER_CHARGING, WakelockRisk.CRITICAL,
            "نظام مراقبة البطارية BMS.",
            "Battery Monitoring System (BMS) wakelock.",
            "حرج ومحمي بـ strict_safety.",
            "Critical & protected by strict_safety."
        ),
        "chg_wake_lock" to WakelockMeta(
            WakelockCategory.POWER_CHARGING, WakelockRisk.CRITICAL,
            "قفل أمان الشاحن أثناء تنظيم التيار والجهد.",
            "Charger safety lock during current/voltage regulation.",
            "حرج ومحمي بـ strict_safety.",
            "Critical & protected by strict_safety."
        ),
        "charge_pump_master" to WakelockMeta(
            WakelockCategory.POWER_CHARGING, WakelockRisk.CRITICAL,
            "مضخة الشحن المباشر الرئيسية 2:1 (SMB1396/SMB1398 على joyeuse/miatoll).",
            "Master 2:1 direct charge-pump power supply (SMB1396/SMB1398 on joyeuse/miatoll).",
            "حرج ومحمي تلقائياً لسلامة الشحن السريع 33W.",
            "Critical & auto-protected for 33W fast-charge safety."
        ),
        "CHG_PLCY_CP_WL" to WakelockMeta(
            WakelockCategory.POWER_CHARGING, WakelockRisk.CRITICAL,
            "سياسة التحكم بمضخة الشحن السريع (Xiaomi/QTI Charge Policy — يعمل فقط أثناء الشحن).",
            "Fast-charge Charge-Pump policy wakelock (active only while charging).",
            "حرج ومحمي تلقائياً لتوافق FastChargePro الكامل.",
            "Critical & auto-protected for FastChargePro compatibility."
        ),
        "CHG_PLCY_STD_PD_WL" to WakelockMeta(
            WakelockCategory.POWER_CHARGING, WakelockRisk.CRITICAL,
            "سياسة الشحن القياسي والتفاوض مع USB-PD/PPS (يعمل فقط أثناء توصيل الشاحن).",
            "Standard USB-PD/PPS charging policy wakelock (active only while plugged in).",
            "حرج ومحمي تلقائياً لسلامة USB-PD.",
            "Critical & auto-protected for USB-PD charging safety."
        ),
        "otg_default" to WakelockMeta(
            WakelockCategory.POWER_CHARGING, WakelockRisk.CAUTION,
            "اكتشاف منفذ USB-C OTG وتبديل دور الطاقة/البيانات.",
            "USB-C OTG / Type-C role detection wakelock.",
            "يُفضّل إبقائه مفتوحاً لاكتشاف الشاحن وفلاشات USB-OTG فوراً.",
            "Keep unblocked for reliable USB-OTG & Type-C detection."
        ),
        "0-0028" to WakelockMeta(
            WakelockCategory.SENSORS, WakelockRisk.CAUTION,
            "شريحة NFC على ناقل I2C (qcom,nq-nci @ 0x28).",
            "Qualcomm NFC controller on I2C bus 0 (qcom,nq-nci @ 0x28).",
            "إذا لم تستخدم NFC فأغلق NFC من الإعدادات السريعة بدلاً من حجب القفل.",
            "Turn off NFC in Quick Settings if unused instead of blocking this lock."
        ),

        // --- Sensors & Biometrics ---
        "fpc_ttw_wl" to WakelockMeta(
            WakelockCategory.SENSORS, WakelockRisk.CAUTION,
            "إيقاظ مستشعر البصمة FPC عند اللمس.",
            "FPC fingerprint sensor tap-to-wake wakelock.",
            "لا تحجبه إذا كنت تفتح الهاتف بالبصمة والشاشة مغلقة.",
            "Avoid blocking if using screen-off fingerprint unlock."
        ),
        "goodix_fp" to WakelockMeta(
            WakelockCategory.SENSORS, WakelockRisk.CAUTION,
            "إيقاظ مستشعر البصمة Goodix عند اللمس.",
            "Goodix fingerprint sensor wakelock.",
            "لا تحجبه لبقاء فتح البصمة فورياً.",
            "Avoid blocking for instant fingerprint unlock."
        ),
        "hal_sensors" to WakelockMeta(
            WakelockCategory.SENSORS, WakelockRisk.CAUTION,
            "مستشعرات الحركة والتقارب والدوران (Raise-to-Wake / Doze motion).",
            "Android Sensors HAL wakelock (motion, proximity, pickup gestures).",
            "حذر — قد يعطّل رفع الهاتف للإيقاظ أو عداد الخطوات.",
            "Caution — may affect raise-to-wake or step counter."
        ),

        // --- System / Display / Core ---
        "PowerManagerService.Display" to WakelockMeta(
            WakelockCategory.SYSTEM, WakelockRisk.CRITICAL,
            "يبقي الجهاز مستيقظاً أثناء تشغيل الشاشة.",
            "Keeps device awake while the display is turned ON.",
            "حرج ومحمي — حجبه يسبب تعليق الشاشة فوراً.",
            "Critical & protected — blocking breaks display wake."
        ),
        "PowerManagerService.Broadcasts" to WakelockMeta(
            WakelockCategory.SYSTEM, WakelockRisk.CRITICAL,
            "إيصال رسائل البث الحرجة لنظام أندرويد (إغلاق الشاشة/المكالمات/الشحن).",
            "Delivers ordered system broadcasts (screen off, calls, power).",
            "حرج ومحمي بـ strict_safety.",
            "Critical & protected by strict_safety."
        ),
        "KeyEvents" to WakelockMeta(
            WakelockCategory.SYSTEM, WakelockRisk.CRITICAL,
            "معالجة ضغطات زر الطاقة وأزرار الصوت لإيقاظ الجهاز.",
            "Processes power & volume button wake events.",
            "حرج ومحمي بـ strict_safety.",
            "Critical & protected by strict_safety."
        ),
        "gpio-keys" to WakelockMeta(
            WakelockCategory.SYSTEM, WakelockRisk.CRITICAL,
            "مقاطعات الأزرار العتادية GPIO.",
            "Hardware GPIO key interrupts.",
            "حرج ومحمي بـ strict_safety.",
            "Critical & protected by strict_safety."
        ),
        "qpnp_pon" to WakelockMeta(
            WakelockCategory.SYSTEM, WakelockRisk.CRITICAL,
            "وحدة زر التشغيل PMIC Power-On.",
            "PMIC Power-On (power key) hardware wakeup source.",
            "حرج ومحمي بـ strict_safety.",
            "Critical & protected by strict_safety."
        ),
        "eventpoll" to WakelockMeta(
            WakelockCategory.SYSTEM, WakelockRisk.CRITICAL,
            "آلية epoll الأساسية لإيقاظ النواة من I/O.",
            "Core kernel epoll wake event synchronization.",
            "حرج ومحمي بـ strict_safety.",
            "Critical & protected by strict_safety."
        ),
        "autosleep" to WakelockMeta(
            WakelockCategory.SYSTEM, WakelockRisk.CRITICAL,
            "محرك السكون التلقائي في النواة.",
            "Kernel autosleep core mechanism.",
            "حرج ومحمي بـ strict_safety.",
            "Critical & protected by strict_safety."
        ),
        "smp2p-sleepstate" to WakelockMeta(
            WakelockCategory.SYSTEM, WakelockRisk.CAUTION,
            "مزامنة حالة السكون بين المعالج والمودم وADSP عبر SMP2P.",
            "Notifies modem/ADSP subsystems of APSS sleep transitions via SMP2P.",
            "اتركه مفتوحاً لتنسيق سكون العتاد بشكل سليم.",
            "Leave unblocked for proper SoC subsystem sleep coordination."
        ),
        "qcom_smd" to WakelockMeta(
            WakelockCategory.SYSTEM, WakelockRisk.CAUTION,
            "اتصال الذاكرة المشتركة مع المعالجات المساعدة (Modem/ADSP/CDSP).",
            "Qualcomm Shared Memory Driver IPC wakeup source.",
            "حذر — قد يعطّل تواصل المودم أو الصوت.",
            "Caution — may disrupt modem or audio DSP communication."
        ),
        "BGRSB_wake_lock" to WakelockMeta(
            WakelockCategory.SYSTEM, WakelockRisk.SAFE,
            "وحدة اتصال خلفية Qualcomm BGRSB.",
            "Qualcomm background remote subsystem bridge lock.",
            "آمن عادةً للحجب إذا ظهر بشكل متكرر.",
            "Usually safe to block if frequently active."
        ),
        "deleted" to WakelockMeta(
            WakelockCategory.SYSTEM, WakelockRisk.CRITICAL,
            "مجموع إحصائيات المصادر المؤقتة التي تم إلغاء تسجيلها منذ الإقلاع (ليس قفلاً فعلياً).",
            "Aggregated stats of destroyed/unregistered wakeup sources since boot (virtual entry).",
            "سجل إحصائي فقط — لا يمكن حجبه.",
            "Virtual aggregate counter — not blockable."
        )
    )

    fun describe(name: String, isUserspace: Boolean = false): WakelockMeta {
        exactEntries[name]?.let { return it }

        val low = name.lowercase()
        // Charging / PM6150 / USB-PD devices (always CRITICAL for FastChargePro safety!)
        if (isKernelProtectedCritical(name)) {
            val isChg = low.contains("smb") || low.contains("qg") || low.contains("fg") ||
                low.contains("chg") || low.contains("charger") || low.startsWith("usbpd") ||
                low.startsWith("chg_plcy_") || low.contains("div2_cp") || low.contains("charge_pump") ||
                low.contains("battery") || low.contains("usb")
            return if (isChg) {
                WakelockMeta(
                    WakelockCategory.POWER_CHARGING, WakelockRisk.CRITICAL,
                    "جهاز شحن/وقود/USB-PD عتادي محمي تلقائياً لضمان عمل Obsidian FastChargePro والحماية الحرارية.",
                    "Hardware charger/gauge/USB-PD wakeup source auto-protected for Obsidian FastChargePro & thermal safety.",
                    "حرج ومحمي بـ strict_safety — صفر استيقاظ في السكون عند فصل الكابل.",
                    "Critical & protected by strict_safety — zero wakeups when unplugged."
                )
            } else {
                WakelockMeta(
                    WakelockCategory.SYSTEM, WakelockRisk.CRITICAL,
                    "مصدر إيقاظ حرج للنظام محمي تلقائياً بـ strict_safety.",
                    "Critical core system wakeup source protected by strict_safety.",
                    "لا يُنصح بحجبه لتفادي مشاكل الاستقرار.",
                    "Protected to prevent system instability."
                )
            }
        }

        return when {
            isUserspace -> WakelockMeta(
                WakelockCategory.USERSPACE, WakelockRisk.MODERATE,
                "قفل Wakelock مُسجّل من مساحة المستخدم عبر /sys/power/wake_lock.",
                "Userspace-held kernel wakelock acquired via /sys/power/wake_lock.",
                "يمكن تحريره مؤقتاً عبر wake_unlock إذا بقي عالقاً.",
                "Can be released via wake_unlock if stuck active."
            )
            "wlan" in low || "wifi" in low || "wcnss" in low || "wow_" in low || "roam_" in low || "qcom_rx" in low ->
                WakelockMeta(
                    WakelockCategory.WIFI, WakelockRisk.MODERATE,
                    "مصدر إيقاظ خاص بشبكة Wi-Fi (تعريف qcacld-3.0).",
                    "Wi-Fi subsystem wakeup source (qcacld-3.0).",
                    "راقب مدة منع السكون قبل الحجب.",
                    "Inspect prevent-suspend duration before blocking."
                )
            "ipa" in low || "rmnet" in low || "netmgr" in low || "modem" in low || "qcril" in low ||
                "qmi" in low || "netlink" in low || "diag" in low || "gladiator" in low || "glink" in low ->
                WakelockMeta(
                    WakelockCategory.CELLULAR_IPA, WakelockRisk.MODERATE,
                    "مصدر إيقاظ للمودم الخلوي أو تسريع الحزم IPA.",
                    "Cellular modem, QMI/GLINK, or IPA packet accelerator wakeup source."
                )
            "bt_" in low || "blue" in low || "hci" in low ->
                WakelockMeta(
                    WakelockCategory.BLUETOOTH, WakelockRisk.MODERATE,
                    "مصدر إيقاظ خاص بالبلوتوث أو BLE.",
                    "Bluetooth / BLE hardware or stack wakeup source."
                )
            "timer" in low || "alarm" in low || "rtc" in low || "hrtimer" in low ->
                WakelockMeta(
                    WakelockCategory.TIMERS, WakelockRisk.CAUTION,
                    "مؤقت أو منبه مجدول في النواة.",
                    "Kernel timer or scheduled alarm wakeup source."
                )
            "chg" in low || "batt" in low || "usb" in low || "vbus" in low || "typec" in low || "pm6150" in low || "pd_" in low ->
                WakelockMeta(
                    WakelockCategory.POWER_CHARGING, WakelockRisk.CAUTION,
                    "مصدر مرتبط بالطاقة أو USB أو الشحن — يُنصح بإبقائه مفتوحاً لسلامة الشحن.",
                    "Power, USB, or charging-related source — leave unblocked for charging reliability."
                )
            "sensor" in low || "ssc" in low || "slpi" in low || "fpc" in low || "goodix" in low ||
                "touch" in low || "fts" in low || "nt36" in low || "prox" in low || "gyro" in low ->
                WakelockMeta(
                    WakelockCategory.SENSORS, WakelockRisk.CAUTION,
                    "مستشعر عتادي أو شاشة لمس أو بصمة.",
                    "Hardware sensor, touchscreen, or biometric wakeup source."
                )
            else ->
                WakelockMeta(
                    WakelockCategory.SYSTEM, WakelockRisk.CAUTION,
                    "مصدر إيقاظ خاص بالنواة أو أحد تعريفات العتاد.",
                    "Kernel or hardware device driver wakeup source."
                )
        }
    }
}
