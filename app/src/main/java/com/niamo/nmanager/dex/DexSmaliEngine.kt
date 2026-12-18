package com.niamo.nmanager.dex

import com.android.tools.smali.baksmali.Adaptors.ClassDefinition
import com.android.tools.smali.baksmali.BaksmaliOptions
import com.android.tools.smali.baksmali.formatter.BaksmaliWriter
import com.android.tools.smali.dexlib2.DexFileFactory
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.DexFile
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.immutable.ImmutableDexFile
import com.android.tools.smali.dexlib2.writer.pool.DexPool
import com.android.tools.smali.smali.Smali
import com.android.tools.smali.smali.SmaliOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.StringWriter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipFile

data class DexSummary(
    val dexName: String,
    val apiLevel: Int,
    val classCount: Int,
    val methodCount: Int,
    val fieldCount: Int,
    val stringCount: Int,
    val fileSizeBytes: Long = 0L,
    val dexVersion: String = "035",
    val checksumHex: String = "—"
)

data class DexPackageGroup(
    val packageName: String,
    val classCount: Int,
    val methodCount: Int
)

data class DexClassInfo(
    val dexName: String,
    val descriptor: String,
    val readableName: String,
    val packageName: String,
    val simpleName: String,
    val superclass: String,
    val interfaces: List<String>,
    val accessFlags: Int,
    val methodCount: Int,
    val fieldCount: Int
)

data class DexMethodItem(
    val classDescriptor: String,
    val name: String,
    val returnType: String,
    val parameters: List<String>,
    val accessFlags: Int,
    val instructionCount: Int
)

data class DexFieldItem(
    val classDescriptor: String,
    val name: String,
    val type: String,
    val accessFlags: Int
)

data class DexReferenceHit(
    val dexName: String,
    val callerClass: String,
    val callerMethod: String,
    val targetDescription: String
)

data class LoadedDexContainer(
    val sourceFile: File,
    val summaries: List<DexSummary>,
    val dexFiles: Map<String, DexFile>
)

object DexSmaliEngine {

    suspend fun loadFromApkOrDex(file: File): Result<LoadedDexContainer> = withContext(Dispatchers.IO) {
        runCatching {
            val loaded = linkedMapOf<String, DexFile>()
            val headerMap = mutableMapOf<String, Triple<Long, String, String>>() // size, version, checksum

            if (file.extension.equals("dex", ignoreCase = true)) {
                val headerBytes = file.inputStream().use { inp ->
                    val b = ByteArray(16)
                    val n = inp.read(b)
                    if (n > 0) b.copyOf(n) else ByteArray(0)
                }
                headerMap[file.name] = parseDexHeaderMeta(file.length(), headerBytes)
                val dex = DexFileFactory.loadDexFile(file, Opcodes.getDefault())
                loaded[file.name] = dex
            } else {
                ZipFile(file).use { zip ->
                    val dexEntries = zip.entries().asSequence()
                        .filter { !it.isDirectory && it.name.endsWith(".dex") && !it.name.contains('/') }
                        .sortedBy { it.name }
                        .toList()
                    if (dexEntries.isEmpty()) {
                        throw IllegalStateException("No .dex files found inside ${file.name}")
                    }
                    for (entry in dexEntries) {
                        zip.getInputStream(entry).use { raw ->
                            val bis = BufferedInputStream(raw)
                            bis.mark(32)
                            val hdr = ByteArray(16)
                            val n = bis.read(hdr)
                            bis.reset()
                            val size = entry.size.takeIf { it >= 0 } ?: 0L
                            headerMap[entry.name] = parseDexHeaderMeta(size, if (n > 0) hdr.copyOf(n) else ByteArray(0))
                            val dex = DexBackedDexFile.fromInputStream(Opcodes.getDefault(), bis)
                            loaded[entry.name] = dex
                        }
                    }
                }
            }

            val summaries = loaded.map { (name, dex) ->
                val classes = dex.classes
                val methods = classes.sumOf { it.methods.count() }
                val fields = classes.sumOf { it.fields.count() }
                val stringCount = if (dex is DexBackedDexFile) dex.stringSection.size else 0
                val meta = headerMap[name] ?: Triple(0L, "035", "—")
                DexSummary(
                    dexName = name,
                    apiLevel = dex.opcodes.api,
                    classCount = classes.size,
                    methodCount = methods,
                    fieldCount = fields,
                    stringCount = stringCount,
                    fileSizeBytes = meta.first,
                    dexVersion = meta.second,
                    checksumHex = meta.third
                )
            }
            LoadedDexContainer(file, summaries, loaded)
        }
    }

