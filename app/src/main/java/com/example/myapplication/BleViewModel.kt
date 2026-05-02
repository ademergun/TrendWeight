package com.example.myapplication

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

enum class AppMode {
    SELECTION, BODY_COMPOSITION, FOOD_SCANNER
}

class BleViewModel(application: Application) : AndroidViewModel(application) {

    private val bleManager = ScaleBleManager(application)
    private val db = AppDatabase.getDatabase(application)
    private val foodDao = db.foodDao()

    private val _appMode = MutableStateFlow(AppMode.SELECTION)
    val appMode = _appMode.asStateFlow()

    val connectionState = bleManager.connectionState

    private val _manualWeightGrams = MutableStateFlow(100f)
    val weightGrams: StateFlow<Float> = merge(
        _manualWeightGrams,
        bleManager.weightGrams
    ).stateIn(viewModelScope, SharingStarted.Eagerly, 100f)

    val bodyWeightKg = bleManager.weightGrams
        .map { it / 1000f }
        .stateIn(viewModelScope, SharingStarted.Lazily, 0f)

    private val _isLbs = MutableStateFlow(false)
    val isLbs = _isLbs.asStateFlow()

    fun toggleWeightUnit() {
        _isLbs.value = !_isLbs.value
    }

    private val _selectedFood = MutableStateFlow<FoodItem?>(null)
    val selectedFood = _selectedFood.asStateFlow()

    // Camera suggestions: top matches from the current frame
    private val _cameraSuggestions = MutableStateFlow<List<FoodItem>>(emptyList())
    val cameraSuggestions = _cameraSuggestions.asStateFlow()

    val foodHistory: StateFlow<List<FoodEntry>> = foodDao.getAllEntries()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    fun setMode(mode: AppMode) {
        // Do NOT start scanning here — BodyWeightScreen handles permissions first
        _appMode.value = mode
    }

    fun startScanning() {
        bleManager.startScan()
    }

    fun selectFood(food: FoodItem?) {
        _selectedFood.value = food
    }

    fun setWeight(grams: Float) {
        _manualWeightGrams.value = grams
    }

    fun saveCurrentEntry() {
        val food = _selectedFood.value ?: return
        val currentWeight = weightGrams.value
        val calories = ((currentWeight / 100f) * food.caloriesPer100g).toInt()
        viewModelScope.launch {
            foodDao.insertEntry(
                FoodEntry(
                    foodName = food.name,
                    calories = calories,
                    weightGrams = currentWeight
                )
            )
        }
    }

    fun deleteEntry(entry: FoodEntry) {
        viewModelScope.launch { foodDao.deleteEntry(entry) }
    }

    fun clearHistory() {
        viewModelScope.launch { foodDao.deleteAll() }
    }

    fun onFoodDetected(labels: Map<String, Float>) {
        if (labels.isEmpty()) return

        Log.d("FOOD_AI", "Labels: ${labels.entries.joinToString { "${it.key}(${(it.value * 100).toInt()}%)" }}")

        val irrelevantLabels = setOf("food", "produce", "dish", "ingredient",
            "cuisine", "recipe", "pattern", "plant", "organism", "natural foods")

        // Score every food item against detected labels
        val scored = FoodDatabase.items.mapNotNull { item ->
            val matchScore = labels.entries
                .filter { (label, confidence) ->
                    val clean = label.lowercase().trim()
                    if (clean in irrelevantLabels || confidence < 0.25f) return@filter false
                    item.name.lowercase().contains(clean) ||
                        clean.contains(item.name.lowercase().split(" ").first()) ||
                        item.searchKeywords.any { kw ->
                            clean.contains(kw.lowercase()) || kw.lowercase().contains(clean)
                        }
                }
                .maxOfOrNull { it.value }
            if (matchScore != null) item to matchScore else null
        }.sortedByDescending { it.second }

        // Show ALL matching items so the user can pick the right one
        val suggestions = scored.filter { it.second >= 0.45f }.map { it.first }
        _cameraSuggestions.value = suggestions
        Log.d("FOOD_AI", "Suggestions: ${suggestions.map { it.name }}")

        // Only auto-select if there's a very confident single specific match (>= 0.7)
        val topMatch = scored.firstOrNull()
        if (topMatch != null && topMatch.second >= 0.7f) {
            _selectedFood.value = topMatch.first
        } else if (suggestions.isEmpty()) {
            _selectedFood.value = null
        }
    }

    override fun onCleared() {
        super.onCleared()
        bleManager.disconnect()
    }
}
