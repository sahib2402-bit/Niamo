package com.niamo.nmanager.settings

import androidx.compose.ui.unit.LayoutDirection

enum class TranslationCoverage(val badge: String) {
    COMPLETE("Complete"),
    CORE("Core UI"),
    ENGLISH_FALLBACK("Partial / EN Fallback")
}

data class NLanguageOption(
    val code: String,
    val nativeName: String,
    val englishName: String,
    val isRtl: Boolean = false,
    val coverage: TranslationCoverage = TranslationCoverage.ENGLISH_FALLBACK
)

data class NStrings(
    val files: String,
    val tools: String,
    val workspace: String,
    val settings: String,
    val search: String,
    val cancel: String,
    val ok: String,
    val save: String,
    val close: String,
    val back: String,
    val refresh: String,
    val dualPane: String,
    val gridView: String,
    val listView: String,
    val hiddenFiles: String,
    val bookmarks: String,
    val recentFiles: String,
    val recycleBin: String,
    val installedApps: String,
    val languageLabel: String,
    val nFontLabel: String,
    val themeStudioLabel: String,
    val logoStudioLabel: String,
    val animationBarLabel: String,
    val permissionsLabel: String,
    val securityLabel: String,
    val aboutLabel: String,
    val nBuilderLabel: String,
    val errorGeneric: String,
    val vipTitle: String = "Purchase VIP",
    val telegramCommunity: String = "Telegram Community"
)

/**
 * 155-language catalog & localization dictionary for N Manager.
 * Complete, tested UI translations are bundled for:
 *   English (en), Bengali (bn), Hindi (hi), Urdu (ur, RTL), Indonesian (id), Turkish (tr),
 * plus Core UI translations for Malay (ms), Arabic (ar, RTL), Spanish (es), and French (fr).
 * Remaining languages are listed honestly as Partial / English Fallback so zero fake strings appear.
 */
