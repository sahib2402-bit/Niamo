package com.niamo.nmanager.network

import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.share.DiskShare
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import com.niamo.nmanager.database.NetworkProfileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.apache.commons.net.ftp.FTP
import org.apache.commons.net.ftp.FTPClient
import org.apache.commons.net.ftp.FTPSClient
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.URLDecoder
import java.util.EnumSet
import java.util.concurrent.TimeUnit

data class RemoteEntry(
    val name: String,
    val fullPath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val modifiedMillis: Long
)

object NetworkClientEngine {

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    suspend fun testConnection(profile: NetworkProfileEntity): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val entries = listDirectory(profile, profile.remoteBasePath.ifBlank { "/" }).getOrThrow()
            "Connected to ${profile.protocol} (${profile.host}:${profile.port}) — ${entries.size} item(s)"
        }
    }

    suspend fun listDirectory(profile: NetworkProfileEntity, remotePath: String): Result<List<RemoteEntry>> =
        withContext(Dispatchers.IO) {
            runCatching {
                when (profile.protocol.uppercase()) {
                    "FTP", "FTPS" -> listFtp(profile, remotePath)
                    "SFTP" -> listSftp(profile, remotePath)
                    "SMB" -> listSmb(profile, remotePath)
                    "WEBDAV" -> listWebDav(profile, remotePath)
                    else -> throw IllegalArgumentException("Unsupported protocol: ${profile.protocol}")
                }.sortedWith(compareByDescending<RemoteEntry> { it.isDirectory }.thenBy { it.name.lowercase() })
            }
        }

    suspend fun downloadFile(
        profile: NetworkProfileEntity,
        remotePath: String,
        localDest: File
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            localDest.parentFile?.mkdirs()
            when (profile.protocol.uppercase()) {
                "FTP", "FTPS" -> {
                    withFtp(profile) { ftp ->
                        FileOutputStream(localDest).use { fos ->
                            if (!ftp.retrieveFile(remotePath, fos)) {
                                throw IllegalStateException("FTP download failed: ${ftp.replyString}")
                            }
                        }
                    }
                }
                "SFTP" -> {
                    withSftp(profile) { sftp ->
                        FileOutputStream(localDest).use { fos ->
                            sftp.get(remotePath, fos)
                        }
                    }
                }
                "SMB" -> {
                    withSmbShare(profile) { share ->
                        val smbPath = remotePath.trimStart('/').replace('/', '\\')
                        val f = share.openFile(
                            smbPath,
                            EnumSet.of(AccessMask.GENERIC_READ),
                            null,
                            SMB2ShareAccess.ALL,
                            SMB2CreateDisposition.FILE_OPEN,
                            null
                        )
                        f.use { remoteFile ->
                            remoteFile.inputStream.use { input ->
                                FileOutputStream(localDest).use { output -> input.copyTo(output) }
                            }
                        }
                    }
                }
                "WEBDAV" -> {
                    val url = buildWebDavUrl(profile, remotePath)
                    val reqBuilder = Request.Builder().url(url).get()
                    if (profile.username.isNotBlank()) {
                        reqBuilder.header("Authorization", Credentials.basic(profile.username, profile.secret))
                    }
                    httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                        if (!resp.isSuccessful) throw IllegalStateException("WebDAV HTTP ${resp.code}")
                        resp.body?.byteStream()?.use { input ->
                            FileOutputStream(localDest).use { output -> input.copyTo(output) }
                        }
                    }
                }
                else -> throw IllegalArgumentException("Unsupported protocol: ${profile.protocol}")
            }
            localDest
        }
    }

    suspend fun uploadFile(
        profile: NetworkProfileEntity,
        localSource: File,
        remoteDir: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanDir = remoteDir.trimEnd('/')
            val remoteFile = "$cleanDir/${localSource.name}"
            when (profile.protocol.uppercase()) {
                "FTP", "FTPS" -> {
                    withFtp(profile) { ftp ->
                        FileInputStream(localSource).use { fis ->
                            if (!ftp.storeFile(remoteFile, fis)) {
                                throw IllegalStateException("FTP upload failed: ${ftp.replyString}")
                            }
                        }
                    }
                }
                "SFTP" -> {
                    withSftp(profile) { sftp ->
                        FileInputStream(localSource).use { fis ->
                            sftp.put(fis, remoteFile)
                        }
                    }
                }
                "SMB" -> {
                    withSmbShare(profile) { share ->
                        val smbPath = remoteFile.trimStart('/').replace('/', '\\')
                        val f = share.openFile(
                            smbPath,
                            EnumSet.of(AccessMask.GENERIC_WRITE),
                            EnumSet.of(FileAttributes.FILE_ATTRIBUTE_NORMAL),
                            SMB2ShareAccess.ALL,
                            SMB2CreateDisposition.FILE_OVERWRITE_IF,
                            null
                        )
                        f.use { target ->
                            target.outputStream.use { out ->
                                FileInputStream(localSource).use { it.copyTo(out) }
                            }
                        }
                    }
                }
                "WEBDAV" -> {
                    val url = buildWebDavUrl(profile, remoteFile)
                    val reqBuilder = Request.Builder()
                        .url(url)
                        .put(localSource.asRequestBody("application/octet-stream".toMediaTypeOrNull()))
                    if (profile.username.isNotBlank()) {
                        reqBuilder.header("Authorization", Credentials.basic(profile.username, profile.secret))
                    }
                    httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                        if (!resp.isSuccessful) throw IllegalStateException("WebDAV PUT HTTP ${resp.code}")
                    }
                }
                else -> throw IllegalArgumentException("Unsupported protocol")
            }
            Unit
        }
    }

    suspend fun deleteRemote(
        profile: NetworkProfileEntity,
        remotePath: String,
        isDirectory: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            when (profile.protocol.uppercase()) {
                "FTP", "FTPS" -> withFtp(profile) { ftp ->
                    val ok = if (isDirectory) ftp.removeDirectory(remotePath) else ftp.deleteFile(remotePath)
                    if (!ok) throw IllegalStateException("FTP delete failed: ${ftp.replyString}")
                }
                "SFTP" -> withSftp(profile) { sftp ->
                    if (isDirectory) sftp.rmdir(remotePath) else sftp.rm(remotePath)
                }
                "SMB" -> withSmbShare(profile) { share ->
                    val smbPath = remotePath.trimStart('/').replace('/', '\\')
                    if (isDirectory) share.rmdir(smbPath, true) else share.rm(smbPath)
                }
                "WEBDAV" -> {
                    val url = buildWebDavUrl(profile, remotePath)
                    val reqBuilder = Request.Builder().url(url).delete()
                    if (profile.username.isNotBlank()) {
                        reqBuilder.header("Authorization", Credentials.basic(profile.username, profile.secret))
                    }
                    httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                        if (!resp.isSuccessful) throw IllegalStateException("WebDAV DELETE HTTP ${resp.code}")
                    }
                }
            }
        }
    }

    private fun listFtp(profile: NetworkProfileEntity, remotePath: String): List<RemoteEntry> {
        return withFtp(profile) { ftp ->
            val path = remotePath.ifBlank { "/" }
            val files = ftp.listFiles(path)
            files.filter { it.name != "." && it.name != ".." }.map { f ->
                val full = if (path == "/") "/${f.name}" else "${path.trimEnd('/')}/${f.name}"
                RemoteEntry(f.name, full, f.isDirectory, f.size, f.timestamp?.timeInMillis ?: 0L)
            }
        }
    }

    private fun <T> withFtp(profile: NetworkProfileEntity, block: (FTPClient) -> T): T {
        val ftp = if (profile.protocol.equals("FTPS", ignoreCase = true)) FTPSClient() else FTPClient()
        ftp.connectTimeout = 15_000
        ftp.connect(profile.host, profile.port)
        if (!ftp.login(profile.username.ifBlank { "anonymous" }, profile.secret)) {
            ftp.disconnect()
            throw IllegalStateException("FTP login rejected")
        }
        ftp.enterLocalPassiveMode()
        ftp.setFileType(FTP.BINARY_FILE_TYPE)
        return try {
            block(ftp)
        } finally {
            runCatching {
                ftp.logout()
                ftp.disconnect()
            }
        }
    }

    private fun listSftp(profile: NetworkProfileEntity, remotePath: String): List<RemoteEntry> {
        return withSftp(profile) { sftp ->
            val path = remotePath.ifBlank { "." }
            @Suppress("UNCHECKED_CAST")
            val entries = sftp.ls(path) as VectorLikeList<ChannelSftp.LsEntry>
            entries.filter { it.filename != "." && it.filename != ".." }.map { e ->
                val full = if (path == "/") "/${e.filename}" else "${path.trimEnd('/')}/${e.filename}"
                RemoteEntry(
                    name = e.filename,
                    fullPath = full,
                    isDirectory = e.attrs.isDir,
                    sizeBytes = e.attrs.size,
                    modifiedMillis = e.attrs.mTime * 1000L
                )
            }
        }
    }

    private fun <T> withSftp(profile: NetworkProfileEntity, block: (ChannelSftp) -> T): T {
        val jsch = JSch()
        val session = jsch.getSession(profile.username, profile.host, profile.port)
        session.setPassword(profile.secret)
        session.setConfig("StrictHostKeyChecking", "no")
        session.connect(15_000)
        val channel = session.openChannel("sftp") as ChannelSftp
        channel.connect(15_000)
        return try {
            block(channel)
        } finally {
            runCatching { channel.disconnect() }
            runCatching { session.disconnect() }
        }
    }

    private fun listSmb(profile: NetworkProfileEntity, remotePath: String): List<RemoteEntry> {
        return withSmbShare(profile) { share ->
            val clean = remotePath.trim('/').replace('/', '\\')
            share.list(clean).filter { it.fileName != "." && it.fileName != ".." }.map { info ->
                val isDir = (info.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value) != 0L
                val rel = if (clean.isEmpty()) "/${info.fileName}" else "/${clean.replace('\\', '/')}/${info.fileName}"
                RemoteEntry(
                    name = info.fileName,
                    fullPath = rel,
                    isDirectory = isDir,
                    sizeBytes = info.endOfFile,
                    modifiedMillis = info.lastWriteTime.toEpochMillis()
                )
            }
        }
    }

    private fun <T> withSmbShare(profile: NetworkProfileEntity, block: (DiskShare) -> T): T {
        val shareName = profile.smbShare.ifBlank {
            throw IllegalArgumentException("SMB Share name is required")
        }
        val client = SMBClient()
        client.connect(profile.host, profile.port).use { conn ->
            val auth = AuthenticationContext(profile.username, profile.secret.toCharArray(), "")
            val session = conn.authenticate(auth)
            val share = session.connectShare(shareName) as DiskShare
            return share.use { block(it) }
        }
    }

    private fun listWebDav(profile: NetworkProfileEntity, remotePath: String): List<RemoteEntry> {
        val url = buildWebDavUrl(profile, remotePath)
        val propfindXml = """<?xml version="1.0" encoding="utf-8"?><D:propfind xmlns:D="DAV:"><D:prop><D:displayname/><D:getcontentlength/><D:resourcetype/></D:prop></D:propfind>"""
        val reqBuilder = Request.Builder()
            .url(url)
            .method("PROPFIND", propfindXml.toRequestBody("application/xml".toMediaTypeOrNull()))
            .header("Depth", "1")
        if (profile.username.isNotBlank()) {
            reqBuilder.header("Authorization", Credentials.basic(profile.username, profile.secret))
        }
        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 207) {
                throw IllegalStateException("WebDAV PROPFIND HTTP ${resp.code}")
            }
            val xml = resp.body?.string() ?: ""
            return parseWebDavMultiStatus(xml, remotePath)
        }
    }

    private fun parseWebDavMultiStatus(xml: String, basePath: String): List<RemoteEntry> {
        val normalizedBase = basePath.trimEnd('/')
        val responses = Regex("""<[^>]*response[^>]*>(.*?)</[^>]*response>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(xml)
        val items = mutableListOf<RemoteEntry>()
        for (match in responses) {
            val block = match.groupValues[1]
            val href = Regex("""<[^>]*href[^>]*>(.*?)</[^>]*href>""").find(block)?.groupValues?.get(1)?.trim() ?: continue
            val decodedHref = URLDecoder.decode(href, "UTF-8").trimEnd('/')
            if (decodedHref.isEmpty() || decodedHref == normalizedBase) continue
            val name = decodedHref.substringAfterLast('/')
            if (name.isEmpty()) continue
            val isDir = block.contains("collection", ignoreCase = true)
            val len = Regex("""<[^>]*getcontentlength[^>]*>(\d+)</[^>]*getcontentlength>""")
                .find(block)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
            items += RemoteEntry(name, decodedHref, isDir, len, 0L)
        }
        return items
    }

    private fun buildWebDavUrl(profile: NetworkProfileEntity, remotePath: String): String {
        val scheme = if (profile.useHttps) "https" else "http"
        val cleanPath = if (remotePath.startsWith("/")) remotePath else "/$remotePath"
        return "$scheme://${profile.host}:${profile.port}$cleanPath"
    }
}

private typealias VectorLikeList<T> = java.util.Vector<T>
