package com.niamo.nmanager.settings

import androidx.compose.ui.unit.LayoutDirection

data class NLanguageOption(
    val code: String,
    val nativeName: String,
    val englishName: String,
    val isRtl: Boolean = false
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
    val errorGeneric: String
)

/**
 * Complete core localization dictionary for N Manager.
 * Covers English plus Indonesian (id), Malay (ms), Arabic (ar with RTL), Spanish (es), and French (fr).
 * Zero placeholder or fake translations are included for unbundled languages.
 */
object NLocalization {
    val supportedLanguages: List<NLanguageOption> = listOf(
        NLanguageOption("en", "English", "English", isRtl = false),
        NLanguageOption("id", "Bahasa Indonesia", "Indonesian", isRtl = false),
        NLanguageOption("ms", "Bahasa Melayu", "Malay", isRtl = false),
        NLanguageOption("ar", "العربية", "Arabic (RTL)", isRtl = true),
        NLanguageOption("es", "Español", "Spanish", isRtl = false),
        NLanguageOption("fr", "Français", "French", isRtl = false)
    )

    private val EN = NStrings(
        files = "Files", tools = "Tools", workspace = "Workspace", settings = "Settings",
        search = "Search", cancel = "Cancel", ok = "OK", save = "Save", close = "Close",
        back = "Back", refresh = "Refresh", dualPane = "Dual Pane", gridView = "Grid View",
        listView = "List View", hiddenFiles = "Show Hidden Files", bookmarks = "Bookmarks",
        recentFiles = "Recent Files", recycleBin = "Recycle Bin", installedApps = "Installed Apps",
        languageLabel = "Language", nFontLabel = "N Font", themeStudioLabel = "Theme Studio",
        logoStudioLabel = "Logo Studio", animationBarLabel = "Animation Bar",
        permissionsLabel = "Permission Manager", securityLabel = "Security & Lock",
        aboutLabel = "About N Manager", nBuilderLabel = "N Builder",
        errorGeneric = "An unexpected error occurred."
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
        errorGeneric = "Terjadi kesalahan tak terduga."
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
        errorGeneric = "Ralat yang tidak dijangka telah berlaku."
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
        errorGeneric = "حدث خطأ غير متوقع."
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
        errorGeneric = "Ocurrió un error inesperado."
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
        errorGeneric = "Une erreur inattendue est survenue."
    )

    fun stringsFor(languageCode: String): NStrings = when (languageCode.lowercase()) {
        "id" -> ID
        "ms" -> MS
        "ar" -> AR
        "es" -> ES
        "fr" -> FR
        else -> EN
    }

    fun layoutDirectionFor(languageCode: String): LayoutDirection =
        if (languageCode.equals("ar", ignoreCase = true)) LayoutDirection.Rtl else LayoutDirection.Ltr

    fun optionFor(languageCode: String): NLanguageOption =
        supportedLanguages.firstOrNull { it.code.equals(languageCode, ignoreCase = true) }
            ?: supportedLanguages.first()
}
