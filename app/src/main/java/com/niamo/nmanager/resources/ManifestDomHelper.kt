package com.niamo.nmanager.resources

import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.StringReader
import java.io.StringWriter
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult
import org.xml.sax.InputSource

data class EditableComponent(
    val tagType: String, // activity, service, receiver, provider
    val index: Int,
    val name: String,
    val exported: String,
    val enabled: String,
    val permission: String,
    val authorities: String,
    val intentActions: List<String>,
    val intentCategories: List<String>
)

data class EditableMetaData(
    val index: Int,
    val name: String,
    val value: String,
    val resource: String
)

data class EditableManifestModel(
    val packageName: String,
    val versionCode: String,
    val versionName: String,
    val minSdk: String,
    val targetSdk: String,
    val appLabel: String,
    val appClassName: String,
    val allowBackup: String,
    val debuggable: String,
    val usesCleartextTraffic: String,
    val supportsRtl: String,
    val extractNativeLibs: String,
    val permissions: List<String>,
    val components: List<EditableComponent>,
    val metaDataList: List<EditableMetaData>
)

object ManifestDomHelper {
    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"

    fun parseDomModel(xmlText: String): Result<EditableManifestModel> = runCatching {
        val doc = parseDoc(xmlText)
        val root = doc.documentElement ?: throw IllegalArgumentException("Missing root <manifest>")
        val pkg = root.getAttribute("package")
        val vCode = getAndroidAttr(root, "versionCode")
        val vName = getAndroidAttr(root, "versionName")

        val usesSdk = findFirstChild(root, "uses-sdk")
        val minSdk = usesSdk?.let { getAndroidAttr(it, "minSdkVersion") }.orEmpty()
        val targetSdk = usesSdk?.let { getAndroidAttr(it, "targetSdkVersion") }.orEmpty()

        val perms = mutableListOf<String>()
        val permNodes = root.getElementsByTagName("uses-permission")
        for (i in 0 until permNodes.length) {
            val el = permNodes.item(i) as? Element ?: continue
            val pName = getAndroidAttr(el, "name")
            if (pName.isNotBlank()) perms += pName
        }

        val appEl = findFirstChild(root, "application")
        val appLabel = appEl?.let { getAndroidAttr(it, "label") }.orEmpty()
        val appClassName = appEl?.let { getAndroidAttr(it, "name") }.orEmpty()
        val allowBackup = appEl?.let { getAndroidAttr(it, "allowBackup") }.orEmpty()
        val debuggable = appEl?.let { getAndroidAttr(it, "debuggable") }.orEmpty()
        val cleartext = appEl?.let { getAndroidAttr(it, "usesCleartextTraffic") }.orEmpty()
        val supportsRtl = appEl?.let { getAndroidAttr(it, "supportsRtl") }.orEmpty()
        val extractNativeLibs = appEl?.let { getAndroidAttr(it, "extractNativeLibs") }.orEmpty()

        val components = mutableListOf<EditableComponent>()
        val metaList = mutableListOf<EditableMetaData>()

        if (appEl != null) {
            listOf("activity", "service", "receiver", "provider").forEach { tag ->
                val children = directChildren(appEl, tag)
                children.forEachIndexed { idx, el ->
                    val actions = mutableListOf<String>()
                    val categories = mutableListOf<String>()
                    directChildren(el, "intent-filter").forEach { inf ->
                        directChildren(inf, "action").forEach { a ->
                            getAndroidAttr(a, "name").takeIf { it.isNotBlank() }?.let { actions += it }
                        }
                        directChildren(inf, "category").forEach { c ->
                            getAndroidAttr(c, "name").takeIf { it.isNotBlank() }?.let { categories += it }
                        }
                    }
                    components += EditableComponent(
                        tagType = tag,
                        index = idx,
                        name = getAndroidAttr(el, "name"),
                        exported = getAndroidAttr(el, "exported"),
                        enabled = getAndroidAttr(el, "enabled"),
                        permission = getAndroidAttr(el, "permission"),
                        authorities = getAndroidAttr(el, "authorities"),
                        intentActions = actions,
                        intentCategories = categories
                    )
                }
            }

            directChildren(appEl, "meta-data").forEachIndexed { idx, el ->
                metaList += EditableMetaData(
                    index = idx,
                    name = getAndroidAttr(el, "name"),
                    value = getAndroidAttr(el, "value"),
                    resource = getAndroidAttr(el, "resource")
                )
            }
        }

        EditableManifestModel(
            packageName = pkg,
            versionCode = vCode,
            versionName = vName,
            minSdk = minSdk,
            targetSdk = targetSdk,
            appLabel = appLabel,
            appClassName = appClassName,
            allowBackup = allowBackup,
            debuggable = debuggable,
            usesCleartextTraffic = cleartext,
            supportsRtl = supportsRtl,
            extractNativeLibs = extractNativeLibs,
            permissions = perms,
            components = components,
            metaDataList = metaList
        )
    }

