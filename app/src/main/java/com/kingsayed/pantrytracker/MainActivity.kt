package com.kingsayed.pantrytracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.kingsayed.pantrytracker.data.GroceryItem
import com.kingsayed.pantrytracker.data.PantryDatabase
import com.kingsayed.pantrytracker.data.PantryRepository
import com.kingsayed.pantrytracker.data.StockChange
import com.kingsayed.pantrytracker.data.lookupProductName
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.UUID

private typealias ScanLauncher =
    (onBarcode: (String) -> Unit, onError: (String) -> Unit) -> Unit

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repository = PantryRepository(PantryDatabase.getInstance(applicationContext))
        setContent {
            PantryApp(
                repository = repository,
                launchScanner = { onBarcode, onError -> launchBarcodeScanner(onBarcode, onError) }
            )
        }
    }

    private fun launchBarcodeScanner(onBarcode: (String) -> Unit, onError: (String) -> Unit) {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_EAN_13,
                Barcode.FORMAT_EAN_8,
                Barcode.FORMAT_UPC_A,
                Barcode.FORMAT_UPC_E,
                Barcode.FORMAT_CODE_128,
                Barcode.FORMAT_QR_CODE
            )
            .build()

        GmsBarcodeScanning.getClient(this, options)
            .startScan()
            .addOnSuccessListener { barcode ->
                val value = barcode.rawValue?.trim()
                when {
                    value.isNullOrBlank() ->
                        onError("No readable code found. Try again or add the item manually.")
                    value.length > 128 ->
                        onError("That code is too long to save. Add the product manually instead.")
                    else -> onBarcode(value)
                }
            }
            .addOnFailureListener { error ->
                if ((error as? ApiException)?.statusCode != CommonStatusCodes.CANCELED) {
                    onError("Barcode scanner is unavailable. Add the item manually instead.")
                }
            }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PantryApp(repository: PantryRepository, launchScanner: ScanLauncher) {
    val pantryItems by repository.observeItems().collectAsStateWithLifecycle(initialValue = emptyList())
    val restockItems by repository.observeRestockItems().collectAsStateWithLifecycle(initialValue = emptyList())
    val monthStart = remember {
        Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    val usageEvents by repository.observeUsageSince(monthStart)
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val usageByBarcode = remember(usageEvents) { usageEvents.groupingBy { it.barcode }.eachCount() }
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedTab by remember { mutableIntStateOf(0) }
    var pendingBarcode by remember { mutableStateOf<String?>(null) }
    var suggestedName by remember { mutableStateOf<String?>(null) }
    var lookupNotice by remember { mutableStateOf<String?>(null) }
    var scannedItem by remember { mutableStateOf<GroceryItem?>(null) }
    var lookingUp by remember { mutableStateOf(false) }

    val background = Color(0xFFF6F7F1)
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Color(0xFF276749),
            onPrimary = Color.White,
            secondary = Color(0xFF52796F),
            background = background,
            surface = Color.White,
            error = Color(0xFFB42318)
        )
    ) {
        Scaffold(
            containerColor = background,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("Pantry Tracker", fontWeight = FontWeight.Bold)
                            Text(
                                "Your home stock, without rewriting the list",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                )
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
            floatingActionButton = {
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    FloatingActionButton(
                        onClick = {
                            launchScanner(
                                { code ->
                                    scope.launch {
                                        val existing = repository.findItem(code)
                                        if (existing != null) {
                                            scannedItem = existing
                                            return@launch
                                        }
                                        pendingBarcode = code
                                        suggestedName = null
                                        lookupNotice = null
                                        lookingUp = true
                                        val lookup = lookupProductName(code)
                                        suggestedName = lookup.name
                                        lookupNotice = lookup.notice
                                        lookingUp = false
                                    }
                                },
                                { error ->
                                    scope.launch { snackbarHostState.showSnackbar(error) }
                                }
                            )
                        },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = Color.White
                    ) {
                        Text("Scan", modifier = Modifier.padding(horizontal = 12.dp))
                    }
                    FloatingActionButton(
                        onClick = {
                            pendingBarcode = "manual:${UUID.randomUUID()}"
                            suggestedName = null
                            lookupNotice = null
                        },
                        containerColor = Color.White,
                        contentColor = MaterialTheme.colorScheme.primary
                    ) {
                        Text("Add", modifier = Modifier.padding(horizontal = 12.dp))
                    }
                }
            },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Text("🏠") },
                        label = { Text("Pantry") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Text("🛒") },
                        label = { Text("Buy list (${restockItems.size})") }
                    )
                }
            }
        ) { padding ->
            val visibleItems = if (selectedTab == 0) pantryItems else restockItems
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 16.dp,
                    top = 12.dp,
                    end = 16.dp,
                    bottom = 100.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    SummaryCard(
                        totalItems = pantryItems.size,
                        lowStock = restockItems.size,
                        usedThisMonth = usageEvents.sumOf { -it.delta }
                    )
                }
                if (visibleItems.isEmpty()) {
                    item {
                        EmptyState(
                            title = if (selectedTab == 0) "Your pantry is empty" else "Nothing to restock",
                            message = if (selectedTab == 0) {
                                "Scan a pack or add a grocery item. Name it once and future scans will recognize it."
                            } else {
                                "Items appear here automatically when stock reaches their restock level."
                            }
                        )
                    }
                }
                items(visibleItems, key = { it.barcode }) { item ->
                    GroceryItemCard(
                        item = item,
                        usedThisMonth = usageByBarcode[item.barcode] ?: 0,
                        isRestockList = selectedTab == 1,
                        onAddPack = {
                            scope.launch {
                                repository.adjustStock(item.barcode, 1)
                            }
                        },
                        onEmptyPack = {
                            scope.launch {
                                when (repository.adjustStock(item.barcode, -1)) {
                                    StockChange.UPDATED -> Unit
                                    StockChange.ALREADY_EMPTY ->
                                        snackbarHostState.showSnackbar("${item.name} is already out of stock.")
                                    StockChange.NOT_FOUND ->
                                        snackbarHostState.showSnackbar("This item is no longer in your pantry.")
                                }
                            }
                        }
                    )
                }
            }
        }
    }

    pendingBarcode?.let { barcode ->
        AddItemDialog(
            barcode = barcode,
            suggestedName = suggestedName,
            lookupNotice = if (lookingUp) "Looking up product…" else lookupNotice,
            onDismiss = {
                pendingBarcode = null
                suggestedName = null
                lookupNotice = null
            },
            onSave = { name, category, quantity, reorderAt ->
                scope.launch {
                    val added = repository.addItem(barcode, name, category, quantity, reorderAt)
                    pendingBarcode = null
                    if (added) {
                        snackbarHostState.showSnackbar("$name added to your pantry.")
                    } else {
                        scannedItem = repository.findItem(barcode)
                        snackbarHostState.showSnackbar("That barcode is already saved.")
                    }
                }
            }
        )
    }

    scannedItem?.let { item ->
        ScanActionDialog(
            item = item,
            onDismiss = { scannedItem = null },
            onAddPack = {
                scope.launch {
                    repository.adjustStock(item.barcode, 1)
                    scannedItem = null
                    snackbarHostState.showSnackbar("Added one ${item.name} pack.")
                }
            },
            onEmptyPack = {
                scope.launch {
                    when (repository.adjustStock(item.barcode, -1)) {
                        StockChange.UPDATED -> snackbarHostState.showSnackbar("Marked one ${item.name} pack empty.")
                        StockChange.ALREADY_EMPTY ->
                            snackbarHostState.showSnackbar("${item.name} is already out of stock.")
                        StockChange.NOT_FOUND ->
                            snackbarHostState.showSnackbar("This item is no longer in your pantry.")
                    }
                    scannedItem = null
                }
            }
        )
    }
}

