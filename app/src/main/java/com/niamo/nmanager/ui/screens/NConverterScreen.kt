package com.niamo.nmanager.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.niamo.nmanager.converter.BitWidthOption
import com.niamo.nmanager.converter.ConversionHistoryEntry
import com.niamo.nmanager.converter.ConversionOutput
import com.niamo.nmanager.converter.ConversionParseResult
import com.niamo.nmanager.converter.NConverterEngine
import com.niamo.nmanager.converter.NumberBase
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import com.niamo.nmanager.ui.theme.LocalNManagerColors
import kotlinx.coroutines.delay

private val CONVERTER_TABS = listOf("Converter", "Quick Pairs", "2's Comp", "Bit Width", "History")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NConverterScreen(
    onBack: () -> Unit,
    onMessage: (String) -> Unit
) {
    BackHandler { onBack() }
    val context = LocalContext.current
    val semantic = LocalNManagerColors.current

    var selectedTab by remember { mutableIntStateOf(0) }
    var fromBase by remember { mutableStateOf(NumberBase.DECIMAL) }
    var toBase by remember { mutableStateOf(NumberBase.HEX) }
    var bitWidth by remember { mutableStateOf(BitWidthOption.AUTO) }
    var preserveLeadingZeros by remember { mutableStateOf(false) }
    var inputText by remember { mutableStateOf("5000") }
    var parseResult by remember {
        mutableStateOf(NConverterEngine.convert("5000", NumberBase.DECIMAL, NumberBase.HEX, BitWidthOption.AUTO))
    }
    var history by remember { mutableStateOf<List<ConversionHistoryEntry>>(emptyList()) }

    LaunchedEffect(Unit) {
        history = NConverterEngine.loadHistory(context)
    }

    // Debounced live conversion while typing
    LaunchedEffect(inputText, fromBase, toBase, bitWidth, preserveLeadingZeros) {
        delay(120L)
        parseResult = NConverterEngine.convert(inputText, fromBase, toBase, bitWidth, preserveLeadingZeros)
    }

    fun copyText(label: String, value: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText(label, value))
        onMessage("Copied $label")
    }

    fun runExplicitConvert() {
        val res = NConverterEngine.convert(inputText, fromBase, toBase, bitWidth, preserveLeadingZeros)
        parseResult = res
        if (res is ConversionParseResult.Success) {
            history = NConverterEngine.recordConversion(context, res.output, inputText)
            onMessage("Converted ${res.output.sourceBase.shortName} → ${res.output.targetBase.shortName}")
        }
    }

    fun applyQuickPair(from: NumberBase, to: NumberBase, sample: String? = null) {
        fromBase = from
        toBase = to
        if (sample != null) inputText = sample
        selectedTab = 0
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("nconverter_back_btn")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Column {
                        Text("N Converter", fontWeight = FontWeight.Bold)
                        Text(
                            "DEC • HEX • BIN • OCT • Signed 2's Complement",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            ScrollableTabRow(
                selectedTabIndex = selectedTab,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary,
                edgePadding = 12.dp
            ) {
                CONVERTER_TABS.forEachIndexed { idx, label ->
                    Tab(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        text = { Text(label) },
                        modifier = Modifier.testTag("nconverter_tab_${label.lowercase().replace(' ', '_').replace("'", "")}")
                    )
                }
            }

            when (selectedTab) {
                // 0: MAIN CONVERTER
                0 -> LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    BaseDropdown(
                                        label = "From",
                                        selected = fromBase,
                                        onSelect = { fromBase = it },
                                        modifier = Modifier.weight(1f).testTag("nconverter_from_dropdown")
                                    )
                                    IconButton(
                                        onClick = {
                                            val tmp = fromBase
                                            fromBase = toBase
                                            toBase = tmp
                                        },
                                        modifier = Modifier.testTag("nconverter_swap_btn")
                                    ) {
                                        Icon(Icons.Filled.SwapHoriz, contentDescription = "Swap bases", tint = MaterialTheme.colorScheme.primary)
                                    }
                                    BaseDropdown(
                                        label = "To",
                                        selected = toBase,
                                        onSelect = { toBase = it },
                                        modifier = Modifier.weight(1f).testTag("nconverter_to_dropdown")
                                    )
                                }

                                OutlinedTextField(
                                    value = inputText,
                                    onValueChange = { inputText = it },
                                    label = { Text("Input (${fromBase.displayName})") },
                                    placeholder = { Text(fromBase.placeholder) },
                                    singleLine = false,
                                    maxLines = 3,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                                    isError = parseResult is ConversionParseResult.Error,
                                    supportingText = {
                                        when (val r = parseResult) {
                                            is ConversionParseResult.Error -> Text(r.message, color = MaterialTheme.colorScheme.error)
                                            else -> Text("Supports negative values, prefixes (0x / 0b / 0o) & arbitrary precision.")
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth().testTag("nconverter_input")
                                )

                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    BitWidthOption.entries.forEach { w ->
                                        FilterChip(
                                            selected = bitWidth == w,
                                            onClick = { bitWidth = w },
                                            label = { Text(w.label) },
                                            modifier = Modifier.testTag("nconverter_width_${w.name.lowercase()}")
                                        )
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Preserve leading zeros (fixed width)", style = MaterialTheme.typography.bodySmall)
                                    Switch(checked = preserveLeadingZeros, onCheckedChange = { preserveLeadingZeros = it })
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    Button(
                                        onClick = { runExplicitConvert() },
                                        modifier = Modifier.weight(1f).testTag("nconverter_convert_btn")
                                    ) {
                                        Text("Convert")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            inputText = ""
                                            bitWidth = BitWidthOption.AUTO
                                            preserveLeadingZeros = false
                                        },
                                        modifier = Modifier.testTag("nconverter_reset_btn")
                                    ) {
                                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Reset")
                                    }
                                }
                            }
                        }
                    }

                    when (val r = parseResult) {
                        is ConversionParseResult.Success -> {
                            val out = r.output
                            item {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Results (${out.selectedBitWidth}-bit ${if (out.isBitWidthAuto) "Auto" else "Fixed"})",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    TextButton(
                                        onClick = { copyText("All Results", out.formatCopyAll()) },
                                        modifier = Modifier.testTag("nconverter_copy_all_btn")
                                    ) {
                                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Copy All")
                                    }
                                }
                            }
                            item { ResultValueCard("Decimal (Base 10)", out.decimal, "Decimal") { copyText("Decimal", out.decimal) } }
                            item { ResultValueCard("Hexadecimal (Base 16)", out.hex, "Hexadecimal") { copyText("Hexadecimal", out.hex) } }
                            item {
                                if (out.twosComplementError != null) {
                                    Card(
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.padding(14.dp)) {
                                            Text("Signed 2's Complement", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                                            Text(out.twosComplementError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                                        }
                                    }
                                } else {
                                    ResultValueCard(
                                        title = "Signed 2's Complement (${out.selectedBitWidth}-bit)",
                                        value = out.twosComplementHex,
                                        badge = "${out.selectedBitWidth}-bit"
                                    ) { copyText("Signed 2's Complement", "${out.twosComplementHex} (${out.selectedBitWidth}-bit)") }
                                }
                            }
                            item { ResultValueCard("Binary (Base 2)", out.binary, "Binary") { copyText("Binary", out.binary) } }
                            item { ResultValueCard("Octal (Base 8)", out.octal, "Octal") { copyText("Octal", out.octal) } }
                            item {
                                ResultValueCard(
                                    title = "Dalvik / Smali Constant Hint",
                                    value = out.smaliConstHint,
                                    badge = "Smali"
                                ) { copyText("Smali Constant", out.smaliConstHint) }
                            }
                        }
                        is ConversionParseResult.Error -> item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    r.message,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                        }
                        ConversionParseResult.Empty -> item {
                            Text(
                                "Enter a value above to see Decimal, Hexadecimal, Signed 2's Complement, Binary, and Octal results.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
                    }
                }

                // 1: QUICK PAIRS
                1 -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
                    val pairs = listOf(
                        Triple("Decimal to Hexadecimal", NumberBase.DECIMAL to NumberBase.HEX, "5000"),
                        Triple("Hexadecimal to Decimal", NumberBase.HEX to NumberBase.DECIMAL, "0x1388"),
                        Triple("Decimal to Binary", NumberBase.DECIMAL to NumberBase.BINARY, "42"),
                        Triple("Binary to Decimal", NumberBase.BINARY to NumberBase.DECIMAL, "0b101010"),
                        Triple("Decimal to Octal", NumberBase.DECIMAL to NumberBase.OCTAL, "5000"),
                        Triple("Octal to Decimal", NumberBase.OCTAL to NumberBase.DECIMAL, "0o11610"),
                        Triple("Base-to-Base Converter", NumberBase.HEX to NumberBase.BINARY, "0xFF")
                    )
                    items(pairs) { (title, bases, sample) ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().clickable { applyQuickPair(bases.first, bases.second, sample) }
                        ) {
                            Row(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(title, fontWeight = FontWeight.Bold)
                                    Text("${bases.first.shortName} → ${bases.second.shortName} • Example: $sample", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Surface(shape = RoundedCornerShape(999.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                                    Text("Open", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                                }
                            }
                        }
                    }
                }

                // 2: SIGNED 2'S COMPLEMENT COMPARISON
                2 -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
                    item {
                        OutlinedTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            label = { Text("Value (${fromBase.shortName})") },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    val parsedVal = (parseResult as? ConversionParseResult.Success)?.output?.value
                    if (parsedVal != null) {
                        items(listOf(8, 16, 32, 64)) { bits ->
                            val fits = NConverterEngine.fitsInSignedWidth(parsedVal, bits)
                            val (minV, maxV) = NConverterEngine.signedRange(bits)
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, if (fits) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f) else MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("$bits-bit Signed 2's Complement", fontWeight = FontWeight.Bold)
                                        Text(
                                            if (fits) "FITS" else "OVERFLOW",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (fits) semantic.success else MaterialTheme.colorScheme.error
                                        )
                                    }
                                    if (fits) {
                                        val hex = NConverterEngine.toTwosComplementUnsigned(parsedVal, bits).toString(16).uppercase().padStart(bits / 4, '0')
                                        val bin = NConverterEngine.toTwosComplementUnsigned(parsedVal, bits).toString(2).padStart(bits, '0')
                                        SelectionContainer { Text("HEX: 0x$hex", fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall) }
                                        SelectionContainer { Text("BIN: $bin", fontFamily = JetBrainsMonoFamily, style = MaterialTheme.typography.bodySmall) }
                                    } else {
                                        Text("Range: $minV to $maxV", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }

                // 3: BIT WIDTH CALCULATOR
                3 -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
                    item {
                        OutlinedTextField(
                            value = inputText,
                            onValueChange = { inputText = it },
                            label = { Text("Enter Integer (${fromBase.shortName})") },
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    val out = (parseResult as? ConversionParseResult.Success)?.output
                    if (out != null) {
                        item { ResultValueCard("Minimum Signed Bit Width", "${out.minimumSignedBits} bit(s)", "Signed") { copyText("Signed Bits", "${out.minimumSignedBits}") } }
                        item { ResultValueCard("Minimum Unsigned Bit Width", if (out.minimumUnsignedBits > 0) "${out.minimumUnsignedBits} bit(s)" else "N/A (negative value)", "Unsigned") { copyText("Unsigned Bits", "${out.minimumUnsignedBits}") } }
                        item { ResultValueCard("Recommended Standard Width", "${NConverterEngine.chooseStandardWidth(out.minimumSignedBits)}-bit", "Standard") { copyText("Standard Width", "${NConverterEngine.chooseStandardWidth(out.minimumSignedBits)}-bit") } }
                        item { ResultValueCard("Smali / Dalvik Load Instruction", out.smaliConstHint, "64-bit / 32-bit") { copyText("Smali Hint", out.smaliConstHint) } }
                    }
                }

                // 4: HISTORY & FAVORITES
                4 -> Column(modifier = Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${history.size} saved conversion(s)", style = MaterialTheme.typography.labelLarge)
                        TextButton(
                            onClick = {
                                history = NConverterEngine.clearHistory(context, keepFavorites = true)
                                onMessage("Cleared non-favorite history.")
                            },
                            modifier = Modifier.testTag("nconverter_clear_history_btn")
                        ) {
                            Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Clear History")
                        }
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                        items(history.sortedWith(compareByDescending<ConversionHistoryEntry> { it.isFavorite }.thenByDescending { it.timestampMs }), key = { it.id }) { entry ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().clickable {
                                    fromBase = entry.fromBase
                                    toBase = entry.toBase
                                    inputText = entry.input
                                    selectedTab = 0
                                }
                            ) {
                                Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${entry.fromBase.shortName} → ${entry.toBase.shortName} (${entry.bitWidth}-bit)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                        Text("${entry.input}  =  ${entry.result}", fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.SemiBold)
                                    }
                                    IconButton(onClick = { history = NConverterEngine.toggleFavorite(context, entry.id) }) {
                                        Icon(
                                            if (entry.isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                                            contentDescription = if (entry.isFavorite) "Remove favorite" else "Favorite conversion",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BaseDropdown(
    label: String,
    selected: NumberBase,
    onSelect: (NumberBase) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = modifier
    ) {
        OutlinedTextField(
            value = selected.shortName,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            singleLine = true,
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            NumberBase.entries.forEach { base ->
                DropdownMenuItem(
                    text = { Text(base.displayName) },
                    onClick = {
                        onSelect(base)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun ResultValueCard(
    title: String,
    value: String,
    badge: String,
    onCopy: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Surface(shape = RoundedCornerShape(999.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(badge, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp))
                    }
                }
                SelectionContainer {
                    Text(
                        value,
                        fontFamily = JetBrainsMonoFamily,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            IconButton(onClick = onCopy) {
                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy $title", tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}
