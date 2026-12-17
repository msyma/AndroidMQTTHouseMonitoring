package com.example.myhouse

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class ThirdViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(
        UiState(areControlsEnabled = MqttClientManager.isConnected())
    )
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private var stdList: List<String> = emptyList()
    private var currentIndex = 0
    private var uiIndex = 0
    private var initializedCameraName: String? = null
    private var isInitialized = false

    private var downloadTimeoutJob: Job? = null
    private var loadImageJob: Job? = null

    init {
        observeMqtt()
    }

    private fun observeMqtt() {
        viewModelScope.launch {
            MqttClientManager.connectionState.collect { state ->
                val connected = state == ConnectionState.CONNECTED
                _uiState.update { it.copy(areControlsEnabled = connected) }
            }
        }

        viewModelScope.launch {
            MqttClientManager.events.collect { event ->
                when (event) {
                    is MqttEvent.ImageSaved -> {
                        val expectedFile = currentFileName()
                        if (expectedFile != null && event.fileName == expectedFile) {
                            downloadTimeoutJob?.cancel()
                            refreshImage(forceDownload = false)
                        }
                    }
                    is MqttEvent.StdListUpdated -> {
                        if (isInitialized && stdList.isEmpty()) {
                            loadCameraPhotos(initializedCameraName)
                        }
                    }
                    is MqttEvent.DiskUsageUpdated -> Unit
                }
            }
        }
    }

    fun init(cameraName: String?) {
        if (isInitialized && initializedCameraName == cameraName && stdList.isNotEmpty()) {
            return
        }
        initializedCameraName = cameraName
        isInitialized = true
        loadCameraPhotos(cameraName)
    }

    private fun loadCameraPhotos(cameraName: String?) {
        viewModelScope.launch {
            val loadedList = withContext(Dispatchers.IO) {
                readStdListFromDisk(cameraName)
            }
            stdList = loadedList
            if (stdList.isNotEmpty()) {
                currentIndex = stdList.size - 1
                uiIndex = currentIndex
                refreshImage(forceDownload = false)
            } else {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        bitmap = null,
                        statusText = getApplication<Application>().getString(R.string.no_photos_for_camera),
                        reloadButtonText = "-",
                        counterText = "0 / 0"
                    )
                }
            }
        }
    }

    private fun readStdListFromDisk(cameraName: String?): List<String> {
        val baseDir = MqttClientManager.getStorageDir(getApplication()) ?: return emptyList()
        val file = File(baseDir, Constants.FILE_NAME_STD)
        if (!file.exists()) return emptyList()

        return try {
            file.readLines(Charsets.UTF_8)
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .filter { line ->
                    when {
                        cameraName == null -> true
                        cameraName.equals("front", ignoreCase = true) ->
                            line.contains("front", ignoreCase = true) && !line.contains("front2", ignoreCase = true)
                        else ->
                            line.contains(cameraName, ignoreCase = true)
                    }
                }
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }

    fun onLeftClicked() {
        if (currentIndex > 0) {
            currentIndex--
            uiIndex = currentIndex
            refreshImage(forceDownload = false)
        }
    }

    fun onRightClicked() {
        if (currentIndex < stdList.size - 1) {
            currentIndex++
            uiIndex = currentIndex
            refreshImage(forceDownload = false)
        }
    }

    fun onLeftPushClicked() {
        if (uiIndex > 0) {
            uiIndex--
            updateUiWithSelectedFile()
        }
    }

    fun onRightPushClicked() {
        if (uiIndex < stdList.size - 1) {
            uiIndex++
            updateUiWithSelectedFile()
        }
    }

    fun onLeftMultipliedClicked() {
        if (stdList.isEmpty()) return
        val newIndex = (currentIndex - 10).coerceAtLeast(0)
        if (newIndex != currentIndex) {
            currentIndex = newIndex
            uiIndex = currentIndex
            refreshImage(forceDownload = false)
        }
    }

    fun onRightMultipliedClicked() {
        if (stdList.isEmpty()) return
        val newIndex = (currentIndex + 10).coerceAtMost(stdList.size - 1)
        if (newIndex != currentIndex) {
            currentIndex = newIndex
            uiIndex = currentIndex
            refreshImage(forceDownload = false)
        }
    }

    fun onReloadSelectedClicked() {
        if (stdList.isEmpty()) return
        currentIndex = uiIndex
        refreshImage(forceDownload = false)
    }

    fun onDownloadReloadClicked() {
        if (stdList.isEmpty()) {
            loadCameraPhotos(initializedCameraName)
            return
        }
        refreshImage(forceDownload = true)
    }

    fun setFullscreen(enabled: Boolean) {
        _uiState.update { it.copy(isFullscreen = enabled) }
    }

    private fun currentFileName(): String? {
        return stdList.getOrNull(currentIndex)
    }

    private fun refreshImage(forceDownload: Boolean) {
        val targetFileName = currentFileName() ?: return
        val selectedLabel = formatFilenameDate(stdList[uiIndex])
        val counterLabel = "${currentIndex + 1} / ${stdList.size}"

        downloadTimeoutJob?.cancel()
        loadImageJob?.cancel()

        loadImageJob = viewModelScope.launch {
            val baseDir = MqttClientManager.getStorageDir(getApplication())
            if (baseDir == null) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        bitmap = null,
                        statusText = getApplication<Application>().getString(R.string.error_loading_image),
                        reloadButtonText = selectedLabel,
                        counterText = counterLabel
                    )
                }
                return@launch
            }

            val imgFile = File(baseDir, targetFileName)
            val needsDownload = withContext(Dispatchers.IO) {
                if (forceDownload && imgFile.exists()) {
                    imgFile.delete()
                }
                !imgFile.exists()
            }

            if (needsDownload) {
                _uiState.update {
                    it.copy(
                        isLoading = true,
                        bitmap = null,
                        statusText = getApplication<Application>().getString(R.string.loading_image),
                        reloadButtonText = selectedLabel,
                        counterText = counterLabel
                    )
                }

                val sent = MqttClientManager.requestImage(targetFileName)
                if (!sent) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            statusText = getApplication<Application>().getString(R.string.no_mqtt_connection),
                            counterText = counterLabel
                        )
                    }
                    return@launch
                }

                startDownloadTimeout(targetFileName)
            } else {
                val bitmap = withContext(Dispatchers.IO) {
                    decodeSampledBitmap(imgFile.absolutePath, MAX_IMAGE_DIMENSION)
                }
                if (bitmap != null) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            bitmap = bitmap,
                            statusText = formatFilenameDate(targetFileName),
                            reloadButtonText = selectedLabel,
                            counterText = counterLabel
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            bitmap = null,
                            statusText = getApplication<Application>().getString(R.string.error_loading_image),
                            reloadButtonText = selectedLabel,
                            counterText = counterLabel
                        )
                    }
                }
            }
        }
    }

    private fun startDownloadTimeout(fileName: String) {
        downloadTimeoutJob?.cancel()
        downloadTimeoutJob = viewModelScope.launch {
            delay(Constants.IMAGE_DOWNLOAD_TIMEOUT_MS)
            if (currentFileName() == fileName && _uiState.value.isLoading) {
                MqttClientManager.cancelPendingImage(fileName)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        statusText = getApplication<Application>().getString(R.string.image_download_timeout)
                    )
                }
            }
        }
    }

    private fun decodeSampledBitmap(path: String, maxDimension: Int): Bitmap? {
        val boundsOptions = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        BitmapFactory.decodeFile(path, boundsOptions)
        val srcWidth = boundsOptions.outWidth
        val srcHeight = boundsOptions.outHeight
        if (srcWidth <= 0 || srcHeight <= 0) return null

        var sampleSize = 1
        while (srcWidth / sampleSize > maxDimension || srcHeight / sampleSize > maxDimension) {
            sampleSize *= 2
        }

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
        }
        return BitmapFactory.decodeFile(path, decodeOptions)
    }

    private fun updateUiWithSelectedFile() {
        val selectedFile = stdList.getOrNull(uiIndex) ?: return
        _uiState.update {
            it.copy(reloadButtonText = formatFilenameDate(selectedFile))
        }
    }

    private fun formatFilenameDate(filename: String): String {
        val parts = filename.split("_")
        if (parts.isEmpty()) return ""

        val dateTimePart = parts.last()
        val nameWithoutExtension = dateTimePart.substringBefore(".")
        val regex = Regex("""(\d{4})(\d{2})(\d{2})-(\d{2})(\d{2})(\d{2})""")
        val match = regex.find(nameWithoutExtension) ?: return filename

        val (year, month, day, hour, minute, second) = match.destructured
        return "$year/$month/$day $hour:$minute:$second"
    }

    override fun onCleared() {
        super.onCleared()
        downloadTimeoutJob?.cancel()
        loadImageJob?.cancel()
    }

    companion object {
        private const val MAX_IMAGE_DIMENSION = 2048
    }
}

data class UiState(
    val isLoading: Boolean = false,
    val bitmap: Bitmap? = null,
    val statusText: String? = null,
    val reloadButtonText: String? = null,
    val counterText: String? = null,
    val areControlsEnabled: Boolean = true,
    val isFullscreen: Boolean = false
)