object NLocalization {
    val supportedLanguages: List<NLanguageOption> = listOf(
        // Priority complete languages
        NLanguageOption("en", "English", "English", false, TranslationCoverage.COMPLETE),
        NLanguageOption("bn", "বাংলা", "Bengali", false, TranslationCoverage.COMPLETE),
        NLanguageOption("hi", "हिन्दी", "Hindi", false, TranslationCoverage.COMPLETE),
        NLanguageOption("ur", "اردو", "Urdu", true, TranslationCoverage.COMPLETE),
        NLanguageOption("id", "Bahasa Indonesia", "Indonesian", false, TranslationCoverage.COMPLETE),
        NLanguageOption("tr", "Türkçe", "Turkish", false, TranslationCoverage.COMPLETE),
        // Core UI languages
        NLanguageOption("ms", "Bahasa Melayu", "Malay", false, TranslationCoverage.CORE),
        NLanguageOption("ar", "العربية", "Arabic", true, TranslationCoverage.CORE),
        NLanguageOption("es", "Español", "Spanish", false, TranslationCoverage.CORE),
        NLanguageOption("fr", "Français", "French", false, TranslationCoverage.CORE),
        // Global catalog (145+ additional ISO languages — honest EN fallback until translated)
        NLanguageOption("zh", "中文 (简体)", "Chinese (Simplified)"),
        NLanguageOption("zh-TW", "中文 (繁體)", "Chinese (Traditional)"),
        NLanguageOption("ja", "日本語", "Japanese"),
        NLanguageOption("ko", "한국어", "Korean"),
        NLanguageOption("pt", "Português", "Portuguese"),
        NLanguageOption("pt-BR", "Português (Brasil)", "Portuguese (Brazil)"),
        NLanguageOption("ru", "Русский", "Russian"),
        NLanguageOption("de", "Deutsch", "German"),
        NLanguageOption("it", "Italiano", "Italian"),
        NLanguageOption("nl", "Nederlands", "Dutch"),
        NLanguageOption("pl", "Polski", "Polish"),
        NLanguageOption("uk", "Українська", "Ukrainian"),
        NLanguageOption("vi", "Tiếng Việt", "Vietnamese"),
        NLanguageOption("th", "ไทย", "Thai"),
        NLanguageOption("fa", "فارسی", "Persian", isRtl = true),
        NLanguageOption("he", "עברית", "Hebrew", isRtl = true),
        NLanguageOption("ps", "پښتو", "Pashto", isRtl = true),
        NLanguageOption("sd", "سنڌي", "Sindhi", isRtl = true),
        NLanguageOption("ug", "ئۇيغۇرچە", "Uyghur", isRtl = true),
        NLanguageOption("ckb", "کوردی (سۆرانی)", "Kurdish (Sorani)", isRtl = true),
        NLanguageOption("yi", "ייִדיש", "Yiddish", isRtl = true),
        NLanguageOption("dv", "ދިވެހި", "Divehi", isRtl = true),
        NLanguageOption("ta", "தமிழ்", "Tamil"),
        NLanguageOption("te", "తెలుగు", "Telugu"),
        NLanguageOption("mr", "मराठी", "Marathi"),
        NLanguageOption("gu", "ગુજરાતી", "Gujarati"),
        NLanguageOption("kn", "ಕನ್ನಡ", "Kannada"),
        NLanguageOption("ml", "മലയാളം", "Malayalam"),
        NLanguageOption("pa", "ਪੰਜਾਬੀ", "Punjabi"),
        NLanguageOption("or", "ଓଡ଼ିଆ", "Odia"),
        NLanguageOption("as", "অসমীয়া", "Assamese"),
        NLanguageOption("ne", "नेपाली", "Nepali"),
        NLanguageOption("si", "සිංහල", "Sinhala"),
        NLanguageOption("my", "မြန်မာ", "Burmese"),
        NLanguageOption("km", "ខ្មែរ", "Khmer"),
        NLanguageOption("lo", "ລາວ", "Lao"),
        NLanguageOption("tl", "Tagalog", "Filipino / Tagalog"),
        NLanguageOption("ceb", "Cebuano", "Cebuano"),
        NLanguageOption("ilo", "Ilokano", "Ilocano"),
        NLanguageOption("jv", "Basa Jawa", "Javanese"),
        NLanguageOption("su", "Basa Sunda", "Sundanese"),
        NLanguageOption("sw", "Kiswahili", "Swahili"),
        NLanguageOption("am", "አማርኛ", "Amharic"),
        NLanguageOption("ha", "Hausa", "Hausa"),
        NLanguageOption("yo", "Yorùbá", "Yoruba"),
        NLanguageOption("ig", "Igbo", "Igbo"),
        NLanguageOption("zu", "isiZulu", "Zulu"),
        NLanguageOption("xh", "isiXhosa", "Xhosa"),
        NLanguageOption("af", "Afrikaans", "Afrikaans"),
        NLanguageOption("so", "Soomaali", "Somali"),
        NLanguageOption("rw", "Kinyarwanda", "Kinyarwanda"),
        NLanguageOption("sn", "chiShona", "Shona"),
        NLanguageOption("mg", "Malagasy", "Malagasy"),
        NLanguageOption("ti", "ትግርኛ", "Tigrinya"),
        NLanguageOption("om", "Afaan Oromoo", "Oromo"),
        NLanguageOption("el", "Ελληνικά", "Greek"),
        NLanguageOption("cs", "Čeština", "Czech"),
        NLanguageOption("sk", "Slovenčina", "Slovak"),
        NLanguageOption("hu", "Magyar", "Hungarian"),
        NLanguageOption("ro", "Română", "Romanian"),
        NLanguageOption("bg", "Български", "Bulgarian"),
        NLanguageOption("hr", "Hrvatski", "Croatian"),
        NLanguageOption("sr", "Српски", "Serbian"),
        NLanguageOption("bs", "Bosanski", "Bosnian"),
        NLanguageOption("sl", "Slovenščina", "Slovenian"),
        NLanguageOption("mk", "Македонски", "Macedonian"),
        NLanguageOption("sq", "Shqip", "Albanian"),
        NLanguageOption("sv", "Svenska", "Swedish"),
        NLanguageOption("da", "Dansk", "Danish"),
        NLanguageOption("no", "Norsk", "Norwegian"),
        NLanguageOption("fi", "Suomi", "Finnish"),
        NLanguageOption("is", "Íslenska", "Icelandic"),
        NLanguageOption("et", "Eesti", "Estonian"),
        NLanguageOption("lv", "Latviešu", "Latvian"),
        NLanguageOption("lt", "Lietuvių", "Lithuanian"),
        NLanguageOption("ga", "Gaeilge", "Irish"),
        NLanguageOption("cy", "Cymraeg", "Welsh"),
        NLanguageOption("gd", "Gàidhlig", "Scottish Gaelic"),
        NLanguageOption("eu", "Euskara", "Basque"),
        NLanguageOption("ca", "Català", "Catalan"),
        NLanguageOption("gl", "Galego", "Galician"),
        NLanguageOption("mt", "Malti", "Maltese"),
        NLanguageOption("lb", "Lëtzebuergesch", "Luxembourgish"),
        NLanguageOption("be", "Беларуская", "Belarusian"),
        NLanguageOption("ka", "ქართული", "Georgian"),
        NLanguageOption("hy", "Հայերեն", "Armenian"),
        NLanguageOption("az", "Azərbaycan", "Azerbaijani"),
        NLanguageOption("kk", "Қазақша", "Kazakh"),
        NLanguageOption("uz", "Oʻzbek", "Uzbek"),
        NLanguageOption("ky", "Кыргызча", "Kyrgyz"),
        NLanguageOption("tg", "Тоҷикӣ", "Tajik"),
        NLanguageOption("tk", "Türkmen", "Turkmen"),
        NLanguageOption("mn", "Монгол", "Mongolian"),
        NLanguageOption("bo", "བོད་ཡིག", "Tibetan"),
        NLanguageOption("dz", "རྫོང་ཁ", "Dzongkha"),
        NLanguageOption("ku", "Kurdî (Kurmancî)", "Kurdish (Kurmanji)"),
        NLanguageOption("tt", "Татарча", "Tatar"),
        NLanguageOption("ba", "Башҡорт", "Bashkir"),
        NLanguageOption("cv", "Чӑвашла", "Chuvash"),
        NLanguageOption("os", "Ирон", "Ossetian"),
        NLanguageOption("ce", "Нохчийн", "Chechen"),
        NLanguageOption("av", "Авар", "Avar"),
        NLanguageOption("sa", "संस्कृतम्", "Sanskrit"),
        NLanguageOption("mai", "मैथिली", "Maithili"),
        NLanguageOption("bho", "भोजपुरी", "Bhojpuri"),
        NLanguageOption("doi", "डोगरी", "Dogri"),
        NLanguageOption("kok", "कोंकणी", "Konkani"),
        NLanguageOption("mni", "ꯃꯩꯇꯩꯂꯣꯟ", "Manipuri (Meitei)"),
        NLanguageOption("sat", "ᱥᱟᱱᱛᱟᱲᱤ", "Santali"),
        NLanguageOption("ks", "कॉशुर / کٲشُر", "Kashmiri", isRtl = true),
        NLanguageOption("new", "नेपाल भाषा", "Newari"),
        NLanguageOption("bh", "बिहारी", "Bihari"),
        NLanguageOption("ht", "Kreyòl Ayisyen", "Haitian Creole"),
        NLanguageOption("qu", "Runasimi", "Quechua"),
        NLanguageOption("gn", "Avañe'ẽ", "Guarani"),
        NLanguageOption("ay", "Aymar Aru", "Aymara"),
        NLanguageOption("nah", "Nāhuatl", "Nahuatl"),
        NLanguageOption("mi", "Te Reo Māori", "Māori"),
        NLanguageOption("sm", "Gagana Samoa", "Samoan"),
        NLanguageOption("to", "Lea Fakatonga", "Tongan"),
        NLanguageOption("fj", "Vosa Vakaviti", "Fijian"),
        NLanguageOption("haw", "ʻŌlelo Hawaiʻi", "Hawaiian"),
        NLanguageOption("ty", "Reo Tahiti", "Tahitian"),
        NLanguageOption("eo", "Esperanto", "Esperanto"),
        NLanguageOption("la", "Latina", "Latin"),
        NLanguageOption("ia", "Interlingua", "Interlingua"),
        NLanguageOption("vo", "Volapük", "Volapük"),
        NLanguageOption("fo", "Føroyskt", "Faroese"),
        NLanguageOption("br", "Brezhoneg", "Breton"),
        NLanguageOption("oc", "Occitan", "Occitan"),
        NLanguageOption("co", "Corsu", "Corsican"),
        NLanguageOption("fy", "Frysk", "Western Frisian"),
        NLanguageOption("sc", "Sardu", "Sardinian"),
        NLanguageOption("rm", "Rumantsch", "Romansh"),
        NLanguageOption("wa", "Walon", "Walloon"),
        NLanguageOption("ast", "Asturianu", "Asturian"),
        NLanguageOption("an", "Aragonés", "Aragonese"),
        NLanguageOption("lij", "Ligure", "Ligurian"),
        NLanguageOption("lmo", "Lombard", "Lombard"),
        NLanguageOption("scn", "Sicilianu", "Sicilian"),
        NLanguageOption("vec", "Vèneto", "Venetian"),
        NLanguageOption("ak", "Akan", "Akan"),
        NLanguageOption("tw", "Twi", "Twi"),
        NLanguageOption("ee", "Eʋegbe", "Ewe"),
        NLanguageOption("ff", "Fulfulde", "Fula"),
        NLanguageOption("wo", "Wolof", "Wolof"),
        NLanguageOption("bm", "Bamanankan", "Bambara"),
        NLanguageOption("ln", "Lingála", "Lingala"),
        NLanguageOption("kg", "Kikongo", "Kongo"),
        NLanguageOption("lg", "Luganda", "Ganda"),
        NLanguageOption("ny", "Chichewa", "Chewa"),
        NLanguageOption("ts", "Xitsonga", "Tsonga"),
        NLanguageOption("tn", "Setswana", "Tswana"),
        NLanguageOption("st", "Sesotho", "Southern Sotho"),
        NLanguageOption("ss", "SiSwati", "Swati"),
        NLanguageOption("ve", "Tshivenḓa", "Venda"),
        NLanguageOption("nr", "isiNdebele", "Southern Ndebele"),
        NLanguageOption("rn", "Ikirundi", "Kirundi"),
        NLanguageOption("bem", "Ichibemba", "Bemba"),
        NLanguageOption("loz", "Silozi", "Lozi"),
        NLanguageOption("kr", "Kanuri", "Kanuri"),
        NLanguageOption("sg", "Sängö", "Sango"),
        NLanguageOption("mos", "Mooré", "Mossi"),
        NLanguageOption("kri", "Krio", "Krio"),
        NLanguageOption("hmn", "Hmoob", "Hmong"),
        NLanguageOption("ban", "Basa Bali", "Balinese"),
        NLanguageOption("bug", "Basa Ugi", "Buginese"),
        NLanguageOption("min", "Baso Minangkabau", "Minangkabau"),
        NLanguageOption("ace", "Bahsa Acèh", "Acehnese"),
        NLanguageOption("war", "Winaray", "Waray"),
        NLanguageOption("pam", "Kapampangan", "Kapampangan"),
        NLanguageOption("bcl", "Bikol", "Bikol"),
        NLanguageOption("hil", "Hiligaynon", "Hiligaynon"),
        NLanguageOption("tet", "Tetun", "Tetum"),
        NLanguageOption("ch", "Chamoru", "Chamorro"),
        NLanguageOption("tpi", "Tok Pisin", "Tok Pisin"),
        NLanguageOption("bi", "Bislama", "Bislama")
    )

