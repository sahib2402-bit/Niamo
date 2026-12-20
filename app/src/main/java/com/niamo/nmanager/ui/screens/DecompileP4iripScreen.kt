package com.niamo.nmanager.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.niamo.nmanager.navigation.TopSection
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.delay

object DecompileP4iripConstants {
    const val SIMULATION_NOTICE = "SIMULATION ONLY — No actual APK or license code is modified."
    const val SAMPLE_LABEL = "(SIMULATION SAMPLE)"
    const val TARGET_SMALI_LINE =
        "invoke-static {p1}, Lcom/pairip/licensecheck/LicenseClient;->checkLicense(Landroid/content/Context;)V"
    const val SMALI_SAMPLE_METHOD = """.method protected attachBaseContext(Landroid/content/Context;)V
    .registers 2
    invoke-static {p1}, Lcom/pairip/licensecheck/LicenseClient;->checkLicense(Landroid/content/Context;)V
    invoke-super {p0, p1}, Lcom/pairip/application/Application;->attachBaseContext(Landroid/content/Context;)V
    return-void
.end method"""
}

private enum class P4iripViewMode { HOME, TUTORIAL, SIMULATING, COMPLETE }

@Composable
fun DecompileP4iripScreen(viewModel: NManagerViewModel) {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(P4iripViewMode.HOME) }
    var simRunId by remember { mutableIntStateOf(0) }
    var visualHashPreview by remember { mutableStateOf(false) }

    BackHandler {
        if (mode == P4iripViewMode.HOME) viewModel.closeViewer()
        else mode = P4iripViewMode.HOME
    }

    fun copyText(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, "Copied (SIMULATION SAMPLE)", Toast.LENGTH_SHORT).show()
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Header bar
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        if (mode == P4iripViewMode.HOME) viewModel.closeViewer()
                        else mode = P4iripViewMode.HOME
                    },
                    modifier = Modifier.testTag("p4irip_back")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("DeComPile P4IRiP", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "P4IRiP Simulation Edition",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.padding(end = 8.dp)
                ) {
                    Text(
                        "SIMULATION",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        AnimatedContent(targetState = mode, label = "p4irip_mode") { activeMode ->
            when (activeMode) {
                P4iripViewMode.HOME -> P4iripHomeContent(
                    visualHashPreview = visualHashPreview,
                    onToggleHashPreview = { visualHashPreview = !visualHashPreview },
                    onStartSimulation = {
                        simRunId++
                        mode = P4iripViewMode.SIMULATING
                    },
                    onOpenTutorial = { mode = P4iripViewMode.TUTORIAL },
                    onCopyCode = { copyText("P4IRiP Sample Line", "${DecompileP4iripConstants.SAMPLE_LABEL}\n${DecompileP4iripConstants.TARGET_SMALI_LINE}") },
                    onCopyAll = { copyText("P4IRiP Full Sample", "${DecompileP4iripConstants.SAMPLE_LABEL}\n${DecompileP4iripConstants.SMALI_SAMPLE_METHOD}") }
                )

                P4iripViewMode.TUTORIAL -> P4iripTutorialContent(
                    onCopyLine = { copyText("P4IRiP Tutorial Line", "${DecompileP4iripConstants.SAMPLE_LABEL}\n${DecompileP4iripConstants.TARGET_SMALI_LINE}") },
                    onRunSimulation = {
                        simRunId++
                        mode = P4iripViewMode.SIMULATING
                    },
                    onBack = { mode = P4iripViewMode.HOME }
                )

                P4iripViewMode.SIMULATING -> P4iripSimulationContent(
                    runId = simRunId,
                    onComplete = { mode = P4iripViewMode.COMPLETE },
                    onCancel = { mode = P4iripViewMode.HOME }
                )

                P4iripViewMode.COMPLETE -> P4iripCompleteContent(
                    onRestart = {
                        simRunId++
                        mode = P4iripViewMode.SIMULATING
                    },
                    onBack = { mode = P4iripViewMode.HOME },
                    onHome = {
                        viewModel.closeViewer()
                        viewModel.selectTopSection(TopSection.FILES)
                    }
                )
            }
        }
    }
}

