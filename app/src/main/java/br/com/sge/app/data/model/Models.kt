package br.com.sge.app.data.model

data class ConnectionConfig(
    val host: String,
    val port: Int,
    val user: String,
    val pass: String
)

sealed class ConfigResult {
    data class Success(val config: ConnectionConfig) : ConfigResult()
    data class FileNotFound(val expectedPath: String) : ConfigResult()
    data class InvalidFormat(val message: String) : ConfigResult()
    object PermissionRequired : ConfigResult()
}

data class ClienteItem(
    val nome: String,
    val codigo: String
)

data class HistoricoItem(
    val data: String,
    val hora: String,
    val descricao: String,
    val chave: String
)

data class AdvogadoItem(
    val nome: String,
    val codigo: String
)

data class RemoteFileItem(
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val fullPath: String
)
