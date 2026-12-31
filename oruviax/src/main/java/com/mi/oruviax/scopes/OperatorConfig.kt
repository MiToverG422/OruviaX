package com.mi.oruviax.scopes

internal data class OperatorSlot(
    val enabled: Boolean = true,
    val region: String = "tw",
    val numeric: String = "46692",
    val name: String = "Chunghwa Telecom",
) {
    val valid: Boolean get() {
        if (!validName(name) || !validCode(numeric)) return false
        val mcc = numeric.take(3).toInt()
        return when (region) {
            "tw" -> mcc == 466
            "hk" -> mcc == 454
            "cn" -> mcc == 460
            "us" -> mcc in 310..316 && numeric.length == 6
            else -> false
        }
    }

    companion object {
        fun validName(value: String) = value.isNotBlank() && value.toByteArray().size <= 40 && value.none(Char::isISOControl)
        fun validCode(value: String) = value.length in 5..6 && value.all { it in '0'..'9' }
    }
}

internal data class OperatorConfig(
    val enabled: Boolean = false,
    val sim1: OperatorSlot = OperatorSlot(),
    val sim2: OperatorSlot = OperatorSlot(),
    val preserveCallRegion: Boolean = false,
) {
    fun slot(index: Int) = when (index) {
        0 -> sim1
        1 -> sim2
        else -> error("Unsupported SIM slot $index")
    }

    fun withSlot(index: Int, value: OperatorSlot) = when (index) {
        0 -> copy(sim1 = value)
        1 -> copy(sim2 = value)
        else -> error("Unsupported SIM slot $index")
    }

    fun profile(index: Int): OperatorSlot? =
        if (enabled && index in 0..1) slot(index).takeIf { it.enabled && it.valid } else null

    fun values(): Map<String, Any> = buildMap {
        put(Option.OperatorIdentity.key, enabled)
        put(PRESERVE, preserveCallRegion)
        for (index in 0..1) {
            val entry = slot(index)
            val prefix = prefix(index)
            put(prefix + "enabled", entry.enabled)
            put(prefix + "region", entry.region)
            put(prefix + "numeric", entry.numeric)
            put(prefix + "name", entry.name)
        }
    }

    companion object {
        private const val ROOT = "network_identity_"
        private const val PRESERVE = ROOT + "preserve_call_region"
        private fun prefix(index: Int) = ROOT + "sim" + (index + 1) + "_"
        val legacyKeys = listOf(ROOT + "region", ROOT + "numeric", ROOT + "name")
        private val fields = buildMap {
            for (prefix in listOf(ROOT, prefix(0), prefix(1))) {
                for (kind in listOf("enabled", "region", "numeric", "name")) put(prefix + kind, kind)
            }
            put(PRESERVE, "enabled")
        }

        fun owns(key: String) = key in fields
        fun accepts(key: String, value: Any?) = when (fields[key]) {
            "enabled" -> value is Boolean
            "region" -> value in listOf("tw", "hk", "cn", "us")
            "numeric" -> value is String && OperatorSlot.validCode(value)
            "name" -> value is String && OperatorSlot.validName(value)
            else -> false
        }

        fun fromValues(values: Map<String, *>): OperatorConfig {
            val defaults = OperatorSlot()
            fun readSlot(index: Int): OperatorSlot {
                val prefix = prefix(index)
                fun value(field: String, fallback: String) = values[prefix + field] as? String
                    ?: values[ROOT + field] as? String ?: fallback
                return OperatorSlot(values[prefix + "enabled"] as? Boolean ?: true,
                    value("region", defaults.region), value("numeric", defaults.numeric), value("name", defaults.name))
            }
            return OperatorConfig(values[Option.OperatorIdentity.key] == true,
                readSlot(0), readSlot(1), values[PRESERVE] == true)
        }
    }
}
