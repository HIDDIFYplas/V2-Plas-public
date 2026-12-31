// DEST: core/V2PlasAetherCore.kt
package com.v2ray.ang.core

import com.google.gson.JsonObject
import com.google.gson.JsonParser

/** Aether's engine settings and the V2 Plas runtime-chain adapter. */
object V2PlasAetherCore {
    const val MASQUE = "masque"
    const val MASQUE_H2 = "masque-h2"
    const val WIREGUARD = "wg"
    const val GOOL = "gool"
    const val GOOL_H2 = "gool-h2"
    const val GOOL_CLASSIC = "gool-classic"
    const val MIM = "mim"
    const val MIM_H2 = "mim-h2"

    val PROTOCOLS = listOf(MASQUE, MASQUE_H2, WIREGUARD, GOOL, GOOL_H2, GOOL_CLASSIC, MIM, MIM_H2)
    val SCANS = listOf("turbo", "balanced", "thorough", "verified", "ironclad")
    val NOIZE_PROFILES = listOf("off", "light", "firewall", "balanced", "gfw", "aggressive")
    val IP_MODES = listOf("v4", "v6", "both")
    val NAT64_MODES = listOf("auto", "NL", "GB", "FI", "US", "off")

    fun normalizeProtocol(value: String?): String = value?.trim()?.lowercase()?.takeIf { it in PROTOCOLS } ?: MASQUE
    fun normalizeScan(value: String?): String = value?.trim()?.lowercase()?.takeIf { it in SCANS } ?: "balanced"
    fun normalizeNoize(value: String?): String = value?.trim()?.lowercase()?.takeIf { it in NOIZE_PROFILES } ?: "balanced"
    fun normalizeIpMode(value: String?): String = value?.trim()?.lowercase()?.takeIf { it in IP_MODES } ?: "v4"
    fun normalizeNat64(value: String?): String {
        val raw = value?.trim().orEmpty()
        return when (raw.lowercase()) {
            "auto" -> "auto"
            "off" -> "off"
            else -> raw.uppercase().takeIf { it in NAT64_MODES } ?: "auto"
        }
    }

    /** Accepts a single number or a bounded range, keeping user input safe for the CLI parser. */
    fun normalizeRange(value: String?, fallback: String): String {
        val raw = value?.trim().orEmpty()
        if (!raw.matches(Regex("[0-9]{1,4}(-[0-9]{1,4})?"))) return fallback
        val parts = raw.split('-').mapNotNull { it.toIntOrNull() }
        if (parts.isEmpty() || parts.any { it !in 1..4096 }) return fallback
        if (parts.size == 2 && parts[0] > parts[1]) return fallback
        return raw
    }

    fun arguments(
        protocol: String,
        scan: String,
        noize: String,
        ipMode: String,
        fragment: Boolean,
        fragmentSize: String,
        fragmentDelay: String,
        quickReconnect: Boolean,
        ech: Boolean,
        tlsVerify: Boolean,
        nat64: String,
        socksPort: Int,
        configPath: String,
        routeBlock: String,
        routeDirect: String,
    ): List<String> {
        val selectedProtocol = normalizeProtocol(protocol)
        val args = mutableListOf("--bind", "127.0.0.1:$socksPort", "--config", configPath)
        when (selectedProtocol) {
            MASQUE -> args += listOf("--masque", "--h3")
            MASQUE_H2 -> args += listOf("--masque", "--h2")
            WIREGUARD -> args += "--wg"
            GOOL -> args += listOf("--gool", "--h3")
            GOOL_H2 -> args += listOf("--gool", "--h2")
            GOOL_CLASSIC -> args += "--gool-classic"
            MIM -> args += listOf("--mim", "--h3")
            MIM_H2 -> args += listOf("--mim", "--h2")
        }
        args += listOf("--scan", normalizeScan(scan), "--noize", normalizeNoize(noize), "--ip", normalizeIpMode(ipMode))
        if (quickReconnect) args += "--quick-reconnect" else args += "--no-quick-reconnect"
        if (ech && selectedProtocol != WIREGUARD && selectedProtocol != GOOL_CLASSIC) args += listOf("--ech", "auto")
        if (tlsVerify) args += "--tls-verify"
        if (selectedProtocol == GOOL || selectedProtocol == GOOL_H2) args += listOf("--nat64", normalizeNat64(nat64))
        if (selectedProtocol in listOf(MASQUE_H2, GOOL_H2, MIM_H2) && fragment) {
            args += listOf(
                "--fragment",
                "--fragment-size", normalizeRange(fragmentSize, "8-16"),
                "--fragment-delay", normalizeRange(fragmentDelay, "2-10"),
            )
        }
        val blocked = routeBlock.split(Regex("[,;\\s]+")).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val direct = routeDirect.split(Regex("[,;\\s]+")).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (blocked.isNotEmpty()) args += listOf("--route-block", blocked.joinToString(","))
        if (direct.isNotEmpty()) args += listOf("--route-direct", direct.joinToString(","))
        return args
    }

    private fun socksOutbound(port: Int): JsonObject = JsonParser.parseString(
        """{"protocol":"socks","settings":{"address":"127.0.0.1","port":$port}}"""
    ).asJsonObject.apply { addProperty("tag", V2PlasTunnelCore.HOP_TAG) }

    /** Always keeps the selected V2 Plas profile as the active proxy and chains it through Aether. */
    fun build(config: String, port: Int, mainHasCustomFinalMask: Boolean, isIp: (String) -> Boolean): String {
        val helper = JsonObject().apply {
            add("outbounds", com.google.gson.JsonArray().apply { add(socksOutbound(port)) })
        }
        return V2PlasTunnelCore.build(
            V2PlasTunnelCore.Request(
                mode = V2PlasTunnelCore.Mode.CHAIN,
                mainConfig = config,
                secondConfig = helper.toString(),
                mainHasCustomFinalMask = mainHasCustomFinalMask,
            ),
            isIp,
        )
    }
}
