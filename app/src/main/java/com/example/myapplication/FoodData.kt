package com.example.myapplication

data class FoodItem(
    val name: String,
    val caloriesPer100g: Int,
    val proteinPer100g: Float,
    val fatPer100g: Float,
    val searchKeywords: List<String> = emptyList()
)

object FoodDatabase {
    val items = listOf(
        // Fruits
        FoodItem("Orange", 47, 0.9f, 0.1f, listOf("Orange", "Citrus", "Fruit")),
        FoodItem("Apple", 52, 0.3f, 0.2f, listOf("Apple", "Fruit")),
        FoodItem("Banana", 89, 1.1f, 0.3f, listOf("Banana", "Fruit")),
        FoodItem("Avocado", 160, 2.0f, 15.0f, listOf("Avocado", "Fruit")),
        FoodItem("Strawberry", 32, 0.7f, 0.3f, listOf("Strawberry", "Berry", "Fruit")),
        FoodItem("Grapes", 69, 0.7f, 0.2f, listOf("Grapes", "Grape", "Fruit")),
        // Vegetables
        FoodItem("Broccoli", 34, 2.8f, 0.4f, listOf("Broccoli", "Vegetable")),
        FoodItem("Carrot", 41, 0.9f, 0.2f, listOf("Carrot", "Vegetable")),
        FoodItem("Tomato", 18, 0.9f, 0.2f, listOf("Tomato", "Vegetable", "Fruit")),
        // Meat & Protein
        FoodItem("Chicken Breast", 165, 31.0f, 3.6f, listOf("Meat", "Chicken")),
        FoodItem("Beef (Sirloin)", 250, 26.0f, 15.0f, listOf("Beef", "Meat", "Steak")),
        FoodItem("Salmon", 208, 20.0f, 13.0f, listOf("Fish", "Salmon", "Seafood")),
        FoodItem("Egg", 155, 13.0f, 11.0f, listOf("Egg")),
        // Carbs
        FoodItem("Rice (White)", 130, 2.7f, 0.3f, listOf("Rice", "Grain")),
        FoodItem("Bread", 265, 9.0f, 3.2f, listOf("Bread", "Bakery", "Toast")),
        FoodItem("Pasta", 131, 5.0f, 1.1f, listOf("Pasta", "Noodle", "Spaghetti")),
        // Snacks
        FoodItem("Mixed Nuts", 607, 20.0f, 54.0f, listOf("Nut", "Peanut", "Almond", "Cashew")),
        FoodItem("Taco", 226, 9.0f, 13.0f, listOf("Taco", "Tortilla"))
    )
}
