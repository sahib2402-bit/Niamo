package com.niamo.nmanager.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.niamo.nmanager.ui.components.GlobalAnimationBar
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory

private val SUPPORTED_PREVIEW_TAGS = setOf(
    "LinearLayout", "FrameLayout", "RelativeLayout", "ConstraintLayout",
    "ScrollView", "CardView", "TextView", "Button", "EditText",
    "ImageView", "CheckBox", "Switch", "ProgressBar"
)

data class XmlLayoutPreviewNode(
    val tag: String,
    val text: String,
    val hint: String,
    val orientation: String,
    val backgroundHex: Long?,
    val textColorHex: Long?,
    val textSizeSp: Float?,
    val gravityCenter: Boolean,
    val children: List<XmlLayoutPreviewNode>
)

fun findUnsupportedXmlTags(node: XmlLayoutPreviewNode): Set<String> {
    val result = mutableSetOf<String>()
    if (node.tag !in SUPPORTED_PREVIEW_TAGS) result.add(node.tag)
    node.children.forEach { result.addAll(findUnsupportedXmlTags(it)) }
    return result
}

fun parseXmlForLayoutPreview(xml: String): Result<XmlLayoutPreviewNode> = runCatching {
    val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = false }
    val doc = factory.newDocumentBuilder().parse(InputSource(StringReader(xml)))
    fun toNode(el: Element): XmlLayoutPreviewNode {
        val children = mutableListOf<XmlLayoutPreviewNode>()
        for (i in 0 until el.childNodes.length) {
            val child = el.childNodes.item(i)
            if (child.nodeType == Node.ELEMENT_NODE) children += toNode(child as Element)
        }
        val bg = parsePreviewHex(el.getAttribute("android:background"))
        val tc = parsePreviewHex(el.getAttribute("android:textColor"))
        val ts = el.getAttribute("android:textSize")
            .removeSuffix("sp").removeSuffix("dp").toFloatOrNull()
        val gravity = el.getAttribute("android:gravity")
        return XmlLayoutPreviewNode(
            tag = el.tagName.substringAfterLast('.'),
            text = el.getAttribute("android:text"),
            hint = el.getAttribute("android:hint"),
            orientation = el.getAttribute("android:orientation").ifBlank { "vertical" },
            backgroundHex = bg,
            textColorHex = tc,
            textSizeSp = ts,
            gravityCenter = gravity.contains("center", ignoreCase = true),
            children = children
        )
    }
    toNode(doc.documentElement)
}

private fun parsePreviewHex(raw: String): Long? {
    val clean = raw.trim().removePrefix("#")
    return when (clean.length) {
        6 -> clean.toLongOrNull(16)?.let { 0xFF000000L or it }
        8 -> clean.toLongOrNull(16)
        else -> null
    }
}

@Composable
fun AndroidXmlLayoutPreview(
    xmlContent: String,
    isTablet: Boolean,
    isLandscape: Boolean,
    isDarkPreview: Boolean = false,
    zoomScale: Float = 1.0f,
    modifier: Modifier = Modifier
) {
    val parsed = remember(xmlContent) { parseXmlForLayoutPreview(xmlContent) }
    val clampedZoom = zoomScale.coerceIn(0.6f, 1.5f)
    val baseW = when {
        isTablet && isLandscape -> 480f
        isTablet -> 360f
        isLandscape -> 400f
        else -> 280f
    }
    val baseH = when {
        isTablet && isLandscape -> 300f
        isTablet -> 460f
        isLandscape -> 220f
        else -> 440f
    }
    val defaultBg = if (isDarkPreview) Color(0xFF14111D) else Color(0xFFF8F6FF)
    val defaultFg = if (isDarkPreview) Color(0xFFF3F0FF) else Color(0xFF1E1B2E)

    Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            tonalElevation = 4.dp,
            color = defaultBg,
            modifier = Modifier
                .width((baseW * clampedZoom).dp)
                .height((baseH * clampedZoom).dp)
                .border(2.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
        ) {
            parsed.onSuccess { root ->
                val unsupported = remember(root) { findUnsupportedXmlTags(root) }
                Column(modifier = Modifier.fillMaxSize()) {
                    if (unsupported.isNotEmpty()) {
                        Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                "Approximate placeholders for: ${unsupported.joinToString(", ")}",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .background(root.backgroundHex?.let(::Color) ?: defaultBg)
                            .padding(14.dp),
                        horizontalAlignment = if (root.gravityCenter) Alignment.CenterHorizontally else Alignment.Start,
                        verticalArrangement = if (root.gravityCenter) Arrangement.Center else Arrangement.Top
                    ) {
                        RenderXmlNode(root, defaultFg)
                    }
                }
            }.onFailure { err ->
                Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                    Text(
                        "XML Preview Error:\n${err.message}",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

@Composable
private fun RenderXmlNode(node: XmlLayoutPreviewNode, defaultFg: Color) {
    when (node.tag) {
        "LinearLayout" -> {
            if (node.orientation == "horizontal") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    node.children.forEach { RenderXmlNode(it, defaultFg) }
                }
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = if (node.gravityCenter) Alignment.CenterHorizontally else Alignment.Start
                ) {
                    node.children.forEach { RenderXmlNode(it, defaultFg) }
                }
            }
        }
        "FrameLayout", "RelativeLayout", "ConstraintLayout", "ScrollView", "CardView" -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                node.children.forEach { RenderXmlNode(it, defaultFg) }
            }
        }
        "TextView" -> {
            Text(
                text = node.text.ifBlank { "TextView" },
                fontSize = (node.textSizeSp ?: 14f).sp,
                color = node.textColorHex?.let(::Color) ?: defaultFg,
                fontWeight = if ((node.textSizeSp ?: 14f) >= 18f) FontWeight.Bold else FontWeight.Normal
            )
        }
        "Button" -> {
            Button(onClick = {}, modifier = Modifier.fillMaxWidth()) {
                Text(node.text.ifBlank { "Button" })
            }
        }
        "EditText" -> {
            OutlinedTextField(
                value = node.text,
                onValueChange = {},
                enabled = false,
                placeholder = { Text(node.hint.ifBlank { "Input..." }) },
                modifier = Modifier.fillMaxWidth()
            )
        }
        "ImageView" -> {
            Surface(color = Color(0xFFEDE9FE), shape = RoundedCornerShape(10.dp), modifier = Modifier.size(64.dp)) {
                Icon(Icons.Default.Image, contentDescription = "ImageView", tint = Color(0xFF7C3AED), modifier = Modifier.padding(14.dp))
            }
        }
        "CheckBox" -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = false, onCheckedChange = {})
                Text(node.text.ifBlank { "CheckBox" }, color = defaultFg)
            }
        }
        "Switch" -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = true, onCheckedChange = {})
                Spacer(Modifier.width(8.dp))
                Text(node.text.ifBlank { "Switch" }, color = defaultFg)
            }
        }
        "ProgressBar" -> {
            GlobalAnimationBar(modifier = Modifier.fillMaxWidth(), height = 8.dp)
        }
        else -> {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(
                    "<${node.tag}> (placeholder)",
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            node.children.forEach { RenderXmlNode(it, defaultFg) }
        }
    }
}
