package com.tribalbattle.tribal_battle_api.auth.service;

/** A short, readable name for a browser's user agent, such as "Chrome no Windows". */
public final class DeviceLabel {

    private DeviceLabel() {
    }

    public static String of(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return "Aparelho desconhecido";
        }
        String ua = userAgent;
        String browser = ua.contains("Edg/") ? "Edge"
                : ua.contains("OPR/") || ua.contains("Opera") ? "Opera"
                : ua.contains("SamsungBrowser") ? "Samsung Internet"
                : ua.contains("Firefox/") ? "Firefox"
                : ua.contains("Chrome/") || ua.contains("CriOS/") ? "Chrome"
                : ua.contains("Safari/") ? "Safari"
                : "Navegador";
        String system = ua.contains("Android") ? "Android"
                : ua.contains("iPhone") ? "iPhone"
                : ua.contains("iPad") ? "iPad"
                : ua.contains("Windows") ? "Windows"
                : ua.contains("Mac OS X") || ua.contains("Macintosh") ? "Mac"
                : ua.contains("CrOS") ? "Chromebook"
                : ua.contains("Linux") ? "Linux"
                : null;
        return system == null ? browser : browser + " no " + system;
    }
}
