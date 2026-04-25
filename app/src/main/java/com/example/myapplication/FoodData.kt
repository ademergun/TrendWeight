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
        FoodItem("Apple (Fuji)", 52, 0.3f, 0.2f, listOf("Apple", "Fruit")),
        FoodItem("Banana", 89, 1.1f, 0.3f, listOf("Banana", "Fruit")),
        FoodItem("Chicken Breast", 165, 31.0f, 3.6f, listOf("Meat", "Chicken")),
        FoodItem("Rice (White)", 130, 2.7f, 0.3f, listOf("Rice", "Grain")),
        FoodItem("Taco", 226, 9.0f, 13.0f, listOf("Taco", "Mexican", "Tortilla")),
        FoodItem("Mixed Nuts", 607, 20.0f, 54.0f, listOf("Nut", "Peanut", "Almond", "Cashew")),
        FoodItem("Shepherd's Pie", 120, 7.0f, 6.0f, listOf("Dish", "Casserole", "Meat pie", "Pie")),
        FoodItem("Beef (Sirloin)", 250, 26.0f, 15.0f, listOf("Beef", "Meat")),
        FoodItem("Broccoli", 34, 2.8f, 0.4f, listOf("Broccoli", "Vegetable")),
        FoodItem("Salmon", 208, 20.0f, 13.0f, listOf("Fish", "Salmon"))
    )
}
