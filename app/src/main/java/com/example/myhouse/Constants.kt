package com.example.myhouse

/**
 * Central definition of all application constants.
 */
object Constants {
    // MQTT Topics
    const val MQTT_TOPIC_STD = "std"
    const val MQTT_TOPIC_CAM = "cam"
    const val MQTT_TOPIC_IMG = "img"
    const val MQTT_TOPIC_CMD = "cmd"

    // Default Client ID prefix
    const val MQTT_CLIENT_ID = "Android_APK"

    // MQTT Port & timeouts
    const val MQTT_PORT = 1883
    const val MQTT_CONNECT_TIMEOUT_SEC = 10
    const val IMAGE_DOWNLOAD_TIMEOUT_MS = 10_000L

    // Cache limit (50 MB)
    const val MAX_IMAGE_CACHE_BYTES = 50L * 1024L * 1024L

    // File names
    const val FILE_NAME_STD = "std.txt"

    // NOTE (Security): Private server commands and internal resource paths have been
    // removed for security reasons — implementation is not available in the public repository.
}
