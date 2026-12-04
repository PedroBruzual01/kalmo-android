package app.finanzas.domain

import java.text.Normalizer

/** Pistas para adivinar la categoría la primera vez que aparece un comercio o un texto. */
private val KEYWORDS: List<Pair<String, Regex>> = listOf(
    "Comer fuera" to Regex("cena|comida|cafe|desayuno|\\bbar\\b|restaurante|menu|starbucks|burger|pizza|telepizza|mcdonald|kfc|tapas|vips"),
    "Supermercado" to Regex("\\bpan\\b|super|mercadona|lidl|aldi|carrefour|dia\\b|eroski|alcampo|fruta|leche|consum"),
    "Transporte" to Regex("gasolin|parking|aparcamiento|\\bbus\\b|metro|taxi|uber|cabify|tren|renfe|repsol|cepsa|galp|peaje|bolt"),
    "Ocio" to Regex("cine|copas|concierto|entradas|juego|teatro|museo|steam|playstation"),
    "Compras" to Regex("ropa|zara|amazon|zapatill|primark|decathlon|ikea|mediamarkt|aliexpress|shein"),
    "Regalos" to Regex("regalo"),
    "Salud y deporte" to Regex("farmacia|medico|gimnasio|\\bgym\\b|fisio|dentista"),
    "Suscripciones" to Regex("netflix|spotify|hbo|disney|prime video|claude|openai|icloud|google one|youtube"),
    "Hogar" to Regex("luz|agua|\\bgas\\b|internet|fibra|iberdrola|endesa|naturgy|leroy|alquiler|comunidad"),
)

/** Devuelve el nombre de la categoría sugerida; "Otros" si no hay pista. */
fun keywordCategory(text: String): String {
    val t = stripAccents(text.lowercase())
    return KEYWORDS.firstOrNull { (_, re) -> re.containsMatchIn(t) }?.first ?: "Otros"
}

/** Clave estable para un comercio: minúsculas, sin tildes, sin números de tienda ni símbolos. */
fun normalizeMerchant(s: String): String =
    stripAccents(s.lowercase())
        .replace(Regex("[^a-z ]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

fun stripAccents(s: String): String =
    Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
