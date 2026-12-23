package com.niamo.nmanager.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.niamo.nmanager.settings.AppLogoDesign
import com.niamo.nmanager.settings.LauncherIconCatalog
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.components.NManagerLogoImage
import com.niamo.nmanager.ui.components.VipBadgeChip
import com.niamo.nmanager.vip.VipFeature
import com.niamo.nmanager.vip.VipManager
import kotlinx.coroutines.launch

@Composable
fun AppIconStudioScreen(viewModel: NManagerViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val vipStatus by VipManager.status.collectAsStateWithLifecycle()

    var pendingLogoId by remember(settings.selectedLogoId) { mutableStateOf(settings.selectedLogoId) }
    val pendingDesign = LauncherIconCatalog.findByIdOrNull(pendingLogoId)

    BackHandler { viewModel.closeViewer() }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Surface(tonalElevation = 2.dp, color = MaterialTheme.colorScheme.surfaceContainer) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { viewModel.closeViewer() }, modifier = Modifier.testTag("icon_studio_back_btn")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("App Icon Studio", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Default / Current + 12 original N Manager logos", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(
                    onClick = {
                        pendingLogoId = LauncherIconCatalog.DEFAULT_ID
                        scope.launch {
                            LauncherIconCatalog.applyLauncherIcon(context, LauncherIconCatalog.DEFAULT_ID)
                            viewModel.settingsRepo.update { it.copy(selectedLogoId = LauncherIconCatalog.DEFAULT_ID) }
                            viewModel.showToast("Reset to default N Manager launcher icon")
                        }
                    },
                    modifier = Modifier.testTag("icon_studio_reset_btn")
                ) {
                    Icon(Icons.Default.RestartAlt, contentDescription = "Reset Icon")
                }
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 112.dp),
            contentPadding = PaddingValues(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // Hero preview card
            item(span = { GridItemSpan(maxLineSpan) }) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(84.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .border(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f), RoundedCornerShape(20.dp))
                            ) {
                                NManagerLogoImage(
                                    logoId = pendingLogoId,
                                    contentDescription = pendingDesign?.title ?: "Default",
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    pendingDesign?.title ?: "Default Adaptive",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    pendingDesign?.styleTag ?: "Classic Launcher Icon",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    pendingDesign?.description ?: "Original built-in N Manager adaptive icon.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Text(
                            "Applying synchronizes your Android Launcher Icon (via Activity Alias), Splash Screen logo, and in-app drawer branding.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = {
                                    pendingLogoId = LauncherIconCatalog.DEFAULT_ID
                                    scope.launch {
                                        LauncherIconCatalog.applyLauncherIcon(context, LauncherIconCatalog.DEFAULT_ID)
                                            .onSuccess {
                                                viewModel.settingsRepo.update { it.copy(selectedLogoId = LauncherIconCatalog.DEFAULT_ID) }
                                                viewModel.showToast("Default icon restored")
                                            }
                                            .onFailure { viewModel.showToast("Icon reset failed: ${it.message}") }
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Reset")
                            }
                            Button(
                                onClick = {
                                    val targetId = pendingLogoId
                                    if (VipManager.isLogoLocked(targetId)) {
                                        viewModel.openVipGate(VipFeature.PREMIUM_LOGOS)
                                        return@Button
                                    }
                                    scope.launch {
                                        LauncherIconCatalog.applyLauncherIcon(context, targetId)
                                            .onSuccess {
                                                viewModel.settingsRepo.update { it.copy(selectedLogoId = targetId) }
                                                val title = LauncherIconCatalog.findByIdOrNull(targetId)?.title ?: "Default"
                                                viewModel.showToast("Applied '$title' icon. Launcher may take a moment to refresh.")
                                            }
                                            .onFailure { err ->
                                                viewModel.showToast("Failed to switch icon: ${err.message}")
                                            }
                                    }
                                },
                                modifier = Modifier.weight(1f).testTag("icon_studio_apply_btn")
                            ) {
                                Text(
                                    when {
                                        VipManager.isLogoLocked(pendingLogoId) -> "Unlock VIP"
                                        pendingLogoId == settings.selectedLogoId -> "Re-Apply"
                                        else -> "Apply Icon"
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Default option card
            item {
                val isSelected = pendingLogoId == LauncherIconCatalog.DEFAULT_ID
                val isActive = settings.selectedLogoId == LauncherIconCatalog.DEFAULT_ID
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .border(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable { pendingLogoId = LauncherIconCatalog.DEFAULT_ID }
                        .testTag("logo_item_default")
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Android, contentDescription = "Default", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp))
                            if (isActive) {
                                Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = "Active",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(20.dp)
                                )
                            }
                        }
                        Text("Default", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        Text(if (isActive) "Current" else "Original", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }

            // All 12+ original logo designs
            items(LauncherIconCatalog.logos, key = { it.id }) { design: AppLogoDesign ->
                val isSelected = pendingLogoId == design.id
                val isActive = settings.selectedLogoId == design.id
                val isLocked = remember(design.id, vipStatus) { VipManager.isLogoLocked(design.id) }
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .border(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable {
                            if (isLocked) {
                                viewModel.openVipGate(VipFeature.PREMIUM_LOGOS)
                                return@clickable
                            }
                            pendingLogoId = design.id
                        }
                        .testTag("logo_item_${design.id}")
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(12.dp))
                        ) {
                            Image(
                                painter = painterResource(id = design.drawableRes),
                                contentDescription = design.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            if (isLocked) {
                                VipBadgeChip(modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
                            } else if (isActive) {
                                Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = "Active",
                                    tint = Color(design.accentHex),
                                    modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(20.dp)
                                )
                            }
                        }
                        Text(
                            design.title,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            design.styleTag,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}
