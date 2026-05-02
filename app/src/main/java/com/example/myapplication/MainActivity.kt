package com.example.myapplication

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.myapplication.ui.theme.MyApplicationTheme
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeler
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {

    private val viewModel: BleViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MyApplicationTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    MainNavigation(viewModel)
                }
            }
        }
    }
}

@Composable
fun MainNavigation(viewModel: BleViewModel) {
    var currentTab by remember { mutableIntStateOf(0) }

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = currentTab == 0,
                    onClick = { currentTab = 0 },
                    icon = { Icon(Icons.Default.Home, contentDescription = null) },
                    label = { Text("Home") }
                )
                NavigationBarItem(
                    selected = currentTab == 1,
                    onClick = { currentTab = 1 },
                    icon = { Icon(Icons.Default.History, contentDescription = null) },
                    label = { Text("Journal") }
                )
            }
        }
    ) { padding ->
        Box(modifier = Modifier.padding(padding)) {
            if (currentTab == 0) HomeScreen(viewModel) else JournalScreen(viewModel)
        }
    }
}

@Composable
fun HomeScreen(viewModel: BleViewModel) {
    val mode by viewModel.appMode.collectAsState()

    AnimatedContent(
        targetState = mode,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "mode_switch"
    ) { currentMode ->
        when (currentMode) {
            AppMode.SELECTION -> ModeSelectionScreen(viewModel)
            AppMode.BODY_COMPOSITION -> BodyWeightScreen(viewModel)
            AppMode.FOOD_SCANNER -> FoodAiScannerScreen(viewModel)
        }
    }
}

@Composable
fun ModeSelectionScreen(viewModel: BleViewModel) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Welcome to AI Health", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("Choose your action", color = Color.Gray)
        Spacer(modifier = Modifier.height(48.dp))
        ModeCard(
            title = "Measure Body Weight",
            subtitle = "Connect to your smart scale",
            icon = Icons.Default.MonitorWeight,
            color = MaterialTheme.colorScheme.primaryContainer,
            onClick = { viewModel.setMode(AppMode.BODY_COMPOSITION) }
        )
        Spacer(modifier = Modifier.height(20.dp))
        ModeCard(
            title = "Scan Food",
            subtitle = "Identify food and track calories",
            icon = Icons.Default.Camera,
            color = MaterialTheme.colorScheme.secondaryContainer,
            onClick = { viewModel.setMode(AppMode.FOOD_SCANNER) }
        )
    }
}

@Composable
fun ModeCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    color: Color,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth().height(120.dp).clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = color),
        shape = RoundedCornerShape(24.dp)
    ) {
        Row(
            modifier = Modifier.padding(20.dp).fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(56.dp).background(Color.White.copy(alpha = 0.5f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(32.dp))
            }
            Spacer(modifier = Modifier.width(20.dp))
            Column {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(subtitle, fontSize = 14.sp, color = Color.DarkGray)
            }
        }
    }
}

