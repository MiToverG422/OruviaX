package com.mi.oruviax.ui.season

import com.mi.oruviax.ui.season.SeasonDivision.None
import com.mi.oruviax.ui.season.SeasonDivision.North
import com.mi.oruviax.ui.season.SeasonDivision.South
import com.mi.oruviax.ui.season.SeasonDivision.SolarTerms
import java.util.TimeZone

/**
 * A local calendar hint, not a weather estimate. A known tropical zone must not fall
 * through to the device region (for example, a US phone in Singapore or Hawaii).
 * Offsets alone cannot distinguish hemispheres.
 */
internal fun inferSeasonDivision(zoneId: String, country: String): SeasonDivision {
    val id = zoneId.trim()
    val area = id.substringBefore('/')
    val city = id.substringAfter('/')
    // Some legacy IDs have no area prefix and are not present in every tzdb build.
    when (id) {
        "PRC", "ROC", "Hongkong", "Asia/Shanghai", "Asia/Chongqing", "Asia/Chungking", "Asia/Harbin",
        "Asia/Urumqi", "Asia/Kashgar", "Asia/Hong_Kong", "Asia/Macau", "Asia/Macao", "Asia/Taipei" -> return SolarTerms
        "Japan", "ROK", "GB", "GB-Eire", "Eire", "Iceland", "Poland", "Portugal",
        "Turkey", "W-SU", "Israel", "Iran", "Egypt", "Libya", "Navajo" -> return North
        "NZ", "NZ-CHAT" -> return South
        "Singapore", "Jamaica", "Cuba", "Kwajalein" -> return None
    }
    // TimeZone resolves unknown IDs to GMT. Validate even geographic-looking IDs
    // before trusting their prefix, and never use the current UTC offset or DST.
    if ('/' !in id || area == "Etc" || area == "SystemV" || TimeZone.getTimeZone(id).id == "GMT") {
        return countryDivision(country)
    }
    return when (area) {
        "Europe", "Arctic", "Canada" -> North
        "Antarctica", "Chile" -> South
        "US" -> if (city == "Hawaii" || city == "Samoa") None else North
        "Australia" -> when (city) {
            "Darwin", "North", "Lindeman" -> None
            else -> South
        }
        "Asia" -> when (city) {
            "Almaty", "Amman", "Anadyr", "Aqtau", "Aqtobe", "Ashgabat", "Ashkhabad", "Atyrau",
            "Baghdad", "Baku", "Barnaul", "Beirut", "Bishkek", "Chita", "Choibalsan",
            "Damascus", "Dushanbe", "Famagusta", "Gaza", "Hebron", "Hovd",
            "Irkutsk", "Istanbul", "Jerusalem", "Kabul", "Kamchatka", "Karachi", "Kathmandu",
            "Katmandu", "Khandyga", "Krasnoyarsk", "Magadan", "Nicosia", "Novokuznetsk", "Novosibirsk",
            "Omsk", "Oral", "Pyongyang", "Qostanay", "Qyzylorda", "Sakhalin", "Samarkand", "Seoul",
            "Srednekolymsk", "Tashkent", "Tbilisi", "Tehran", "Tel_Aviv", "Thimbu",
            "Thimphu", "Tokyo", "Tomsk", "Ulaanbaatar", "Ulan_Bator", "Ust-Nera", "Vladivostok",
            "Yakutsk", "Yekaterinburg", "Yerevan" -> North
            else -> None
        }
        "America" -> when (city.substringBefore('/')) {
            "Argentina", "Asuncion", "Buenos_Aires", "Catamarca", "Cordoba", "Coyhaique", "Jujuy",
            "Mendoza", "Montevideo", "Punta_Arenas", "Rosario", "Santiago", "Sao_Paulo" -> South
            "Adak", "Anchorage", "Atikokan", "Atka", "Blanc-Sablon", "Boise", "Cambridge_Bay",
            "Chicago", "Chihuahua", "Ciudad_Juarez", "Coral_Harbour", "Creston", "Danmarkshavn",
            "Dawson", "Dawson_Creek", "Denver", "Detroit", "Edmonton", "Ensenada", "Fort_Nelson",
            "Fort_Wayne", "Glace_Bay", "Godthab", "Goose_Bay", "Halifax", "Hermosillo", "Indiana",
            "Indianapolis", "Inuvik", "Iqaluit", "Juneau", "Kentucky", "Knox_IN", "Los_Angeles",
            "Louisville", "Matamoros", "Menominee", "Metlakatla", "Miquelon", "Moncton", "Monterrey",
            "Montreal", "New_York", "Nipigon", "Nome", "North_Dakota", "Nuuk", "Ojinaga", "Pangnirtung",
            "Phoenix", "Rainy_River", "Rankin_Inlet", "Regina", "Resolute", "Santa_Isabel", "Scoresbysund",
            "Shiprock", "Sitka", "St_Johns", "Swift_Current", "Thule", "Thunder_Bay", "Tijuana",
            "Toronto", "Vancouver", "Whitehorse", "Winnipeg", "Yakutat", "Yellowknife" -> North
            else -> None
        }
        else -> when (id) {
            "Africa/Algiers", "Africa/Cairo", "Africa/Casablanca", "Africa/Ceuta", "Africa/El_Aaiun",
            "Africa/Tripoli", "Africa/Tunis", "Atlantic/Azores", "Atlantic/Bermuda", "Atlantic/Canary",
            "Atlantic/Faeroe", "Atlantic/Faroe", "Atlantic/Jan_Mayen", "Atlantic/Madeira",
            "Atlantic/Reykjavik", "Mexico/BajaNorte" -> North
            "Africa/Gaborone", "Africa/Johannesburg", "Africa/Maseru", "Africa/Mbabane", "Africa/Windhoek",
            "Atlantic/South_Georgia", "Atlantic/Stanley", "Brazil/East", "Indian/Kerguelen",
            "Pacific/Auckland", "Pacific/Chatham", "Pacific/Easter", "Pacific/Norfolk" -> South
            else -> None
        }
    }
}

// With no geographic zone, omit regions that span the equator or are mainly tropical.
private fun countryDivision(country: String): SeasonDivision = when (country.trim().uppercase()) {
    "CN", "HK", "MO", "TW" -> SolarTerms
    "AR", "AU", "BW", "CL", "FK", "LS", "NA", "NZ", "PY", "SZ", "UY", "ZA" -> South
    "AD", "AF", "AL", "AM", "AT", "AX", "AZ", "BA", "BE", "BG", "BT", "BY", "CA", "CH",
    "CY", "CZ", "DE", "DK", "DZ", "EE", "EG", "ES", "FI", "FO", "FR", "GB", "GE", "GG", "GI",
    "GL", "GR", "HR", "HU", "IE", "IL", "IM", "IQ", "IR", "IS", "IT", "JE", "JO", "JP", "KG",
    "KP", "KR", "KZ", "LB", "LI", "LT", "LU", "LV", "LY", "MA", "MC", "MD", "ME", "MK", "MN",
    "MT", "NL", "NO", "NP", "PK", "PL", "PS", "PT", "RO", "RS", "RU", "SE", "SI", "SJ", "SK",
    "SM", "SY", "TJ", "TM", "TN", "TR", "UA", "UK", "US", "UZ", "VA", "XK" -> North
    else -> None
}
