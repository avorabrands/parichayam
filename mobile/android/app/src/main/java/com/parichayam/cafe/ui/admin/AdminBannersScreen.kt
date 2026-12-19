@file:OptIn(ExperimentalMaterial3Api::class)

package com.parichayam.cafe.ui.admin

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.parichayam.cafe.data.model.Banner
import com.parichayam.cafe.ui.components.*
import com.parichayam.cafe.ui.theme.*
import kotlinx.coroutines.launch

/** Where a banner's tap leads. Stored as the banner's "action". */
private val BANNER_ACTIONS = listOf(
    "menu" to "Full menu",
    "combos" to "Combos & meal deals",
    "cat/nvb" to "Non-veg biryani",
    "cat/vb" to "Veg biryani",
    "cat/st" to "Starters",
    "cat/rm" to "Milkshakes",
    "booking" to "Book a table / party",
)

/** Admin: the swiping offer banners at the top of the app and website. */
@Composable
fun AdminBannersScreen(vm: AdminViewModel, onBack: () -> Unit) {
    val live by vm.banners.collectAsState()
    val busy by vm.busy.collectAsState()
    val scope = rememberCoroutineScope()
    val host = remember { SnackbarHostState() }
    AdminErrorSnackbar(vm, host)
    val list = remember { mutableStateListOf<Banner>() }
    var loaded by remember { mutableStateOf(false) }
    LaunchedEffect(live) { if (!loaded) { list.clear(); list.addAll(live); loaded = true } }
    var photoFor by remember { mutableStateOf(-1) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val i = photoFor
        if (uri != null && i in list.indices) scope.launch {
            vm.uploadPhoto("banner-${System.currentTimeMillis()}", uri)?.let { url -> list[i] = list[i].copy(image = url) }
        }
    }
    val valid = list.all { it.title.isNotBlank() }
    Scaffold(containerColor = Canvas, topBar = { BackTopBar("Home banners", onBack) }, snackbarHost = { SnackbarHost(host) },
        bottomBar = {
            Surface(shadowElevation = 8.dp, color = CardColor) {
                Box(Modifier.navigationBarsPadding().padding(16.dp)) {
                    PrimaryButton(if (list.isEmpty()) "Save (use built-in banners)" else "Save banners", enabled = valid && busy == null, loading = busy == "banners", onClick = {
                        scope.launch { if (vm.saveBanners(list.map { it.copy(title = it.title.trim(), subtitle = it.subtitle.trim()) })) host.showSnackbar("Saved. Customers see the new banners right away.") }
                    })
                }
            }
        }) { pad ->
        LazyColumn(Modifier.padding(pad).imePadding(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Text("These swipe at the top of the app and the ordering website. Use a wide (landscape) photo; the left side gets dark so the words stay readable.",
                    style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            itemsIndexed(list) { i, b ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        // Preview, as customers see it.
                        Box(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(16.dp))) {
                            FoodImage(b.image, null, Modifier.matchParentSize())
                            Box(Modifier.matchParentSize().background(Brush.horizontalGradient(listOf(ForestDark.copy(alpha = .9f), ForestDark.copy(alpha = .35f), Color.Transparent))))
                            Column(Modifier.align(Alignment.CenterStart).padding(16.dp).fillMaxWidth(0.66f)) {
                                Text(b.title.ifBlank { "Title" }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = Color.White)
                                if (b.subtitle.isNotBlank()) Text(b.subtitle, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = .85f), maxLines = 2)
                            }
                            FilledTonalButton(onClick = { photoFor = i; picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                enabled = busy != "photo", modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)) {
                                if (busy == "photo" && photoFor == i) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Icon(Icons.Outlined.Image, null)
                                Spacer(Modifier.width(6.dp)); Text("Photo")
                            }
                        }
                        OutlinedTextField(b.title, { list[i] = b.copy(title = it.take(40)) }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("e.g. Weekend Combo ₹249") })
                        OutlinedTextField(b.subtitle, { list[i] = b.copy(subtitle = it.take(90)) }, label = { Text("Short line (optional)") }, modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("e.g. Biryani + starter + Coke") })
                        var open by remember { mutableStateOf(false) }
                        ExposedDropdownMenuBox(open, { open = it }) {
                            OutlinedTextField(BANNER_ACTIONS.firstOrNull { it.first == b.action }?.second ?: "Full menu", {}, readOnly = true,
                                label = { Text("Tapping opens") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) },
                                modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable))
                            ExposedDropdownMenu(open, { open = false }) {
                                BANNER_ACTIONS.forEach { (a, label) -> DropdownMenuItem(text = { Text(label) }, onClick = { list[i] = b.copy(action = a); open = false }) }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Banner ${i + 1} of ${list.size}", style = MaterialTheme.typography.labelMedium, color = Muted, modifier = Modifier.weight(1f))
                            IconButton(onClick = { list.add(i - 1, list.removeAt(i)) }, enabled = i > 0) { Icon(Icons.Outlined.ArrowUpward, "Move up") }
                            IconButton(onClick = { list.add(i + 1, list.removeAt(i)) }, enabled = i < list.lastIndex) { Icon(Icons.Outlined.ArrowDownward, "Move down") }
                            IconButton(onClick = { list.removeAt(i) }) { Icon(Icons.Outlined.Delete, "Remove banner", tint = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
            item {
                OutlinedButton(onClick = { list.add(Banner("", "", "file:///android_asset/brand/hero.jpg", "menu")) }, enabled = list.size < 8, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Add, null); Spacer(Modifier.width(6.dp)); Text("Add banner")
                }
            }
        }
    }
}
