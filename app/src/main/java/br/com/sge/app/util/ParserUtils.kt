package br.com.sge.app.util

import br.com.sge.app.data.model.AdvogadoItem
import br.com.sge.app.data.model.ClienteItem
import br.com.sge.app.data.model.ConnectionConfig
import br.com.sge.app.data.model.HistoricoItem
import java.text.SimpleDateFormat
import java.util.Locale

object ParserUtils {

    const val MAX_HISTORICO_CHARS = 1440
    const val MAX_LINHA_CHARS = 80

    /**
     * Parses the content of conexao.cfg.
     * Expects exactly 4 non-empty lines:
     * line 1 = IP or hostname
     * line 2 = SSH port
     * line 3 = SSH user
     * line 4 = SSH password
     */
    fun parseConnectionConfig(content: String): ConnectionConfig {
        val lines = content.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (lines.size < 4) {
            throw IllegalArgumentException("Arquivo de conexão incompleto. Esperadas 4 linhas (IP, Porta, Usuário, Senha), encontradas: ${lines.size}.")
        }

        val host = lines[0]
        val portString = lines[1]
        val user = lines[2]
        val pass = lines[3]

        if (host.isBlank()) {
            throw IllegalArgumentException("IP/Hostname não informado na linha 1 do arquivo de conexão.")
        }

        val port = portString.toIntOrNull()
            ?: throw IllegalArgumentException("Porta SSH inválida na linha 2: '$portString'. Deve ser um número inteiro.")

        if (port !in 1..65535) {
            throw IllegalArgumentException("Porta SSH fora do intervalo válido (1-65535): $port.")
        }

        if (user.isBlank()) {
            throw IllegalArgumentException("Usuário SSH não informado na linha 3 do arquivo de conexão.")
        }

        if (pass.isBlank()) {
            throw IllegalArgumentException("Senha SSH não informada na linha 4 do arquivo de conexão.")
        }

        return ConnectionConfig(host = host, port = port, user = user, pass = pass)
    }

    /**
     * Formats user code (codusu):
     * Must be numeric, max 3 digits.
     * Empty: "Informe código."
     * Less than 1: "Código inválido."
     * Returns formatted code with zfill(3) -> 1 -> 001, 25 -> 025, 123 -> 123.
     */
    fun formatCodUsu(raw: String): Result<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Informe código."))
        }
        val number = trimmed.toIntOrNull()
            ?: return Result.failure(IllegalArgumentException("Informe código."))

        if (number < 1) {
            return Result.failure(IllegalArgumentException("Código inválido."))
        }

        if (trimmed.length > 3) {
            return Result.failure(IllegalArgumentException("Código inválido. Máximo de 3 dígitos."))
        }

        // Equivalent to Python zfill(3)
        val formatted = String.format(Locale.US, "%03d", number)
        return Result.success(formatted)
    }

    /**
     * Parses lines from cliente.sel:
     * Format: Nome|Código (using split('|', 1) - max 2 parts).
     * If no pipe, first column is the line, second is empty.
     */
    fun parseClienteSel(lines: List<String>): List<ClienteItem> {
        val result = mutableListOf<ClienteItem>()
        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            if (line.contains("|")) {
                val parts = line.split("|", limit = 2)
                val nome = parts[0].trim()
                val codigo = if (parts.size > 1) parts[1].trim() else ""
                result.add(ClienteItem(nome = nome, codigo = codigo))
            } else {
                result.add(ClienteItem(nome = line, codigo = ""))
            }
        }
        return result
    }

    /**
     * Parses lines from cliente.cad:
     * Format: Cabeçalho|Informação (using split('|', 1)).
     */
    fun parseClienteCad(lines: List<String>): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()
        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            if (line.contains("|")) {
                val parts = line.split("|", limit = 2)
                val cabecalho = parts[0].trim()
                val informacao = if (parts.size > 1) parts[1].trim() else ""
                result.add(Pair(cabecalho, informacao))
            } else {
                result.add(Pair(line, ""))
            }
        }
        return result
    }

    /**
     * Parses lines from cliente.his:
     * Format: Data|hora|Descrição|chave_hist (using split('|', 3) - max 4 parts).
     */
    fun parseClienteHis(lines: List<String>): List<HistoricoItem> {
        val result = mutableListOf<HistoricoItem>()
        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            if (line.contains("|")) {
                val parts = line.split("|", limit = 4)
                val data = parts.getOrNull(0)?.trim().orEmpty()
                val hora = parts.getOrNull(1)?.trim().orEmpty()
                val desc = parts.getOrNull(2)?.trim().orEmpty()
                val chave = parts.getOrNull(3)?.trim().orEmpty()
                result.add(HistoricoItem(data = data, hora = hora, descricao = desc, chave = chave))
            } else {
                result.add(HistoricoItem(data = line, hora = "", descricao = "", chave = ""))
            }
        }
        return result
    }

    /**
     * Parses lines from agenda.sel:
     * Format: Nome|Código (using split('|', 1)).
     */
    fun parseAgendaSel(lines: List<String>): List<AdvogadoItem> {
        val result = mutableListOf<AdvogadoItem>()
        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            if (line.contains("|")) {
                val parts = line.split("|", limit = 2)
                val nome = parts[0].trim()
                val codigo = if (parts.size > 1) parts[1].trim() else ""
                result.add(AdvogadoItem(nome = nome, codigo = codigo))
            } else {
                result.add(AdvogadoItem(nome = line, codigo = ""))
            }
        }
        return result
    }

    /**
     * Normalizes history text according to Python logic:
     * textob = text.strip()
     * texto = " ".join(textob.split())
     */
    fun normalizeHistorico(text: String): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ""
        return trimmed.split("\\s+".toRegex()).joinToString(" ")
    }

    /**
     * Builds DIG remote initial directory:
     * nome.replace(" ", "_")
     * int(codigo):06d
     * /c:/sge/dig/{nome}_{codigo:06d}
     */
    fun formatDigDir(nome: String, codigo: String): String {
        val nomeFormatado = nome.replace(" ", "_")
        val codNum = codigo.trim().toIntOrNull() ?: 0
        val codFormatado = String.format(Locale.US, "%06d", codNum)
        return "/c:/sge/dig/${nomeFormatado}_$codFormatado"
    }

    /**
     * Formats file size in B, KB, MB, GB matching Python:
     * for unidade in ['B', 'KB', 'MB', 'GB']:
     *     if bytes_size < 1024:
     *         return f"{bytes_size:.2f} {unidade}"
     *     bytes_size /= 1024
     */
    fun formatFileSize(bytes: Long): String {
        var size = bytes.toDouble()
        val units = arrayOf("B", "KB", "MB", "GB")
        for (unit in units) {
            if (size < 1024.0 || unit == "GB") {
                return String.format(Locale.US, "%.2f %s", size, unit)
            }
            size /= 1024.0
        }
        return String.format(Locale.US, "%.2f GB", size)
    }

    /**
     * Converts date from dd/MM/yyyy to yyyyMMdd
     */
    fun convertDateFormat(displayDate: String): String {
        val parser = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
        parser.isLenient = false
        val formatter = SimpleDateFormat("yyyyMMdd", Locale.US)
        val date = parser.parse(displayDate.trim())
            ?: throw IllegalArgumentException("Data inválida: $displayDate")
        return formatter.format(date)
    }

    /**
     * Formats millis or year/month/day to dd/MM/yyyy
     */
    fun formatDateForDisplay(year: Int, month: Int, dayOfMonth: Int): String {
        return String.format(Locale.US, "%02d/%02d/%04d", dayOfMonth, month, year)
    }
}
