package br.com.sge.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.com.sge.app.data.model.ClienteItem
import br.com.sge.app.data.model.ConnectionConfig
import br.com.sge.app.data.model.HistoricoItem
import br.com.sge.app.data.ssh.SshRepository
import br.com.sge.app.util.ParserUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ClientesUiState(
    val isLoading: Boolean = false,
    val loadingMessage: String = "",
    val errorMessage: String? = null,
    val successMessage: String? = null,
    val searchQuery: String = "",
    val todosClientes: List<ClienteItem> = emptyList(),
    val clientesFiltrados: List<ClienteItem> = emptyList(),
    // Selected client detail state
    val selectedCliente: ClienteItem? = null,
    val dadosGerais: List<Pair<String, String>> = emptyList(),
    val historico: List<HistoricoItem> = emptyList(),
    val isCadastroLoading: Boolean = false,
    val isSavingHistorico: Boolean = false
)

class ClientesViewModel @JvmOverloads constructor(
    private val sshRepository: SshRepository = SshRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(ClientesUiState())
    val uiState: StateFlow<ClientesUiState> = _uiState.asStateFlow()

    fun carregarClientes(config: ConnectionConfig, codusu: String) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    loadingMessage = "Carregando clientes...",
                    errorMessage = null
                )
            }
            try {
                // Command: /sge/apsecli.exe {codusu}0000
                val cmd = "/sge/apsecli.exe ${codusu}0000"
                sshRepository.executeCommand(config, cmd)

                // Remote file: /sge/app/{codusu}/cliente.sel
                val remoteFilePath = "/sge/app/$codusu/cliente.sel"
                val fileContent = sshRepository.readRemoteFileLatin1(config, remoteFilePath)

                val clientes = ParserUtils.parseClienteSel(fileContent.lines())

                _uiState.update { state ->
                    state.copy(
                        isLoading = false,
                        todosClientes = clientes,
                        clientesFiltrados = filtrarClientesInterno(clientes, state.searchQuery),
                        errorMessage = null
                    )
                }
            } catch (e: Exception) {
                android.util.Log.e("ClientesViewModel", "Erro ao carregar clientes", e)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "Não foi possível carregar a lista de clientes."
                    )
                }
            }
        }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update { state ->
            state.copy(
                searchQuery = query,
                clientesFiltrados = filtrarClientesInterno(state.todosClientes, query)
            )
        }
    }

    private fun filtrarClientesInterno(lista: List<ClienteItem>, query: String): List<ClienteItem> {
        val termo = query.trim().lowercase()
        if (termo.isEmpty()) return lista
        return lista.filter { it.nome.lowercase().contains(termo) }
    }

    fun carregarCadastroCliente(config: ConnectionConfig, codusu: String, cliente: ClienteItem) {
        _uiState.update {
            it.copy(
                selectedCliente = cliente,
                isCadastroLoading = true,
                loadingMessage = "Carregando cadastro...",
                errorMessage = null,
                dadosGerais = emptyList(),
                historico = emptyList()
            )
        }

        viewModelScope.launch {
            try {
                // Command: /sge/aplecli.exe {codusu}{codigo}
                val cmd = "/sge/aplecli.exe $codusu${cliente.codigo}"
                sshRepository.executeCommand(config, cmd)

                val cadPath = "/sge/app/$codusu/cliente.cad"
                val hisPath = "/sge/app/$codusu/cliente.his"

                val (cadContent, hisContent) = sshRepository.readTwoRemoteFilesLatin1(config, cadPath, hisPath)

                val dadosGeraisList = if (cadContent.isNotEmpty()) {
                    ParserUtils.parseClienteCad(cadContent.lines())
                } else {
                    emptyList()
                }

                val historicoList = if (hisContent.isNotEmpty()) {
                    ParserUtils.parseClienteHis(hisContent.lines())
                } else {
                    emptyList()
                }

                _uiState.update {
                    it.copy(
                        isCadastroLoading = false,
                        dadosGerais = dadosGeraisList,
                        historico = historicoList,
                        errorMessage = null
                    )
                }
            } catch (e: Exception) {
                android.util.Log.e("ClientesViewModel", "Erro ao carregar cadastro", e)
                _uiState.update {
                    it.copy(
                        isCadastroLoading = false,
                        errorMessage = "Não foi possível carregar o cadastro do cliente."
                    )
                }
            }
        }
    }

    /**
     * Corresponds to Python loop_historico(tree2, codusu, codigo)
     */
    fun recarregarHistorico(config: ConnectionConfig, codusu: String, codigoCliente: String) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isCadastroLoading = true,
                    loadingMessage = "Atualizando histórico...",
                    errorMessage = null
                )
            }
            try {
                // Command: /sge/aplecli.exe {codusu}{codigo}
                val cmd = "/sge/aplecli.exe $codusu$codigoCliente"
                sshRepository.executeCommand(config, cmd)

                // Read: /sge/app/{codusu}/cliente.his
                val hisPath = "/sge/app/$codusu/cliente.his"
                val hisContent = sshRepository.readRemoteFileLatin1(config, hisPath)
                val historicoList = ParserUtils.parseClienteHis(hisContent.lines())

                _uiState.update {
                    it.copy(
                        isCadastroLoading = false,
                        historico = historicoList,
                        errorMessage = null
                    )
                }
            } catch (e: Exception) {
                android.util.Log.e("ClientesViewModel", "Erro ao recarregar historico", e)
                _uiState.update {
                    it.copy(
                        isCadastroLoading = false,
                        errorMessage = "Não foi possível carregar o histórico."
                    )
                }
            }
        }
    }

    /**
     * Corresponds to Python salvar_arquivo in inclui_historico
     * Command: /sge/apinhis.exe {codusu}{codigo}{texto}
     */
    fun incluirHistorico(
        config: ConnectionConfig,
        codusu: String,
        codigoCliente: String,
        textoBruto: String,
        onSuccess: () -> Unit
    ) {
        val normalizado = ParserUtils.normalizeHistorico(textoBruto)
        if (normalizado.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "O texto do histórico não pode ficar em branco.") }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSavingHistorico = true,
                    loadingMessage = "Gravando histórico...",
                    errorMessage = null
                )
            }
            try {
                val cmd = "/sge/apinhis.exe $codusu$codigoCliente$normalizado"
                sshRepository.executeCommand(config, cmd)

                _uiState.update {
                    it.copy(
                        isSavingHistorico = false,
                        successMessage = "Histórico gravado com sucesso!"
                    )
                }
                recarregarHistorico(config, codusu, codigoCliente)
                onSuccess()
            } catch (e: Exception) {
                android.util.Log.e("ClientesViewModel", "Erro ao gravar historico", e)
                _uiState.update {
                    it.copy(
                        isSavingHistorico = false,
                        errorMessage = "Não foi possível gravar o histórico."
                    )
                }
            }
        }
    }

    /**
     * Corresponds to Python Excluir_historico
     * Command: /sge/apexhis.exe {codusu}{codigo}{chave_hist}
     */
    fun excluirHistorico(
        config: ConnectionConfig,
        codusu: String,
        codigoCliente: String,
        itemHistorico: HistoricoItem
    ) {
        val chave = itemHistorico.chave
        if (chave.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Chave do histórico não encontrada.") }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isCadastroLoading = true,
                    loadingMessage = "Excluindo histórico...",
                    errorMessage = null
                )
            }
            try {
                val cmd = "/sge/apexhis.exe $codusu$codigoCliente$chave"
                sshRepository.executeCommand(config, cmd)

                _uiState.update {
                    it.copy(successMessage = "Histórico excluído com sucesso!")
                }
                recarregarHistorico(config, codusu, codigoCliente)
            } catch (e: Exception) {
                android.util.Log.e("ClientesViewModel", "Erro ao excluir historico", e)
                _uiState.update {
                    it.copy(
                        isCadastroLoading = false,
                        errorMessage = "Não foi possível excluir o histórico."
                    )
                }
            }
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(errorMessage = null, successMessage = null) }
    }
}
