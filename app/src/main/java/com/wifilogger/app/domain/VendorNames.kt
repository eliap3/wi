package com.wifilogger.app.domain

import java.util.Locale

/**
 * Rende leggibili i nomi dei produttori del registro OUI
 * (es. "Sagemcom Broadband SAS" -> "Sagemcom", "HUAWEI TECHNOLOGIES CO.,LTD" -> "Huawei").
 */
object VendorNames {

    /** Sottostringa (minuscola) -> nome breve. Il primo che corrisponde vince. */
    private val KNOWN = listOf(
        "avm " to "AVM (FRITZ!Box)",
        "avm audiovisuelles" to "AVM (FRITZ!Box)",
        "vantiva" to "Technicolor",
        "technicolor" to "Technicolor",
        "thomson" to "Technicolor",
        "sagemcom" to "Sagemcom",
        "arcadyan" to "Arcadyan",
        "huawei" to "Huawei",
        "honor device" to "Honor",
        "tp-link" to "TP-Link",
        "tp link" to "TP-Link",
        "mercusys" to "Mercusys",
        "netgear" to "Netgear",
        "d-link" to "D-Link",
        "asustek" to "ASUS",
        "ubiquiti" to "Ubiquiti",
        "mikrotik" to "MikroTik",
        "routerboard" to "MikroTik",
        "linksys" to "Linksys",
        "meraki" to "Cisco Meraki",
        "cisco" to "Cisco",
        "zyxel" to "Zyxel",
        "sercomm" to "Sercomm",
        "askey" to "Askey",
        "fiberhome" to "FiberHome",
        "alcatel-lucent" to "Nokia",
        "nokia" to "Nokia",
        "commscope" to "CommScope (Arris)",
        "arris" to "Arris",
        "compal" to "Compal",
        "tenda" to "Tenda",
        "draytek" to "DrayTek",
        "aruba" to "Aruba (HPE)",
        "ruckus" to "Ruckus",
        "fortinet" to "Fortinet",
        "cambium" to "Cambium Networks",
        "apple" to "Apple",
        "samsung" to "Samsung",
        "xiaomi" to "Xiaomi",
        "oneplus" to "OnePlus",
        "guangdong oppo" to "OPPO",
        "vivo mobile" to "vivo",
        "motorola" to "Motorola",
        "google" to "Google",
        "amazon" to "Amazon",
        "microsoft" to "Microsoft",
        "intel corp" to "Intel",
        "realtek" to "Realtek",
        "broadcom" to "Broadcom",
        "qualcomm" to "Qualcomm",
        "mediatek" to "MediaTek",
        "murata" to "Murata",
        "hon hai" to "Foxconn",
        "foxconn" to "Foxconn",
        "liteon" to "Lite-On",
        "lite-on" to "Lite-On",
        "azurewave" to "AzureWave",
        "espressif" to "Espressif (IoT)",
        "raspberry" to "Raspberry Pi",
        "sony" to "Sony",
        "lg electronics" to "LG",
        "lg innotek" to "LG",
        "hisense" to "Hisense",
        "hewlett packard enterprise" to "HPE",
        "hewlett" to "HP",
        "canon" to "Canon",
        "seiko epson" to "Epson",
        "brother industries" to "Brother",
        "nintendo" to "Nintendo",
        "sonos" to "Sonos",
        "tuya" to "Tuya (IoT)",
    )

    private val ZTE = Regex("\\bzte\\b", RegexOption.IGNORE_CASE)

    private val LEGAL_SUFFIX = Regex(
        "[,.]?\\s+(co\\.?,?\\s*ltd\\.?|co\\.|ltd\\.?|limited|inc\\.?|incorporated|corp\\.?|corporation|" +
            "gmbh|ag|s\\.?p\\.?a\\.?|s\\.?r\\.?l\\.?|sas|s\\.a\\.|sa|b\\.?v\\.?|llc|plc|oy|ab|" +
            "technologies|technology|electronics|international|holdings?)\\.?$",
        RegexOption.IGNORE_CASE,
    )

    fun normalize(raw: String): String {
        val name = raw.trim()
        if (name.isEmpty()) return name
        val lower = name.lowercase(Locale.ROOT) + " "
        KNOWN.firstOrNull { lower.contains(it.first) }?.let { return it.second }
        if (ZTE.containsMatchIn(name)) return "ZTE"

        var cleaned = name
        repeat(4) { cleaned = cleaned.replace(LEGAL_SUFFIX, "").trim().trimEnd(',', '.', ' ') }
        if (cleaned.isEmpty()) cleaned = name
        // NOMI TUTTI MAIUSCOLI -> Iniziali Maiuscole
        if (cleaned.length > 4 && cleaned == cleaned.uppercase(Locale.ROOT)) {
            cleaned = cleaned.lowercase(Locale.ROOT).split(" ")
                .joinToString(" ") { w -> w.replaceFirstChar { it.titlecase(Locale.ROOT) } }
        }
        return cleaned.take(40)
    }
}
