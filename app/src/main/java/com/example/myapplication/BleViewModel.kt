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

    private val _selectedFood = MutableStateFlow<FoodItem?>(null)
    val selectedFood = _selectedFood.asStateFlow()

    val foodHistory: StateFlow<List<FoodEntry>> = foodDao.getAllEntries()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    fun setMode(mode: AppMode) {
        _appMode.value = mode
        if (mode == AppMode.BODY_COMPOSITION) {
            bleManager.startScan()
        }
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

        val genericLabels = setOf("food", "produce", "fruit", "dish", "ingredient",
            "cuisine", "recipe", "fast food", "vegetable", "snack", "junk food")

        val bestMatch = FoodDatabase.items.mapNotNull { item ->
            val matchScore = labels.entries
                .filter { (label, confidence) ->
                    val clean = label.lowercase().trim()
                    if (clean in genericLabels || confidence < 0.25f) return@filter false
                    item.name.lowercase().contains(clean) ||
                        clean.contains(item.name.lowercase().split(" ").first()) ||
                        item.searchKeywords.any { kw ->
                            clean.contains(kw.lowercase()) || kw.lowercase().contains(clean)
                        }
                }
                .maxOfOrNull { it.value }

            if (matchScore != null) item to matchScore else null
        }.maxByOrNull { it.second }

        // Lowered threshold to 0.45 — ML Kit food labels rarely exceed 70%
        if (bestMatch != null && bestMatch.second >= 0.45f) {
            if (_selectedFood.value != bestMatch.first) {
                Log.d("FOOD_AI", "Matched: ${bestMatch.first.name} (${(bestMatch.second * 100).toInt()}%)")
                _selectedFood.value = bestMatch.first
            }
        } else {
            // Clear when nothing confident is in frame
            _selectedFood.value = null
        }
    }

    override fun onCleared() {
        super.onCleared()
        bleManager.disconnect()
    }
}
