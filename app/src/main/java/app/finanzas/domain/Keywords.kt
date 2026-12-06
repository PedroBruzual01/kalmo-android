package app.finanzas.domain

import java.text.Normalizer

/**
 * Pistas para adivinar la categoría la primera vez que aparece un comercio o un texto (sin tildes, en minúsculas).
 * Gana la primera que encaja, así que el orden importa: "Amazon Prime" es suscripción antes que compra,
 * "Pan y Café" es comer fuera antes que supermercado. Las palabras cortas van con \b para no casar dentro de otras.
 * Después, lo que el usuario corrige se recuerda por comercio (merchant_rules) y manda sobre esto.
 */
private val KEYWORDS: List<Pair<String, Regex>> = listOf(
    "Suscripciones" to Regex("netflix|spotify|hbo|disney|prime video|amazon prime|claude|openai|chatgpt|icloud|apple\\.com|google one|google play|youtube|audible|dazn|movistar plus|filmin|patreon"),
    "Comer fuera" to Regex(
        "cena|comida|cafe|desayuno|\\bbar\\b|restaurante|menu|starbucks|burger|pizza|mcdonald|kfc|tapas|taperia|vips|glovo|just ?eat|uber ?eats|" +
            "montaditos|cerveceria|heladeria|foster|granier|kebab|sushi|bocadill|churreria|pasteleria|cafeteria|tasca|meson|taberna",
    ),
    "Supermercado" to Regex(
        "\\bpan\\b|supermerc|\\bsuper\\b|supercor|hipercor|mercadona|lidl|aldi|carrefour|\\bdia\\b|eroski|alcampo|consum|masymas|ahorramas|bonarea|" +
            "caprabo|bon preu|hiperdino|gadis|froiz|family cash|\\bspar\\b|panaderia|fruteria|fruta|carniceria|pescaderia|charcuteria|leche|alimentacion",
    ),
    // Antes que Salud ("clínica veterinaria") y que Ocio ("hotel").
    "Mascotas" to Regex("mascota|veterinari|kiwoko|tiendanimal|zooplus|pienso|\\bperro|\\bgato"),
    "Viajes" to Regex(
        "booking|airbnb|hotel|hostal|ryanair|vueling|\\biberia\\b|easyjet|aeropuerto|\\baena\\b|europcar|goldcar|\\bsixt\\b|hertz|\\bavis\\b|" +
            "rent ?a ?car|edreams|\\bviaje|camping",
    ),
    "Combustible" to Regex(
        "gasolin|gasoil|diesel|carburante|combustible|surtidor|ballenoil|plenoil|petroprix|\\bshell\\b|\\bbp\\b|repsol|cepsa|galp|\\besso\\b|" +
            "petronor|estacion de servicio",
    ),
    // Transporte público y desplazamientos; también los gastos del coche que no son combustible.
    "Transporte" to Regex(
        "\\bbus\\b|autobus|\\bmetro|\\btram\\b|tranvia|cercanias|transporte|taxi|\\buber\\b|cabify|\\bbolt\\b|blablacar|\\btren\\b|renfe|ouigo|iryo|" +
            "\\balsa\\b|\\bemt\\b|\\btmb\\b|parking|aparcamiento|peaje|autopista|\\bitv\\b|taller|neumatic|\\blavado\\b|autolavado|recambio",
    ),
    "Ocio" to Regex("cine|cinesa|yelmo|copas|concierto|entradas|ticketmaster|juego|teatro|museo|steam|playstation|nintendo|xbox|bolera|karaoke|discoteca"),
    "Ropa" to Regex(
        "ropa|\\bzara\\b|zapat|calzado|primark|shein|lenceria|pull ?(&|and) ?bear|bershka|stradivarius|\\bmango\\b|\\bh ?& ?m\\b|kiabi|\\bmoda\\b|" +
            "massimo dutti|oysho|lefties|springfield|cortefiel|textil|boutique",
    ),
    "Compras" to Regex(
        "amazon|amzn|decathlon|media ?markt|aliexpress|corte ingles|druni|primor|perfumeria|joyeria|bisuteria|fnac|pccomponentes|\\btiger\\b|" +
            "libreria|papeleria",
    ),
    "Regalos" to Regex("regalo|floristeria|\\bflores\\b"),
    "Salud y deporte" to Regex(
        "farmacia|medico|clinica|dental|dentista|hospital|optica|fisio|gimnasio|\\bgym\\b|basic.?fit|mcfit|altafit|anytime fitness|vivagym|fitness|" +
            "peluqueria|barberia|estetica",
    ),
    "Hogar" to Regex(
        "luz|\\bagua|\\bgas\\b|internet|fibra|iberdrola|endesa|naturgy|holaluz|leroy|brico|ikea|ferreteria|lavanderia|alquiler|comunidad|muebles|" +
            "drogueria|hogar|movistar|vodafone|orange|\\bdigi\\b|pepephone|simyo|lowi|jazztel|masmovil",
    ),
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
