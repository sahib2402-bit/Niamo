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

    suspend fun loadFromApkOrDex(
        file: File,
        selectedDexNames: List<String> = emptyList()
    ): Result<LoadedDexContainer> = withContext(Dispatchers.IO) {
        runCatching {
            val loaded = linkedMapOf<String, DexFile>()
            val headerMap = mutableMapOf<String, Triple<Long, String, String>>() // size, version, checksum
            val filterSet = selectedDexNames.toSet()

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
                    val allDexEntries = zip.entries().asSequence()
                        .filter { !it.isDirectory && it.name.endsWith(".dex") && !it.name.contains('/') }
                        .sortedBy { it.name }
                        .toList()
                    val dexEntries = if (filterSet.isEmpty()) {
                        allDexEntries
                    } else {
                        allDexEntries.filter { it.name in filterSet }.ifEmpty { allDexEntries }
                    }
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

    suspend fun replaceStringInProjectDex(
        container: LoadedDexContainer,
        projectUnpackedDir: File,
        findText: String,
        replaceText: String,
        matchCase: Boolean = true,
        exactOnly: Boolean = true,
        maxClasses: Int = 25
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            require(findText.isNotEmpty()) { "Search string cannot be empty." }
            val escapedFind = DexEditorTreeBuilder.escapeSmaliString(findText)
            val escapedReplace = DexEditorTreeBuilder.escapeSmaliString(replaceText)
            var patchedCount = 0
            val matchedClasses = mutableListOf<Pair<String, String>>()

            for ((dexName, dex) in container.dexFiles) {
                for (cls in dex.classes) {
                    val hasHit = cls.methods.any { m ->
                        m.implementation?.instructions?.any { insn ->
                            insn is ReferenceInstruction &&
                                (insn.reference as? StringReference)?.string?.let { str ->
                                    if (exactOnly) str.equals(findText, ignoreCase = !matchCase)
                                    else str.contains(findText, ignoreCase = !matchCase)
                                } == true
                        } == true
                    }
                    if (hasHit) {
                        matchedClasses += dexName to cls.type
                        if (matchedClasses.size >= maxClasses) break
                    }
                }
                if (matchedClasses.size >= maxClasses) break
            }

            if (matchedClasses.isEmpty()) return@runCatching 0

            for ((dexName, descriptor) in matchedClasses) {
                val origSmali = disassembleClassToSmali(container, dexName, descriptor).getOrThrow()
                val updatedSmali = if (exactOnly) {
                    origSmali.replace("\"$escapedFind\"", "\"$escapedReplace\"")
                } else {
                    if (matchCase) origSmali.replace(escapedFind, escapedReplace)
                    else origSmali.replace(Regex(Regex.escape(escapedFind), RegexOption.IGNORE_CASE), Regex.escapeReplacement(escapedReplace))
                }
                if (updatedSmali != origSmali) {
                    assembleSmaliIntoProjectDex(projectUnpackedDir, dexName, descriptor, updatedSmali).getOrThrow()
                    patchedCount++
                }
            }
            patchedCount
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

    suspend fun searchAdvanced(
        container: LoadedDexContainer,
        options: DexSearchOptions,
        limit: Int = 250
    ): List<DexSearchHit> = withContext(Dispatchers.IO) {
        val query = options.query
        if (query.isBlank()) return@withContext emptyList()
        val hits = mutableListOf<DexSearchHit>()
        val targetInt = if (options.type == DexSearchType.INTEGER) {
            val trimmed = query.trim()
            val cleaned = trimmed.removePrefix("0x").removePrefix("0X").removePrefix("#")
            if (options.isHex || trimmed.startsWith("0x", ignoreCase = true)) {
                cleaned.toLongOrNull(16)
            } else {
                trimmed.toLongOrNull(10)
            }
        } else null

        outer@ for ((dexName, dex) in container.dexFiles) {
            for (cls in dex.classes) {
                val readable = descriptorToReadable(cls.type)
                if (!DexEditorTreeBuilder.matchesPathFilter(readable, options.path, options.excludeList, options.searchSubdirectories)) {
                    continue
                }
                val simple = readable.substringAfterLast('.', readable)

                when (options.type) {
                    DexSearchType.CLASS_NAME -> {
                        if (DexEditorTreeBuilder.matchesQuery(readable, query, options.matchCase, options.regex, options.exactlyMatch) ||
                            DexEditorTreeBuilder.matchesQuery(simple, query, options.matchCase, options.regex, options.exactlyMatch)
                        ) {
                            hits += DexSearchHit(dexName, cls.type, readable, simple, "Class $readable")
                        }
                    }
                    DexSearchType.FIELD_NAME -> {
                        for (f in cls.fields) {
                            if (DexEditorTreeBuilder.matchesQuery(f.name, query, options.matchCase, options.regex, options.exactlyMatch)) {
                                hits += DexSearchHit(dexName, cls.type, readable, simple, "Field ${f.name}: ${descriptorToReadable(f.type)}")
                                if (hits.size >= limit) break@outer
                            }
                        }
                    }
                    DexSearchType.METHOD_NAME -> {
                        for (m in cls.methods) {
                            if (DexEditorTreeBuilder.matchesQuery(m.name, query, options.matchCase, options.regex, options.exactlyMatch)) {
                                hits += DexSearchHit(dexName, cls.type, readable, simple, "Method ${m.name}(): ${descriptorToReadable(m.returnType)}")
                                if (hits.size >= limit) break@outer
                            }
                        }
                    }
                    DexSearchType.STRING -> {
                        for (m in cls.methods) {
                            val impl = m.implementation ?: continue
                            for (insn in impl.instructions) {
                                if (insn is ReferenceInstruction) {
                                    val sr = insn.reference as? StringReference ?: continue
                                    if (DexEditorTreeBuilder.matchesQuery(sr.string, query, options.matchCase, options.regex, options.exactlyMatch)) {
                                        hits += DexSearchHit(dexName, cls.type, readable, simple, "${m.name}(): \"${sr.string.take(80)}\"")
                                        if (hits.size >= limit) break@outer
                                    }
                                }
                            }
                        }
                    }
                    DexSearchType.INTEGER -> {
                        if (targetInt != null) {
                            for (m in cls.methods) {
                                val impl = m.implementation ?: continue
                                for (insn in impl.instructions) {
                                    if (insn is com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction &&
                                        insn.narrowLiteral.toLong() == targetInt
                                    ) {
                                        hits += DexSearchHit(dexName, cls.type, readable, simple, "${m.name}(): const ${insn.narrowLiteral} (0x${Integer.toHexString(insn.narrowLiteral)})")
                                        if (hits.size >= limit) break@outer
                                    } else if (insn is com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction &&
                                        insn.wideLiteral == targetInt
                                    ) {
                                        hits += DexSearchHit(dexName, cls.type, readable, simple, "${m.name}(): const-wide ${insn.wideLiteral}")
                                        if (hits.size >= limit) break@outer
                                    }
                                }
                            }
                        }
                    }
                    DexSearchType.SMALI -> {
                        val headerHit = DexEditorTreeBuilder.matchesQuery(cls.type, query, options.matchCase, options.regex, options.exactlyMatch)
                        if (headerHit) {
                            hits += DexSearchHit(dexName, cls.type, readable, simple, ".class ${cls.type}")
                        } else {
                            methodLoop@ for (m in cls.methods) {
                                if (DexEditorTreeBuilder.matchesQuery(m.name, query, options.matchCase, options.regex, options.exactlyMatch)) {
                                    hits += DexSearchHit(dexName, cls.type, readable, simple, ".method ${m.name}")
                                    if (hits.size >= limit) break@outer
                                    continue
                                }
                                val impl = m.implementation ?: continue
                                for (insn in impl.instructions) {
                                    val opText = insn.opcode.name
                                    val refText = if (insn is ReferenceInstruction) {
                                        when (val ref = insn.reference) {
                                            is StringReference -> "\"${ref.string}\""
                                            is MethodReference -> "${ref.definingClass}->${ref.name}"
                                            is FieldReference -> "${ref.definingClass}->${ref.name}"
                                            is TypeReference -> ref.type
                                            else -> ref.toString()
                                        }
                                    } else ""
                                    val line = if (refText.isNotEmpty()) "$opText $refText" else opText
                                    if (DexEditorTreeBuilder.matchesQuery(line, query, options.matchCase, options.regex, options.exactlyMatch)) {
                                        hits += DexSearchHit(dexName, cls.type, readable, simple, "${m.name}: ${line.take(90)}")
                                        if (hits.size >= limit) break@outer
                                        break@methodLoop
                                    }
                                }
                            }
                        }
                    }
                }
                if (hits.size >= limit) break@outer
            }
        }
        hits
    }

    suspend fun loadStringPool(
        container: LoadedDexContainer,
        filter: DexFilterOptions,
        offset: Int = 0,
        limit: Int = 200
    ): Pair<List<String>, Int> = withContext(Dispatchers.IO) {
        val page = mutableListOf<String>()
        val seen = HashSet<String>()
        var totalMatched = 0
        for ((_, dex) in container.dexFiles) {
            if (dex is DexBackedDexFile) {
                for (s in dex.stringSection) {
                    if (!seen.add(s)) continue
                    if (filter.query.isNotEmpty() &&
                        !DexEditorTreeBuilder.matchesQuery(s, filter.query, filter.matchCase, filter.regex, filter.exactlyMatch)
                    ) continue
                    if (totalMatched >= offset && page.size < limit) {
                        page += s
                    }
                    totalMatched++
                }
            }
        }
        page to totalMatched
    }

    fun buildSmaliToJavaSummary(
        cls: DexClassInfo,
        methods: List<DexMethodItem>,
        fields: List<DexFieldItem>
    ): String = buildString {
        appendLine("// Decompiled structural summary (not full Java source recovery)")
        appendLine("// DEX: ${cls.dexName}")
        if (cls.packageName.isNotEmpty()) {
            appendLine("package ${cls.packageName};")
            appendLine()
        }
        val ifaces = if (cls.interfaces.isNotEmpty()) " implements ${cls.interfaces.joinToString(", ")}" else ""
        appendLine("class ${cls.simpleName} extends ${cls.superclass}$ifaces {")
        if (fields.isNotEmpty()) {
            appendLine()
            fields.forEach { f ->
                appendLine("    ${f.type} ${f.name};")
            }
        }
        if (methods.isNotEmpty()) {
            appendLine()
            methods.forEach { m ->
                val params = m.parameters.mapIndexed { i, t -> "$t p$i" }.joinToString(", ")
                appendLine("    ${m.returnType} ${m.name}($params) { /* ${m.instructionCount} Dalvik instructions */ }")
            }
        }
        appendLine("}")
    }

    fun lookupOpcodeReference(query: String): String {
        val table = linkedMapOf(
            "const-string" to "Loads a reference to a string literal from the DEX string pool into register vAA.",
            "const/4" to "Loads a signed 4-bit integer constant (-8..7) into register vA.",
            "const/16" to "Loads a signed 16-bit integer constant into register vAA.",
            "invoke-virtual" to "Calls a non-private, non-static instance method using virtual dispatch.",
            "invoke-direct" to "Calls a constructor (<init>), private method, or direct instance method.",
            "invoke-static" to "Calls a static method without a receiver object.",
            "invoke-interface" to "Calls a method declared in an interface.",
            "return-void" to "Returns from a void method.",
            "return-object" to "Returns an object reference stored in register vAA.",
            "if-eqz" to "Branches to target label if register vAA equals 0 / null.",
            "if-nez" to "Branches to target label if register vAA is not 0 / non-null.",
            "iget-object" to "Reads an object instance field into register vA.",
            "iput-object" to "Writes register vA into an object instance field.",
            "sget-object" to "Reads a static object field into register vAA.",
            "sput-object" to "Writes register vAA into a static object field.",
            "new-instance" to "Allocates a new uninitialized instance of the specified class.",
            "check-cast" to "Throws ClassCastException if the object in vAA cannot be cast to type."
        )
        val trimmed = query.trim().lowercase()
        val matches = if (trimmed.isEmpty()) table.entries.toList()
        else table.entries.filter { it.key.contains(trimmed) || it.value.lowercase().contains(trimmed) }
        return if (matches.isEmpty()) {
            "No built-in note found for \"$query\". Try invoke-virtual, const-string, if-eqz, or return-void."
        } else {
            matches.joinToString("\n\n") { (op, desc) -> "$op\n  $desc" }
        }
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
