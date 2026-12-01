package com.yourstudio.homeassistant.tools

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AssignmentReturn
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocalDrink
import androidx.compose.material.icons.outlined.LocalFlorist
import androidx.compose.material.icons.outlined.LocalLaundryService
import androidx.compose.material.icons.outlined.LocalParking
import androidx.compose.material.icons.outlined.Medication
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Scale
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.runtime.Composable
import com.yourstudio.shared.commonui.ToolContentProvider
import com.yourstudio.shared.commonui.ToolHost
import com.yourstudio.shared.core.tool.ToolCategory
import com.yourstudio.shared.core.tool.ToolDefinition

object HomeTools {
    val Wellbeing = ToolCategory("wellbeing", "Daily care")
    val Kitchen = ToolCategory("kitchen", "Kitchen")
    val Home = ToolCategory("home", "Home")
    val Errands = ToolCategory("errands", "Errands & purchases")
    val categories = listOf(Wellbeing, Kitchen, Home, Errands)

    val all = listOf(
        ToolDefinition("water", "Water Intake", "Daily goal, quick logging and gentle reminders", Wellbeing, Icons.Outlined.LocalDrink,
            keywords = listOf("water", "drink", "hydration", "ml", "glass", "litre"), featured = true),
        ToolDefinition("medicine", "Medicine Reminder", "Dose times, taken or missed, and history", Wellbeing, Icons.Outlined.Medication,
            keywords = listOf("medicine", "pill", "tablet", "dose", "medication", "tablets reminder"), featured = true),
        ToolDefinition("cooking", "Cooking Converter", "Grams, cups, spoons and oven temperatures", Kitchen, Icons.Outlined.Scale,
            keywords = listOf("cups to grams", "grams", "tsp", "tbsp", "cup", "ml", "oven", "gas mark", "fahrenheit", "baking")),
        ToolDefinition("recipe", "Recipe Scaler", "Scale ingredients to any number of servings", Kitchen, Icons.AutoMirrored.Outlined.MenuBook,
            keywords = listOf("recipe", "servings", "portion", "scale", "ingredients", "double recipe")),
        ToolDefinition("inventory", "Home Inventory", "What you own, where it is, with purchase details", Home, Icons.Outlined.Inventory2,
            keywords = listOf("inventory", "belongings", "items", "stuff", "insurance", "storage list")),
        ToolDefinition("plants", "Plant Watering", "Watering schedule and reminders for each plant", Home, Icons.Outlined.LocalFlorist,
            keywords = listOf("plant", "water plants", "garden", "watering", "houseplant")),
        ToolDefinition("laundry", "Laundry Timer", "Washing and drying timers, several at once", Home, Icons.Outlined.LocalLaundryService,
            keywords = listOf("laundry", "washing machine", "dryer", "wash", "timer")),
        ToolDefinition("parking", "Parking Reminder", "Where you parked, floor, slot and paid time", Errands, Icons.Outlined.LocalParking,
            keywords = listOf("parking", "car", "where did i park", "slot", "meter", "vehicle"), featured = true),
        ToolDefinition("warranty", "Warranty Tracker", "Expiry dates, receipts and reminders", Errands, Icons.Outlined.VerifiedUser,
            keywords = listOf("warranty", "guarantee", "receipt", "bill", "invoice", "expiry")),
        ToolDefinition("returns", "Return Date Reminder", "Return deadlines and status for online orders", Errands, Icons.AutoMirrored.Outlined.AssignmentReturn,
            keywords = listOf("return", "refund", "exchange", "order", "deadline", "online shopping")),
    )
}

object HomeContent : ToolContentProvider {
    @Composable
    override fun Content(toolId: String, host: ToolHost) {
        when (toolId) {
            "water" -> WaterScreen(host)
            "medicine" -> MedicineScreen(host)
            "cooking" -> CookingConverterScreen(host)
            "recipe" -> RecipeScreen(host)
            "inventory" -> InventoryScreen(host)
            "plants" -> PlantScreen(host)
            "laundry" -> LaundryScreen(host)
            "parking" -> ParkingScreen(host)
            "warranty" -> WarrantyScreen(host)
            "returns" -> ReturnsScreen(host)
        }
    }
}
