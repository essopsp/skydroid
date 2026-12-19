package app.skydroid.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.skydroid.AppContainer
import app.skydroid.agent.AgentUiState
import app.skydroid.agent.SessionLog
import app.skydroid.data.AppSettings
import app.skydroid.data.ProviderCatalog
import app.skydroid.data.SecretStoreException
import app.skydroid.device.AgentAccessibilityService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(private val container: AppContainer) : ViewModel() {

    val state: StateFlow<AgentUiState> = container.engine.state

    val settings: StateFlow<AppSettings> = container.settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val logs: StateFlow<List<SessionLog>> = container.logs.logs

    private val _accessibilityOn = MutableStateFlow(AgentAccessibilityService.isRunning())
    val accessibilityOn: StateFlow<Boolean> = _accessibilityOn.asStateFlow()

    private val _testing = MutableStateFlow(false)
    val testing: StateFlow<Boolean> = _testing.asStateFlow()

    private val _testResult = MutableStateFlow<String?>(null)
    val testResult: StateFlow<String?> = _testResult.asStateFlow()

    fun refreshAccessibility() {
        _accessibilityOn.value = AgentAccessibilityService.isRunning()
    }

    fun submit(text: String) = container.engine.submitText(text, fromVoice = false)

    fun submitVoice(text: String) = container.engine.submitText(text, fromVoice = true)

    fun beginListening() = container.engine.beginListening()

    fun updatePartial(text: String) = container.engine.updatePartialTranscript(text)

    fun cancelListening() = container.engine.cancelListening()

    fun onSpeechMissed(message: String) = container.engine.onSpeechMissed(message)

    fun showNotice(message: String) = container.engine.showNotice(message)

    fun stop() = container.engine.stop()

    fun retry() = container.engine.retry()

    fun clearTestResult() {
        _testResult.value = null
    }

    fun saveSettings(updated: AppSettings, onResult: (String?) -> Unit) {
        viewModelScope.launch {
            val problem = ProviderCatalog.urlProblem(updated.baseUrl)
            if (problem != null) {
                onResult(problem)
                return@launch
            }
            if (updated.model.isBlank()) {
                onResult("Choose a model first.")
                return@launch
            }
            try {
                container.settingsRepository.save(updated)
                onResult(null)
            } catch (e: SecretStoreException) {
                onResult(e.message ?: "This device couldn't encrypt your key, so it wasn't saved.")
            } catch (_: Exception) {
                onResult("Couldn't save settings. Try again.")
            }
        }
    }

    fun testConnection(baseUrl: String, apiKey: String, model: String, providerId: String) {
        val problem = ProviderCatalog.urlProblem(baseUrl)
        if (problem != null) {
            _testResult.value = problem
            return
        }
        if (model.isBlank()) {
            _testResult.value = "Choose a model first."
            return
        }
        val providerName = ProviderCatalog.preset(providerId).name
        _testing.value = true
        _testResult.value = null
        viewModelScope.launch {
            val result = container.llm.testConnection(baseUrl.trim(), apiKey.trim(), model.trim(), providerName)
            _testing.value = false
            _testResult.value = result.fold(
                onSuccess = { "Connected. $providerName answered." },
                onFailure = { it.message ?: "Couldn't connect." },
            )
        }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(MainViewModel::class.java)) {
                return MainViewModel(container) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class")
        }
    }
}
