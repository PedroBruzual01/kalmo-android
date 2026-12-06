package app.finanzas.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class KeywordsTest {
    @Test
    fun guessesCategoryFromWords() {
        assertEquals("Comer fuera", keywordCategory("Cena con Ana"))
        assertEquals("Comer fuera", keywordCategory("STARBUCKS 0123"))
        assertEquals("Supermercado", keywordCategory("pan"))
        assertEquals("Combustible", keywordCategory("Repsol"))
        assertEquals("Otros", keywordCategory("lavadora"))
    }

    @Test
    fun realMerchantsOfTheUser() {
        assertEquals("Combustible", keywordCategory("Ballenoil"))
        assertEquals("Combustible", keywordCategory("BALLENOIL CIUDAD CALLE MAYOR"))
        assertEquals("Compras", keywordCategory("La Perla Bisuteria"))
        assertEquals("Ropa", keywordCategory("Textil Marina Lencería y Hogar"))
        assertEquals("Comer fuera", keywordCategory("El Horno Pan y Café"))
    }

    @Test
    fun commonSpanishChains() {
        val expected = mapOf(
            "Supermercado" to listOf("MERCADONA 1234", "Lidl", "DIA %", "Consum", "Masymas", "Hipercor", "Supercor", "Ahorramas", "BonArea", "Panaderia Paco", "Fruteria Lola", "Carniceria"),
            "Comer fuera" to listOf("Glovo", "Just Eat", "Uber Eats", "Burger King", "100 Montaditos", "Cerveceria El Puerto", "Heladeria", "Foster's Hollywood", "Domino's Pizza", "Granier", "Taperia"),
            "Combustible" to listOf("Plenoil", "PETROPRIX", "Shell", "BP OIL", "Gasolinera Low Cost", "Estacion de servicio", "Cepsa", "Galp", "Gasolina"),
            "Transporte" to listOf("ALSA", "Autobus urbano", "Bus", "Metro Valencia", "Metrovalencia", "TRAM d Alacant", "Tranvia", "Cercanias", "Renfe", "Cabify", "Taxi", "BlaBlaCar", "Bono transporte", "ITV", "Taller Martinez", "Lavado coche"),
            "Ocio" to listOf("Cinesa", "Yelmo Cines", "Ticketmaster", "Nintendo"),
            "Viajes" to listOf("Booking.com", "Airbnb", "Hotel Sol", "Ryanair", "VUELING AIRLINES", "Iberia", "easyJet", "AENA Aeropuerto", "Europcar", "Goldcar", "Hostal Pepa"),
            "Mascotas" to listOf("Kiwoko", "Tiendanimal", "Clinica Veterinaria Sur", "Zooplus", "Piensos Garcia"),
            "Ropa" to listOf("Zara", "Primark", "Zapateria", "Pull&Bear", "Bershka", "Mango", "Stradivarius", "Kiabi", "H&M", "Shein", "Lenceria Ana"),
            "Compras" to listOf("MEDIA MARKT", "AMZN Mktp ES", "El Corte Ingles", "Druni", "Primor", "Joyeria Luna", "Fnac", "PcComponentes", "Tiger", "Decathlon"),
            "Salud y deporte" to listOf("Basic-Fit", "McFit", "Altafit", "Farmacia Lda. Garcia", "Clinica dental", "Optica", "Peluqueria", "Barberia"),
            "Suscripciones" to listOf("Google Play", "APPLE.COM/BILL", "Amazon Prime", "Audible"),
            "Hogar" to listOf("IKEA", "Leroy Merlin", "Bricomart", "Movistar", "Vodafone", "Digi Mobil", "Pepephone", "Lavanderia", "Ferreteria"),
        )
        for ((category, merchants) in expected) for (m in merchants) assertEquals(m, category, keywordCategory(m))
    }

    @Test
    fun wordsInsideOtherWordsDoNotCount() {
        assertNotEquals("Transporte", keywordCategory("Entrenamiento personal")) // "tren"
        assertNotEquals("Supermercado", keywordCategory("Comedia")) // "dia"
        assertNotEquals("Supermercado", keywordCategory("MEDIA MARKT")) // "dia"
    }

    @Test
    fun normalizesMerchantNames() {
        assertEquals("starbucks", normalizeMerchant("STARBUCKS 0123"))
        assertEquals("cafe pepe", normalizeMerchant("Café  Pepe #12"))
    }
}