    private val EN = NStrings(
        files = "Files", tools = "Tools", workspace = "Workspace", settings = "Settings",
        search = "Search", cancel = "Cancel", ok = "OK", save = "Save", close = "Close",
        back = "Back", refresh = "Refresh", dualPane = "Dual Pane", gridView = "Grid View",
        listView = "List View", hiddenFiles = "Show Hidden Files", bookmarks = "Bookmarks",
        recentFiles = "Recent Files", recycleBin = "Recycle Bin", installedApps = "Installed Apps",
        languageLabel = "Language", nFontLabel = "N Font", themeStudioLabel = "Theme Studio",
        logoStudioLabel = "Logo Studio", animationBarLabel = "Global Animation Bar",
        permissionsLabel = "Permission Manager", securityLabel = "Security & Lock",
        aboutLabel = "About N Manager", nBuilderLabel = "N Builder",
        errorGeneric = "An unexpected error occurred.",
        vipTitle = "Purchase VIP", telegramCommunity = "Telegram Community"
    )

    private val BN = NStrings(
        files = "ফাইল", tools = "টুলস", workspace = "ওয়ার্কস্পেস", settings = "সেটিংস",
        search = "অনুসন্ধান", cancel = "বাতিল", ok = "ঠিক আছে", save = "সংরক্ষণ", close = "বন্ধ করুন",
        back = "পিছনে", refresh = "রিফ্রেশ", dualPane = "ডুয়াল প্যান", gridView = "গ্রিড ভিউ",
        listView = "লিস্ট ভিউ", hiddenFiles = "লুকানো ফাইল দেখান", bookmarks = "বুকমার্ক",
        recentFiles = "সাম্প্রতিক ফাইল", recycleBin = "রিসাইকেল বিন", installedApps = "ইনস্টল করা অ্যাপ",
        languageLabel = "ভাষা", nFontLabel = "এন ফন্ট", themeStudioLabel = "থিম স্টুডিও",
        logoStudioLabel = "লোগো স্টুডিও", animationBarLabel = "অ্যানিমেশন বার",
        permissionsLabel = "অনুমতি ম্যানেজার", securityLabel = "নিরাপত্তা ও লক",
        aboutLabel = "এন ম্যানেজার সম্পর্কে", nBuilderLabel = "এন বিল্ডার",
        errorGeneric = "একটি অপ্রত্যাশিত ত্রুটি ঘটেছে।",
        vipTitle = "ভিআইপি কিনুন", telegramCommunity = "টেলিগ্রাম কমিউনিটি"
    )

