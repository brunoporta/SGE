package br.com.sge.app.data.config

import android.content.Context
import android.os.Build
import android.os.Environment
import br.com.sge.app.data.model.ConfigResult
import br.com.sge.app.data.model.ConnectionConfig
import br.com.sge.app.util.ParserUtils
import java.io.File
import java.nio.charset.StandardCharsets

object ConfigManager {

    const val RELATIVE_PATH = "sge/cnx/conexao.cfg"
    val BASE_STORAGE_DIR: File = Environment.getExternalStorageDirectory()
    val SGE_DIR = File(BASE_STORAGE_DIR, "sge")
    val CNX_DIR = File(SGE_DIR, "cnx")
    val CONFIG_FILE = File(CNX_DIR, "conexao.cfg")

    fun hasStoragePermission(context: Context? = null): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else if (context != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.READ_EXTERNAL_STORAGE
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    /**
     * Ensures directory /storage/emulated/0/sge/cnx/ exists.
     */
    fun ensureDirectories(): Boolean {
        return try {
            if (!CNX_DIR.exists()) {
                CNX_DIR.mkdirs()
            } else {
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Reads /storage/emulated/0/sge/cnx/conexao.cfg
     */
    fun loadConfig(context: Context? = null): ConfigResult {
        if (!hasStoragePermission(context)) {
            return ConfigResult.PermissionRequired
        }

        ensureDirectories()

        if (!CONFIG_FILE.exists()) {
            return ConfigResult.FileNotFound(
                expectedPath = "/sge/cnx/conexao.cfg"
            )
        }

        return try {
            val content = CONFIG_FILE.readText(StandardCharsets.UTF_8)
            val config = ParserUtils.parseConnectionConfig(content)
            ConfigResult.Success(config)
        } catch (e: IllegalArgumentException) {
            ConfigResult.InvalidFormat(e.message ?: "Formato de conexão inválido.")
        } catch (e: Exception) {
            ConfigResult.InvalidFormat("Falha ao ler o arquivo de conexão: ${e.localizedMessage}")
        }
    }

    /**
     * Helper to create a sample template file if user needs it or for testing
     */
    fun writeConfig(config: ConnectionConfig): Boolean {
        return try {
            ensureDirectories()
            val text = "${config.host}\n${config.port}\n${config.user}\n${config.pass}\n"
            CONFIG_FILE.writeText(text, StandardCharsets.UTF_8)
            true
        } catch (_: Exception) {
            false
        }
    }
}
