package br.com.sge.app.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import br.com.sge.app.data.config.ConfigManager
import br.com.sge.app.data.model.ConfigResult
import br.com.sge.app.data.model.ConnectionConfig
import br.com.sge.app.data.ssh.SshRepository
import br.com.sge.app.util.ParserUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AuthUiState(
    val codusuInput: String = "",
    val senhaInput: String = "",
    val isLoading: Boolean = false,
    val loadingMessage: String = "",
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    val configResult: ConfigResult? = null,
    val connectionConfig: ConnectionConfig? = null,
    val isAuthenticated: Boolean = false,
    val loggedCodUsu: String = ""
)

class AuthViewModel @JvmOverloads constructor(
    application: Application,
    private val sshRepository: SshRepository = SshRepository()
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    init {
        refreshConfig()
    }

    fun refreshConfig() {
        val result = ConfigManager.loadConfig(getApplication())
        _uiState.update { state ->
            when (result) {
                is ConfigResult.Success -> state.copy(
                    configResult = result,
                    connectionConfig = result.config,
                    errorMessage = null
                )
                is ConfigResult.FileNotFound -> state.copy(
                    configResult = result,
                    connectionConfig = null,
                    errorMessage = "Arquivo de conexão não encontrado. Alimente o aplicativo copiando o arquivo .cfg para dentro da pasta de sistema."
                )
                is ConfigResult.InvalidFormat -> state.copy(
                    configResult = result,
                    connectionConfig = null,
                    errorMessage = "Arquivo de conexão inválido."
                )
                is ConfigResult.PermissionRequired -> state.copy(
                    configResult = result,
                    connectionConfig = null,
                    errorMessage = "Permissão de acesso aos arquivos necessária para carregar as configurações do sistema."
                )
            }
        }
    }

    fun onCodUsuChange(newValue: String) {
        // Enforces numeric only and max 3 digits
        val filtered = newValue.filter { it.isDigit() }
        if (filtered.length <= 3) {
            _uiState.update { it.copy(codusuInput = filtered, errorMessage = null) }
        }
    }

    fun onSenhaChange(newValue: String) {
        _uiState.update { it.copy(senhaInput = newValue, errorMessage = null) }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun login() {
        val currentState = _uiState.value
        val config = currentState.connectionConfig

        if (config == null) {
            refreshConfig()
            val reloaded = _uiState.value.connectionConfig
            if (reloaded == null) {
                return
            }
        }

        val activeConfig = _uiState.value.connectionConfig ?: return

        // 1. Validate codusu
        val formattedCodeResult = ParserUtils.formatCodUsu(currentState.codusuInput)
        if (formattedCodeResult.isFailure) {
            _uiState.update {
                it.copy(errorMessage = formattedCodeResult.exceptionOrNull()?.message ?: "Código inválido.")
            }
            return
        }

        val formattedCodUsu = formattedCodeResult.getOrThrow()
        val senhaDigitada = currentState.senhaInput

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    loadingMessage = "Verificando usuário...",
                    errorMessage = null
                )
            }

            try {
                // Command: /sge/apleusu.exe {codusu}
                val cmd = "/sge/apleusu.exe $formattedCodUsu"
                sshRepository.executeCommand(activeConfig, cmd)

                // Remote file: /sge/app/{codusu}/usuario.cad
                // Reads first line in Latin-1 and removes the file in a single SFTP session
                val remoteFilePath = "/sge/app/$formattedCodUsu/usuario.cad"
                val fileContent = sshRepository.readAndRemoveRemoteFileLatin1(activeConfig, remoteFilePath)

                // First line stripped is the expected password
                val sensis = fileContent.lines().firstOrNull()?.trim().orEmpty()

                if (senhaDigitada == sensis) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            isAuthenticated = true,
                            loggedCodUsu = formattedCodUsu,
                            errorMessage = null
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = "Senha incorreta."
                        )
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("AuthViewModel", "Erro ao autenticar no servidor", e)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "Não foi possível conectar ao servidor."
                    )
                }
            }
        }
    }

    fun logout() {
        _uiState.update {
            it.copy(
                isAuthenticated = false,
                senhaInput = "",
                errorMessage = null
            )
        }
    }
}