    private val HI = NStrings(
        files = "फ़ाइलें", tools = "टूल्स", workspace = "वर्कस्पेस", settings = "सेटिंग्स",
        search = "खोजें", cancel = "रद्द करें", ok = "ठीक है", save = "सहेजें", close = "बंद करें",
        back = "वापस", refresh = "रिफ्रेश", dualPane = "डुअल पैन", gridView = "ग्रिड व्यू",
        listView = "लिस्ट व्यू", hiddenFiles = "छिपी फ़ाइलें दिखाएं", bookmarks = "बुकमार्क",
        recentFiles = "हाल की फ़ाइलें", recycleBin = "रीसायकल बिन", installedApps = "इंस्टॉल ऐप्स",
        languageLabel = "भाषा", nFontLabel = "एन फ़ॉन्ट", themeStudioLabel = "थीम स्टूडियो",
        logoStudioLabel = "लोगो स्टूडियो", animationBarLabel = "एनीमेशन बार",
        permissionsLabel = "परमिशन मैनेजर", securityLabel = "सुरक्षा और लॉक",
        aboutLabel = "एन मैनेजर के बारे में", nBuilderLabel = "एन बिल्डर",
        errorGeneric = "एक अनपेक्षित त्रुटि उत्पन्न हुई।",
        vipTitle = "वीआईपी खरीदें", telegramCommunity = "टेलीग्राम समुदाय"
    )