@Composable
fun BodyWeightScreen(viewModel: BleViewModel) {
    val context = LocalContext.current
    val weightKg by viewModel.bodyWeightKg.collectAsState()
    val isLbs by viewModel.isLbs.collectAsState()
    val connectionState by viewModel.connectionState.collectAsState()

    val displayWeight = if (isLbs) weightKg * 2.20462f else weightKg
    val displayUnit = if (isLbs) "LBS" else "KG"

    val blePermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.all { it }) {
            viewModel.startScanning()
        } else {
            Toast.makeText(context, "Bluetooth permission required", Toast.LENGTH_SHORT).show()
        }
    }

    fun scanWithPermission() {
        if (blePermissions.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }) {
            viewModel.startScanning()
        } else {
            permissionLauncher.launch(blePermissions)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { viewModel.setMode(AppMode.SELECTION) }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
            }
            Text("Body Weight", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        Spacer(modifier = Modifier.height(60.dp))
        Text(
            text = "%.1f".format(displayWeight),
            fontSize = 100.sp,
            fontWeight = FontWeight.Black,
            color = MaterialTheme.colorScheme.primary
        )
        Text(displayUnit, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.Gray)
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("KG", fontWeight = if (!isLbs) FontWeight.Bold else FontWeight.Normal,
                color = if (!isLbs) MaterialTheme.colorScheme.primary else Color.Gray)
            Switch(
                checked = isLbs,
                onCheckedChange = { viewModel.toggleWeightUnit() },
                modifier = Modifier.padding(horizontal = 12.dp)
            )
            Text("LBS", fontWeight = if (isLbs) FontWeight.Bold else FontWeight.Normal,
                color = if (isLbs) MaterialTheme.colorScheme.primary else Color.Gray)
        }
        Spacer(modifier = Modifier.height(48.dp))
        Card(
            colors = CardDefaults.cardColors(
                containerColor = if (connectionState == "Connected") Color(0xFFE8F5E9) else Color(0xFFF5F5F5)
            )
        ) {
            Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.Bluetooth,
                    contentDescription = null,
                    tint = if (connectionState == "Connected") Color(0xFF4CAF50) else Color.Gray
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(connectionState, fontWeight = FontWeight.Medium)
            }
        }
        Spacer(modifier = Modifier.weight(1f))
        Button(
            onClick = { scanWithPermission() },
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(16.dp)
        ) {
            Text("CONNECT TO SCALE")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoodAiScannerScreen(viewModel: BleViewModel) {
    val context = LocalContext.current
    val weightGrams by viewModel.weightGrams.collectAsState()
    val selectedFood by viewModel.selectedFood.collectAsState()
    val cameraSuggestions by viewModel.cameraSuggestions.collectAsState()
    var showCamera by remember { mutableStateOf(true) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (!isGranted) Toast.makeText(context, "Camera permission required", Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(Unit) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.padding(16.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { viewModel.setMode(AppMode.SELECTION) }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
            }
            Text("Food Scanner", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }

        if (showCamera) {
            Box(modifier = Modifier.height(250.dp).fillMaxWidth()) {
                CameraPreview(onFoodDetected = { labels -> viewModel.onFoodDetected(labels) })
                IconButton(
                    onClick = { showCamera = false },
                    modifier = Modifier.align(Alignment.TopEnd).padding(16.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.Black.copy(alpha = 0.5f))
                ) {
                    Icon(Icons.Default.Close, contentDescription = null, tint = Color.White)
                }
            }
        }

        // Camera suggestions — tap the correct food when ML Kit only detects a category
        if (cameraSuggestions.isNotEmpty() && selectedFood == null) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text("Is it one of these?", style = MaterialTheme.typography.labelLarge, color = Color.Gray)
                Spacer(modifier = Modifier.height(6.dp))
                // Wrap chips across multiple rows so all suggestions are visible
                val rows = cameraSuggestions.chunked(3)
                rows.forEach { rowItems ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowItems.forEach { food ->
                            SuggestionChip(
                                onClick = { viewModel.selectFood(food); showCamera = false },
                                label = { Text(food.name) }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }
            }
        }

        Column(modifier = Modifier.padding(16.dp)) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Column(modifier = Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (selectedFood == null) "Point camera at food" else "Detected: ${selectedFood!!.name}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (selectedFood != null) {
                        val calories = (weightGrams / 100f) * selectedFood!!.caloriesPer100g
                        Text(
                            text = "${calories.toInt()} kcal",
                            fontSize = 48.sp,
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Button(onClick = {
                            viewModel.saveCurrentEntry()
                            Toast.makeText(context, "Saved to Journal!", Toast.LENGTH_SHORT).show()
                        }) {
                            Text("LOG THIS MEAL")
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            Text("Estimated Weight: ${weightGrams.roundToInt()}g", fontWeight = FontWeight.Bold)
            Slider(
                value = weightGrams,
                onValueChange = { viewModel.setWeight(it) },
                valueRange = 10f..1000f,
                steps = 99
            )

            Text("Manual Search", style = MaterialTheme.typography.labelLarge, color = Color.Gray)
            LazyColumn(modifier = Modifier.weight(1f)) {
                items(FoodDatabase.items) { food ->
                    ListItem(
                        headlineContent = { Text(food.name) },
                        supportingContent = { Text("${food.caloriesPer100g} kcal / 100g") },
                        modifier = Modifier.clickable {
                            viewModel.selectFood(food)
                            showCamera = false
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun JournalScreen(viewModel: BleViewModel) {
    val history by viewModel.foodHistory.collectAsState()
    val totalCalories = history.sumOf { it.calories }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Daily Journal", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("Today's Total: $totalCalories kcal", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(16.dp))
        LazyColumn(modifier = Modifier.weight(1f)) {
            items(history) { entry ->
                val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(entry.timestamp))
                ListItem(
                    headlineContent = { Text(entry.foodName) },
                    supportingContent = { Text("${entry.weightGrams.toInt()}g • $time") },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${entry.calories} kcal", fontWeight = FontWeight.Bold)
                            IconButton(onClick = { viewModel.deleteEntry(entry) }) {
                                Icon(Icons.Default.Delete, contentDescription = null, tint = Color.Red)
                            }
                        }
                    }
                )
            }
        }
        if (history.isNotEmpty()) {
            TextButton(
                onClick = { viewModel.clearHistory() },
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Text("CLEAR ALL DATA", color = Color.Red)
            }
        }
    }
}

// Labeler is created once per composition — NOT inside the analyzer callback
@Composable
fun CameraPreview(onFoodDetected: (Map<String, Float>) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    val previewView = remember { PreviewView(context) }
    val labeler = remember { ImageLabeling.getClient(ImageLabelerOptions.DEFAULT_OPTIONS) }
    val lastAnalyzedMs = remember { AtomicLong(0L) }

    LaunchedEffect(Unit) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }
            val imageAnalysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also {
                    it.setAnalyzer(cameraExecutor) { imageProxy ->
                        val now = System.currentTimeMillis()
                        if (now - lastAnalyzedMs.get() >= 1000L) {
                            lastAnalyzedMs.set(now)
                            processImageProxy(imageProxy, labeler, onFoodDetected)
                        } else {
                            imageProxy.close()
                        }
                    }
                }
            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(
                    lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageAnalysis
                )
            } catch (e: Exception) {
                Log.e("Camera", "Binding failed", e)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    AndroidView({ previewView }, modifier = Modifier.fillMaxSize())
}

@SuppressLint("UnsafeOptInUsageError")
private fun processImageProxy(
    imageProxy: ImageProxy,
    labeler: ImageLabeler,
    onFoodDetected: (Map<String, Float>) -> Unit
) {
    val mediaImage = imageProxy.image
    if (mediaImage != null) {
        val image = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
        labeler.process(image)
            .addOnSuccessListener { labels ->
                // Pass label text → confidence score so ViewModel can match properly
                val labelMap = labels.associate { it.text to it.confidence }
                onFoodDetected(labelMap)
            }
            .addOnCompleteListener { imageProxy.close() }
    } else {
        imageProxy.close()
    }
}
