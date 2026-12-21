package br.com.sge.app.ui.viewmodel

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.com.sge.app.data.model.ConnectionConfig
import br.com.sge.app.data.model.RemoteFileItem
import br.com.sge.app.data.ssh.SshRepository
import br.com.sge.app.util.ParserUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.OutputStream

data class DigUiState(
    val currentPath: String = "",
    val items: List<RemoteFileItem> = emptyList(),
    val selectedItem: RemoteFileItem? = null,
    val isLoading: Boolean = false,
    val loadingMessage: String = "",
    val errorMessage: String? = null,
    val successMessage: String? = null
)

class DigViewModel @JvmOverloads constructor(
    private val sshRepository: SshRepository = SshRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(DigUiState())
    val uiState: StateFlow<DigUiState> = _uiState.asStateFlow()

    fun inicializar(config: ConnectionConfig, nomeCliente: String, codigoCliente: String) {
        val pathInicial = ParserUtils.formatDigDir(nomeCliente, codigoCliente)
        _uiState.update { it.copy(currentPath = pathInicial) }
        carregarDiretorio(config, pathInicial)
    }

    fun carregarDiretorio(config: ConnectionConfig, path: String) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    loadingMessage = "Lendo pasta remota...",
                    errorMessage = null,
                    selectedItem = null
                )
            }
            try {
                val result = sshRepository.listRemoteDirectory(config, path)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        currentPath = result.resolvedPath,
                        items = result.items,
                        errorMessage = null
                    )
                }
            } catch (e: Exception) {
                android.util.Log.e("DigViewModel", "Erro ao carregar pasta", e)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "Não foi possível ler esta pasta."
                    )
                }
            }
        }
    }

    fun entrarNaPasta(config: ConnectionConfig, item: RemoteFileItem) {
        if (!item.isDirectory) return
        val current = _uiState.value.currentPath.trimEnd('/')
        val nextPath = "$current/${item.name}"
        carregarDiretorio(config, nextPath)
    }

    /**
     * Corresponds to Python voltar_pasta:
     * dirname(self.diretorio_atual.rstrip('/'))
     */
    fun voltarPasta(config: ConnectionConfig) {
        val current = _uiState.value.currentPath.trimEnd('/')
        if (current.isEmpty() || current == "/" || current == "/c:" || current == "/c:/") {
            return
        }
        val lastSlash = current.lastIndexOf('/')
        val parentPath = if (lastSlash <= 0) "/" else current.substring(0, lastSlash)
        carregarDiretorio(config, parentPath)
    }

    fun selecionarItem(item: RemoteFileItem) {
        _uiState.update {
            it.copy(selectedItem = if (it.selectedItem == item) null else item)
        }
    }

    /**
     * Uploads file chosen via SAF Uri
     */
    fun fazerUpload(
        context: Context,
        config: ConnectionConfig,
        uri: Uri
    ) {
        val fileName = getFileNameFromUri(context, uri) ?: "upload_file"
        val currentDir = _uiState.value.currentPath.trimEnd('/')
        val remotePath = "$currentDir/$fileName"

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    loadingMessage = "Enviando '$fileName'...",
                    errorMessage = null
                )
            }
            try {
                val inputStream = context.contentResolver.openInputStream(uri)
                    ?: throw IllegalArgumentException("Não foi possível ler o arquivo selecionado.")

                sshRepository.uploadFile(config, inputStream, remotePath)

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        successMessage = "Arquivo '$fileName' enviado com sucesso!"
                    )
                }
                carregarDiretorio(config, _uiState.value.currentPath)
            } catch (e: Exception) {
                android.util.Log.e("DigViewModel", "Erro ao fazer upload do arquivo", e)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "Não foi possível enviar o arquivo."
                    )
                }
            }
        }
    }

    /**
     * Downloads file to output stream (from SAF CreateDocument)
     */
    fun baixarArquivoParaStream(
        config: ConnectionConfig,
        item: RemoteFileItem,
        outputStream: OutputStream,
        onSuccess: (() -> Unit)? = null
    ) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    loadingMessage = "Baixando '${item.name}'...",
                    errorMessage = null
                )
            }
            try {
                sshRepository.downloadFile(config, item.fullPath, outputStream)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        successMessage = "Arquivo '${item.name}' baixado com sucesso!"
                    )
                }
                onSuccess?.invoke()
            } catch (e: Exception) {
                android.util.Log.e("DigViewModel", "Erro ao baixar arquivo", e)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "Não foi possível baixar o arquivo."
                    )
                }
            }
        }
    }

    private fun getFileNameFromUri(context: Context, uri: Uri): String? {
        var result: String? = null
        if (uri.scheme == "content") {
            try {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIndex != -1) {
                            result = cursor.getString(nameIndex)
                        }
                    }
                }
            } catch (_: Exception) {}
        }
        if (result == null) {
            result = uri.path
            val cut = result?.lastIndexOf('/')
            if (cut != null && cut != -1) {
                result = result?.substring(cut + 1)
            }
        }
        return result
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, successMessage = null) }
    }
}