    private fun parseDexHeaderMeta(sizeBytes: Long, header: ByteArray): Triple<Long, String, String> {
        val version = if (header.size >= 8 && header[0] == 'd'.code.toByte() && header[1] == 'e'.code.toByte() && header[2] == 'x'.code.toByte()) {
            String(header, 4, 3, Charsets.US_ASCII)
        } else "—"
        val checksumHex = if (header.size >= 12) {
            val adler = ByteBuffer.wrap(header, 8, 4).order(ByteOrder.LITTLE_ENDIAN).int
            "0x${Integer.toHexString(adler).uppercase().padStart(8, '0')}"
        } else "—"
        return Triple(sizeBytes, version, checksumHex)
    }

    fun listPackages(classes: List<DexClassInfo>): List<DexPackageGroup> {
        return classes.groupBy { it.packageName.ifBlank { "(default)" } }
            .map { (pkg, list) ->
                DexPackageGroup(
                    packageName = pkg,
                    classCount = list.size,
                    methodCount = list.sumOf { it.methodCount }
                )
            }
            .sortedBy { it.packageName }
    }

    fun listClasses(container: LoadedDexContainer, dexFilter: String? = null): List<DexClassInfo> {
        val result = mutableListOf<DexClassInfo>()
        container.dexFiles.forEach { (dexName, dex) ->
            if (dexFilter != null && dexName != dexFilter) return@forEach
            dex.classes.forEach { cls ->
                val readable = descriptorToReadable(cls.type)
                val pkg = readable.substringBeforeLast('.', "")
                val simple = readable.substringAfterLast('.', readable)
                result += DexClassInfo(
                    dexName = dexName,
                    descriptor = cls.type,
                    readableName = readable,
                    packageName = pkg,
                    simpleName = simple,
                    superclass = cls.superclass?.let { descriptorToReadable(it) } ?: "None",
                    interfaces = cls.interfaces.map { descriptorToReadable(it) },
                    accessFlags = cls.accessFlags,
                    methodCount = cls.methods.count(),
                    fieldCount = cls.fields.count()
                )
            }
        }
        return result.sortedBy { it.readableName }
    }

    fun getMethodsAndFields(
        container: LoadedDexContainer,
        dexName: String,
        classDescriptor: String
    ): Pair<List<DexMethodItem>, List<DexFieldItem>> {
        val cls = findClassDef(container, dexName, classDescriptor) ?: return emptyList<DexMethodItem>() to emptyList()
        val methods = cls.methods.map { m ->
            DexMethodItem(
                classDescriptor = classDescriptor,
                name = m.name,
                returnType = descriptorToReadable(m.returnType),
                parameters = m.parameterTypes.map { descriptorToReadable(it.toString()) },
                accessFlags = m.accessFlags,
                instructionCount = m.implementation?.instructions?.count() ?: 0
            )
        }
        val fields = cls.fields.map { f ->
            DexFieldItem(
                classDescriptor = classDescriptor,
                name = f.name,
                type = descriptorToReadable(f.type),
                accessFlags = f.accessFlags
            )
        }
        return methods to fields
    }

