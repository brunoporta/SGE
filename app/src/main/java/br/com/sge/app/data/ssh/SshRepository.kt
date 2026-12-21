package br.com.sge.app.data.ssh

import android.util.Log
import br.com.sge.app.data.model.ConnectionConfig
import br.com.sge.app.data.model.RemoteFileItem
import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchException
import com.jcraft.jsch.Session
import com.jcraft.jsch.SftpATTRS
import com.jcraft.jsch.SftpException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.Charset
import java.util.Vector

class SshRepository {

    private val tag = "SshRepository"
    private val latin1Charset: Charset = Charsets.ISO_8859_1

    private fun createSession(config: ConnectionConfig): Session {
        val jsch = JSch()
        val session = jsch.getSession(config.user, config.host, config.port)
        session.setPassword(config.pass)
        val sessionConfig = java.util.Properties()
        sessionConfig["StrictHostKeyChecking"] = "no"
        sessionConfig["PreferredAuthentications"] = "password,keyboard-interactive"
        session.setConfig(sessionConfig)

        // Supports PAM / keyboard-interactive prompts
        val userInfo = object : com.jcraft.jsch.UserInfo, com.jcraft.jsch.UIKeyboardInteractive {
            override fun getPassphrase(): String? = null
            override fun getPassword(): String = config.pass
            override fun promptPassword(message: String?): Boolean = true
            override fun promptPassphrase(message: String?): Boolean = false
            override fun promptYesNo(message: String?): Boolean = true
            override fun showMessage(message: String?) {}
            override fun promptKeyboardInteractive(
                destination: String?,
                name: String?,
                instruction: String?,
                prompt: Array<out String>?,
                echo: BooleanArray?
            ): Array<String> {
                return Array(prompt?.size ?: 1) { config.pass }
            }
        }
        session.userInfo = userInfo

        session.timeout = 15000
        session.connect(15000)
        return session
    }

    /**
     * Executes a remote command and strictly waits for recv_exit_status()
     * matching the Python behaviour before proceeding.
     */
    suspend fun executeCommand(config: ConnectionConfig, command: String): CommandResult =
        withContext(Dispatchers.IO) {
            var session: Session? = null
            var channel: ChannelExec? = null
            try {
                Log.d(tag, "Executing command: $command on ${config.host}")
                session = createSession(config)
                channel = session.openChannel("exec") as ChannelExec
                channel.setCommand(command)

                val errStream = ByteArrayOutputStream()
                val outStream = ByteArrayOutputStream()
                channel.setErrStream(errStream)
                channel.setOutputStream(outStream)

                channel.connect(10000)

                // Wait until the channel is closed (equivalent to stdout.channel.recv_exit_status())
                val startWait = System.currentTimeMillis()
                val timeoutMs = 60000L
                while (!channel.isClosed) {
                    if (System.currentTimeMillis() - startWait > timeoutMs) {
                        throw Exception("Tempo limite esgotado (60s) aguardando o comando remoto: $command")
                    }
                    delay(50)
                }

                val exitStatus = channel.exitStatus
                val stdoutText = outStream.toString(latin1Charset.name())
                val stderrText = errStream.toString(latin1Charset.name())
                Log.d(tag, "Command finished. Exit status: $exitStatus")

                CommandResult(
                    exitStatus = exitStatus,
                    output = stdoutText,
                    error = stderrText
                )
            } catch (e: Exception) {
                Log.e(tag, "Error executing command: $command", e)
                throw mapException(e)
            } finally {
                try {
                    channel?.disconnect()
                } catch (_: Exception) {}
                try {
                    session?.disconnect()
                } catch (_: Exception) {}
            }
        }