    private val UR = NStrings(
        files = "فائلیں", tools = "ٹولز", workspace = "ورک اسپیس", settings = "سیٹنگز",
        search = "تلاش", cancel = "منسوخ", ok = "ٹھیک ہے", save = "محفوظ کریں", close = "بند کریں",
        back = "واپس", refresh = "تازہ کریں", dualPane = "ڈبل پین", gridView = "گرڈ ویو",
        listView = "فہرست ویو", hiddenFiles = "پوشیدہ فائلیں دکھائیں", bookmarks = "بک مارکس",
        recentFiles = "حالیہ فائلیں", recycleBin = "ری سائیکل بن", installedApps = "انسٹال شدہ ایپس",
        languageLabel = "زبان", nFontLabel = "این فونٹ", themeStudioLabel = "تھیم اسٹوڈیو",
        logoStudioLabel = "لوگو اسٹوڈیو", animationBarLabel = "اینیمیشن بار",
        permissionsLabel = "اجازت مینیجر", securityLabel = "سیکیورٹی اور لاک",
        aboutLabel = "این مینیجر کے بارے میں", nBuilderLabel = "این بلڈر",
        errorGeneric = "ایک غیر متوقع خرابی پیش آ گئی۔",
        vipTitle = "وی آئی پی خریدیں", telegramCommunity = "ٹیلیگرام کمیونٹی"
    )

