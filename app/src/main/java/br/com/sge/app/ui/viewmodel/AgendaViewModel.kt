package br.com.sge.app.ui.viewmodel

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.com.sge.app.data.model.AdvogadoItem
import br.com.sge.app.data.model.ConnectionConfig
import br.com.sge.app.data.ssh.SshRepository
import br.com.sge.app.util.ParserUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AgendaUiState(
    val advogados: List<AdvogadoItem> = emptyList(),
    val advogadosFiltrados: List<AdvogadoItem> = emptyList(),
    val advogadoSelecionado: AdvogadoItem? = null,
    val dataSelecionadaDisplay: String = "",
    val searchQuery: String = "",
    val isLoading: Boolean = false,
    val loadingMessage: String = "",
    val errorMessage: String? = null,
    val successMessage: String? = null
)

class AgendaViewModel @JvmOverloads constructor(
    private val sshRepository: SshRepository = SshRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        AgendaUiState(
            dataSelecionadaDisplay = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date())
        )
    )
    val uiState: StateFlow<AgendaUiState> = _uiState.asStateFlow()

    fun carregarAdvogados(config: ConnectionConfig, codusu: String) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    loadingMessage = "Carregando agenda...",
                    errorMessage = null
                )
            }
            try {
                // Command: /sge/apseadv.exe
                val cmd = "/sge/apseadv.exe"
                sshRepository.executeCommand(config, cmd)

                // Remote file: /sge/app/{codusu}/agenda.sel
                val remoteFilePath = "/sge/app/$codusu/agenda.sel"
                val fileContent = sshRepository.readRemoteFileLatin1(config, remoteFilePath)
                val lista = ParserUtils.parseAgendaSel(fileContent.lines())

                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        advogados = lista,
                        advogadosFiltrados = filtrarInterno(lista, state.searchQuery),
                        errorMessage = null
                    )
                }
            } catch (e: Exception) {
                android.util.Log.e("AgendaViewModel", "Erro ao carregar advogados", e)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "Não foi possível carregar a lista de advogados."
                    )
                }
            }
        }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { state ->
            state.copy(
                searchQuery = query,
                advogadosFiltrados = filtrarInterno(state.advogados, query)
            )
        }
    }

    private fun filtrarInterno(lista: List<AdvogadoItem>, query: String): List<AdvogadoItem> {
        val termo = query.trim().lowercase()
        if (termo.isEmpty()) return lista
        return lista.filter { it.nome.lowercase().contains(termo) }
    }

    fun selecionarAdvogado(adv: AdvogadoItem) {
        _uiState.update { it.copy(advogadoSelecionado = adv, errorMessage = null) }
    }

    fun setDataSelecionada(novaDataDisplay: String) {
        _uiState.update { it.copy(dataSelecionadaDisplay = novaDataDisplay, errorMessage = null) }
    }

    /**
     * Corresponds to Python baixar_agenda
     * Remote: /sge/{codadv}/{yyyyMMdd}.docx
     * Local: /storage/emulated/0/sge/{codadv}/{yyyyMMdd}.docx
     */
    fun abrirAgenda(context: Context, config: ConnectionConfig) {
        val adv = _uiState.value.advogadoSelecionado
        val dataDisplay = _uiState.value.dataSelecionadaDisplay

        if (adv == null) {
            _uiState.update { it.copy(errorMessage = "Por favor, selecione um advogado na lista.") }
            return
        }

        val dataYmd = try {
            ParserUtils.convertDateFormat(dataDisplay)
        } catch (e: Exception) {
            _uiState.update { it.copy(errorMessage = "Data inválida: $dataDisplay") }
            return
        }

        val codadv = adv.codigo
        val remotePath = "/sge/$codadv/$dataYmd.docx"
        val baseDir = Environment.getExternalStorageDirectory()
        val localDir = File(baseDir, "sge/$codadv")
        val localFile = File(localDir, "$dataYmd.docx")

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    loadingMessage = "Baixando agenda...",
                    errorMessage = null
                )
            }
            try {
                localDir.mkdirs()
                sshRepository.downloadToFile(config, remotePath, localFile)

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        successMessage = "Agenda baixada com sucesso!"
                    )
                }

                // Open with Android Intent
                abrirDocumento(context, localFile)
            } catch (e: Exception) {
                android.util.Log.e("AgendaViewModel", "Erro ao baixar agenda", e)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "Não foi possível baixar a agenda do servidor."
                    )
                }
            }
        }
    }

    /**
     * Corresponds to Python enviar_agenda
     * Local: /storage/emulated/0/sge/{codadv}/{yyyyMMdd}.docx
     * Remote: /sge/{codadv}/{yyyyMMdd}.docx
     */
    fun salvarAgenda(config: ConnectionConfig) {
        val adv = _uiState.value.advogadoSelecionado
        val dataDisplay = _uiState.value.dataSelecionadaDisplay

        if (adv == null) {
            _uiState.update { it.copy(errorMessage = "Por favor, selecione um advogado na lista.") }
            return
        }

        val dataYmd = try {
            ParserUtils.convertDateFormat(dataDisplay)
        } catch (e: Exception) {
            _uiState.update { it.copy(errorMessage = "Data selecionada inválida.") }
            return
        }

        val codadv = adv.codigo
        val baseDir = Environment.getExternalStorageDirectory()
        val localDir = File(baseDir, "sge/$codadv")
        val localFile = File(localDir, "$dataYmd.docx")

        if (!localFile.exists()) {
            _uiState.update {
                it.copy(
                    errorMessage = "Arquivo local da agenda não encontrado."
                )
            }
            return
        }

        val remoteDir = "/sge/$codadv"
        val remotePath = "$remoteDir/$dataYmd.docx"

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    loadingMessage = "Enviando agenda...",
                    errorMessage = null
                )
            }
            try {
                sshRepository.uploadFromFile(config, localFile, remoteDir, remotePath)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        successMessage = "Agenda enviada com sucesso ao servidor!"
                    )
                }
            } catch (e: Exception) {
                android.util.Log.e("AgendaViewModel", "Erro ao enviar agenda", e)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "Não foi possível enviar a agenda ao servidor."
                    )
                }
            }
        }
    }

    private fun abrirDocumento(context: Context, file: File) {
        try {
            val uri: Uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )

            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.openxmlformats-officedocument.wordprocessingml.document")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            // Try generic msword MIME or prompt
            try {
                val uri: Uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file
                )
                val genericIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/msword")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(genericIntent)
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        errorMessage = "Nenhum aplicativo compatível para abrir arquivos DOCX foi encontrado no dispositivo."
                    )
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("AgendaViewModel", "Erro ao abrir documento", e)
            _uiState.update {
                it.copy(errorMessage = "Não foi possível abrir o documento no dispositivo.")
            }
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, successMessage = null) }
    }
}