    fun updatePackageAndSdk(
        xmlText: String,
        packageName: String,
        versionCode: String,
        versionName: String,
        minSdk: String,
        targetSdk: String
    ): Result<String> = runCatching {
        val doc = parseDoc(xmlText)
        val root = doc.documentElement
        ensureAndroidNamespace(root)
        if (packageName.isNotBlank()) root.setAttribute("package", packageName.trim())
        setOrRemoveAndroidAttr(doc, root, "versionCode", versionCode.trim())
        setOrRemoveAndroidAttr(doc, root, "versionName", versionName.trim())

        val existingSdk = findFirstChild(root, "uses-sdk")
        if (minSdk.isNotBlank() || targetSdk.isNotBlank()) {
            val sdkEl = existingSdk ?: doc.createElement("uses-sdk").also {
                val app = findFirstChild(root, "application")
                if (app != null) root.insertBefore(it, app) else root.appendChild(it)
            }
            setOrRemoveAndroidAttr(doc, sdkEl, "minSdkVersion", minSdk.trim())
            setOrRemoveAndroidAttr(doc, sdkEl, "targetSdkVersion", targetSdk.trim())
        } else if (existingSdk != null) {
            root.removeChild(existingSdk)
        }
        serializeDoc(doc)
    }

    fun updateApplicationAttributes(
        xmlText: String,
        label: String,
        appClassName: String,
        allowBackup: String,
        debuggable: String,
        usesCleartextTraffic: String,
        supportsRtl: String,
        extractNativeLibs: String
    ): Result<String> = runCatching {
        val doc = parseDoc(xmlText)
        val root = doc.documentElement
        ensureAndroidNamespace(root)
        val appEl = findFirstChild(root, "application") ?: doc.createElement("application").also { root.appendChild(it) }
        setOrRemoveAndroidAttr(doc, appEl, "label", label.trim())
        setOrRemoveAndroidAttr(doc, appEl, "name", appClassName.trim())
        setOrRemoveAndroidAttr(doc, appEl, "allowBackup", allowBackup.trim())
        setOrRemoveAndroidAttr(doc, appEl, "debuggable", debuggable.trim())
        setOrRemoveAndroidAttr(doc, appEl, "usesCleartextTraffic", usesCleartextTraffic.trim())
        setOrRemoveAndroidAttr(doc, appEl, "supportsRtl", supportsRtl.trim())
        setOrRemoveAndroidAttr(doc, appEl, "extractNativeLibs", extractNativeLibs.trim())
        serializeDoc(doc)
    }

    fun addPermission(xmlText: String, permissionName: String): Result<String> = runCatching {
        val trimmed = permissionName.trim()
        require(trimmed.isNotBlank()) { "Permission name cannot be empty" }
        val doc = parseDoc(xmlText)
        val root = doc.documentElement
        ensureAndroidNamespace(root)
        val existing = directChildren(root, "uses-permission").any { getAndroidAttr(it, "name") == trimmed }
        require(!existing) { "Permission '$trimmed' is already declared" }
        val el = doc.createElement("uses-permission")
        setOrRemoveAndroidAttr(doc, el, "name", trimmed)
        val app = findFirstChild(root, "application")
        if (app != null) root.insertBefore(el, app) else root.appendChild(el)
        serializeDoc(doc)
    }

    fun updatePermission(xmlText: String, oldPermission: String, newPermission: String): Result<String> = runCatching {
        val trimmed = newPermission.trim()
        require(trimmed.isNotBlank()) { "Permission name cannot be empty" }
        val doc = parseDoc(xmlText)
        val root = doc.documentElement
        ensureAndroidNamespace(root)
        val target = directChildren(root, "uses-permission").firstOrNull { getAndroidAttr(it, "name") == oldPermission }
            ?: throw IllegalArgumentException("Permission not found")
        setOrRemoveAndroidAttr(doc, target, "name", trimmed)
        serializeDoc(doc)
    }

    fun removePermission(xmlText: String, permissionName: String): Result<String> = runCatching {
        val doc = parseDoc(xmlText)
        val root = doc.documentElement
        directChildren(root, "uses-permission")
            .filter { getAndroidAttr(it, "name") == permissionName }
            .forEach { root.removeChild(it) }
        serializeDoc(doc)
    }