@Composable
private fun P4iripLogo(modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val container = MaterialTheme.colorScheme.primaryContainer
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(primary, primary.copy(alpha = 0.72f))))
            .border(2.dp, container, RoundedCornerShape(24.dp)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(14.dp)) {
            val w = size.width
            val h = size.height
            val hex = Path().apply {
                moveTo(w * 0.5f, 0f)
                lineTo(w * 0.96f, h * 0.25f)
                lineTo(w * 0.96f, h * 0.75f)
                lineTo(w * 0.5f, h)
                lineTo(w * 0.04f, h * 0.75f)
                lineTo(w * 0.04f, h * 0.25f)
                close()
            }
            drawPath(hex, color = onPrimary.copy(alpha = 0.22f))
            drawPath(hex, color = onPrimary, style = Stroke(width = 3.5f))
            // Geometric "P4" chevron circuit accent
            drawLine(onPrimary, Offset(w * 0.34f, h * 0.32f), Offset(w * 0.34f, h * 0.72f), strokeWidth = 5f, cap = StrokeCap.Round)
            drawArc(
                color = onPrimary,
                startAngle = -90f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(w * 0.34f, h * 0.32f),
                size = androidx.compose.ui.geometry.Size(w * 0.30f, h * 0.22f),
                style = Stroke(width = 5f, cap = StrokeCap.Round)
            )
            drawCircle(onPrimary, radius = w * 0.055f, center = Offset(w * 0.64f, h * 0.68f))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun P4iripHomeContent(
    visualHashPreview: Boolean,
    onToggleHashPreview: () -> Unit,
    onStartSimulation: () -> Unit,
    onOpenTutorial: () -> Unit,
    onCopyCode: () -> Unit,
    onCopyAll: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    P4iripLogo(modifier = Modifier.size(84.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Text(
                            "Simulation Edition",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }
                    Text("DeComPile P4IRiP", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        DecompileP4iripConstants.SIMULATION_NOTICE,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onStartSimulation,
                            modifier = Modifier.testTag("p4irip_run_button")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("DeComPile P4IRiP")
                        }
                        OutlinedButton(
                            onClick = onOpenTutorial,
                            modifier = Modifier.testTag("p4irip_tutorial_button")
                        ) {
                            Icon(Icons.Default.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("How to DeComPile P4IRiP")
                        }
                    }
                }
            }
        }

        // Read-Only Smali Sample Viewer
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Read-Only Smali Sample", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                DecompileP4iripConstants.SAMPLE_LABEL,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("READ-ONLY", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                        }
                    }

                    SmaliReadOnlyViewer(
                        code = DecompileP4iripConstants.SMALI_SAMPLE_METHOD,
                        visualHashPreview = visualHashPreview
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Button(onClick = onCopyCode, modifier = Modifier.testTag("p4irip_copy_code")) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy Code")
                        }
                        OutlinedButton(onClick = onCopyAll, modifier = Modifier.testTag("p4irip_copy_all")) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy All")
                        }
                        OutlinedButton(onClick = onToggleHashPreview) {
                            Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (visualHashPreview) "Hide # Visual" else "Preview # Visual")
                        }
                    }
                    Text(
                        "Visual-only preview: toggling # only highlights the display without mutating any sample or APK file.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun P4iripTutorialContent(
    onCopyLine: () -> Unit,
    onRunSimulation: () -> Unit,
    onBack: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("How to DeComPile P4IRiP", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                DecompileP4iripConstants.SIMULATION_NOTICE,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        item {
            TutorialStepCard(
                step = "Step 1",
                title = "Choose an APK and extract its contents.",
                detail = "Simulated walkthrough step — no real APK is unpacked here."
            )
        }
        item {
            TutorialStepCard(
                step = "Step 2",
                title = "Select all DEX files from the APK.",
                detail = "Simulated walkthrough step illustrating multi-DEX grouping."
            )
        }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Step 3", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    Text("Locate P4IRiP, then locate Application.", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(DecompileP4iripConstants.SAMPLE_LABEL, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    SmaliReadOnlyViewer(code = DecompileP4iripConstants.TARGET_SMALI_LINE, visualHashPreview = false)
                    OutlinedButton(onClick = onCopyLine) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy Sample Line")
                    }
                }
            }
        }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Step 4", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    Text("Visual-only '#' preview (Simulation).", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    SmaliReadOnlyViewer(code = DecompileP4iripConstants.TARGET_SMALI_LINE, visualHashPreview = true)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Text("DeComPile P4IRiP Simulation Completed", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            DecompileP4iripConstants.SIMULATION_NOTICE,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.fillMaxWidth().padding(10.dp)
                        )
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f)) { Text("Back") }
                Button(onClick = onRunSimulation, modifier = Modifier.weight(1f)) { Text("Run Simulation") }
            }
        }
    }
}

