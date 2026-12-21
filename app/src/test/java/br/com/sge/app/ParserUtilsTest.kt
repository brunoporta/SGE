package br.com.sge.app

import br.com.sge.app.util.ParserUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ParserUtilsTest {

    // 1. parsing de conexao.cfg
    @Test
    fun testParseConnectionConfig_Valid() {
        val configContent = """
            192.168.1.100
            2222
            usuario_ssh
            senha_secreta
        """.trimIndent()

        val config = ParserUtils.parseConnectionConfig(configContent)
        assertEquals("192.168.1.100", config.host)
        assertEquals(2222, config.port)
        assertEquals("usuario_ssh", config.user)
        assertEquals("senha_secreta", config.pass)
    }

    // 2. validação das quatro linhas
    @Test
    fun testParseConnectionConfig_IncompleteLines() {
        val incompleteContent = """
            192.168.1.100
            22
            usuario_ssh
        """.trimIndent()

        val ex = assertThrows(IllegalArgumentException::class.java) {
            ParserUtils.parseConnectionConfig(incompleteContent)
        }
        assertTrue(ex.message!!.contains("Arquivo de conexão incompleto"))
    }

    // 3. conversão da porta
    @Test
    fun testParseConnectionConfig_InvalidPort() {
        val invalidPortContent = """
            192.168.1.100
            abc
            usuario_ssh
            senha
        """.trimIndent()

        val ex = assertThrows(IllegalArgumentException::class.java) {
            ParserUtils.parseConnectionConfig(invalidPortContent)
        }
        assertTrue(ex.message!!.contains("Porta SSH inválida"))
    }

    @Test
    fun testParseConnectionConfig_PortOutOfRange() {
        val outOfRangeContent = """
            192.168.1.100
            70000
            usuario_ssh
            senha
        """.trimIndent()

        val ex = assertThrows(IllegalArgumentException::class.java) {
            ParserUtils.parseConnectionConfig(outOfRangeContent)
        }
        assertTrue(ex.message!!.contains("fora do intervalo válido"))
    }

    // 4. código do usuário com três dígitos (zfill 3, validações)
    @Test
    fun testFormatCodUsu_Validations() {
        // Empty check
        val resEmpty = ParserUtils.formatCodUsu("")
        assertTrue(resEmpty.isFailure)
        assertEquals("Informe código.", resEmpty.exceptionOrNull()?.message)

        // Less than 1 check
        val resZero = ParserUtils.formatCodUsu("0")
        assertTrue(resZero.isFailure)
        assertEquals("Código inválido.", resZero.exceptionOrNull()?.message)

        // 1 digit -> 3 digits
        val res1 = ParserUtils.formatCodUsu("1")
        assertTrue(res1.isSuccess)
        assertEquals("001", res1.getOrNull())

        // 2 digits -> 3 digits
        val res25 = ParserUtils.formatCodUsu("25")
        assertTrue(res25.isSuccess)
        assertEquals("025", res25.getOrNull())

        // 3 digits
        val res123 = ParserUtils.formatCodUsu("123")
        assertTrue(res123.isSuccess)
        assertEquals("123", res123.getOrNull())

        // Max 3 digits check
        val resOver = ParserUtils.formatCodUsu("1234")
        assertTrue(resOver.isFailure)
    }

    // 5. parsing cliente.sel (split on pipe limit 2, empty lines ignored)
    @Test
    fun testParseClienteSel() {
        val lines = listOf(
            "",
            "João da Silva|000101",
            "Maria de Souza|000102",
            "Cliente Sem Pipe",
            "   "
        )
        val result = ParserUtils.parseClienteSel(lines)
        assertEquals(3, result.size)
        assertEquals("João da Silva", result[0].nome)
        assertEquals("000101", result[0].codigo)
        assertEquals("Maria de Souza", result[1].nome)
        assertEquals("000102", result[1].codigo)
        assertEquals("Cliente Sem Pipe", result[2].nome)
        assertEquals("", result[2].codigo)
    }

    // 6. parsing cliente.cad (split on pipe limit 2)
    @Test
    fun testParseClienteCad() {
        val lines = listOf(
            "Nome|Carlos Alberto",
            "CPF/CNPJ|123.456.789-00",
            "Cidade|São Paulo",
            "Observações|Contrato renovado em 2026|com sucesso"
        )
        val result = ParserUtils.parseClienteCad(lines)
        assertEquals(4, result.size)
        assertEquals("Nome" to "Carlos Alberto", result[0])
        assertEquals("CPF/CNPJ" to "123.456.789-00", result[1])
        // Notice split limit=2 preserves remaining pipes in the value
        assertEquals("Observações" to "Contrato renovado em 2026|com sucesso", result[3])
    }

    // 7. parsing cliente.his (split on pipe limit 4)
    // 8. preservação do quarto campo do histórico (chave)
    @Test
    fun testParseClienteHis_AndPreserveChave() {
        val lines = listOf(
            "26/09/2026|14:30|Reunião inicial com o cliente sobre o caso|CHAVE123456",
            "20/09/2026|09:15|Petição protocolada na 2ª Vara Cível|CHAVE987654"
        )
        val result = ParserUtils.parseClienteHis(lines)
        assertEquals(2, result.size)

        assertEquals("26/09/2026", result[0].data)
        assertEquals("14:30", result[0].hora)
        assertEquals("Reunião inicial com o cliente sobre o caso", result[0].descricao)
        assertEquals("CHAVE123456", result[0].chave)

        assertEquals("CHAVE987654", result[1].chave)
    }

    // 9. limite de 1440 caracteres
    @Test
    fun testHistoricoMaxLimitConstant() {
        assertEquals(1440, ParserUtils.MAX_HISTORICO_CHARS)
        val longString = "A".repeat(1500)
        assertTrue(longString.length > ParserUtils.MAX_HISTORICO_CHARS)
    }

    // 10. normalização do histórico (" ".join(textob.split()))
    @Test
    fun testNormalizeHistorico() {
        val rawText = "   Primeira linha   do   histórico  \n\n  com quebras  e    espaços   "
        val normalized = ParserUtils.normalizeHistorico(rawText)
        assertEquals("Primeira linha do histórico com quebras e espaços", normalized)

        val emptyText = "     \n   "
        assertEquals("", ParserUtils.normalizeHistorico(emptyText))
    }

    // 11. nome DIG substituindo espaços por _
    // 12. código DIG com seis dígitos (%06d)
    @Test
    fun testFormatDigDir() {
        val dir = ParserUtils.formatDigDir("Bruno Porta", "123")
        assertEquals("/c:/sge/dig/Bruno_Porta_000123", dir)

        val dirSingle = ParserUtils.formatDigDir("Acme Corporation Ltda", "1")
        assertEquals("/c:/sge/dig/Acme_Corporation_Ltda_000001", dirSingle)
    }

    // 13. conversão dd/MM/yyyy → yyyyMMdd
    @Test
    fun testConvertDateFormat() {
        val formatted = ParserUtils.convertDateFormat("26/09/2026")
        assertEquals("20260926", formatted)

        val formatted2 = ParserUtils.convertDateFormat("01/01/2025")
        assertEquals("20250101", formatted2)
    }

    // 14. formatação B/KB/MB/GB
    @Test
    fun testFormatFileSize() {
        assertEquals("500.00 B", ParserUtils.formatFileSize(500))
        assertEquals("1.50 KB", ParserUtils.formatFileSize(1536))
        assertEquals("2.00 MB", ParserUtils.formatFileSize(2 * 1024 * 1024))
        assertEquals("1.25 GB", ParserUtils.formatFileSize((1.25 * 1024 * 1024 * 1024).toLong()))
    }

    // 15. Verificação dos construtores de ViewModel para AndroidViewModelFactory e ViewModelProvider
    @Test
    fun testViewModelConstructorsExistForReflection() {
        val authConstructor = br.com.sge.app.ui.viewmodel.AuthViewModel::class.java
            .getConstructor(android.app.Application::class.java)
        assertNotNull(authConstructor)

        val clientesConstructor = br.com.sge.app.ui.viewmodel.ClientesViewModel::class.java
            .getConstructor()
        assertNotNull(clientesConstructor)

        val digConstructor = br.com.sge.app.ui.viewmodel.DigViewModel::class.java
            .getConstructor()
        assertNotNull(digConstructor)

        val agendaConstructor = br.com.sge.app.ui.viewmodel.AgendaViewModel::class.java
            .getConstructor()
        assertNotNull(agendaConstructor)
    }
}
