package com.homebase.app.email

import com.homebase.app.data.Cycle

/** Senders the classifier knows, so "noreply@netflix.com" shows as "Netflix" and is treated as a subscription. */
object Brands {
    enum class Kind { SUBSCRIPTION, BILLER, COURIER, INSURER }

    data class Brand(val name: String, val kind: Kind, val cycle: Cycle = Cycle.MONTHLY, val keys: List<String>)

    private val ALL = listOf(
        // Subscriptions
        Brand("Netflix", Kind.SUBSCRIPTION, keys = listOf("netflix")),
        Brand("Spotify", Kind.SUBSCRIPTION, keys = listOf("spotify")),
        Brand("Disney+", Kind.SUBSCRIPTION, keys = listOf("disneyplus", "disney+")),
        Brand("Amazon Prime", Kind.SUBSCRIPTION, keys = listOf("amazon prime", "prime video", "primevideo")),
        Brand("YouTube Premium", Kind.SUBSCRIPTION, keys = listOf("youtube premium", "youtube music")),
        Brand("Apple", Kind.SUBSCRIPTION, keys = listOf("apple.com", "itunes", "icloud")),
        Brand("Google Play", Kind.SUBSCRIPTION, keys = listOf("google play", "googleplay", "google one")),
        Brand("Microsoft 365", Kind.SUBSCRIPTION, keys = listOf("microsoft 365", "xbox game pass", "game pass")),
        Brand("PlayStation Plus", Kind.SUBSCRIPTION, keys = listOf("playstation")),
        Brand("Audible", Kind.SUBSCRIPTION, keys = listOf("audible")),
        Brand("NOW", Kind.SUBSCRIPTION, keys = listOf("nowtv", "now.com")),
        Brand("Paramount+", Kind.SUBSCRIPTION, keys = listOf("paramount")),
        Brand("Apple TV+", Kind.SUBSCRIPTION, keys = listOf("apple tv")),
        Brand("Crunchyroll", Kind.SUBSCRIPTION, keys = listOf("crunchyroll")),
        Brand("DAZN", Kind.SUBSCRIPTION, keys = listOf("dazn")),
        Brand("Patreon", Kind.SUBSCRIPTION, keys = listOf("patreon")),
        Brand("ChatGPT", Kind.SUBSCRIPTION, keys = listOf("openai")),
        Brand("Claude", Kind.SUBSCRIPTION, keys = listOf("anthropic")),
        Brand("Dropbox", Kind.SUBSCRIPTION, keys = listOf("dropbox")),
        Brand("Duolingo", Kind.SUBSCRIPTION, keys = listOf("duolingo")),
        Brand("Strava", Kind.SUBSCRIPTION, keys = listOf("strava")),
        // Irish utilities, broadband and phone
        Brand("Electric Ireland", Kind.BILLER, Cycle.TWO_MONTHLY, listOf("electricireland", "electric ireland")),
        Brand("Bord Gáis Energy", Kind.BILLER, Cycle.TWO_MONTHLY, listOf("bordgais", "bord gáis", "bord gais")),
        Brand("SSE Airtricity", Kind.BILLER, Cycle.TWO_MONTHLY, listOf("airtricity")),
        Brand("Energia", Kind.BILLER, Cycle.TWO_MONTHLY, listOf("energia")),
        Brand("Flogas", Kind.BILLER, Cycle.TWO_MONTHLY, listOf("flogas")),
        Brand("Pinergy", Kind.BILLER, Cycle.MONTHLY, listOf("pinergy")),
        Brand("Yuno Energy", Kind.BILLER, Cycle.MONTHLY, listOf("yunoenergy", "yuno energy")),
        Brand("Community Power", Kind.BILLER, Cycle.TWO_MONTHLY, listOf("communitypower")),
        Brand("Virgin Media", Kind.BILLER, keys = listOf("virginmedia", "virgin media")),
        Brand("eir", Kind.BILLER, keys = listOf("eir.ie", "@eir", "eir bill", "eir mobile")),
        Brand("Vodafone", Kind.BILLER, keys = listOf("vodafone")),
        Brand("Three", Kind.BILLER, keys = listOf("three.ie")),
        Brand("Sky", Kind.BILLER, keys = listOf("sky.com", "sky.ie", "sky ireland")),
        Brand("Pure Telecom", Kind.BILLER, keys = listOf("puretelecom")),
        Brand("Digiweb", Kind.BILLER, keys = listOf("digiweb")),
        Brand("Panda", Kind.BILLER, keys = listOf("panda.ie", "pandagreen", "panda waste")),
        Brand("Greyhound", Kind.BILLER, keys = listOf("greyhound")),
        Brand("City Bin", Kind.BILLER, keys = listOf("citybin", "city bin")),
        Brand("Thorntons", Kind.BILLER, keys = listOf("thorntons")),
        Brand("Uisce Éireann", Kind.BILLER, keys = listOf("water.ie", "uisce")),
        // Insurers (renewals)
        Brand("Aviva", Kind.INSURER, Cycle.YEARLY, listOf("aviva")),
        Brand("AXA", Kind.INSURER, Cycle.YEARLY, listOf("axa")),
        Brand("Allianz", Kind.INSURER, Cycle.YEARLY, listOf("allianz")),
        Brand("FBD", Kind.INSURER, Cycle.YEARLY, listOf("fbd")),
        Brand("Zurich", Kind.INSURER, Cycle.YEARLY, listOf("zurich")),
        Brand("RSA / 123.ie", Kind.INSURER, Cycle.YEARLY, listOf("123.ie", "rsagroup")),
        Brand("AA Insurance", Kind.INSURER, Cycle.YEARLY, listOf("theaa.ie", "aa insurance")),
        Brand("Laya Healthcare", Kind.INSURER, Cycle.YEARLY, listOf("layahealthcare", "laya")),
        Brand("Irish Life Health", Kind.INSURER, Cycle.YEARLY, listOf("irishlifehealth")),
        Brand("VHI", Kind.INSURER, Cycle.YEARLY, listOf("vhi")),
        Brand("Chill Insurance", Kind.INSURER, Cycle.YEARLY, listOf("chill.ie", "chill insurance")),
        Brand("Liberty Insurance", Kind.INSURER, Cycle.YEARLY, listOf("libertyinsurance", "liberty insurance")),
        Brand("Motor tax", Kind.INSURER, Cycle.YEARLY, listOf("motortax")),
        // Couriers and shops (deliveries)
        Brand("An Post", Kind.COURIER, keys = listOf("anpost", "an post")),
        Brand("DPD", Kind.COURIER, keys = listOf("dpd")),
        Brand("GLS", Kind.COURIER, keys = listOf("gls-")),
        Brand("Fastway", Kind.COURIER, keys = listOf("fastway")),
        Brand("Nightline", Kind.COURIER, keys = listOf("nightline")),
        Brand("UPS", Kind.COURIER, keys = listOf("ups.com")),
        Brand("DHL", Kind.COURIER, keys = listOf("dhl")),
        Brand("Amazon", Kind.COURIER, keys = listOf("amazon")),
    )

    /** The first brand mentioned in [text] (sender address/name and subject), if any. */
    fun match(text: String): Brand? {
        val t = text.lowercase()
        return ALL.firstOrNull { b -> b.keys.any { it in t } }
    }
}
