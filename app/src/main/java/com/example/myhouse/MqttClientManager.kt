package com.example.myhouse

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended
import org.eclipse.paho.client.mqttv3.MqttClient
import org.eclipse.paho.client.mqttv3.MqttConnectOptions
import org.eclipse.paho.client.mqttv3.MqttException
import org.eclipse.paho.client.mqttv3.MqttMessage
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class ConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    CONNECTION_LOST
}

sealed class MqttEvent {
    data class ImageSaved(val fileName: String) : MqttEvent()
    data object StdListUpdated : MqttEvent()
    data class DiskUsageUpdated(val output: String) : MqttEvent()
}

object MqttClientManager : MqttCallbackExtended {

    private const val TAG = "MqttClientManager"

    private data class PendingImage(
        val fileName: String,
        val requestedAtMs: Long = System.currentTimeMillis()
    )

    private val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clientMutex = Mutex()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var mqttClient: MqttClient? = null

    @Volatile
    private var currentBrokerUrl: String? = null

    @Volatile
    private var userInitiatedDisconnect: Boolean = false

    private val subscriptions: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val pendingImagesLock = Any()
    private val pendingImages = ArrayDeque<PendingImage>()

    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _diskUsage = MutableStateFlow("")
    val diskUsage: StateFlow<String> = _diskUsage.asStateFlow()

    private val _isStdListReady = MutableStateFlow(false)
    val isStdListReady: StateFlow<Boolean> = _isStdListReady.asStateFlow()

    private val _events = MutableSharedFlow<MqttEvent>(extraBufferCapacity = 32)
    val events: SharedFlow<MqttEvent> = _events.asSharedFlow()

    fun getStorageDir(context: Context? = appContext): File? {
        val ctx = context?.applicationContext ?: return null
        return ctx.getExternalFilesDir(null) ?: ctx.filesDir
    }

    fun isConnected(): Boolean {
        return _connectionState.value == ConnectionState.CONNECTED && mqttClient?.isConnected == true
    }

    suspend fun connect(
        context: Context,
        brokerUrl: String,
        mqttUser: String,
        mqttPassword: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        clientMutex.withLock {
            appContext = context.applicationContext
            userInitiatedDisconnect = false
            _connectionState.value = ConnectionState.CONNECTING
            _isStdListReady.value = false
            _diskUsage.value = ""
            clearPendingImages()
            subscriptions.clear()

            closeExistingClientLocked()

            val normalizedUrl = brokerUrl.trim()
            val uniqueClientId = "${Constants.MQTT_CLIENT_ID}_${UUID.randomUUID().toString().take(8)}"

            try {
                val client = MqttClient(normalizedUrl, uniqueClientId, MemoryPersistence())
                client.setCallback(this@MqttClientManager)
                Log.d(TAG, "MQTT client initialized: $normalizedUrl (clientId=$uniqueClientId)")

                val options = MqttConnectOptions().apply {
                    isCleanSession = true
                    userName = mqttUser
                    password = mqttPassword.toCharArray()
                    isAutomaticReconnect = true
                    connectionTimeout = Constants.MQTT_CONNECT_TIMEOUT_SEC
                    maxReconnectDelay = 32000
                }

                client.connect(options)
                mqttClient = client
                currentBrokerUrl = normalizedUrl
                _connectionState.value = ConnectionState.CONNECTED
                Log.d(TAG, "Connected to MQTT broker: $normalizedUrl")
                Result.success(Unit)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to connect to $normalizedUrl: ${e.message}", e)
                closeExistingClientLocked()
                _connectionState.value = ConnectionState.DISCONNECTED
                Result.failure(e)
            }
        }
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        clientMutex.withLock {
            userInitiatedDisconnect = true
            subscriptions.clear()
            clearPendingImages()
            _isStdListReady.value = false
            closeExistingClientLocked()
            _connectionState.value = ConnectionState.DISCONNECTED
            Log.d(TAG, "Disconnected from MQTT broker.")
        }
    }