@Composable
private fun SummaryCard(totalItems: Int, lowStock: Int, usedThisMonth: Int) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFE4F1E7))
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Text("At a glance", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                SummaryValue("Products", totalItems.toString())
                SummaryValue("To restock", lowStock.toString())
                SummaryValue("Used this month", usedThisMonth.toString())
            }
        }
    }
}

@Composable
private fun SummaryValue(label: String, value: String) {
    Column {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun GroceryItemCard(
    item: GroceryItem,
    usedThisMonth: Int,
    isRestockList: Boolean,
    onAddPack: () -> Unit,
    onEmptyPack: () -> Unit
) {
    val packsNeeded = packsToRestock(item.quantity, item.reorderAt)
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(Modifier.weight(1f)) {
                    Text(item.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(item.category, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    if (isRestockList) "Buy $packsNeeded" else "${item.quantity} in stock",
                    color = if (packsNeeded > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Used $usedThisMonth ${if (usedThisMonth == 1) "pack" else "packs"} this month",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onAddPack) { Text("＋ Add pack") }
                if (!isRestockList) {
                    TextButton(onClick = onEmptyPack, enabled = item.quantity > 0) {
                        Text("Mark empty")
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyState(title: String, message: String) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ScanActionDialog(
    item: GroceryItem,
    onDismiss: () -> Unit,
    onAddPack: () -> Unit,
    onEmptyPack: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(item.name) },
        text = { Text("You have ${item.quantity} packs. What does this scan mean?") },
        confirmButton = {
            TextButton(onClick = onAddPack) { Text("Add one pack") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onEmptyPack, enabled = item.quantity > 0) { Text("Mark one empty") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
private fun AddItemDialog(
    barcode: String,
    suggestedName: String?,
    lookupNotice: String?,
    onDismiss: () -> Unit,
    onSave: (name: String, category: String, quantity: Int, reorderAt: Int) -> Unit
) {
    var name by remember(barcode, suggestedName) { mutableStateOf(suggestedName.orEmpty()) }
    var category by remember(barcode) { mutableStateOf("") }
    var quantity by remember(barcode) { mutableStateOf("1") }
    var reorderAt by remember(barcode) { mutableStateOf("0") }
    var error by remember(barcode) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (barcode.startsWith("manual:")) "Add pantry item" else "Save this product") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (lookupNotice != null) {
                    Text(lookupNotice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(100) },
                    label = { Text("Product name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it.take(60) },
                    label = { Text("Category (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = quantity,
                        onValueChange = { quantity = it.filter { char -> char in '0'..'9' } },
                        label = { Text("Packs now") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = reorderAt,
                        onValueChange = { reorderAt = it.filter { char -> char in '0'..'9' } },
                        label = { Text("Restock at") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (error != null) {
                    Text(error.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val parsedQuantity = quantity.toIntOrNull()
                val parsedReorderAt = reorderAt.toIntOrNull()
                if (name.isBlank()) {
                    error = "Enter a product name."
                } else if (parsedQuantity == null || parsedReorderAt == null) {
                    error = "Enter valid pack counts."
                } else {
                    onSave(name.trim(), category.trim(), parsedQuantity, parsedReorderAt)
                }
            }) {
                Text("Save item")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

fun packsToRestock(quantity: Int, reorderAt: Int): Int =
    (reorderAt + 1 - quantity).coerceAtLeast(0)