    private val ID = NStrings(
        files = "File", tools = "Alat", workspace = "Ruang Kerja", settings = "Pengaturan",
        search = "Cari", cancel = "Batal", ok = "OK", save = "Simpan", close = "Tutup",
        back = "Kembali", refresh = "Segarkan", dualPane = "Panel Ganda", gridView = "Tampilan Kisi",
        listView = "Tampilan Daftar", hiddenFiles = "Tampilkan File Tersembunyi", bookmarks = "Penanda",
        recentFiles = "File Terbaru", recycleBin = "Keranjang Sampah", installedApps = "Aplikasi Terinstal",
        languageLabel = "Bahasa", nFontLabel = "N Font", themeStudioLabel = "Studio Tema",
        logoStudioLabel = "Studio Logo", animationBarLabel = "Bilah Animasi",
        permissionsLabel = "Manajer Izin", securityLabel = "Keamanan & Kunci",
        aboutLabel = "Tentang N Manager", nBuilderLabel = "N Builder",
        errorGeneric = "Terjadi kesalahan tak terduga.",
        vipTitle = "Beli VIP", telegramCommunity = "Komunitas Telegram"
    )

    private val TR = NStrings(
        files = "Dosyalar", tools = "Araçlar", workspace = "Çalışma Alanı", settings = "Ayarlar",
        search = "Ara", cancel = "İptal", ok = "Tamam", save = "Kaydet", close = "Kapat",
        back = "Geri", refresh = "Yenile", dualPane = "Çift Panel", gridView = "Izgara Görünümü",
        listView = "Liste Görünümü", hiddenFiles = "Gizli Dosyaları Göster", bookmarks = "Yer İşaretleri",
        recentFiles = "Son Dosyalar", recycleBin = "Geri Dönüşüm", installedApps = "Yüklü Uygulamalar",
        languageLabel = "Dil", nFontLabel = "N Font", themeStudioLabel = "Tema Stüdyosu",
        logoStudioLabel = "Logo Stüdyosu", animationBarLabel = "Animasyon Çubuğu",
        permissionsLabel = "İzin Yöneticisi", securityLabel = "Güvenlik ve Kilit",
        aboutLabel = "N Manager Hakkında", nBuilderLabel = "N Builder",
        errorGeneric = "Beklenmeyen bir hata oluştu.",
        vipTitle = "VIP Satın Al", telegramCommunity = "Telegram Topluluğu"
    )

    private val MS = NStrings(
        files = "Fail", tools = "Alatan", workspace = "Ruang Kerja", settings = "Tetapan",
        search = "Cari", cancel = "Batal", ok = "OK", save = "Simpan", close = "Tutup",
        back = "Kembali", refresh = "Muat Semula", dualPane = "Dwi Panel", gridView = "Paparan Grid",
        listView = "Paparan Senarai", hiddenFiles = "Papar Fail Tersembunyi", bookmarks = "Penanda Buku",
        recentFiles = "Fail Terkini", recycleBin = "Tong Kitar Semula", installedApps = "Aplikasi Dipasang",
        languageLabel = "Bahasa", nFontLabel = "N Font", themeStudioLabel = "Studio Tema",
        logoStudioLabel = "Studio Logo", animationBarLabel = "Bar Animasi",
        permissionsLabel = "Pengurus Kebenaran", securityLabel = "Keselamatan & Kunci",
        aboutLabel = "Perihal N Manager", nBuilderLabel = "N Builder",
        errorGeneric = "Ralat yang tidak dijangka telah berlaku.",
        vipTitle = "Beli VIP", telegramCommunity = "Komuniti Telegram"
    )