    /**
     * Reads a remote text file using Latin-1 / ISO-8859-1 charset.
     */
    suspend fun readRemoteFileLatin1(config: ConnectionConfig, remotePath: String): String =
        withContext(Dispatchers.IO) {
            var session: Session? = null
            var sftp: ChannelSftp? = null
            try {
                Log.d(tag, "Reading remote file (Latin-1): $remotePath")
                session = createSession(config)
                sftp = session.openChannel("sftp") as ChannelSftp
                sftp.connect(10000)

                val inputStream = sftp.get(remotePath)
                val text = inputStream.bufferedReader(latin1Charset).use { it.readText() }
                text
            } catch (e: Exception) {
                Log.e(tag, "Error reading remote file: $remotePath", e)
                throw mapException(e)
            } finally {
                try {
                    sftp?.disconnect()
                } catch (_: Exception) {}
                try {
                    session?.disconnect()
                } catch (_: Exception) {}
            }
        }

    /**
     * Reads and removes a remote file in a single SFTP session (matches ler_usuario in Python).
     */
    suspend fun readAndRemoveRemoteFileLatin1(config: ConnectionConfig, remotePath: String): String =
        withContext(Dispatchers.IO) {
            var session: Session? = null
            var sftp: ChannelSftp? = null
            try {
                Log.d(tag, "Reading and removing remote file: $remotePath")
                session = createSession(config)
                sftp = session.openChannel("sftp") as ChannelSftp
                sftp.connect(10000)

                val inputStream = sftp.get(remotePath)
                val text = inputStream.bufferedReader(latin1Charset).use { it.readText() }

                try {
                    sftp.rm(remotePath)
                    Log.d(tag, "Removed remote file: $remotePath")
                } catch (rmEx: Exception) {
                    Log.w(tag, "Failed to remove remote file $remotePath: ${rmEx.message}")
                }

                text
            } catch (e: Exception) {
                Log.e(tag, "Error reading and removing remote file: $remotePath", e)
                throw mapException(e)
            } finally {
                try {
                    sftp?.disconnect()
                } catch (_: Exception) {}
                try {
                    session?.disconnect()
                } catch (_: Exception) {}
            }
        }

    /**
     * Reads two remote files in a single SFTP session (used for cliente.cad and cliente.his).
     */
    suspend fun readTwoRemoteFilesLatin1(
        config: ConnectionConfig,
        path1: String,
        path2: String
    ): Pair<String, String> = withContext(Dispatchers.IO) {
        var session: Session? = null
        var sftp: ChannelSftp? = null
        try {
            session = createSession(config)
            sftp = session.openChannel("sftp") as ChannelSftp
            sftp.connect(10000)

            var content1 = ""
            var content2 = ""

            try {
                val is1 = sftp.get(path1)
                content1 = is1.bufferedReader(latin1Charset).use { it.readText() }
            } catch (e: Exception) {
                Log.w(tag, "Error reading path1: $path1: ${e.message}")
            }

            try {
                val is2 = sftp.get(path2)
                content2 = is2.bufferedReader(latin1Charset).use { it.readText() }
            } catch (e: Exception) {
                Log.w(tag, "Error reading path2: $path2: ${e.message}")
            }

            Pair(content1, content2)
        } catch (e: Exception) {
            Log.e(tag, "Error reading files $path1, $path2", e)
            throw mapException(e)
        } finally {
            try {
                sftp?.disconnect()
            } catch (_: Exception) {}
            try {
                session?.disconnect()
            } catch (_: Exception) {}
        }
    }

    /**
     * Executes command and then reads remote file with Latin-1, ensuring exit status is waited on.
     */
    suspend fun executeAndWaitThenReadFile(
        config: ConnectionConfig,
        command: String,
        remotePath: String
    ): String {
        executeCommand(config, command)
        return readRemoteFileLatin1(config, remotePath)
    }