    fun addOrUpdateComponent(
        xmlText: String,
        tagType: String,
        editIndex: Int?, // null = add new
        name: String,
        exported: String,
        enabled: String,
        permission: String,
        authorities: String,
        intentAction: String? = null,
        intentCategory: String? = null
    ): Result<String> = runCatching {
        require(tagType in listOf("activity", "service", "receiver", "provider")) { "Unsupported component type: $tagType" }
        require(name.isNotBlank()) { "Component android:name is required" }
        val doc = parseDoc(xmlText)
        val root = doc.documentElement
        ensureAndroidNamespace(root)
        val appEl = findFirstChild(root, "application") ?: doc.createElement("application").also { root.appendChild(it) }

        val target = if (editIndex != null) {
            directChildren(appEl, tagType).getOrNull(editIndex)
                ?: throw IllegalArgumentException("Component not found at index $editIndex")
        } else {
            doc.createElement(tagType).also { appEl.appendChild(it) }
        }

        setOrRemoveAndroidAttr(doc, target, "name", name.trim())
        setOrRemoveAndroidAttr(doc, target, "exported", exported.trim())
        setOrRemoveAndroidAttr(doc, target, "enabled", enabled.trim())
        setOrRemoveAndroidAttr(doc, target, "permission", permission.trim())
        if (tagType == "provider") {
            setOrRemoveAndroidAttr(doc, target, "authorities", authorities.trim())
        }

        if (!intentAction.isNullOrBlank()) {
            val inf = doc.createElement("intent-filter")
            val act = doc.createElement("action")
            setOrRemoveAndroidAttr(doc, act, "name", intentAction.trim())
            inf.appendChild(act)
            if (!intentCategory.isNullOrBlank()) {
                val cat = doc.createElement("category")
                setOrRemoveAndroidAttr(doc, cat, "name", intentCategory.trim())
                inf.appendChild(cat)
            }
            target.appendChild(inf)
        }
        serializeDoc(doc)
    }

    fun removeComponent(xmlText: String, tagType: String, index: Int): Result<String> = runCatching {
        val doc = parseDoc(xmlText)
        val appEl = findFirstChild(doc.documentElement, "application") ?: throw IllegalStateException("No <application> tag")
        val target = directChildren(appEl, tagType).getOrNull(index) ?: throw IllegalArgumentException("Component not found")
        appEl.removeChild(target)
        serializeDoc(doc)
    }

    fun addOrUpdateMetaData(
        xmlText: String,
        editIndex: Int?,
        name: String,
        value: String,
        resource: String
    ): Result<String> = runCatching {
        require(name.isNotBlank()) { "meta-data android:name is required" }
        val doc = parseDoc(xmlText)
        val root = doc.documentElement
        ensureAndroidNamespace(root)
        val appEl = findFirstChild(root, "application") ?: doc.createElement("application").also { root.appendChild(it) }
        val target = if (editIndex != null) {
            directChildren(appEl, "meta-data").getOrNull(editIndex)
                ?: throw IllegalArgumentException("meta-data not found")
        } else {
            doc.createElement("meta-data").also { appEl.appendChild(it) }
        }
        setOrRemoveAndroidAttr(doc, target, "name", name.trim())
        setOrRemoveAndroidAttr(doc, target, "value", value.trim())
        setOrRemoveAndroidAttr(doc, target, "resource", resource.trim())
        serializeDoc(doc)
    }

    fun removeMetaData(xmlText: String, index: Int): Result<String> = runCatching {
        val doc = parseDoc(xmlText)
        val appEl = findFirstChild(doc.documentElement, "application") ?: throw IllegalStateException("No <application> tag")
        val target = directChildren(appEl, "meta-data").getOrNull(index) ?: throw IllegalArgumentException("meta-data not found")
        appEl.removeChild(target)
        serializeDoc(doc)
    }

    private fun parseDoc(xmlText: String): Document {
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val builder = factory.newDocumentBuilder()
        return builder.parse(InputSource(StringReader(xmlText)))
    }

    private fun serializeDoc(doc: Document): String {
        val tf = TransformerFactory.newInstance().newTransformer().apply {
            setOutputProperty(OutputKeys.INDENT, "yes")
            setOutputProperty(OutputKeys.ENCODING, "utf-8")
            runCatching { setOutputProperty("{http://xml.apache.org/xslt}indent-amount", "4") }
        }
        val writer = StringWriter()
        tf.transform(DOMSource(doc), StreamResult(writer))
        return writer.toString()
    }

    private fun ensureAndroidNamespace(root: Element) {
        if (!root.hasAttribute("xmlns:android")) {
            root.setAttribute("xmlns:android", ANDROID_NS)
        }
    }

    private fun getAndroidAttr(el: Element, localName: String): String {
        return el.getAttributeNS(ANDROID_NS, localName).ifEmpty {
            el.getAttribute("android:$localName")
        }
    }

    private fun setOrRemoveAndroidAttr(doc: Document, el: Element, localName: String, value: String) {
        if (value.isBlank()) {
            el.removeAttributeNS(ANDROID_NS, localName)
            el.removeAttribute("android:$localName")
        } else {
            el.setAttributeNS(ANDROID_NS, "android:$localName", value)
        }
    }

    private fun findFirstChild(parent: Element, tagName: String): Element? {
        val nl = parent.childNodes
        for (i in 0 until nl.length) {
            val node = nl.item(i)
            if (node is Element && node.tagName == tagName) return node
        }
        return null
    }

    private fun directChildren(parent: Element, tagName: String): List<Element> {
        val out = mutableListOf<Element>()
        val nl = parent.childNodes
        for (i in 0 until nl.length) {
            val node = nl.item(i)
            if (node is Element && node.tagName == tagName) out += node
        }
        return out
    }
}
