package com.radiowave.app

internal fun catalogSourceName(source: String): String = when (source) {
    "rb" -> "Radio Browser"; "rp" -> "RadioPotok"; "top" -> "TOP-Radio"; else -> "…"
}

private val catalogLabels = mapOf(
    "auto" to listOf("Авто: Radio Browser → RadioPotok → TOP-Radio", "Авто: Radio Browser → RadioPotok → TOP-Radio", "Auto: Radio Browser → RadioPotok → TOP-Radio", "Auto: Radio Browser → RadioPotok → TOP-Radio", "Auto: Radio Browser → RadioPotok → TOP-Radio", "Auto: Radio Browser → RadioPotok → TOP-Radio", "自动：Radio Browser → RadioPotok → TOP-Radio"),
    "using" to listOf("Источник", "Джерело", "Source", "Quelle", "Fuente", "Fonte", "来源"),
    "trying" to listOf("Подключение", "Підключення", "Connecting", "Verbindung", "Conectando", "Conectando", "正在连接"),
    "filters" to listOf("В резервном каталоге доступен поиск по названию. Фильтры Radio Browser сохраняются.", "У резервному каталозі доступний пошук за назвою. Фільтри Radio Browser зберігаються.", "Alternative catalogs support name search. Radio Browser filters are preserved.", "Alternative Kataloge unterstützen die Namenssuche. Radio-Browser-Filter bleiben erhalten.", "Los catálogos alternativos permiten buscar por nombre. Se conservan los filtros de Radio Browser.", "Os catálogos alternativos permitem buscar por nome. Os filtros do Radio Browser são mantidos.", "备用目录支持按名称搜索，Radio Browser 的筛选条件将保留。"),
    "error" to listOf("Не удалось загрузить каталог. Проверьте интернет или выберите другой источник.", "Не вдалося завантажити каталог. Перевірте інтернет або виберіть інше джерело.", "Could not load the catalog. Check your connection or choose another source.", "Katalog nicht verfügbar. Verbindung prüfen oder andere Quelle wählen.", "No se pudo cargar el catálogo. Comprueba la conexión o elige otra fuente.", "Não foi possível carregar o catálogo. Verifique a conexão ou escolha outra fonte.", "无法加载目录，请检查网络或选择其他来源。"),
    "retry" to listOf("Повторить подключение", "Повторити підключення", "Retry connection", "Erneut verbinden", "Reintentar conexión", "Tentar novamente", "重新连接"),
    "search_hint" to listOf("Поиск в выбранном каталоге радиостанций", "Пошук у вибраному каталозі радіостанцій", "Search the selected station catalog", "Im ausgewählten Senderkatalog suchen", "Buscar en el catálogo seleccionado", "Pesquisar no catálogo selecionado", "搜索所选电台目录")
)

internal fun catalogLabel(key: String, language: String): String = catalogLabels.getValue(key)[
    when (language) { "uk" -> 1; "en" -> 2; "de" -> 3; "es" -> 4; "pt" -> 5; "zh" -> 6; else -> 0 }]