    /**
     * Removes a remote file via SFTP.
     */
    suspend fun removeRemoteFile(config: ConnectionConfig, remotePath: String): Unit =
        withContext(Dispatchers.IO) {
            var session: Session? = null
            var sftp: ChannelSftp? = null
            try {
                Log.d(tag, "Removing remote file: $remotePath")
                session = createSession(config)
                sftp = session.openChannel("sftp") as ChannelSftp
                sftp.connect(10000)
                sftp.rm(remotePath)
            } catch (e: Exception) {
                Log.w(tag, "Could not remove remote file: $remotePath, reason: ${e.message}")
            } finally {
                try {
                    sftp?.disconnect()
                } catch (_: Exception) {}
                try {
                    session?.disconnect()
                } catch (_: Exception) {}
            }
        }

    /**
     * Lists directories and files in remote path for DIG file explorer.
     * Folders first, files second, both sorted alphabetically.
     */
    suspend fun listRemoteDirectory(
        config: ConnectionConfig,
        remotePath: String
    ): DirectoryListResult = withContext(Dispatchers.IO) {
        var session: Session? = null
        var sftp: ChannelSftp? = null
        try {
            Log.d(tag, "Listing remote directory: $remotePath")
            session = createSession(config)
            sftp = session.openChannel("sftp") as ChannelSftp
            sftp.connect(10000)

            // Attempt to cd into requested directory
            var currentPath = remotePath
            try {
                sftp.cd(remotePath)
                currentPath = sftp.pwd()
            } catch (e: Exception) {
                Log.w(tag, "cd to $remotePath failed, using pwd: ${e.message}")
                currentPath = try { sftp.pwd() } catch (_: Exception) { "/" }
            }

            @Suppress("UNCHECKED_CAST")
            val rawEntries = sftp.ls(currentPath) as Vector<ChannelSftp.LsEntry>

            val folders = mutableListOf<RemoteFileItem>()
            val files = mutableListOf<RemoteFileItem>()

            for (entry in rawEntries) {
                val filename = entry.filename
                if (filename == "." || filename == "..") continue

                val attrs: SftpATTRS = entry.attrs
                val isDir = attrs.isDir
                val size = attrs.size
                val itemPath = if (currentPath.endsWith("/")) {
                    "$currentPath$filename"
                } else {
                    "$currentPath/$filename"
                }

                val item = RemoteFileItem(
                    name = filename,
                    isDirectory = isDir,
                    size = size,
                    fullPath = itemPath
                )

                if (isDir) {
                    folders.add(item)
                } else {
                    files.add(item)
                }
            }

            folders.sortBy { it.name.lowercase() }
            files.sortBy { it.name.lowercase() }

            val combined = mutableListOf<RemoteFileItem>()
            combined.addAll(folders)
            combined.addAll(files)

            DirectoryListResult(
                resolvedPath = currentPath,
                items = combined
            )
        } catch (e: Exception) {
            Log.e(tag, "Error listing remote directory: $remotePath", e)
            throw mapException(e)
        } finally {
            try {
                sftp?.disconnect()
            } catch (_: Exception) {}
            try {
                session?.disconnect()
            } catch (_: Exception) {}
        }
    }

    /**
     * Uploads an input stream to remote path via SFTP.
     */
    suspend fun uploadFile(
        config: ConnectionConfig,
        inputStream: InputStream,
        remotePath: String
    ): Unit = withContext(Dispatchers.IO) {
        var session: Session? = null
        var sftp: ChannelSftp? = null
        try {
            Log.d(tag, "Uploading to remote path: $remotePath")
            session = createSession(config)
            sftp = session.openChannel("sftp") as ChannelSftp
            sftp.connect(10000)

            inputStream.use { stream ->
                sftp.put(stream, remotePath, ChannelSftp.OVERWRITE)
            }
            Log.d(tag, "Upload finished successfully")
        } catch (e: Exception) {
            Log.e(tag, "Error uploading to: $remotePath", e)
            throw mapException(e)
        } finally {
            try {
                sftp?.disconnect()
            } catch (_: Exception) {}
            try {
                session?.disconnect()
            } catch (_: Exception) {}
        }
    }