    private val AR = NStrings(
        files = "الملفات", tools = "الأدوات", workspace = "مساحة العمل", settings = "الإعدادات",
        search = "بحث", cancel = "إلغاء", ok = "موافق", save = "حفظ", close = "إغلاق",
        back = "رجوع", refresh = "تحديث", dualPane = "لوحة مزدوجة", gridView = "عرض الشبكة",
        listView = "عرض القائمة", hiddenFiles = "إظهار الملفات المخفية", bookmarks = "الإشارات المرجعية",
        recentFiles = "الملفات الأخيرة", recycleBin = "سلة المهملات", installedApps = "التطبيقات المثبتة",
        languageLabel = "اللغة", nFontLabel = "خط N", themeStudioLabel = "استوديو السمات",
        logoStudioLabel = "استوديو الشعار", animationBarLabel = "شريط الرسوم المتحركة",
        permissionsLabel = "مدير الأذونات", securityLabel = "الأمان والقفل",
        aboutLabel = "حول N Manager", nBuilderLabel = "منشئ N",
        errorGeneric = "حدث خطأ غير متوقع.",
        vipTitle = "شراء VIP", telegramCommunity = "مجتمع تيليجرام"
    )

    private val ES = NStrings(
        files = "Archivos", tools = "Herramientas", workspace = "Espacio", settings = "Ajustes",
        search = "Buscar", cancel = "Cancelar", ok = "Aceptar", save = "Guardar", close = "Cerrar",
        back = "Atrás", refresh = "Actualizar", dualPane = "Panel Doble", gridView = "Vista Cuadrícula",
        listView = "Vista Lista", hiddenFiles = "Mostrar Ocultos", bookmarks = "Marcadores",
        recentFiles = "Archivos Recientes", recycleBin = "Papelera", installedApps = "Apps Instaladas",
        languageLabel = "Idioma", nFontLabel = "Fuente N", themeStudioLabel = "Estudio de Temas",
        logoStudioLabel = "Estudio de Logos", animationBarLabel = "Barra de Animación",
        permissionsLabel = "Gestor de Permisos", securityLabel = "Seguridad y Bloqueo",
        aboutLabel = "Acerca de N Manager", nBuilderLabel = "N Builder",
        errorGeneric = "Ocurrió un error inesperado.",
        vipTitle = "Comprar VIP", telegramCommunity = "Comunidad de Telegram"
    )

    private val FR = NStrings(
        files = "Fichiers", tools = "Outils", workspace = "Espace", settings = "Paramètres",
        search = "Rechercher", cancel = "Annuler", ok = "OK", save = "Enregistrer", close = "Fermer",
        back = "Retour", refresh = "Actualiser", dualPane = "Double Volet", gridView = "Vue Grille",
        listView = "Vue Liste", hiddenFiles = "Fichiers Cachés", bookmarks = "Favoris",
        recentFiles = "Fichiers Récents", recycleBin = "Corbeille", installedApps = "Applications Installées",
        languageLabel = "Langue", nFontLabel = "Police N", themeStudioLabel = "Studio de Thèmes",
        logoStudioLabel = "Studio de Logos", animationBarLabel = "Barre d'Animation",
        permissionsLabel = "Gestionnaire d'Autorisations", securityLabel = "Sécurité et Verrouillage",
        aboutLabel = "À propos de N Manager", nBuilderLabel = "N Builder",
        errorGeneric = "Une erreur inattendue est survenue.",
        vipTitle = "Acheter VIP", telegramCommunity = "Communauté Telegram"
    )

    fun stringsFor(languageCode: String): NStrings = when (languageCode.lowercase()) {
        "bn" -> BN
        "hi" -> HI
        "ur" -> UR
        "id" -> ID
        "tr" -> TR
        "ms" -> MS
        "ar" -> AR
        "es" -> ES
        "fr" -> FR
        else -> EN
    }

    fun layoutDirectionFor(languageCode: String): LayoutDirection =
        if (optionFor(languageCode).isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    fun optionFor(languageCode: String): NLanguageOption =
        supportedLanguages.firstOrNull { it.code.equals(languageCode, ignoreCase = true) }
            ?: supportedLanguages.first()
}