    suspend fun disassembleClassToSmali(
        container: LoadedDexContainer,
        dexName: String,
        classDescriptor: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cls = findClassDef(container, dexName, classDescriptor)
                ?: throw IllegalArgumentException("Class $classDescriptor not found in $dexName")
            val options = BaksmaliOptions().apply {
                parameterRegisters = true
                localsDirective = true
                sequentialLabels = true
                debugInfo = true
            }
            val sw = StringWriter()
            val writer = BaksmaliWriter(sw)
            ClassDefinition(options, cls).writeTo(writer)
            writer.flush()
            sw.toString()
        }
    }

    suspend fun assembleSmaliIntoProjectDex(
        projectUnpackedDir: File,
        dexName: String,
        originalClassDescriptor: String,
        editedSmali: String
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val targetDexFile = File(projectUnpackedDir, dexName)
            if (!targetDexFile.exists()) {
                throw IllegalStateException("Target DEX file missing in project: ${targetDexFile.name}")
            }

            // Preserve original DEX backup before first patch
            val backupDex = File(projectUnpackedDir.parentFile, "$dexName.orig")
            if (!backupDex.exists()) {
                targetDexFile.copyTo(backupDex, overwrite = false)
            }

            val existingDex = DexFileFactory.loadDexFile(targetDexFile, Opcodes.getDefault())
            val workDir = kotlin.io.path.createTempDirectory("nmanager_smali_asm").toFile()
            try {
                val smaliFile = File(workDir, "EditedClass.smali").apply { writeText(editedSmali) }
                val compiledSingleDex = File(workDir, "compiled_patch.dex")
                val opts = SmaliOptions().apply {
                    outputDexFile = compiledSingleDex.absolutePath
                    apiLevel = existingDex.opcodes.api
                    jobs = 1
                    verboseErrors = true
                }
                val ok = Smali.assemble(opts, listOf(smaliFile.absolutePath))
                if (!ok || !compiledSingleDex.exists()) {
                    throw IllegalArgumentException("Smali assembly failed. Verify Smali syntax and register directives.")
                }

                val patchDex = DexFileFactory.loadDexFile(compiledSingleDex, existingDex.opcodes)
                val patchedClasses = patchDex.classes
                if (patchedClasses.isEmpty()) {
                    throw IllegalStateException("Assembled Smali produced no classes")
                }

                val replacedDescriptors = patchedClasses.map { it.type }.toSet() + originalClassDescriptor
                val mergedClasses = existingDex.classes
                    .filter { it.type !in replacedDescriptors }
                    .toMutableList()
                mergedClasses.addAll(patchedClasses)

                val outTempDex = File(workDir, "merged_${targetDexFile.name}")
                val mergedDexFile = ImmutableDexFile(existingDex.opcodes, mergedClasses)
                DexPool.writeTo(outTempDex.absolutePath, mergedDexFile)

                outTempDex.copyTo(targetDexFile, overwrite = true)
                "Patched ${patchedClasses.joinToString { it.type }} into $dexName (${targetDexFile.length()} bytes)"
            } finally {
                workDir.deleteRecursively()
            }
        }
    }

    suspend fun searchStrings(
        container: LoadedDexContainer,
        query: String,
        limit: Int = 200
    ): List<String> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val lower = query.lowercase()
        val out = linkedSetOf<String>()
        for ((_, dex) in container.dexFiles) {
            if (dex is DexBackedDexFile) {
                for (s in dex.stringSection) {
                    if (s.lowercase().contains(lower)) {
                        out += s
                        if (out.size >= limit) return@withContext out.toList()
                    }
                }
            }
        }
        out.toList()
    }

    suspend fun searchReferences(
        container: LoadedDexContainer,
        query: String,
        limit: Int = 150
    ): List<DexReferenceHit> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val lower = query.lowercase()
        val hits = mutableListOf<DexReferenceHit>()
        outer@ for ((dexName, dex) in container.dexFiles) {
            for (cls in dex.classes) {
                for (method in cls.methods) {
                    val impl = method.implementation ?: continue
                    for (insn in impl.instructions) {
                        if (insn is ReferenceInstruction) {
                            val refText = when (val ref = insn.reference) {
                                is MethodReference -> "${descriptorToReadable(ref.definingClass)}->${ref.name}()"
                                is FieldReference -> "${descriptorToReadable(ref.definingClass)}->${ref.name}:${descriptorToReadable(ref.type)}"
                                is TypeReference -> descriptorToReadable(ref.type)
                                is StringReference -> "\"${ref.string}\""
                                else -> ref.toString()
                            }
                            if (refText.lowercase().contains(lower)) {
                                hits += DexReferenceHit(
                                    dexName = dexName,
                                    callerClass = descriptorToReadable(cls.type),
                                    callerMethod = method.name,
                                    targetDescription = refText
                                )
                                if (hits.size >= limit) break@outer
                            }
                        }
                    }
                }
            }
        }
        hits
    }

    private fun findClassDef(container: LoadedDexContainer, dexName: String, descriptor: String): ClassDef? {
        return container.dexFiles[dexName]?.classes?.firstOrNull { it.type == descriptor }
    }

    fun descriptorToReadable(desc: String): String {
        if (desc.isEmpty()) return desc
        var arrayDims = 0
        var i = 0
        while (i < desc.length && desc[i] == '[') {
            arrayDims++
            i++
        }
        val base = when (desc.getOrNull(i)) {
            'V' -> "void"
            'Z' -> "boolean"
            'B' -> "byte"
            'S' -> "short"
            'C' -> "char"
            'I' -> "int"
            'J' -> "long"
            'F' -> "float"
            'D' -> "double"
            'L' -> desc.substring(i + 1).removeSuffix(";").replace('/', '.')
            else -> desc
        }
        return base + "[]".repeat(arrayDims)
    }
}
