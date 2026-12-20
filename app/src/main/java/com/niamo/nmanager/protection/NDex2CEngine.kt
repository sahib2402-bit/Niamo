package com.niamo.nmanager.protection

import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.DexFileFactory
import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import java.io.File
import java.util.zip.ZipFile

data class Dex2cScaffoldFiles(
    val cmakeLists: String,
    val cppBridge: String,
    val kotlinBridge: String,
    val gradleNdkSnippet: String,
)

/**
 * N DEX2C module:
 * - Performs real dexlib2 bytecode eligibility analysis (never pretends arbitrary third-party
 *   DEX files can automatically become equivalent C++).
 * - Generates genuine CMake + C++17 + JNI bridge templates for the user's OWN source code
 *   targeting arm64-v8a & armeabi-v7a when compiled with Android NDK + LLVM Clang.
 * - Never packages empty or fake `.so` binaries!
 */
object NDex2CEngine {

    const val TOOLCHAIN_STATUS_MESSAGE =
        "Requires External Toolchain: Android NDK (LLVM Clang), CMake, and Gradle native build are required to compile C/C++ into real .so libraries."

    fun analyzeApkEligibility(apkFile: File, tempDir: File): Dex2cMethodEligibility {
        if (!apkFile.isFile) {
            return Dex2cMethodEligibility(0, 0, 0, 0, 0, 0, emptyList())
        }
        val extractDir = File(tempDir, "dex2c_scan_${System.currentTimeMillis()}").apply { mkdirs() }
        var total = 0
        var eligible = 0
        var frameworkOrReflection = 0
        var withTryCatch = 0
        var syncMethods = 0
        var alreadyNative = 0
        val samples = mutableListOf<String>()

        try {
            ZipFile(apkFile).use { zip ->
                zip.entries().asSequence()
                    .filter { !it.isDirectory && it.name.matches(Regex("""classes\d*\.dex""")) }
                    .forEach { entry ->
                        val out = File(extractDir, entry.name)
                        zip.getInputStream(entry).use { inp -> out.outputStream().use { inp.copyTo(it) } }
                        val dex = DexFileFactory.loadDexFile(out, Opcodes.getDefault())
                        for (cls in dex.classes) {
                            val pkg = cls.type.removePrefix("L").removeSuffix(";").replace('/', '.')
                            for (method in cls.methods) {
                                total++
                                val flags = method.accessFlags
                                if (AccessFlags.NATIVE.isSet(flags)) {
                                    alreadyNative++
                                    continue
                                }
                                if (AccessFlags.SYNCHRONIZED.isSet(flags)) {
                                    syncMethods++
                                    continue
                                }
                                val impl = method.implementation ?: continue
                                if (impl.tryBlocks.isNotEmpty()) {
                                    withTryCatch++
                                    continue
                                }
                                val paramsAllPrimitive = method.parameterTypes.all { isPrimitiveDescriptor(it.toString()) }
                                val retPrimitive = isPrimitiveDescriptor(method.returnType)
                                var usesFrameworkOrReflect = false
                                var instCount = 0
                                for (inst in impl.instructions) {
                                    instCount++
                                    val refInst = inst as? ReferenceInstruction ?: continue
                                    when (val ref = refInst.reference) {
                                        is MethodReference -> {
                                            val owner = ref.definingClass
                                            if (owner.startsWith("Landroid/") ||
                                                owner.startsWith("Landroidx/") ||
                                                owner.startsWith("Ljava/lang/reflect/")
                                            ) {
                                                usesFrameworkOrReflect = true
                                                break
                                            }
                                        }
                                        is StringReference -> {
                                            if (ref.string.contains("Class.forName")) {
                                                usesFrameworkOrReflect = true
                                                break
                                            }
                                        }
                                    }
                                }
                                if (usesFrameworkOrReflect) {
                                    frameworkOrReflection++
                                } else if (paramsAllPrimitive && retPrimitive && instCount in 3..64) {
                                    eligible++
                                    if (samples.size < 12 && !pkg.startsWith("kotlin.") && !pkg.startsWith("androidx.") && !pkg.startsWith("android.")) {
                                        samples.add("$pkg.${method.name}(${method.parameterTypes.joinToString(",")})${method.returnType}")
                                    }
                                }
                            }
                        }
                    }
            }
        } finally {
            extractDir.deleteRecursively()
        }

        return Dex2cMethodEligibility(
            totalMethods = total,
            eligibleCandidateMethods = eligible,
            reflectionOrFrameworkMethods = frameworkOrReflection,
            exceptionHandlerMethods = withTryCatch,
            synchronizedMethods = syncMethods,
            nativeAlreadyMethods = alreadyNative,
            sampleEligibleSignatures = samples,
        )
    }

    fun generateScaffold(packageName: String = "com.example.app"): Dex2cScaffoldFiles {
        val jniPkg = packageName.replace(".", "_")
        val cmake = """
            cmake_minimum_required(VERSION 3.22.1)
            project(n_dex2c_core LANGUAGES CXX)

            set(CMAKE_CXX_STANDARD 17)
            set(CMAKE_CXX_STANDARD_REQUIRED ON)

            add_library(n_dex2c_core SHARED
                n_dex2c_bridge.cpp
            )

            # Android 15+/16+ 16KB page-size alignment for ARM64
            target_link_options(n_dex2c_core PRIVATE "-Wl,-z,max-page-size=16384")
            target_compile_options(n_dex2c_core PRIVATE -O2 -fvisibility=hidden)

            find_library(log-lib log)
            target_link_libraries(n_dex2c_core ${'$'}{log-lib})
        """.trimIndent()

        val cpp = """
            #include <jni.h>
            #include <cstdint>

            // Replace with your own authorized native logic module.
            extern "C" JNIEXPORT jint JNICALL
            Java_${jniPkg}_NDex2CBridge_nativeChecksum(
                JNIEnv* /*env*/,
                jobject /*thiz*/,
                jint input
            ) {
                uint32_t x = static_cast<uint32_t>(input);
                x ^= x >> 16;
                x *= 0x7feb352du;
                x ^= x >> 15;
                return static_cast<jint>(x);
            }
        """.trimIndent()

        val kt = """
            package $packageName

            /**
             * JNI bridge for your compiled libn_dex2c_core.so module.
             * Keep this class in proguard-rules.pro (`-keepclasseswithmembernames ...`).
             */
            object NDex2CBridge {
                val isLoaded: Boolean = try {
                    System.loadLibrary("n_dex2c_core")
                    true
                } catch (_: UnsatisfiedLinkError) {
                    false
                }

                external fun nativeChecksum(input: Int): Int
            }
        """.trimIndent()

        val gradle = """
            // app/build.gradle.kts — requires Android NDK + CMake installed
            android {
                defaultConfig {
                    ndk {
                        abiFilters += listOf("arm64-v8a", "armeabi-v7a")
                    }
                    externalNativeBuild {
                        cmake {
                            cppFlags += "-std=c++17"
                        }
                    }
                }
                externalNativeBuild {
                    cmake {
                        path = file("src/main/cpp/CMakeLists.txt")
                    }
                }
            }
        """.trimIndent()

        return Dex2cScaffoldFiles(
            cmakeLists = cmake,
            cppBridge = cpp,
            kotlinBridge = kt,
            gradleNdkSnippet = gradle,
        )
    }

    private fun isPrimitiveDescriptor(desc: String): Boolean =
        desc.length == 1 && desc[0] in charArrayOf('Z', 'B', 'S', 'C', 'I', 'J', 'F', 'D', 'V')
}
