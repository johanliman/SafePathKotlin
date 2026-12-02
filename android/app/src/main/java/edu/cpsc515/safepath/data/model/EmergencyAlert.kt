package edu.cpsc515.safepath.data.model

import java.io.Serializable

enum class AlertType(
    val displayName: String,
    val icon: String,
    val defaultRadiusMeters: Double,
    val serverId: String
) {
    TSUNAMI("Tsunami Warning", "🌊", 500.0, "Tsunami"),
    EARTHQUAKE("Earthquake Alert", "🏚️", 400.0, "Earthquake"),
    WILDFIRE("Wildfire Evacuation", "🔥", 450.0, "Wildfire"),
    EXTREME_HEAT("Extreme Heat Advisory", "☀️", 600.0, "Extreme Heat"),
    FLOOD("Flash Flood Warning", "🌧️", 350.0, "Flood"),
    THUNDERSTORM("Severe Thunderstorm / Lightning", "⚡", 500.0, "Thunderstorm"),
    HIGH_WIND("High Wind Hazard", "💨", 400.0, "High Wind"),
    VOLCANO("Volcanic Ash / Pyroclastic Alert", "🌋", 700.0, "Volcano"),
    HAZARDOUS_MATERIALS("Hazardous Materials (HazMat) Spill", "☣️", 250.0, "Hazardous Materials"),
    AIR_QUALITY("Severe Air Quality Emergency", "🌫️", 600.0, "Air Quality"),
    RADIATION("Radiation Threat / Incident", "☢️", 350.0, "Radiation"),
    PUBLIC_HEALTH("Public Health Emergency", "🏥", 300.0, "Public Health Emergency");

    companion object {
        fun fromString(str: String): AlertType {
            val raw = str.trim()
            val normalized = raw.lowercase().replace("_", " ")
            entries.find {
                it.name.equals(raw, ignoreCase = true) ||
                    it.serverId.equals(raw, ignoreCase = true) ||
                    it.displayName.equals(raw, ignoreCase = true) ||
                    it.name.replace("_", " ").equals(normalized, ignoreCase = true)
            }?.let { return it }

            return when {
                "tsunami" in normalized -> TSUNAMI
                "earthquake" in normalized || "quake" in normalized -> EARTHQUAKE
                "wildfire" in normalized || "fire" in normalized -> WILDFIRE
                "heat" in normalized -> EXTREME_HEAT
                "flood" in normalized -> FLOOD
                "thunder" in normalized || "lightning" in normalized -> THUNDERSTORM
                "wind" in normalized -> HIGH_WIND
                "volcan" in normalized -> VOLCANO
                "air" in normalized -> AIR_QUALITY
                "radiation" in normalized -> RADIATION
                "health" in normalized -> PUBLIC_HEALTH
                "hazard" in normalized || "hazmat" in normalized || "spill" in normalized -> HAZARDOUS_MATERIALS
                else -> HAZARDOUS_MATERIALS
            }
        }
    }
}

enum class AlertSeverity {
    CRITICAL, WARNING, ADVISORY
}

enum class SafetyStatus {
    SAFE, PROXIMITY_WARNING, IN_HAZARD
}

data class EmergencyAlert(
    val id: String,
    val type: AlertType,
    val severity: AlertSeverity,
    val title: String,
    val instructions: String,
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Double,
    val recommendedSafeZoneId: String,
    val timestamp: Long = System.currentTimeMillis(),
    val active: Boolean = true,
    val broadcastBy: String = "Campus Emergency Operations Center (Admin)"
) : Serializable