    suspend fun publish(topic: String, message: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val client = mqttClient
            if (client == null || !client.isConnected) {
                Log.w(TAG, "Not connected! Cannot publish message to topic '$topic'.")
                return@withContext false
            }
            val mqttMessage = MqttMessage(message.toByteArray(Charsets.UTF_8)).apply {
                qos = 0
            }
            client.publish(topic, mqttMessage)
            Log.d(TAG, "Published: '$message' to topic: '$topic'")
            true
        } catch (e: MqttException) {
            Log.e(TAG, "Failed to publish to '$topic': ${e.message}", e)
            false
        }
    }

    suspend fun subscribe(topic: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val client = mqttClient
            if (client == null || !client.isConnected) {
                Log.w(TAG, "Not connected! Cannot subscribe to topic '$topic'.")
                return@withContext false
            }
            client.subscribe(topic)
            subscriptions.add(topic)
            Log.d(TAG, "Subscribed to topic: '$topic'")
            true
        } catch (e: MqttException) {
            Log.e(TAG, "Failed to subscribe to '$topic': ${e.message}", e)
            false
        }
    }

    suspend fun requestMediaList(): Boolean {
        // NOTE (Security): Server media list request implementation has been removed
        // for security reasons — code is not available in the public repository.
        Log.w(TAG, "requestMediaList: unavailable in public release (redacted for security).")
        return false
    }

    suspend fun requestDiskUsage(): Boolean {
        // NOTE (Security): Server disk usage request implementation has been removed
        // for security reasons — code is not available in the public repository.
        Log.w(TAG, "requestDiskUsage: unavailable in public release (redacted for security).")
        return false
    }

    suspend fun requestImage(fileName: String): Boolean {
        // NOTE (Security): Server image request format and internal resource paths have been
        // removed for security reasons — code is not available in the public repository.
        Log.w(TAG, "requestImage($fileName): unavailable in public release (redacted for security).")
        return false
    }

    fun cancelPendingImage(fileName: String) {
        synchronized(pendingImagesLock) {
            pendingImages.removeAll { it.fileName == fileName }
        }
    }

    @Suppress("unused")
    private fun enqueuePendingImage(fileName: String) {
        val now = System.currentTimeMillis()
        synchronized(pendingImagesLock) {
            pruneExpiredLocked(now)
            pendingImages.addLast(PendingImage(fileName, now))
        }
    }

    private fun dequeuePendingImage(): String? {
        val now = System.currentTimeMillis()
        synchronized(pendingImagesLock) {
            pruneExpiredLocked(now)
            return pendingImages.removeFirstOrNull()?.fileName
        }
    }

    private fun pruneExpiredLocked(now: Long) {
        while (pendingImages.isNotEmpty() && now - pendingImages.first().requestedAtMs > Constants.IMAGE_DOWNLOAD_TIMEOUT_MS) {
            pendingImages.removeFirst()
        }
    }

    private fun clearPendingImages() {
        synchronized(pendingImagesLock) {
            pendingImages.clear()
        }
    }

    private fun closeExistingClientLocked() {
        val client = mqttClient
        mqttClient = null
        currentBrokerUrl = null
        if (client != null) {
            try {
                if (client.isConnected) {
                    client.disconnect()
                }
            } catch (e: MqttException) {
                Log.w(TAG, "Error disconnecting previous client: ${e.message}")
            }
            try {
                client.close()
            } catch (e: MqttException) {
                Log.w(TAG, "Error closing previous client: ${e.message}")
            }
        }
    }

    // MqttCallbackExtended

    override fun connectComplete(reconnect: Boolean, serverURI: String?) {
        _connectionState.value = ConnectionState.CONNECTED
        Log.d(TAG, "connectComplete(reconnect=$reconnect, uri=$serverURI)")
        if (reconnect) {
            val topicsToRestore = subscriptions.toList()
            managerScope.launch {
                for (topic in topicsToRestore) {
                    try {
                        mqttClient?.subscribe(topic)
                        Log.d(TAG, "Restored subscription to topic: '$topic'")
                    } catch (e: MqttException) {
                        Log.e(TAG, "Failed to restore subscription to '$topic': ${e.message}")
                    }
                }
            }
        }
    }

    override fun connectionLost(cause: Throwable?) {
        Log.w(TAG, "Connection lost: ${cause?.message}")
        clearPendingImages()
        if (!userInitiatedDisconnect) {
            _connectionState.value = ConnectionState.CONNECTION_LOST
        }
    }

    override fun messageArrived(topic: String?, message: MqttMessage?) {
        when (topic) {
            Constants.MQTT_TOPIC_CAM -> saveImage(topic, message)
            Constants.MQTT_TOPIC_STD -> handleStdMessage(message)
        }
    }

    override fun deliveryComplete(token: IMqttDeliveryToken?) {
        Log.d(TAG, "Message delivery complete.")
    }

    private fun saveImage(topic: String?, message: MqttMessage?) {
        val targetFileName = dequeuePendingImage()
        if (targetFileName.isNullOrBlank()) {
            Log.w(TAG, "Received image on topic '$topic' with no pending request — skipping.")
            return
        }

        val imageData = message?.payload ?: return
        val baseDir = getStorageDir()
        if (baseDir == null) {
            Log.e(TAG, "Unable to access application storage directory.")
            return
        }

        val safeFileName = File(targetFileName).name
        val file = File(baseDir, safeFileName)
        try {
            FileOutputStream(file).use { outputStream ->
                outputStream.write(imageData)
            }
            Log.d(TAG, "Saved image to: ${file.absolutePath}")
            _events.tryEmit(MqttEvent.ImageSaved(safeFileName))
            managerScope.launch { trimImageCacheIfNeeded(baseDir, safeFileName) }
        } catch (e: IOException) {
            Log.e(TAG, "Error saving image file: ${e.message}", e)
        }
    }

    private fun trimImageCacheIfNeeded(baseDir: File, keepFileName: String) {
        val imageFiles = baseDir.listFiles { file ->
            file.isFile && file.name != Constants.FILE_NAME_STD
        } ?: return

        var totalBytes = imageFiles.sumOf { it.length() }
        if (totalBytes <= Constants.MAX_IMAGE_CACHE_BYTES) return

        val targetBytes = (Constants.MAX_IMAGE_CACHE_BYTES * 0.8).toLong()
        val sortedByOldest = imageFiles.sortedBy { it.lastModified() }
        for (file in sortedByOldest) {
            if (totalBytes <= targetBytes) break
            if (file.name == keepFileName) continue
            val size = file.length()
            if (file.delete()) {
                totalBytes -= size
                Log.d(TAG, "Deleted old cached file: ${file.name}")
            }
        }
    }

    private fun handleStdMessage(message: MqttMessage?) {
        val payload = message?.payload?.toString(Charsets.UTF_8) ?: return
        if (payload.contains("camera_")) {
            saveStdText(payload)
        } else {
            _diskUsage.value = payload
            _events.tryEmit(MqttEvent.DiskUsageUpdated(payload))
        }
    }

    private fun saveStdText(payload: String) {
        val baseDir = getStorageDir() ?: run {
            Log.e(TAG, "Unable to access application storage directory while saving ${Constants.FILE_NAME_STD}.")
            return
        }
        val file = File(baseDir, Constants.FILE_NAME_STD)

        try {
            file.writeText(payload, Charsets.UTF_8)
            Log.d(TAG, "Saved file to: ${file.absolutePath}")
            _isStdListReady.value = true
            _events.tryEmit(MqttEvent.StdListUpdated)
        } catch (e: IOException) {
            Log.e(TAG, "Error saving file: ${e.message}", e)
        }
    }
}