    /**
     * Downloads a remote file to an OutputStream via SFTP.
     */
    suspend fun downloadFile(
        config: ConnectionConfig,
        remotePath: String,
        outputStream: OutputStream
    ): Unit = withContext(Dispatchers.IO) {
        var session: Session? = null
        var sftp: ChannelSftp? = null
        try {
            Log.d(tag, "Downloading remote file: $remotePath")
            session = createSession(config)
            sftp = session.openChannel("sftp") as ChannelSftp
            sftp.connect(10000)

            outputStream.use { stream ->
                sftp.get(remotePath, stream)
            }
            Log.d(tag, "Download finished successfully")
        } catch (e: Exception) {
            Log.e(tag, "Error downloading from: $remotePath", e)
            throw mapException(e)
        } finally {
            try {
                sftp?.disconnect()
            } catch (_: Exception) {}
            try {
                session?.disconnect()
            } catch (_: Exception) {}
        }
    }

    /**
     * Downloads remote file directly to a local File (used for Agenda docx).
     */
    suspend fun downloadToFile(
        config: ConnectionConfig,
        remotePath: String,
        localFile: File
    ): Unit = withContext(Dispatchers.IO) {
        localFile.parentFile?.mkdirs()
        localFile.outputStream().use { os ->
            downloadFile(config, remotePath, os)
        }
    }

    /**
     * Uploads a local File to remote path, creating parent dir if needed (used for Agenda docx).
     */
    suspend fun uploadFromFile(
        config: ConnectionConfig,
        localFile: File,
        remoteDir: String,
        remotePath: String
    ): Unit = withContext(Dispatchers.IO) {
        var session: Session? = null
        var sftp: ChannelSftp? = null
        try {
            session = createSession(config)
            sftp = session.openChannel("sftp") as ChannelSftp
            sftp.connect(10000)

            // Ensure remote directory exists
            try {
                sftp.stat(remoteDir)
            } catch (e: SftpException) {
                try {
                    sftp.mkdir(remoteDir)
                } catch (mkdirEx: Exception) {
                    Log.w(tag, "mkdir $remoteDir: ${mkdirEx.message}")
                }
            }

            localFile.inputStream().use { stream ->
                sftp.put(stream, remotePath, ChannelSftp.OVERWRITE)
            }
            Log.d(tag, "Agenda upload successful: $remotePath")
        } catch (e: Exception) {
            Log.e(tag, "Error uploading file to: $remotePath", e)
            throw mapException(e)
        } finally {
            try {
                sftp?.disconnect()
            } catch (_: Exception) {}
            try {
                session?.disconnect()
            } catch (_: Exception) {}
        }
    }

    /**
     * Maps low-level exceptions into clear Portuguese error messages.
     */
    private fun mapException(e: Exception): Exception {
        val msg = when {
            e is JSchException && e.message?.contains("Auth fail", ignoreCase = true) == true ->
                "Falha na autenticação com o servidor."
            e is JSchException && e.message?.contains("timeout", ignoreCase = true) == true ->
                "Tempo de conexão esgotado. O servidor não respondeu."
            e is JSchException && e.message?.contains("Connection refused", ignoreCase = true) == true ->
                "Não foi possível conectar ao servidor."
            e is SftpException && e.id == ChannelSftp.SSH_FX_NO_SUCH_FILE ->
                "Arquivo não encontrado no servidor."
            e is SftpException && e.id == ChannelSftp.SSH_FX_PERMISSION_DENIED ->
                "Acesso não autorizado no servidor."
            e is java.net.UnknownHostException ->
                "Servidor não encontrado. Verifique os dados de conexão."
            e is java.net.ConnectException ->
                "Não foi possível conectar ao servidor. Verifique a rede."
            else -> "Erro de comunicação com o servidor."
        }
        return Exception(msg, e)
    }
}

data class CommandResult(
    val exitStatus: Int,
    val output: String,
    val error: String
)

data class DirectoryListResult(
    val resolvedPath: String,
    val items: List<RemoteFileItem>
)