@Composable
private fun TutorialStepCard(step: String, title: String, detail: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(step, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun P4iripSimulationContent(
    runId: Int,
    onComplete: () -> Unit,
    onCancel: () -> Unit
) {
    var progressInt by remember(runId) { mutableIntStateOf(0) }
    val statusMsg = when {
        progressInt < 20 -> "Initializing P4IRiP Simulation Edition…"
        progressInt < 45 -> "Preparing mock workspace container (no real APK)…"
        progressInt < 70 -> "Loading read-only Smali sample viewer…"
        progressInt < 92 -> "Rendering visual transition preview…"
        else -> "Finalizing simulation summary…"
    }

    LaunchedEffect(runId) {
        for (p in 0..100 step 4) {
            progressInt = p
            delay(75L)
        }
        progressInt = 100
        delay(280L)
        onComplete()
    }

    val pulse = rememberInfiniteTransition(label = "p4irip_glow")
    val glowAlpha by pulse.animateFloat(
        initialValue = 0.2f,
        targetValue = 0.55f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "glow_alpha"
    )

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .size(132.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = glowAlpha * 0.35f))
            )
            CircularProgressIndicator(
                progress = { progressInt / 100f },
                strokeWidth = 6.dp,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(110.dp)
            )
            Text(
                "$progressInt%",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(Modifier.height(22.dp))
        Text(statusMsg, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { progressInt / 100f },
            modifier = Modifier.fillMaxWidth(0.82f).height(8.dp).clip(RoundedCornerShape(6.dp))
        )
        Spacer(Modifier.height(14.dp))
        Text(
            DecompileP4iripConstants.SIMULATION_NOTICE,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(22.dp))
        OutlinedButton(onClick = onCancel) { Text("Cancel Simulation") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun P4iripCompleteContent(
    onRestart: () -> Unit,
    onBack: () -> Unit,
    onHome: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(22.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.CheckCircle, contentDescription = "Simulation completed", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp))
                }
                Text(
                    "DeComPile P4IRiP Simulation Completed",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(16.dp)) {
                    Text(
                        "P4IRiP Simulation Edition",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                    )
                }
                Text(
                    DecompileP4iripConstants.SIMULATION_NOTICE,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onRestart, modifier = Modifier.testTag("p4irip_restart")) {
                        Icon(Icons.Default.Replay, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Restart")
                    }
                    OutlinedButton(onClick = onBack, modifier = Modifier.testTag("p4irip_complete_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Back")
                    }
                    OutlinedButton(onClick = onHome, modifier = Modifier.testTag("p4irip_home")) {
                        Icon(Icons.Default.Home, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Home")
                    }
                }
            }
        }
    }
}

@Composable
private fun SmaliReadOnlyViewer(
    code: String,
    visualHashPreview: Boolean
) {
    val primary = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val typeColor = Color(0xFF0E7490)
    val lines = remember(code) { code.lines() }

    Surface(
        color = MaterialTheme.colorScheme.background,
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            lines.forEach { rawLine ->
                val isTargetLine = rawLine.contains("LicenseClient;->checkLicense")
                val displayed = if (visualHashPreview && isTargetLine) "# $rawLine" else rawLine
                val annotated = remember(displayed, primary, onSurface, muted, visualHashPreview, isTargetLine) {
                    highlightSmaliLine(
                        line = displayed,
                        keywordColor = primary,
                        typeColor = typeColor,
                        defaultColor = onSurface,
                        commentColor = muted,
                        isVisualComment = visualHashPreview && isTargetLine
                    )
                }
                Text(
                    text = annotated,
                    fontFamily = JetBrainsMonoFamily,
                    fontSize = 12.sp,
                    lineHeight = 18.sp
                )
            }
        }
    }
}

private fun highlightSmaliLine(
    line: String,
    keywordColor: Color,
    typeColor: Color,
    defaultColor: Color,
    commentColor: Color,
    isVisualComment: Boolean
): AnnotatedString = buildAnnotatedString {
    if (isVisualComment || line.trimStart().startsWith("#")) {
        pushStyle(SpanStyle(color = commentColor, fontWeight = FontWeight.Medium))
        append(line)
        pop()
        return@buildAnnotatedString
    }
    append(line)
    val keywords = listOf(".method", ".end method", ".registers", "protected", "invoke-static", "invoke-super", "return-void")
    keywords.forEach { kw ->
        var idx = line.indexOf(kw)
        while (idx >= 0) {
            addStyle(SpanStyle(color = keywordColor, fontWeight = FontWeight.Bold), idx, idx + kw.length)
            idx = line.indexOf(kw, idx + kw.length)
        }
    }
    val typeRegex = Regex("L[a-zA-Z0-9_/]+;|\\([a-zA-Z0-9_/;]+\\)V")
    typeRegex.findAll(line).forEach { m ->
        addStyle(SpanStyle(color = typeColor), m.range.first, m.range.last + 1)
    }
    if (line.isEmpty()) {
        addStyle(SpanStyle(color = defaultColor), 0, 0)
    }
}
