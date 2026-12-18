package com.niamo.nmanager.utilities

import com.niamo.nmanager.filesystem.FileManagerRepository
import com.niamo.nmanager.filesystem.HashAndCryptoUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class TerminalLine(
    val text: String,
    val isCommand: Boolean = false,
    val isError: Boolean = false
)

object TerminalEngine {

    suspend fun executeCommand(
        rawCommand: String,
        currentDir: File
    ): Pair<File, List<TerminalLine>> = withContext(Dispatchers.IO) {
        val cmd = rawCommand.trim()
        if (cmd.isEmpty()) return@withContext currentDir to emptyList()
        val parts = splitArgs(cmd)
        val verb = parts.firstOrNull() ?: return@withContext currentDir to emptyList()

        when (verb) {
            "help" -> currentDir to listOf(
                TerminalLine("Built-in N Manager Commands: pwd, cd <dir>, ls [-l], cat <file>, stat <file>, sha256 <file>, mkdir <dir>, touch <file>, clear"),
                TerminalLine("Standard non-privileged shell commands also execute directly inside the working directory.")
            )

            "pwd" -> currentDir to listOf(TerminalLine(currentDir.absolutePath))

            "cd" -> {
                val targetArg = parts.getOrNull(1)
                if (targetArg.isNullOrBlank()) {
                    currentDir to listOf(TerminalLine(currentDir.absolutePath))
                } else {
                    val candidate = if (targetArg.startsWith("/")) File(targetArg) else File(currentDir, targetArg)
                    val resolved = runCatching { candidate.canonicalFile }.getOrDefault(candidate)
                    if (resolved.exists() && resolved.isDirectory && resolved.canRead()) {
                        resolved to listOf(TerminalLine("-> ${resolved.absolutePath}"))
                    } else {
                        currentDir to listOf(TerminalLine("cd: cannot access '$targetArg'", isError = true))
                    }
                }
            }

            "ls" -> {
                val files = currentDir.listFiles()?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
                if (files == null) {
                    currentDir to listOf(TerminalLine("ls: permission denied", isError = true))
                } else {
                    val detailed = parts.contains("-l") || parts.contains("-la")
                    val lines = files.map { f ->
                        if (detailed) {
                            val kind = if (f.isDirectory) "d" else "-"
                            val r = if (f.canRead()) "r" else "-"
                            val w = if (f.canWrite()) "w" else "-"
                            val size = if (f.isDirectory) "<DIR>" else FileManagerRepository.formatSize(f.length())
                            TerminalLine("$kind$r$w  ${size.padStart(10)}  ${f.name}")
                        } else {
                            TerminalLine(if (f.isDirectory) "${f.name}/" else f.name)
                        }
                    }
                    currentDir to lines.ifEmpty { listOf(TerminalLine("(empty directory)")) }
                }
            }

            "cat" -> {
                val target = parts.getOrNull(1) ?: return@withContext currentDir to listOf(TerminalLine("usage: cat <file>", isError = true))
                val file = if (target.startsWith("/")) File(target) else File(currentDir, target)
                if (!file.exists() || !file.isFile || !file.canRead()) {
                    currentDir to listOf(TerminalLine("cat: cannot read '$target'", isError = true))
                } else if (file.length() > 512 * 1024) {
                    currentDir to listOf(TerminalLine("cat: file exceeds 512 KB terminal preview limit. Open in Text/Hex Editor.", isError = true))
                } else {
                    currentDir to file.readLines().map { TerminalLine(it) }
                }
            }

            "sha256" -> {
                val target = parts.getOrNull(1) ?: return@withContext currentDir to listOf(TerminalLine("usage: sha256 <file>", isError = true))
                val file = if (target.startsWith("/")) File(target) else File(currentDir, target)
                if (!file.exists() || !file.isFile) {
                    currentDir to listOf(TerminalLine("sha256: file not found", isError = true))
                } else {
                    val sums = HashAndCryptoUtils.computeChecksums(file)
                    currentDir to listOf(TerminalLine("${sums.sha256}  ${file.name}"))
                }
            }

            "mkdir" -> {
                val target = parts.getOrNull(1) ?: return@withContext currentDir to listOf(TerminalLine("usage: mkdir <name>", isError = true))
                val dir = File(currentDir, target)
                if (dir.mkdirs()) currentDir to listOf(TerminalLine("Created ${dir.absolutePath}"))
                else currentDir to listOf(TerminalLine("mkdir: failed", isError = true))
            }

            "touch" -> {
                val target = parts.getOrNull(1) ?: return@withContext currentDir to listOf(TerminalLine("usage: touch <name>", isError = true))
                val f = File(currentDir, target)
                if (runCatching { f.createNewFile() }.getOrDefault(false)) {
                    currentDir to listOf(TerminalLine("Created ${f.name}"))
                } else {
                    currentDir to listOf(TerminalLine("touch: failed or exists", isError = true))
                }
            }

            else -> {
                // Execute safe user-space shell command (no automatic root elevation)
                runCatching {
                    val proc = ProcessBuilder("/system/bin/sh", "-c", cmd)
                        .directory(currentDir)
                        .redirectErrorStream(true)
                        .start()
                    val output = proc.inputStream.bufferedReader().readLines()
                    val code = proc.waitFor()
                    val lines = output.take(400).map { TerminalLine(it, isError = code != 0) }
                    currentDir to if (lines.isEmpty() && code != 0) listOf(TerminalLine("Exit code $code", isError = true)) else lines
                }.getOrElse { err ->
                    currentDir to listOf(TerminalLine("Error: ${err.message}", isError = true))
                }
            }
        }
    }

    private fun splitArgs(input: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        for (c in input) {
            when {
                c == '"' -> inQuotes = !inQuotes
                c.isWhitespace() && !inQuotes -> {
                    if (cur.isNotEmpty()) {
                        out += cur.toString()
                        cur.clear()
                    }
                }
                else -> cur.append(c)
            }
        }
        if (cur.isNotEmpty()) out += cur.toString()
        return out
    }
}
